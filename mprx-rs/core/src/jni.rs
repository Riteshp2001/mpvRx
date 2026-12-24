//! JNI bridge surface for the Kotlin layer (PLAN.md §5.1).
//!
//! Raw JNI (the sanctioned UniFFI fallback, PLAN.md §2 stack defaults +
//! decision log): the UDL-shaped API is kept as the conceptual source of
//! truth, but the physical bridge is a flat set of `external fun`s on
//! `com.mprx.rs.bridge.NativeBridge`. Events flow back through a single
//! `onEvent(String)` callback carrying `PlayerEvent` JSON.

use crate::browser::{build_tree, NodeIn, SORT_NAME_ASC};
use crate::events::PlayerEvent;
use crate::mpv::MpvPlayer;
use crate::{context, init_core, version};
use jni::objects::JValue;
use jni::objects::{JObject, JString};
use jni::sys::{jboolean, jdouble, jint, jlong};
use jni::sys::{jobject, jstring};
use jni::JNIEnv;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::mpsc::{channel, Receiver, Sender};
use std::sync::{Mutex, OnceLock, RwLock};

static JVM: OnceLock<jni::JavaVM> = OnceLock::new();
static CALLBACK: OnceLock<Mutex<Option<CallbackTarget>>> = OnceLock::new();
static EVENT_TX: OnceLock<Sender<PlayerEvent>> = OnceLock::new();
static PLAYER: OnceLock<RwLock<Option<std::sync::Arc<MpvPlayer>>>> = OnceLock::new();
static BRIDGE_READY: AtomicBool = AtomicBool::new(false);

struct CallbackTarget {
    global: jni::objects::GlobalRef,
}

fn player_slot() -> &'static RwLock<Option<std::sync::Arc<MpvPlayer>>> {
    PLAYER.get_or_init(|| RwLock::new(None))
}

fn callback_slot() -> &'static Mutex<Option<CallbackTarget>> {
    CALLBACK.get_or_init(|| Mutex::new(None))
}

#[no_mangle]
pub extern "C" fn JNI_OnLoad(vm: jni::JavaVM, _reserved: *mut core::ffi::c_void) -> jint {
    let _ = JVM.set(vm);
    jni::sys::JNI_VERSION_1_6
}

/// Spawns (once) the dispatcher thread that forwards core events to Kotlin.
fn ensure_event_dispatch(_env: &mut JNIEnv) -> Result<(), String> {
    if EVENT_TX.get().is_some() {
        return Ok(());
    }
    let (tx, rx): (Sender<PlayerEvent>, Receiver<PlayerEvent>) = channel();
    EVENT_TX
        .set(tx)
        .map_err(|_| "event channel already set".to_string())?;

    let jvm: &'static jni::JavaVM = JVM.get().ok_or("JavaVM not ready")?;
    std::thread::Builder::new()
        .name("mprx-event-dispatch".into())
        .spawn(move || {
            let mut env_guard: jni::AttachGuard = match jvm.attach_current_thread() {
                Ok(e) => e,
                Err(_) => return,
            };
            while let Ok(event) = rx.recv() {
                let json = event.to_json();
                let global = {
                    let guard = match callback_slot().lock() {
                        Ok(g) => g,
                        Err(_) => continue,
                    };
                    match guard.as_ref() {
                        Some(t) => t.global.clone(),
                        None => continue,
                    }
                };
                let jstr = match env_guard.new_string(&json) {
                    Ok(s) => s,
                    Err(_) => continue,
                };
                let _ = env_guard.call_method(
                    global.as_obj(),
                    "onEvent",
                    "(Ljava/lang/String;)V",
                    &[JValue::Object(&jstr)],
                );
            }
        })
        .map_err(|e| format!("spawn dispatcher: {e}"))?;
    Ok(())
}

fn throw(env: &mut JNIEnv, msg: &str) {
    tracing::error!("jni: {msg}");
    let _ = env.throw_new("java/lang/RuntimeException", msg);
}

