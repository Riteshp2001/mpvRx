//! High-level libmpv player wrapper (PLAN.md §5.1 `MpvPlayer`).
//!
//! One process-wide player instance; created lazily on first playback, driven
//! by an internal event thread that forwards `PlayerEvent`s to the JNI
//! dispatcher. mpv's render API drives the GL surface owned by Kotlin.

#[allow(dead_code)]
mod ffi;

pub use ffi::MpvApi;

use crate::events::{end_file_reason, PlayerEvent};
use std::ffi::{c_char, c_int, c_void, CStr};
use std::sync::atomic::{AtomicBool, AtomicI64, Ordering};
use std::sync::mpsc::Sender;
use std::sync::{Arc, Mutex, OnceLock};
use std::thread::JoinHandle;
use std::time::{Duration, Instant};

use ffi::{
    MpvEvent, MpvEventEndFile, MpvEventProperty, MpvOpenglFbo, MpvOpenglInitParams,
    MpvRenderContext, MpvRenderParam, FORMAT_DOUBLE, FORMAT_FLAG,
};

/// How often `time` events reach Kotlin (ms) — see decision log (P0-04).
const TIME_EVENT_INTERVAL_MS: i64 = 500;
/// How often positions are persisted while playing (NFR-REL-01, P1-07).
const POSITION_SAVE_INTERVAL_MS: i64 = 5_000;
/// Event loop poll timeout.
const EVENT_POLL_TIMEOUT: f64 = 0.25;

/// eglGetProcAddress, cached for the GL get_proc callback.
static EGL_GET_PROC: OnceLock<unsafe extern "C" fn(*const c_char) -> *mut c_void> = OnceLock::new();

unsafe extern "C" fn gl_get_proc_address(_ctx: *mut c_void, name: *const c_char) -> *mut c_void {
    if name.is_null() {
        return std::ptr::null_mut();
    }
    match EGL_GET_PROC.get() {
        Some(f) => f(name),
        None => std::ptr::null_mut(),
    }
}

unsafe extern "C" fn on_render_update(ctx: *mut c_void) {
    if ctx.is_null() {
        return;
    }
    let tx = unsafe { &*(ctx as *const Sender<PlayerEvent>) };
    let _ = tx.send(PlayerEvent::RenderUpdate);
}

/// Wrapper making the mpv handle safely shareable (mpv client API is
/// thread-safe by design).
#[derive(Clone, Copy)]
struct Handle(*mut c_void);
unsafe impl Send for Handle {}
unsafe impl Sync for Handle {}

/// The process-wide player.
pub struct MpvPlayer {
    api: Arc<MpvApi>,
    handle: Handle,
    render_ctx: Mutex<Option<RawRenderCtx>>,
    /// Boxed sender leaked into the mpv update callback; freed on destroy.
    update_tx: Mutex<Option<Box<Sender<PlayerEvent>>>>,
    current_uri: Mutex<Option<String>>,
    shutdown: Arc<AtomicBool>,
    event_thread: Mutex<Option<JoinHandle<()>>>,
}

struct RawRenderCtx(MpvRenderContext);
unsafe impl Send for RawRenderCtx {}

impl MpvPlayer {
    /// Loads libmpv, applies the baseline config (PLAN.md §5.4) and starts
    /// the event loop.
    pub fn create(event_tx: Sender<PlayerEvent>) -> Result<Arc<Self>, String> {
        let api = Arc::new(MpvApi::load()?);
        if let Some(egl) = api.egl_get_proc_address {
            let _ = EGL_GET_PROC.set(egl);
        }

        let handle = Handle(unsafe { (api.create)() });
        if handle.0.is_null() {
            return Err("mpv_create returned null".into());
        }

        let player = Arc::new(Self {
            api,
            handle,
            render_ctx: Mutex::new(None),
            update_tx: Mutex::new(None),
            current_uri: Mutex::new(None),
            shutdown: Arc::new(AtomicBool::new(false)),
            event_thread: Mutex::new(None),
        });

        player.apply_baseline_config()?;

        let rc = unsafe { (player.api.initialize)(player.handle.0) };
        if rc < 0 {
            unsafe { (player.api.terminate_destroy)(player.handle.0) };
            return Err(format!("mpv_initialize failed: {}", unsafe {
                player.api.err(rc)
            }));
        }

        // Observe the properties the UI mirrors (PLAN.md §5.2).
        for (name, fmt) in [
            ("time-pos\0", FORMAT_DOUBLE),
            ("duration\0", FORMAT_DOUBLE),
            ("pause\0", FORMAT_FLAG),
            ("speed\0", FORMAT_DOUBLE),
        ] {
            let rc = unsafe {
                (player.api.observe_property)(player.handle.0, 0, name.as_ptr().cast(), fmt)
            };
            if rc < 0 {
                return Err(format!("observe {name:?} failed"));
            }
        }

        player.start_event_thread(event_tx);
        Ok(player)
    }

