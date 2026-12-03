"""Download the emulator + API 37 system image with resume support."""

import os
import sys
import time
import urllib.request
from pathlib import Path

TARGETS = [
    (
        "https://dl.google.com/android/repository/emulator-windows_x64-16632760.zip",
        Path(r"D:\Work\android-sdk\.temp\emulator.zip"),
    ),
    (
        "https://dl.google.com/android/repository/sys-img/android/x86_64-37.0_r06.zip",
        Path(r"D:\Work\android-sdk\.temp\system-image-37.zip"),
    ),
]


def download(url: str, dest: Path) -> None:
    dest.parent.mkdir(parents=True, exist_ok=True)
    existing = dest.stat().st_size if dest.exists() else 0
    req = urllib.request.Request(url)
    if existing:
        req.add_header("Range", f"bytes={existing}-")
    with urllib.request.urlopen(req, timeout=60) as resp:
        mode = "ab" if existing and resp.status == 206 else "wb"
        if mode == "wb":
            existing = 0
        total = int(resp.headers.get("Content-Length", 0)) + existing
        start = time.time()
        last = start
        done = existing
        with open(dest, mode) as f:
            while True:
                chunk = resp.read(256 * 1024)
                if not chunk:
                    break
                f.write(chunk)
                f.flush()
                done += len(chunk)
                now = time.time()
                if now - last >= 5:
                    speed = (done - existing) / max(now - start, 0.001) / 1024
                    pct = done / total * 100 if total else 0
                    print(
                        f"{dest.name}: {done/1048576:.1f}/{total/1048576:.1f} MB "
                        f"({pct:.1f}%) {speed:.0f} KB/s",
                        flush=True,
                    )
                    last = now
    print(f"{dest.name}: DONE {dest.stat().st_size/1048576:.1f} MB", flush=True)


def main() -> None:
    for url, dest in TARGETS:
        if dest.exists() and dest.stat().st_size > 0:
            print(f"{dest.name}: already present ({dest.stat().st_size/1048576:.1f} MB)", flush=True)
            continue
        download(url, dest)


if __name__ == "__main__":
    sys.exit(main())
