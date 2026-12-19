#!/usr/bin/env python3
"""Fetches proot, its loader and libraries from the Termux repository into jniLibs.

Each .deb is checked against the SHA-256 in the repository index. The first run
records what it used in scripts/proot.lock; commit that file so later builds
refuse anything different. The index signature itself is not verified.
"""
import hashlib, io, json, lzma, os, pathlib, sys, tarfile, urllib.request

BASE = os.environ.get("TERMUX_REPO", "https://packages.termux.dev/apt/termux-main")
ROOT = pathlib.Path(__file__).resolve().parent.parent
LOCK = ROOT / "scripts" / "proot.lock"
ABIS = {"aarch64": "arm64-v8a", "arm": "armeabi-v7a", "x86_64": "x86_64"}
PREFIX = "data/data/com.termux/files/usr/"
WANTED = {
    "proot": {"bin/proot": "libproot.so", "libexec/proot/loader": "libproot-loader.so"},
    "libtalloc": {"lib/libtalloc.so.2": "libtalloc.so"},
    "libandroid-shmem": {"lib/libandroid-shmem.so": "libandroid-shmem.so"},
}

def get(url):
    with urllib.request.urlopen(url, timeout=60) as response:
        return response.read()

def index(arch):
    text = get(f"{BASE}/dists/stable/main/binary-{arch}/Packages").decode()
    packages = {}
    for block in text.split("\n\n"):
        fields = dict(line.split(": ", 1) for line in block.splitlines() if ": " in line and not line.startswith(" "))
        if "Package" in fields:
            packages[fields["Package"]] = fields
    return packages

def data_tar(deb):
    if deb[:8] != b"!<arch>\n":
        sys.exit("Not a .deb file")
    offset = 8
    while offset + 60 <= len(deb):
        name = deb[offset:offset + 16].decode().strip().rstrip("/")
        size = int(deb[offset + 48:offset + 58])
        body = deb[offset + 60:offset + 60 + size]
        if name == "data.tar.xz":
            return tarfile.open(fileobj=io.BytesIO(lzma.decompress(body)))
        offset += 60 + size + size % 2
    sys.exit("data.tar.xz not found")

def read_member(tar, path):
    """Returns file bytes, following symlinks within the archive. Nothing is extracted to disk."""
    members = {m.name.lstrip("./"): m for m in tar.getmembers()}
    name = PREFIX + path
    for _ in range(5):
        member = members[name]
        if not member.issym():
            return tar.extractfile(member).read()
        name = os.path.normpath(os.path.join(os.path.dirname(name), member.linkname))
    sys.exit(f"Symlink loop: {path}")

def main():
    locked = json.loads(LOCK.read_text()) if LOCK.exists() else {}
    used = {}
    for arch, abi in ABIS.items():
        packages = index(arch)
        out = ROOT / "app/src/main/jniLibs" / abi
        out.mkdir(parents=True, exist_ok=True)
        for package, files in WANTED.items():
            info = packages[package]
            key = f"{arch}/{package}"
            expected = locked.get(key, {}).get("sha256", info["SHA256"])
            url = f"{BASE}/{locked.get(key, {}).get('file', info['Filename'])}"
            deb = get(url)
            if hashlib.sha256(deb).hexdigest() != expected:
                sys.exit(f"Checksum mismatch for {key}")
            used[key] = {"file": url[len(BASE) + 1:], "sha256": expected}
            tar = data_tar(deb)
            for source, target in files.items():
                (out / target).write_bytes(read_member(tar, source))
            print(f"ok {key}")
    LOCK.write_text(json.dumps(used, indent=2) + "\n")

if __name__ == "__main__":
    main()