    fn apply_baseline_config(&self) -> Result<(), String> {
        // Baseline per PLAN.md §5.4. `profile=fast` may not exist in every
        // build, so its failure is logged but not fatal (decision log).
        for (k, v) in [
            ("config", "no"),
            ("osc", "no"),
            ("input-default-bindings", "no"),
            ("input-vo-keyboard", "no"),
            ("terminal", "no"),
            ("term-osd-bar", "no"),
            ("keep-open", "no"),
            ("hwdec", "auto"),
            ("opengl-pbo", "yes"),
            ("opengl-early-flush", "no"),
            ("profile", "fast"),
        ] {
            let kc = MpvApi::cstr(k)?;
            let vc = MpvApi::cstr(v)?;
            let rc =
                unsafe { (self.api.set_property_string)(self.handle.0, kc.as_ptr(), vc.as_ptr()) };
            if rc < 0 {
                tracing::warn!("baseline option {k}={v} rejected: {}", unsafe {
                    self.api.err(rc)
                });
            }
        }
        Ok(())
    }

    fn start_event_thread(&self, event_tx: Sender<PlayerEvent>) {
        let api = Arc::clone(&self.api);
        let handle = self.handle;
        let shutdown = Arc::clone(&self.shutdown);
        // Shared state between the event thread and player calls (uri, caches).
        // A single process-wide player means a single shared slot is enough.
        let shared = Arc::new(ThreadShared {
            duration_ms: AtomicI64::new(0),
            current_uri: Mutex::new(None),
        });
        SHARED.get_or_init(|| Arc::clone(&shared));

        let tx = event_tx;
        let thread = std::thread::Builder::new()
            .name("mpv-event-loop".into())
            .spawn(move || {
                event_loop(api, handle, shutdown, shared, tx);
            })
            .expect("spawn mpv event thread");
        *self.event_thread.lock().unwrap() = Some(thread);
    }

    // ---- playback control ---------------------------------------------------

    /// Loads `uri` (path, `fd://N`, http(s), …) with a display title.
    pub fn play(&self, uri: &str, title: &str) -> Result<(), String> {
        if !title.is_empty() {
            let tc = MpvApi::cstr(title)?;
            unsafe {
                let rc = (self.api.set_property_string)(
                    self.handle.0,
                    c"force-media-title".as_ptr(),
                    tc.as_ptr(),
                );
                if rc < 0 {
                    tracing::warn!("force-media-title rejected");
                }
            }
        }
        if let Some(shared) = SHARED.get() {
            shared.reset_for_new_file();
            if let Ok(mut guard) = shared.current_uri.lock() {
                *guard = Some(uri.to_string());
            }
        }
        *self.current_uri.lock().unwrap() = Some(uri.to_string());
        let cmd = [
            MpvApi::cstr("loadfile")?,
            MpvApi::cstr(uri)?,
            MpvApi::cstr("replace")?,
        ];
        let ptrs: Vec<*const c_char> = cmd.iter().map(|c| c.as_ptr()).collect();
        let rc = unsafe { (self.api.command)(self.handle.0, ptrs.as_ptr()) };
        if rc < 0 {
            return Err(unsafe { self.api.err(rc) });
        }
        Ok(())
    }

