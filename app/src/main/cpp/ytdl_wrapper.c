#include <unistd.h>
#include <stdlib.h>
#include <stdio.h>
#include <dlfcn.h>
#include <wchar.h>

/*
 * libytdl: A native bridge for yt-dlp on Android 10+
 * This executable hosts the Python interpreter by loading libpython.so dynamically.
 * It bypasses the "no exec from data directory" restriction by living in lib/.
 */

typedef int (*Py_BytesMain_t)(int argc, char **argv);
typedef void (*Py_SetProgramName_t)(const wchar_t *);

// Verify at the last launch boundary, including libmpv subprocesses. Retain the
// opened inode for zipimport so an atomic reinstall cannot change the bytes in use.
static const char launch_script[] =
    "import hashlib, os, stat, sys\n"
    "path = os.path.join(os.environ['MPVRX_YTDLP_RUNTIME_DIR'], 'yt-dlp')\n"
    "error = 'yt-dlp runtime failed verification; reinstall it from mpvRx settings.'\n"
    "try:\n"
    "    runtime = os.fdopen(os.open(path, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK), 'rb')\n"
    "except OSError:\n"
    "    sys.exit(error)\n"
    "with runtime:\n"
    "    info = os.fstat(runtime.fileno())\n"
    "    if not stat.S_ISREG(info.st_mode) or info.st_size != " YTDLP_SIZE ":\n"
    "        sys.exit(error)\n"
    "    if hashlib.sha256(runtime.read(" YTDLP_SIZE " + 1)).hexdigest() != '" YTDLP_SHA256 "':\n"
    "        sys.exit(error)\n"
    "    archive = f'/proc/self/fd/{runtime.fileno()}'\n"
    "    sys.path.insert(0, archive)\n"
    "    sys.argv[0] = archive\n"
    "    import yt_dlp\n"
    // Apply policy after parsing so raw options and aliases cannot turn it off.
    "    parse_options = yt_dlp.parse_options\n"
    "    def parse_pinned_options(argv):\n"
    "        options = parse_options(argv)\n"
    "        options.opts.update_self = False\n"
    "        options.opts.plugin_dirs = []\n"
    "        options.opts.rm_cachedir = False\n"
    "        quickjs = os.path.join(os.path.dirname(os.environ['YTDL_PYTHON']), 'libqjs.so')\n"
    "        bundled_js = {'quickjs': {'path': quickjs}} if options.ydl_opts['js_runtimes'] and os.path.isfile(quickjs) else {}\n"
    "        options.ydl_opts.update(remote_components=set(), cachedir=False, warn_when_outdated=False,\n"
    "            js_runtimes=bundled_js)\n"
    "        return options\n"
    "    yt_dlp.parse_options = parse_pinned_options\n"
    "    yt_dlp.main(sys.argv[1:])\n";

int main(int argc, char *argv[]) {
    const char *python_lib = getenv("YTDL_PYTHON");
    const char *runtime_dir = getenv("MPVRX_YTDLP_RUNTIME_DIR");
    if (!python_lib || python_lib[0] != '/' || !runtime_dir || runtime_dir[0] != '/') {
        fprintf(stderr, "libytdl: App-managed yt-dlp runtime is not prepared.\n");
        return 1;
    }

    // python313.zip ships only the aarch64 sysconfig module; reuse it on every ABI
    // so 32-bit ARM and x86 devices don't die with "No module named '_sysconfigdata__android_...'".
    setenv("_PYTHON_SYSCONFIGDATA_NAME", "_sysconfigdata__android_aarch64-linux-android", 0);

    void *handle = dlopen(python_lib, RTLD_NOW | RTLD_GLOBAL);
    if (!handle) {
        fprintf(stderr, "libytdl: CRITICAL: Could not load libpython.so: %s\n", dlerror());
        return 127;
    }

    // Optional: Set program name to the binary path to help Python find its libs
    Py_SetProgramName_t Py_SetProgramName = (Py_SetProgramName_t)dlsym(handle, "Py_SetProgramName");
    if (Py_SetProgramName) {
        // Simple conversion for the program name
        wchar_t wprog[512];
        mbstowcs(wprog, argv[0], 511);
        wprog[511] = L'\0';
        Py_SetProgramName(wprog);
    }

    // Find Py_BytesMain (Standard entry point for Python 3.8+)
    Py_BytesMain_t Py_BytesMain = (Py_BytesMain_t)dlsym(handle, "Py_BytesMain");
    if (!Py_BytesMain) {
        // Fallback for older Python 3 versions (Py_Main uses wchar_t**, which is harder to use here)
        // But since we expect Python 3.8+, Py_BytesMain should be there.
        fprintf(stderr, "libytdl: CRITICAL: Could not find Py_BytesMain in libpython.so\n");
        dlclose(handle);
        return 127;
    }

    // Skip site hooks and do not put the working directory on sys.path.
    // All incoming flags belong to yt-dlp, never to the interpreter.
    int new_argc = argc + 4;
    char **python_argv = calloc(new_argc + 1, sizeof(char *));
    if (!python_argv) return 1;
    python_argv[0] = argv[0];
    python_argv[1] = "-S";
    python_argv[2] = "-P";
    python_argv[3] = "-c";
    python_argv[4] = (char *)launch_script;
    for (int i = 1; i < argc; i++) {
        python_argv[i + 4] = argv[i];
    }
    int result = Py_BytesMain(new_argc, python_argv);
    free(python_argv);

    // Note: We don't dlclose(handle) here as Py_BytesMain might have registered
    // atexit handlers that need the library to remain loaded until process exit.
    return result;
}
