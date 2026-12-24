//! tracing → logcat sink on Android; no-op writer on host builds.

use std::sync::OnceLock;

static INIT: OnceLock<()> = OnceLock::new();

/// Installs the tracing subscriber exactly once. On Android, log messages are
/// forwarded to `__android_log_print` under the `mprx_core` tag; on host
/// builds (unit tests) the call is a harmless no-op.
pub fn init() {
    INIT.get_or_init(|| {
        #[cfg(target_os = "android")]
        {
            struct LogcatWriter;

            impl std::io::Write for LogcatWriter {
                fn write(&mut self, buf: &[u8]) -> std::io::Result<usize> {
                    let msg = String::from_utf8_lossy(buf);
                    let msg = msg.trim_end_matches(['\n', '\r']);
                    if msg.is_empty() {
                        return Ok(buf.len());
                    }
                    // Level is embedded by fmt; map to android log priorities
                    // by prefix sniffing (simple, dependency-free).
                    let (prio, rest) = if msg.starts_with("ERROR") {
                        (
                            6, /* ANDROID_LOG_ERROR */
                            msg.trim_start_matches("ERROR"),
                        )
                    } else if msg.starts_with("WARN") {
                        (
                            5, /* ANDROID_LOG_WARN */
                            msg.trim_start_matches("WARN"),
                        )
                    } else if msg.starts_with("DEBUG") {
                        (
                            3, /* ANDROID_LOG_DEBUG */
                            msg.trim_start_matches("DEBUG"),
                        )
                    } else {
                        (4 /* ANDROID_LOG_INFO */, msg)
                    };
                    unsafe {
                        android_log(prio, rest);
                    }
                    Ok(buf.len())
                }
                fn flush(&mut self) -> std::io::Result<()> {
                    Ok(())
                }
            }

            unsafe extern "C" {
                fn __android_log_print(
                    prio: i32,
                    tag: *const std::ffi::c_char,
                    fmt: *const std::ffi::c_char,
                    ...
                ) -> i32;
            }

            unsafe fn android_log(prio: i32, msg: &str) {
                let tag = b"mprx_core\0";
                let fmt = b"%s\0";
                let c_msg = std::ffi::CString::new(msg.replace('\0', " ")).unwrap_or_default();
                __android_log_print(
                    prio,
                    tag.as_ptr().cast(),
                    fmt.as_ptr().cast(),
                    c_msg.as_ptr(),
                );
            }

            let _ = tracing_subscriber::fmt()
                .with_writer(move || LogcatWriter)
                .with_ansi(false)
                .with_target(false)
                .with_level(true)
                .with_max_level(tracing::Level::DEBUG)
                .try_init();
        }
        #[cfg(not(target_os = "android"))]
        {
            let _ = tracing_subscriber::fmt()
                .with_env_filter(tracing_subscriber::EnvFilter::from_default_env())
                .with_ansi(false)
                .try_init();
        }
    });
}