    /// Sets the pause state.
    pub fn set_paused(&self, paused: bool) {
        let _ = self.set_flag("pause", paused);
    }

    /// Absolute seek in milliseconds.
    pub fn seek_absolute_ms(&self, ms: i64) -> Result<(), String> {
        self.command(vec![
            "seek".into(),
            format!("{:.3}", ms as f64 / 1000.0),
            "absolute+exact".into(),
        ])
    }

    /// Relative seek in milliseconds (seek gestures, FR-PL-02/03).
    pub fn seek_relative_ms(&self, ms: i64) -> Result<(), String> {
        self.command(vec![
            "seek".into(),
            format!("{:.3}", ms as f64 / 1000.0),
            "relative+exact".into(),
        ])
    }

    /// Playback speed (long-press gesture, FR-PL-04).
    pub fn set_speed(&self, speed: f64) {
        let _ = self.set_double("speed", speed);
    }

    /// Volume (0..200, FR-PL-10 volume boost is a property raise).
    pub fn set_volume(&self, volume: f64) {
        let _ = self.set_double("volume-max", 200.0);
        let _ = self.set_double("volume", volume);
    }

    /// A-B loop points (FR-PL-12); pass `None` to clear a point.
    pub fn set_ab_loop(&self, a: Option<f64>, b: Option<f64>) -> Result<(), String> {
        if let Some(v) = a {
            self.set_double("ab-loop-a", v)?;
        } else {
            self.set_string("ab-loop-a", "no")?;
        }
        if let Some(v) = b {
            self.set_double("ab-loop-b", v)?;
        } else {
            self.set_string("ab-loop-b", "no")?;
        }
        Ok(())
    }

    /// Frame stepping (FR-PL-13).
    pub fn frame_step(&self, backward: bool) -> Result<(), String> {
        if backward {
            self.command(vec!["frame-backstep".into()])
        } else {
            self.command(vec!["frame-step".into()])
        }
    }

    /// Stops the current file (idle keeps the player alive).
    pub fn stop(&self) -> Result<(), String> {
        *self.current_uri.lock().unwrap() = None;
        if let Some(shared) = SHARED.get() {
            if let Ok(mut guard) = shared.current_uri.lock() {
                *guard = None;
            }
        }
        self.command(vec!["stop".into()])
    }

    /// Runs an arbitrary mpv command from string parts (custom buttons,
    /// FR-LT-04, and internal plumbing).
    pub fn command(&self, args: Vec<String>) -> Result<(), String> {
        let mut cargs = Vec::with_capacity(args.len());
        for a in &args {
            cargs.push(MpvApi::cstr(a)?);
        }
        let ptrs: Vec<*const c_char> = cargs.iter().map(|c| c.as_ptr()).collect();
        let rc = unsafe { (self.api.command)(self.handle.0, ptrs.as_ptr()) };
        if rc < 0 {
            return Err(unsafe { self.api.err(rc) });
        }
        Ok(())
    }

    // ---- properties -----------------------------------------------------------

    /// Reads a string property; `None` on error.
    pub fn get_string(&self, key: &str) -> Option<String> {
        let kc = MpvApi::cstr(key).ok()?;
        let ptr = unsafe { (self.api.get_property_string)(self.handle.0, kc.as_ptr()) };
        if ptr.is_null() {
            return None;
        }
        let s = unsafe { CStr::from_ptr(ptr) }
            .to_string_lossy()
            .into_owned();
        unsafe { (self.api.free)(ptr.cast()) };
        Some(s)
    }

    /// Reads a double property; `None` on error.
    pub fn get_double(&self, key: &str) -> Option<f64> {
        let kc = MpvApi::cstr(key).ok()?;
        let mut out: f64 = 0.0;
        let rc = unsafe {
            (self.api.get_property)(
                self.handle.0,
                kc.as_ptr(),
                FORMAT_DOUBLE,
                (&mut out as *mut f64).cast(),
            )
        };
        (rc >= 0).then_some(out)
    }

