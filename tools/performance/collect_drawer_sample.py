#!/usr/bin/env python3
"""Collect one user-driven drawer-scroll sample from an explicitly selected Android device."""
import argparse
import json
import re
import subprocess
import time
from pathlib import Path


def collect(adb, serial, package, destination, seconds, *, sleep=time.sleep):
    if not serial or not re.fullmatch(r"[A-Za-z0-9_.]+", package) or not 1 <= seconds <= 300:
        raise ValueError("Select a device, a valid package and a duration between 1 and 300 seconds")

    def run(*args):
        return subprocess.run([adb, "-s", serial, *args], check=True, text=True,
                              stdout=subprocess.PIPE, stderr=subprocess.PIPE).stdout

    if not run("shell", "pidof", package).strip():
        raise ValueError("Open the launcher on the selected device before starting the capture")
    destination.mkdir(parents=True, exist_ok=False)
    metadata = {
        "package": package,
        "model": run("shell", "getprop", "ro.product.model").strip(),
        "android_version": run("shell", "getprop", "ro.build.version.release").strip(),
        "duration_seconds": seconds,
    }
    (destination / "device.json").write_text(json.dumps(metadata, indent=2) + "\n")
    (destination / "memory-before.txt").write_text(run("shell", "dumpsys", "meminfo", package))
    run("shell", "dumpsys", "gfxinfo", package, "reset")
    print(f"Scroll the app drawer for {seconds} seconds on the selected device.", flush=True)
    sleep(seconds)
    (destination / "framestats.txt").write_text(run("shell", "dumpsys", "gfxinfo", package, "framestats"))
    (destination / "memory-after.txt").write_text(run("shell", "dumpsys", "meminfo", package))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, help="Exact device serial from adb devices")
    parser.add_argument("--package", required=True, help="Installed Telos application ID")
    parser.add_argument("--output", required=True, type=Path, help="New output directory")
    parser.add_argument("--seconds", type=int, default=30)
    parser.add_argument("--adb", default="adb")
    args = parser.parse_args()
    try:
        collect(args.adb, args.serial, args.package, args.output, args.seconds)
    except (OSError, ValueError, subprocess.CalledProcessError) as error:
        parser.exit(1, f"Capture failed: {error}\n")
    print(f"Saved sample to {args.output}")


if __name__ == "__main__":
    main()
