import sys, os, urllib.request, subprocess, json, hashlib

# Argument 1: Native Library Directory (passed from Java)
native_lib_dir = sys.argv[1] if len(sys.argv) > 1 else ""

# scriptdest is the path for a legacy wrapper if needed
scriptdest = "../youtube-dl.sh"
name = "yt-dlp"
download_name = name + ".download"
url = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp"

# Clean up legacy and interrupted files, but retain a working yt-dlp until its
# replacement has downloaded successfully.
for path in (scriptdest, "youtube-dl", download_name):
    try:
        if os.path.exists(path): os.unlink(path)
    except:
        pass

print("Downloading '{}' to '{}'...".format(url, download_name))
try:
    # Bind the executable to the SHA-256 published with the release, not merely to a
    # successful --version run. A mutable "latest" URL alone is not an integrity root.
    api_url = "https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"
    with urllib.request.urlopen(api_url, timeout=30) as response:
        release = json.loads(response.read().decode("utf-8"))
    expected_digest = ""
    for asset in release.get("assets", []):
        if asset.get("name") == "yt-dlp":
            digest = asset.get("digest") or ""
            if digest.startswith("sha256:"):
                expected_digest = digest.split(":", 1)[1].strip().lower()
            break
    if len(expected_digest) != 64:
        raise IOError("Release metadata has no SHA-256 for yt-dlp")

    # Use a real browser user-agent for download
    opener = urllib.request.build_opener()
    opener.addheaders = [('User-Agent', 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36')]
    urllib.request.install_opener(opener)
    
    urllib.request.urlretrieve(url, download_name)
    if not os.path.isfile(download_name) or os.path.getsize(download_name) == 0:
        raise IOError("Downloaded yt-dlp file is empty")
    actual = hashlib.sha256()
    with open(download_name, "rb") as downloaded:
        for chunk in iter(lambda: downloaded.read(1024 * 1024), b""):
            actual.update(chunk)
    if actual.hexdigest().lower() != expected_digest:
        raise IOError("Downloaded yt-dlp does not match the published SHA-256")
    subprocess.run(
        [os.path.join(native_lib_dir, "libytdl.so"), os.path.abspath(download_name), "--ignore-config", "--version"],
        check=True,
        timeout=30,
    )
    os.replace(download_name, name)
    print("Download successful.")
except Exception as e:
    try:
        if os.path.exists(download_name): os.unlink(download_name)
    except:
        pass
    print("Download failed: " + str(e))
    sys.exit(1)

# Ensure executable bit is NOT set on the data directory script 
# to avoid SELinux denials on Android 10+. 
# We run it via the native libytdl.so -> libpython.so bridge instead.
try:
    os.chmod(name, 0o600)
except:
    pass

# Create a .sh wrapper as a reference
try:
    with open(scriptdest, "w") as f:
        ytdl_dir = os.getcwd()
        cacert = os.path.abspath(os.path.join(ytdl_dir, "../cacert.pem"))

        f.write("#!/system/bin/sh\n")
        f.write("NATIVE_LIB_DIR=\"{}\"\n".format(native_lib_dir))
        f.write("export PYTHONHOME=\"{}\"\n".format(ytdl_dir))
        f.write("export PYTHONPATH=\"{}/python313.zip\"\n".format(ytdl_dir))
        f.write("export SSL_CERT_FILE=\"{}\"\n".format(cacert))
        f.write("export LD_LIBRARY_PATH=\"$NATIVE_LIB_DIR\"\n")
        f.write("exec \"$NATIVE_LIB_DIR/libytdl.so\" \"$@\"\n")

    os.chmod(scriptdest, 0o700)
    print("Created reference wrapper at {}".format(scriptdest))
except:
    print("Warning: Could not create wrapper")