    /// Reads a flag property; `None` on error.
    pub fn get_flag(&self, key: &str) -> Option<bool> {
        let kc = MpvApi::cstr(key).ok()?;
        let mut out: c_int = 0;
        let rc = unsafe {
            (self.api.get_property)(
                self.handle.0,
                kc.as_ptr(),
                FORMAT_FLAG,
                (&mut out as *mut c_int).cast(),
            )
        };
        (rc >= 0).then_some(out != 0)
    }

    /// Sets a string property.
    pub fn set_string(&self, key: &str, value: &str) -> Result<(), String> {
        let kc = MpvApi::cstr(key)?;
        let vc = MpvApi::cstr(value)?;
        let rc = unsafe { (self.api.set_property_string)(self.handle.0, kc.as_ptr(), vc.as_ptr()) };
        if rc < 0 {
            return Err(unsafe { self.api.err(rc) });
        }
        Ok(())
    }

    /// Sets a flag property.
    pub fn set_flag(&self, key: &str, value: bool) -> Result<(), String> {
        let kc = MpvApi::cstr(key)?;
        let v: c_int = value as c_int;
        let rc = unsafe {
            (self.api.set_property)(
                self.handle.0,
                kc.as_ptr(),
                FORMAT_FLAG,
                (&v as *const c_int).cast(),
            )
        };
        if rc < 0 {
            return Err(unsafe { self.api.err(rc) });
        }
        Ok(())
    }

    /// Sets a double property.
    pub fn set_double(&self, key: &str, value: f64) -> Result<(), String> {
        let kc = MpvApi::cstr(key)?;
        let rc = unsafe {
            (self.api.set_property)(
                self.handle.0,
                kc.as_ptr(),
                FORMAT_DOUBLE,
                (&value as *const f64).cast(),
            )
        };
        if rc < 0 {
            return Err(unsafe { self.api.err(rc) });
        }
        Ok(())
    }

    /// The `track-list` property as JSON (P2 builds on this for the subtitle
    /// and audio pickers).
    pub fn tracks_json(&self) -> String {
        let kc = match MpvApi::cstr("track-list") {
            Ok(c) => c,
            Err(_) => return "[]".into(),
        };
        let mut node = ffi::MpvNode {
            u: ffi::MpvNodeU { int64: 0 },
            format: ffi::FORMAT_NONE,
        };
        let rc = unsafe {
            (self.api.get_property)(
                self.handle.0,
                kc.as_ptr(),
                ffi::FORMAT_NODE,
                (&mut node as *mut ffi::MpvNode).cast(),
            )
        };
        if rc < 0 {
            return "[]".into();
        }
        let json = unsafe { ffi::node_to_json(&node) };
        unsafe { (self.api.free_node_contents)(&mut node) };
        json.to_string()
    }

    // ---- rendering -------------------------------------------------------------

    /// Creates the GL render context (must happen before the first
    /// `render()`). Kotlin calls this once its EGL/GL context is current.
    pub fn init_render(&self, event_tx: Sender<PlayerEvent>) -> Result<(), String> {
        let mut ctx: MpvRenderContext = std::ptr::null_mut();
        let api_type = b"opengl\0";
        let init_params = MpvOpenglInitParams {
            get_proc_address: Some(gl_get_proc_address),
            get_proc_address_ctx: std::ptr::null_mut(),
        };
        let mut params = [
            MpvRenderParam {
                type_: ffi::RENDER_PARAM_API_TYPE,
                val: api_type.as_ptr().cast::<c_void>() as *mut c_void,
            },
            MpvRenderParam {
                type_: ffi::RENDER_PARAM_OPENGL_INIT_PARAMS,
                val: &init_params as *const MpvOpenglInitParams as *mut c_void,
            },
            MpvRenderParam {
                type_: ffi::RENDER_PARAM_TERMINATOR,
                val: std::ptr::null_mut(),
            },
        ];
        let rc = unsafe {
            (self.api.render_context_create)(&mut ctx, self.handle.0, params.as_mut_ptr())
        };
        if rc < 0 {
            return Err(format!("render_context_create: {}", unsafe {
                self.api.err(rc)
            }));
        }

        let boxed = Box::new(event_tx);
        let ctx_ptr = Box::into_raw(boxed) as *mut c_void;
        unsafe {
            (self.api.render_context_set_update_callback)(ctx, Some(on_render_update), ctx_ptr)
        };
        *self.update_tx.lock().unwrap() =
            Some(unsafe { Box::from_raw(ctx_ptr as *mut Sender<PlayerEvent>) });

        *self.render_ctx.lock().unwrap() = Some(RawRenderCtx(ctx));
        Ok(())
    }

