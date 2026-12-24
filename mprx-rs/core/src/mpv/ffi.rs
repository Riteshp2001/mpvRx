//! Raw libmpv FFI loaded at runtime via `dlopen("libmpv.so")`.
//!
//! libmpv is shipped unchanged in `jniLibs/arm64-v8a` (NFR-COMP-03). Loading
//! dynamically keeps the host test build link-free: unit tests run without
//! libmpv present, and the library is only touched when a player is created
//! on-device.

#![allow(clippy::upper_case_acronyms)]

use libloading::{Library, Symbol};
use std::ffi::{c_char, c_int, c_void, CStr, CString};

pub type MpvHandle = *mut c_void;
pub type MpvRenderContext = *mut c_void;

// mpv_format
pub const FORMAT_NONE: c_int = 0;
pub const FORMAT_STRING: c_int = 1;
pub const FORMAT_OSD_STRING: c_int = 2;
pub const FORMAT_FLAG: c_int = 3;
pub const FORMAT_INT64: c_int = 4;
pub const FORMAT_DOUBLE: c_int = 5;
pub const FORMAT_NODE: c_int = 6;
pub const FORMAT_NODE_ARRAY: c_int = 7;
pub const FORMAT_NODE_MAP: c_int = 8;
pub const FORMAT_BYTE_ARRAY: c_int = 9;

// mpv_event_id
pub const EVENT_NONE: c_int = 0;
pub const EVENT_SHUTDOWN: c_int = 1;
pub const EVENT_LOG_MESSAGE: c_int = 2;
pub const EVENT_GET_PROPERTY_REPLY: c_int = 3;
pub const EVENT_SET_PROPERTY_REPLY: c_int = 4;
pub const EVENT_COMMAND_REPLY: c_int = 5;
pub const EVENT_START_FILE: c_int = 6;
pub const EVENT_END_FILE: c_int = 7;
pub const EVENT_FILE_LOADED: c_int = 8;
pub const EVENT_CLIENT_MESSAGE: c_int = 11;
pub const EVENT_VIDEO_RECONFIG: c_int = 12;
pub const EVENT_AUDIO_RECONFIG: c_int = 13;
pub const EVENT_SEEK: c_int = 14;
pub const EVENT_PLAYBACK_RESTART: c_int = 15;
pub const EVENT_PROPERTY_CHANGE: c_int = 16;

// end-file reasons
pub const END_REASON_EOF: c_int = 0;
pub const END_REASON_STOP: c_int = 1;
pub const END_REASON_QUIT: c_int = 2;
pub const END_REASON_ERROR: c_int = 3;

// mpv_render_param_type
pub const RENDER_PARAM_API_TYPE: c_int = 1;
pub const RENDER_PARAM_OPENGL_INIT_PARAMS: c_int = 2;
pub const RENDER_PARAM_OPENGL_FBO: c_int = 3;
pub const RENDER_PARAM_FLIP_Y: c_int = 4;
pub const RENDER_PARAM_TERMINATOR: c_int = 0;

/// `mpv_event`
#[repr(C)]
pub struct MpvEvent {
    pub event_id: c_int,
    pub error: c_int,
    pub reply_userdata: u64,
    pub data: *mut c_void,
}

/// `mpv_event_property`
#[repr(C)]
pub struct MpvEventProperty {
    pub name: *const c_char,
    pub format: c_int,
    pub data: *mut c_void,
}

/// `mpv_event_end_file`
#[repr(C)]
pub struct MpvEventEndFile {
    pub reason: c_int,
    pub error: c_int,
    pub playlist_entry_id: u64,
    pub playlist_entry_index: c_int,
}

/// `mpv_node_u`
#[repr(C)]
pub union MpvNodeU {
    pub string: *mut c_char,
    pub flag: c_int,
    pub int64: i64,
    pub float64: f64,
    pub list: *mut MpvNodeList,
    pub byte_array: *mut MpvByteArray,
}

/// `mpv_node`
#[repr(C)]
pub struct MpvNode {
    pub u: MpvNodeU,
    pub format: c_int,
}

/// `mpv_node_list`
#[repr(C)]
pub struct MpvNodeList {
    pub num: c_int,
    pub values: *mut MpvNode,
    pub keys: *mut *mut c_char,
}

/// `mpv_byte_array`
#[repr(C)]
pub struct MpvByteArray {
    pub data: *mut c_void,
    pub size: usize,
}