macro_rules! with_player {
    ($env:expr, $body:expr) => {
        match player_slot().read() {
            Ok(guard) => match guard.as_ref() {
                Some(p) => $body(p),
                None => {
                    throw(&mut $env, "player not initialised");
                    Default::default()
                }
            },
            Err(_) => {
                throw(&mut $env, "player lock poisoned");
                Default::default()
            }
        }
    };
}

/// Creates a Java string, returning a raw local reference (null on failure).
fn new_jstring(env: &mut JNIEnv, s: impl AsRef<str>) -> jstring {
    match env.new_string(s.as_ref()) {
        Ok(js) => js.as_raw() as jstring,
        Err(_) => std::ptr::null_mut(),
    }
}

fn null_jobject() -> jobject {
    std::ptr::null_mut()
}

// ---- lifecycle ---------------------------------------------------------------

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeInit(
    mut env: JNIEnv,
    _this: JObject,
    files_dir: JString,
    callback: JObject,
) -> jboolean {
    let files_dir: String = match env.get_string(&files_dir) {
        Ok(s) => s.into(),
        Err(e) => {
            throw(&mut env, &format!("filesDir: {e}"));
            return jni::sys::JNI_FALSE;
        }
    };

    crate::logging::init();

    if let Err(e) = init_core(&files_dir) {
        tracing::error!("core init failed: {e}");
        throw(&mut env, &e);
        return jni::sys::JNI_FALSE;
    }
    if let Err(e) = setup_fontconfig(&files_dir) {
        tracing::warn!("fontconfig setup failed: {e}");
    }
    if let Err(e) = ensure_event_dispatch(&mut env) {
        throw(&mut env, &e);
        return jni::sys::JNI_FALSE;
    }

    // Keep a strong global ref to the callback object (NativeBridge instance).
    let class = match env.get_object_class(&callback) {
        Ok(c) => c,
        Err(e) => {
            throw(&mut env, &format!("callback class: {e}"));
            return jni::sys::JNI_FALSE;
        }
    };
    if env
        .get_method_id(class, "onEvent", "(Ljava/lang/String;)V")
        .is_err()
    {
        throw(&mut env, "NativeBridge.onEvent(String) not found");
        return jni::sys::JNI_FALSE;
    }
    match env.new_global_ref(&callback) {
        Ok(global) => {
            let _ = callback_slot()
                .lock()
                .map(|mut g| *g = Some(CallbackTarget { global }));
        }
        Err(e) => {
            throw(&mut env, &format!("global ref: {e}"));
            return jni::sys::JNI_FALSE;
        }
    }

    BRIDGE_READY.store(true, Ordering::SeqCst);
    tracing::info!(
        "core init ok (files_dir={files_dir}, version={})",
        version()
    );
    jni::sys::JNI_TRUE
}

/// Writes a minimal fontconfig pointing at system + user fonts so libass can
/// render subtitles inside the sandbox (PRD §3.5 technical constraint).
fn setup_fontconfig(files_dir: &str) -> Result<(), String> {
    let fonts_dir = format!("{files_dir}/fonts");
    std::fs::create_dir_all(&fonts_dir).map_err(|e| e.to_string())?;
    let conf = format!(
        "<?xml version=\"1.0\"?>\n<!DOCTYPE fontconfig SYSTEM \"urn:fontconfig:fonts.dtd\">\n\
         <fontconfig>\n  <dir>/system/fonts</dir>\n  <dir>{fonts_dir}</dir>\n  \
         <cachedir>{files_dir}/fontconfig-cache</cachedir>\n</fontconfig>\n"
    );
    std::fs::write(format!("{files_dir}/fonts.conf"), conf).map_err(|e| e.to_string())?;
    std::env::set_var("FONTCONFIG_FILE", format!("{files_dir}/fonts.conf"));
    std::env::set_var("FONTCONFIG_PATH", files_dir);
    Ok(())
}