    /// Renders one frame into the current GL surface. Called on the GL thread.
    pub fn render(&self, w: i32, h: i32, fbo: i32, flip_y: bool) -> Result<(), String> {
        let guard = self.render_ctx.lock().map_err(|e| e.to_string())?;
        let Some(rc) = guard.as_ref() else {
            return Err("render context not initialised".into());
        };
        unsafe {
            (self.api.render_context_update)(rc.0);
        }
        let fbo_param = MpvOpenglFbo {
            fbo,
            w,
            h,
            internal_format: 0,
        };
        let mut flip: c_int = flip_y as c_int;
        let mut params = [
            MpvRenderParam {
                type_: ffi::RENDER_PARAM_OPENGL_FBO,
                val: &fbo_param as *const MpvOpenglFbo as *mut c_void,
            },
            MpvRenderParam {
                type_: ffi::RENDER_PARAM_FLIP_Y,
                val: (&mut flip as *mut c_int).cast(),
            },
            MpvRenderParam {
                type_: ffi::RENDER_PARAM_TERMINATOR,
                val: std::ptr::null_mut(),
            },
        ];
        let rc_code = unsafe { (self.api.render_context_render)(rc.0, params.as_mut_ptr()) };
        if rc_code < 0 {
            return Err(unsafe { self.api.err(rc_code) });
        }
        Ok(())
    }

    /// Tears the player down. Call only after the GL surface is destroyed.
    pub fn destroy(&self) {
        self.shutdown.store(true, Ordering::SeqCst);
        unsafe { (self.api.wakeup)(self.handle.0) };
        if let Ok(mut guard) = self.render_ctx.lock() {
            if let Some(rc) = guard.take() {
                unsafe { (self.api.render_context_free)(rc.0) };
            }
        }
        if let Ok(mut guard) = self.update_tx.lock() {
            guard.take(); // drop the boxed sender
        }
        if let Ok(mut guard) = self.event_thread.lock() {
            if let Some(t) = guard.take() {
                let _ = t.join();
            }
        }
        unsafe { (self.api.terminate_destroy)(self.handle.0) };
        let _ = SHARED.get().map(|s| s.reset_for_new_file());
    }
}

/// State shared between the event thread and the rest of the core.
struct ThreadShared {
    duration_ms: AtomicI64,
    current_uri: Mutex<Option<String>>,
}

impl ThreadShared {
    fn reset_for_new_file(&self) {
        self.duration_ms.store(0, Ordering::SeqCst);
    }
}

static SHARED: OnceLock<Arc<ThreadShared>> = OnceLock::new();

