"""Copy the signed language packs from the upstream author's server into language-packs/v1.

The app downloads them from this repository (TypingPacks.kt). Run again to pick up new packs:
    python3 tools/typing/mirror_packs.py
The catalogue signature is checked with the key in TypingPacks.kt (needs openssl), every pack by its SHA-256.
"""
import base64
from concurrent.futures import ThreadPoolExecutor
import hashlib
from pathlib import Path
import re
import subprocess
import tempfile
import urllib.request

ROOT = Path(__file__).resolve().parents[2]
SOURCE = "https://ai.expressivelauncher.dpdns.org/typing/v1/"
OUTPUT = ROOT / "language-packs/v1"
KOTLIN = ROOT / "app/src/main/java/com/expressive/keyboard/TypingPacks.kt"


def get(name):
    request = urllib.request.Request(SOURCE + name, headers={"User-Agent": "pack-mirror"})
    with urllib.request.urlopen(request, timeout=60) as response:
        return response.read()


def verify(catalog):
    signature, body = catalog.split(b"\n", 1)
    key = re.search(r'KEY = "([^"]+)"', KOTLIN.read_text(encoding="utf-8")).group(1)
    with tempfile.TemporaryDirectory() as d:
        d = Path(d)
        (d / "key").write_bytes(base64.b64decode(key))
        (d / "sig").write_bytes(base64.b64decode(signature))
        (d / "body").write_bytes(body)
        subprocess.run(["openssl", "dgst", "-sha256", "-verify", d / "key", "-keyform", "DER",
                        "-signature", d / "sig", d / "body"], check=True, stdout=subprocess.DEVNULL)
    return [line.split() for line in body.decode().splitlines() if line]


def main():
    catalog = get("catalog.txt")
    files = {"catalog.txt": catalog}
    wanted = {}
    for code, size, _, digest in verify(catalog):
        if not re.fullmatch("[a-z]{2,3}", code) or not re.fullmatch("[0-9a-f]{64}", digest):
            raise ValueError(f"bad catalogue line for {code!r}")
        wanted[f"{code}-{digest[:16]}.pack"] = (int(size), digest)
    notice = get("NOTICE.txt")
    files["NOTICE.txt"] = notice
    credits = sorted(set(re.findall(r"\b[a-z]{2,3}-credits\.txt\b", notice.decode())))
    names = list(wanted) + credits
    with ThreadPoolExecutor(8) as pool:
        files.update(zip(names, pool.map(get, names)))
    for name, (size, digest) in wanted.items():
        if len(files[name]) != size or hashlib.sha256(files[name]).hexdigest() != digest:
            raise ValueError(f"{name} does not match the catalogue")
    OUTPUT.mkdir(parents=True, exist_ok=True)
    # packs stay under their content name: installed apps may still hold an older catalogue
    for name, data in files.items():
        (OUTPUT / name).write_bytes(data)
    print(f"{len(wanted)} packs, {len(credits)} credit files, {sum(map(len, files.values())) / 1e6:.1f} MB")


if __name__ == "__main__":
    main()