/// `mpv_render_param`
#[repr(C)]
pub struct MpvRenderParam {
    pub type_: c_int,
    pub val: *mut c_void,
}

/// `mpv_opengl_init_params`
#[repr(C)]
pub struct MpvOpenglInitParams {
    pub get_proc_address: Option<unsafe extern "C" fn(*mut c_void, *const c_char) -> *mut c_void>,
    pub get_proc_address_ctx: *mut c_void,
}

/// `mpv_opengl_fbo`
#[repr(C)]
pub struct MpvOpenglFbo {
    pub fbo: c_int,
    pub w: c_int,
    pub h: c_int,
    pub internal_format: c_int,
}

/// Update callback for the render context.
pub type RenderUpdateCallback = Option<unsafe extern "C" fn(*mut c_void)>;

macro_rules! sym {
    // Callers invoke this inside an `unsafe` block: symbol loading via
    // libloading is unsafe.
    ($lib:expr, $name:literal) => {
        $lib.get(concat!($name, "\0").as_bytes())
            .map_err(|e| format!("missing symbol {}: {}", $name, e))?
    };
}

/// The loaded libmpv API surface.
pub struct MpvApi {
    #[allow(dead_code)]
    lib: Library,
    #[allow(dead_code)]
    lib_egl: Option<Library>,

    pub client_api_version: unsafe extern "C" fn() -> u64,
    pub create: unsafe extern "C" fn() -> MpvHandle,
    pub initialize: unsafe extern "C" fn(MpvHandle) -> c_int,
    pub terminate_destroy: unsafe extern "C" fn(MpvHandle),
    pub command: unsafe extern "C" fn(MpvHandle, *const *const c_char) -> c_int,
    pub set_property: unsafe extern "C" fn(MpvHandle, *const c_char, c_int, *const c_void) -> c_int,
    pub set_property_string: unsafe extern "C" fn(MpvHandle, *const c_char, *const c_char) -> c_int,
    pub get_property: unsafe extern "C" fn(MpvHandle, *const c_char, c_int, *mut c_void) -> c_int,
    pub get_property_string: unsafe extern "C" fn(MpvHandle, *const c_char) -> *mut c_char,
    pub free: unsafe extern "C" fn(*mut c_void),
    pub free_node_contents: unsafe extern "C" fn(*mut MpvNode),
    pub error_string: unsafe extern "C" fn(c_int) -> *const c_char,
    pub wait_event: unsafe extern "C" fn(MpvHandle, f64) -> *mut MpvEvent,
    pub wakeup: unsafe extern "C" fn(MpvHandle),
    pub observe_property: unsafe extern "C" fn(MpvHandle, u64, *const c_char, c_int) -> c_int,
    pub render_context_create:
        unsafe extern "C" fn(*mut MpvRenderContext, MpvHandle, *mut MpvRenderParam) -> c_int,
    pub render_context_update: unsafe extern "C" fn(MpvRenderContext) -> u64,
    pub render_context_render: unsafe extern "C" fn(MpvRenderContext, *mut MpvRenderParam) -> c_int,
    pub render_context_set_update_callback:
        unsafe extern "C" fn(MpvRenderContext, RenderUpdateCallback, *mut c_void),
    pub render_context_free: unsafe extern "C" fn(MpvRenderContext),
    pub egl_get_proc_address: Option<unsafe extern "C" fn(*const c_char) -> *mut c_void>,
}

impl MpvApi {
    /// Loads `libmpv.so` from the APK native library dir.
    pub fn load() -> Result<Self, String> {
        let lib =
            unsafe { Library::new("libmpv.so") }.map_err(|e| format!("dlopen libmpv.so: {e}"))?;
        let lib_egl = unsafe { Library::new("libEGL.so") }.ok();

        unsafe {
            Ok(Self {
                client_api_version: *sym!(lib, "mpv_client_api_version"),
                create: *sym!(lib, "mpv_create"),
                initialize: *sym!(lib, "mpv_initialize"),
                terminate_destroy: *sym!(lib, "mpv_terminate_destroy"),
                command: *sym!(lib, "mpv_command"),
                set_property: *sym!(lib, "mpv_set_property"),
                set_property_string: *sym!(lib, "mpv_set_property_string"),
                get_property: *sym!(lib, "mpv_get_property"),
                get_property_string: *sym!(lib, "mpv_get_property_string"),
                free: *sym!(lib, "mpv_free"),
                free_node_contents: *sym!(lib, "mpv_free_node_contents"),
                error_string: *sym!(lib, "mpv_error_string"),
                wait_event: *sym!(lib, "mpv_wait_event"),
                wakeup: *sym!(lib, "mpv_wakeup"),
                observe_property: *sym!(lib, "mpv_observe_property"),
                render_context_create: *sym!(lib, "mpv_render_context_create"),
                render_context_update: *sym!(lib, "mpv_render_context_update"),
                render_context_render: *sym!(lib, "mpv_render_context_render"),
                render_context_set_update_callback: *sym!(
                    lib,
                    "mpv_render_context_set_update_callback"
                ),
                render_context_free: *sym!(lib, "mpv_render_context_free"),
                egl_get_proc_address: lib_egl
                    .as_ref()
                    .and_then(|l| l.get(b"eglGetProcAddress\0").ok())
                    .map(|s: Symbol<unsafe extern "C" fn(*const c_char) -> *mut c_void>| *s),
                lib,
                lib_egl,
            })
        }
    }