// ---- ping (P0-02) ------------------------------------------------------------

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativePing(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    new_jstring(&mut env, format!("pong:{}", version()))
}

// ---- player lifecycle ----------------------------------------------------------

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeCreatePlayer(
    mut env: JNIEnv,
    _this: JObject,
) -> jboolean {
    let Some(tx) = EVENT_TX.get() else {
        throw(&mut env, "event channel not ready (call nativeInit first)");
        return jni::sys::JNI_FALSE;
    };
    if player_slot().read().map(|g| g.is_some()).unwrap_or(false) {
        return jni::sys::JNI_TRUE;
    }
    match MpvPlayer::create(tx.clone()) {
        Ok(player) => {
            let _ = player_slot().write().map(|mut g| *g = Some(player));
            tracing::info!("mpv player created");
            jni::sys::JNI_TRUE
        }
        Err(e) => {
            tracing::error!("player create failed: {e}");
            throw(&mut env, &e);
            jni::sys::JNI_FALSE
        }
    }
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeInitRender(
    mut env: JNIEnv,
    _this: JObject,
) -> jboolean {
    let Some(tx) = EVENT_TX.get() else {
        throw(&mut env, "event channel not ready");
        return jni::sys::JNI_FALSE;
    };
    with_player!(
        env,
        |p: &std::sync::Arc<MpvPlayer>| match p.init_render(tx.clone()) {
            Ok(()) => jni::sys::JNI_TRUE,
            Err(e) => {
                throw(&mut env, &e);
                jni::sys::JNI_FALSE
            }
        }
    )
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeDestroyPlayer(
    _env: JNIEnv,
    _this: JObject,
) {
    // The GL surface must already be destroyed on the Kotlin side.
    if let Ok(mut guard) = player_slot().write() {
        if let Some(p) = guard.take() {
            p.destroy();
        }
    }
}

// ---- playback control -------------------------------------------------------------

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativePlay(
    mut env: JNIEnv,
    _this: JObject,
    uri: JString,
    title: JString,
) {
    let uri: String = env.get_string(&uri).map(|s| s.into()).unwrap_or_default();
    let title: String = env.get_string(&title).map(|s| s.into()).unwrap_or_default();
    with_player!(env, |p: &std::sync::Arc<MpvPlayer>| {
        if let Err(e) = p.play(&uri, &title) {
            throw(&mut env, &e);
        }
    });
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeStop(mut env: JNIEnv, _this: JObject) {
    with_player!(env, |p: &std::sync::Arc<MpvPlayer>| {
        let _ = p.stop();
    });
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeSetPaused(
    mut env: JNIEnv,
    _this: JObject,
    paused: jboolean,
) {
    with_player!(env, |p: &std::sync::Arc<MpvPlayer>| {
        p.set_paused(paused != 0);
    });
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeSeek(
    mut env: JNIEnv,
    _this: JObject,
    ms: jlong,
    relative: jboolean,
) {
    with_player!(env, |p: &std::sync::Arc<MpvPlayer>| {
        let res = if relative != 0 {
            p.seek_relative_ms(ms)
        } else {
            p.seek_absolute_ms(ms)
        };
        if let Err(e) = res {
            throw(&mut env, &e);
        }
    });
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeSetSpeed(
    _env: JNIEnv,
    _this: JObject,
    speed: jdouble,
) {
    if let Ok(guard) = player_slot().read() {
        if let Some(p) = guard.as_ref() {
            p.set_speed(speed);
        }
    }
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeSetVolume(
    _env: JNIEnv,
    _this: JObject,
    volume: jdouble,
) {
    if let Ok(guard) = player_slot().read() {
        if let Some(p) = guard.as_ref() {
            p.set_volume(volume);
        }
    }
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeCommand(
    mut env: JNIEnv,
    _this: JObject,
    args_json: JString,
) {
    let args_json: String = env
        .get_string(&args_json)
        .map(|s| s.into())
        .unwrap_or_default();
    let args: Vec<String> = serde_json::from_str(&args_json).unwrap_or_default();
    with_player!(env, |p: &std::sync::Arc<MpvPlayer>| {
        if let Err(e) = p.command(args) {
            throw(&mut env, &e);
        }
    });
}

// ---- properties --------------------------------------------------------------------

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeGetString(
    mut env: JNIEnv,
    _this: JObject,
    key: JString,
) -> jobject {
    let key: String = env.get_string(&key).map(|s| s.into()).unwrap_or_default();
    let value = {
        if let Ok(guard) = player_slot().read() {
            guard.as_ref().and_then(|p| p.get_string(&key))
        } else {
            None
        }
    };
    match value {
        Some(v) => new_jstring(&mut env, v),
        None => null_jobject(),
    }
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeSetString(
    mut env: JNIEnv,
    _this: JObject,
    key: JString,
    value: JString,
) {
    let key: String = env.get_string(&key).map(|s| s.into()).unwrap_or_default();
    let value: String = env.get_string(&value).map(|s| s.into()).unwrap_or_default();
    with_player!(env, |p: &std::sync::Arc<MpvPlayer>| {
        if let Err(e) = p.set_string(&key, &value) {
            throw(&mut env, &e);
        }
    });
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeSetFlag(
    mut env: JNIEnv,
    _this: JObject,
    key: JString,
    value: jboolean,
) {
    let key: String = env.get_string(&key).map(|s| s.into()).unwrap_or_default();
    with_player!(env, |p: &std::sync::Arc<MpvPlayer>| {
        if let Err(e) = p.set_flag(&key, value != 0) {
            throw(&mut env, &e);
        }
    });
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeSetDouble(
    mut env: JNIEnv,
    _this: JObject,
    key: JString,
    value: jdouble,
) {
    let key: String = env.get_string(&key).map(|s| s.into()).unwrap_or_default();
    with_player!(env, |p: &std::sync::Arc<MpvPlayer>| {
        if let Err(e) = p.set_double(&key, value) {
            throw(&mut env, &e);
        }
    });
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeGetDouble(
    mut env: JNIEnv,
    _this: JObject,
    key: JString,
) -> jdouble {
    let key: String = env.get_string(&key).map(|s| s.into()).unwrap_or_default();
    if let Ok(guard) = player_slot().read() {
        if let Some(p) = guard.as_ref() {
            if let Some(v) = p.get_double(&key) {
                return v;
            }
        }
    }
    f64::NAN
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeTracksJson(
    mut env: JNIEnv,
    _this: JObject,
) -> jobject {
    let json = if let Ok(guard) = player_slot().read() {
        guard
            .as_ref()
            .map(|p| p.tracks_json())
            .unwrap_or_else(|| "[]".to_string())
    } else {
        "[]".to_string()
    };
    new_jstring(&mut env, json)
}

// ---- rendering ------------------------------------------------------------------------

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeRender(
    mut env: JNIEnv,
    _this: JObject,
    width: jint,
    height: jint,
    fbo: jint,
    flip_y: jboolean,
) {
    with_player!(env, |p: &std::sync::Arc<MpvPlayer>| {
        if let Err(e) = p.render(width, height, fbo, flip_y != 0) {
            tracing::error!("render: {e}");
        }
    });
}

// ---- state (settings / positions / bookmarks / pins / watched) -------------------------

macro_rules! state_call {
    ($env:expr, $body:expr) => {{
        match context() {
            Some(ctx) => match $body(ctx) {
                Ok(v) => v,
                Err(e) => {
                    throw(&mut $env, &e);
                    Default::default()
                }
            },
            None => {
                throw(&mut $env, "core not initialised");
                Default::default()
            }
        }
    }};
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeSetSetting(
    mut env: JNIEnv,
    _this: JObject,
    key: JString,
    value: JString,
) {
    let key: String = env.get_string(&key).map(|s| s.into()).unwrap_or_default();
    let value: String = env.get_string(&value).map(|s| s.into()).unwrap_or_default();
    state_call!(env, |ctx: &crate::CoreContext| ctx
        .db
        .set_setting(&key, &value));
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeGetSetting(
    mut env: JNIEnv,
    _this: JObject,
    key: JString,
) -> jobject {
    let key: String = env.get_string(&key).map(|s| s.into()).unwrap_or_default();
    let value: Option<String> =
        state_call!(env, |ctx: &crate::CoreContext| ctx.db.get_setting(&key));
    match value {
        Some(v) => new_jstring(&mut env, v),
        None => null_jobject(),
    }
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeRemoveSetting(
    mut env: JNIEnv,
    _this: JObject,
    key: JString,
) {
    let key: String = env.get_string(&key).map(|s| s.into()).unwrap_or_default();
    state_call!(env, |ctx: &crate::CoreContext| ctx.db.remove_setting(&key));
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeSavePosition(
    mut env: JNIEnv,
    _this: JObject,
    uri: JString,
    pos_ms: jlong,
    duration_ms: jlong,
) {
    let uri: String = env.get_string(&uri).map(|s| s.into()).unwrap_or_default();
    state_call!(env, |ctx: &crate::CoreContext| ctx.db.save_position(
        &uri,
        pos_ms,
        duration_ms
    ));
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeGetPosition(
    mut env: JNIEnv,
    _this: JObject,
    uri: JString,
) -> jobject {
    let uri: String = env.get_string(&uri).map(|s| s.into()).unwrap_or_default();
    let entry = state_call!(env, |ctx: &crate::CoreContext| ctx.db.get_position(&uri));
    let json = match entry {
        Some(e) => {
            serde_json::json!({ "posMs": e.pos_ms, "durationMs": e.duration_ms }).to_string()
        }
        None => "null".to_string(),
    };
    new_jstring(&mut env, json)
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeListPositions(
    mut env: JNIEnv,
    _this: JObject,
    limit: jlong,
) -> jobject {
    let list = state_call!(env, |ctx: &crate::CoreContext| ctx.db.list_positions(limit));
    let json = serde_json::json!(list
        .into_iter()
        .map(|e| serde_json::json!({
            "uri": e.uri, "posMs": e.pos_ms, "durationMs": e.duration_ms, "updatedAt": e.updated_at
        }))
        .collect::<Vec<_>>())
    .to_string();
    new_jstring(&mut env, json)
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeAddBookmark(
    mut env: JNIEnv,
    _this: JObject,
    uri: JString,
    time_ms: jlong,
    label: JObject,
) -> jlong {
    let uri: String = env.get_string(&uri).map(|s| s.into()).unwrap_or_default();
    let label: Option<String> = if label.is_null() {
        None
    } else {
        env.get_string(&JString::from(label)).ok().map(|s| s.into())
    };
    state_call!(env, |ctx: &crate::CoreContext| ctx.db.add_bookmark(
        &uri,
        time_ms,
        label.as_deref()
    )) as jlong
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeListBookmarks(
    mut env: JNIEnv,
    _this: JObject,
    uri: JString,
) -> jobject {
    let uri: String = env.get_string(&uri).map(|s| s.into()).unwrap_or_default();
    let list = state_call!(env, |ctx: &crate::CoreContext| ctx.db.list_bookmarks(&uri));
    let json = serde_json::json!(list
        .into_iter()
        .map(|b| serde_json::json!({
            "id": b.id, "uri": b.uri, "timeMs": b.time_ms,
            "label": b.label, "createdAt": b.created_at
        }))
        .collect::<Vec<_>>())
    .to_string();
    new_jstring(&mut env, json)
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeRemoveBookmark(
    mut env: JNIEnv,
    _this: JObject,
    id: jlong,
) {
    state_call!(env, |ctx: &crate::CoreContext| ctx.db.remove_bookmark(id));
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeRenameBookmark(
    mut env: JNIEnv,
    _this: JObject,
    id: jlong,
    label: JString,
) {
    let label: String = env.get_string(&label).map(|s| s.into()).unwrap_or_default();
    state_call!(env, |ctx: &crate::CoreContext| ctx
        .db
        .rename_bookmark(id, &label));
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeSetPin(
    mut env: JNIEnv,
    _this: JObject,
    uri: JString,
    label: JObject,
    on: jboolean,
) {
    let uri: String = env.get_string(&uri).map(|s| s.into()).unwrap_or_default();
    let label: Option<String> = if label.is_null() {
        None
    } else {
        env.get_string(&JString::from(label)).ok().map(|s| s.into())
    };
    state_call!(env, |ctx: &crate::CoreContext| ctx.db.set_pin(
        &uri,
        label.as_deref(),
        on != 0
    ));
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeListPins(
    mut env: JNIEnv,
    _this: JObject,
) -> jobject {
    let list = state_call!(env, |ctx: &crate::CoreContext| ctx.db.list_pins());
    let json = serde_json::json!(list
        .into_iter()
        .map(|p| serde_json::json!({ "uri": p.uri, "label": p.label, "sort": p.sort }))
        .collect::<Vec<_>>())
    .to_string();
    new_jstring(&mut env, json)
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeSetWatched(
    mut env: JNIEnv,
    _this: JObject,
    uri: JString,
    on: jboolean,
) {
    let uri: String = env.get_string(&uri).map(|s| s.into()).unwrap_or_default();
    state_call!(env, |ctx: &crate::CoreContext| ctx
        .db
        .set_watched(&uri, on != 0));
}

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeIsWatched(
    mut env: JNIEnv,
    _this: JObject,
    uri: JString,
) -> jboolean {
    let uri: String = env.get_string(&uri).map(|s| s.into()).unwrap_or_default();
    let watched: Vec<String> = state_call!(env, |ctx: &crate::CoreContext| ctx.db.list_watched());
    if watched.contains(&uri) {
        jni::sys::JNI_TRUE
    } else {
        jni::sys::JNI_FALSE
    }
}

// ---- browser model -----------------------------------------------------------------------

#[no_mangle]
pub extern "C" fn Java_com_mprx_rs_bridge_NativeBridge_nativeBrowserBuild(
    mut env: JNIEnv,
    _this: JObject,
    nodes_json: JString,
    pinned_json: JString,
    sort_mode: JString,
) -> jobject {
    let nodes_json: String = env
        .get_string(&nodes_json)
        .map(|s| s.into())
        .unwrap_or_default();
    let pinned_json: String = env
        .get_string(&pinned_json)
        .map(|s| s.into())
        .unwrap_or_default();
    let sort_mode: String = env
        .get_string(&sort_mode)
        .map(|s| s.into())
        .unwrap_or_default();
    let sort_mode = if sort_mode.is_empty() {
        SORT_NAME_ASC.to_string()
    } else {
        sort_mode
    };

    let nodes: Vec<NodeIn> = serde_json::from_str(&nodes_json).unwrap_or_default();
    let pinned: Vec<String> = serde_json::from_str(&pinned_json).unwrap_or_default();
    let tree = build_tree(nodes, &pinned, &sort_mode);
    let json = serde_json::json!(tree).to_string();
    new_jstring(&mut env, json)
}

#[cfg(test)]
mod tests {
    #[test]
    fn jni_module_compiles_on_host() {
        // The bridge is only exercised on-device; host builds just need it to
        // compile and link cleanly (no libmpv required at load time).
        let _ = super::BRIDGE_READY;
    }
}