fn event_loop(
    api: Arc<MpvApi>,
    handle: Handle,
    shutdown: Arc<AtomicBool>,
    shared: Arc<ThreadShared>,
    tx: Sender<PlayerEvent>,
) {
    let mut last_time_sent = Instant::now() - Duration::from_secs(1);
    let mut last_pos_saved = Instant::now() - Duration::from_secs(10);
    let _ = &shared; // mirrored fields below via captured shared
    loop {
        if shutdown.load(Ordering::SeqCst) {
            break;
        }
        let ev_ptr = unsafe { (api.wait_event)(handle.0, EVENT_POLL_TIMEOUT) };
        if ev_ptr.is_null() {
            continue;
        }
        let ev: &MpvEvent = unsafe { &*ev_ptr };
        match ev.event_id {
            ffi::EVENT_SHUTDOWN => break,
            ffi::EVENT_PROPERTY_CHANGE => {
                let prop: &MpvEventProperty = unsafe { &*(ev.data as *const MpvEventProperty) };
                let name = if prop.name.is_null() {
                    String::new()
                } else {
                    unsafe { CStr::from_ptr(prop.name) }
                        .to_string_lossy()
                        .into_owned()
                };
                match name.as_str() {
                    "time-pos" if prop.format == FORMAT_DOUBLE && !prop.data.is_null() => {
                        let pos_s = unsafe { *(prop.data as *const f64) };
                        if pos_s >= 0.0 {
                            let pos_ms = (pos_s * 1000.0) as i64;
                            let dur = shared.duration_ms.load(Ordering::SeqCst);
                            if last_time_sent.elapsed().as_millis() as i64 >= TIME_EVENT_INTERVAL_MS
                            {
                                last_time_sent = Instant::now();
                                let _ = tx.send(PlayerEvent::Time {
                                    pos_ms,
                                    duration_ms: dur,
                                });
                            }
                            // Periodic position persistence (P1-07).
                            if last_pos_saved.elapsed().as_millis() as i64
                                >= POSITION_SAVE_INTERVAL_MS
                            {
                                last_pos_saved = Instant::now();
                                let uri = shared.current_uri.lock().ok().and_then(|g| g.clone());
                                if let Some(uri) = uri {
                                    if let Some(db) = crate::context().map(|c| &c.db) {
                                        let _ = db.save_position(&uri, pos_ms, dur.max(0));
                                    }
                                }
                            }
                        }
                    }
                    "duration" if prop.format == FORMAT_DOUBLE && !prop.data.is_null() => {
                        let dur_s = unsafe { *(prop.data as *const f64) };
                        shared
                            .duration_ms
                            .store((dur_s * 1000.0) as i64, Ordering::SeqCst);
                    }
                    "pause" if prop.format == FORMAT_FLAG && !prop.data.is_null() => {
                        let paused = unsafe { *(prop.data as *const c_int) } != 0;
                        let _ = tx.send(PlayerEvent::Paused { value: paused });
                    }
                    "speed" if prop.format == FORMAT_DOUBLE && !prop.data.is_null() => {
                        let speed = unsafe { *(prop.data as *const f64) };
                        let _ = tx.send(PlayerEvent::SpeedChanged { value: speed });
                    }
                    _ => {}
                }
            }
            ffi::EVENT_FILE_LOADED => {
                let _ = tx.send(PlayerEvent::FileLoaded);
            }
            ffi::EVENT_END_FILE => {
                let end: &MpvEventEndFile = unsafe { &*(ev.data as *const MpvEventEndFile) };
                let reason = end_file_reason(end.reason);
                if end.reason == ffi::END_REASON_ERROR {
                    let msg = unsafe { api.err(end.error) };
                    let _ = tx.send(PlayerEvent::Error {
                        message: msg.clone(),
                    });
                }
                let _ = tx.send(PlayerEvent::Ended {
                    reason: reason.to_string(),
                });
                // EOF: watched mark + clear the resume position (P1-07).
                if end.reason == ffi::END_REASON_EOF {
                    let uri = shared.current_uri.lock().ok().and_then(|g| g.clone());
                    if let Some(uri) = uri {
                        if let Some(db) = crate::context().map(|c| &c.db) {
                            let _ = db.set_watched(&uri, true);
                            let _ = db.clear_position(&uri);
                        }
                    }
                }
            }
            ffi::EVENT_SEEK => {
                let _ = tx.send(PlayerEvent::SeekStarted);
            }
            ffi::EVENT_PLAYBACK_RESTART => {
                let _ = tx.send(PlayerEvent::PlaybackRestart);
            }
            _ => {}
        }
    }
}

#[cfg(test)]
mod tests {
    #[test]
    fn baseline_constants_are_sane() {
        // The player itself needs libmpv + Android; host tests cover the pure
        // modules (events, state, browser). This pins the throttling contract.
        assert_eq!(super::TIME_EVENT_INTERVAL_MS, 500);
        assert_eq!(super::POSITION_SAVE_INTERVAL_MS, 5000);
    }
}