    /// Human-readable mpv error text for a return code.
    ///
    /// # Safety
    /// Only valid after `MpvApi::load` succeeded; the returned string borrows
    /// mpv-owned memory that lives as long as the library.
    pub unsafe fn err(&self, code: c_int) -> String {
        let ptr = (self.error_string)(code);
        if ptr.is_null() {
            return format!("mpv error {code}");
        }
        CStr::from_ptr(ptr).to_string_lossy().into_owned()
    }

    /// Builds a NUL-terminated C string, mapping interior NULs to an error.
    pub fn cstr(s: &str) -> Result<CString, String> {
        CString::new(s).map_err(|_| format!("interior NUL in string: {s:?}"))
    }
}

/// Converts an `mpv_node` (map/array/scalar) into `serde_json::Value`.
///
/// # Safety
/// `node` must point to a valid mpv_node owned by the caller; it is only read.
pub unsafe fn node_to_json(node: &MpvNode) -> serde_json::Value {
    match node.format {
        FORMAT_STRING | FORMAT_OSD_STRING => {
            let p = node.u.string;
            if p.is_null() {
                serde_json::Value::Null
            } else {
                serde_json::Value::String(CStr::from_ptr(p).to_string_lossy().into_owned())
            }
        }
        FORMAT_FLAG => serde_json::Value::Bool(node.u.flag != 0),
        FORMAT_INT64 => serde_json::Value::from(node.u.int64),
        FORMAT_DOUBLE => serde_json::Value::from(node.u.float64),
        FORMAT_NODE_ARRAY | FORMAT_NODE_MAP => {
            let list = node.u.list;
            if list.is_null() {
                return serde_json::Value::Null;
            }
            let num = (*list).num as usize;
            let values = (*list).values;
            if values.is_null() || num == 0 {
                return if node.format == FORMAT_NODE_ARRAY {
                    serde_json::Value::Array(Vec::new())
                } else {
                    serde_json::Value::Object(serde_json::Map::new())
                };
            }
            if node.format == FORMAT_NODE_ARRAY {
                let mut arr = Vec::with_capacity(num);
                for i in 0..num {
                    arr.push(node_to_json(&*values.add(i)));
                }
                serde_json::Value::Array(arr)
            } else {
                let keys = (*list).keys;
                let mut map = serde_json::Map::with_capacity(num);
                for i in 0..num {
                    let key = if keys.is_null() || (*keys.add(i)).is_null() {
                        i.to_string()
                    } else {
                        CStr::from_ptr(*keys.add(i)).to_string_lossy().into_owned()
                    };
                    map.insert(key, node_to_json(&*values.add(i)));
                }
                serde_json::Value::Object(map)
            }
        }
        _ => serde_json::Value::Null,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn cstr_rejects_interior_nul() {
        assert!(MpvApi::cstr("abc").is_ok());
        assert!(MpvApi::cstr("a\0c").is_err());
    }

    #[test]
    fn format_and_event_constants_match_mpv_client_api() {
        // Guards against accidental renumbering of the FFI constants.
        assert_eq!(FORMAT_STRING, 1);
        assert_eq!(FORMAT_FLAG, 3);
        assert_eq!(FORMAT_NODE, 6);
        assert_eq!(EVENT_END_FILE, 7);
        assert_eq!(EVENT_FILE_LOADED, 8);
        assert_eq!(EVENT_PROPERTY_CHANGE, 16);
        assert_eq!(RENDER_PARAM_OPENGL_FBO, 3);
    }
}
