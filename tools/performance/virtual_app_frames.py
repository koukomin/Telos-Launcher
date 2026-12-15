#!/usr/bin/env python3
"""Measure visible Android app frame durations from dumpsys gfxinfo framestats."""
from __future__ import annotations

import argparse
import csv
import json
import math
import re
import subprocess
import sys
import time


def parse_frames(output: str) -> list[float]:
    """Return unflagged frame durations in ms from completed profile sections."""
    durations: list[float] = []
    sections = output.split("---PROFILEDATA---")
    for section in sections[1::2]:
        reader = csv.DictReader(section.strip().splitlines())
        if not reader.fieldnames or not {"Flags", "IntendedVsync", "FrameCompleted"} <= set(reader.fieldnames):
            continue
        for row in reader:
            try:
                if int(row["Flags"]) != 0:
                    continue
                start = int(row["IntendedVsync"])
                completed = int(row["FrameCompleted"])
            except (ValueError, TypeError, KeyError):
                continue
            # HWUI uses Long.MAX_VALUE while a timestamp is unavailable.
            if 0 < start < (1 << 63) - 1 and start <= completed < (1 << 63) - 1:
                durations.append((completed - start) / 1_000_000)
    return durations


def summarize(durations: list[float], refresh_rate: float) -> dict[str, float | int]:
    if not durations:
        raise ValueError("No completed unflagged frames found")
    if not math.isfinite(refresh_rate) or refresh_rate <= 0:
        raise ValueError("Refresh rate must be a positive finite number")
    ordered = sorted(durations)

    def percentile(percent: int) -> float:
        return ordered[math.ceil(len(ordered) * percent / 100) - 1]

    budget = 1000 / refresh_rate
    return {
        "frames": len(ordered),
        "refresh_rate_hz": refresh_rate,
        "frame_budget_ms": round(budget, 3),
        "p50_ms": round(percentile(50), 3),
        "p95_ms": round(percentile(95), 3),
        "p99_ms": round(percentile(99), 3),
        "over_budget_frames": sum(duration > budget for duration in ordered),
    }


def capture(package: str, seconds: float, serial: str | None) -> str:
    if not re.fullmatch(r"[A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z][A-Za-z0-9_]*)+", package):
        raise ValueError("Invalid Android package name")
    if not math.isfinite(seconds) or not 3 <= seconds <= 300:
        raise ValueError("Duration must be between 3 and 300 seconds")
    adb = ["adb"] + (["-s", serial] if serial else [])

    def invoke(*args: str) -> str:
        return subprocess.run(adb + list(args), check=True, text=True, capture_output=True, timeout=30).stdout

    if not invoke("shell", "pidof", package).strip():
        raise ValueError("Open the target app on the selected device first")
    reset = invoke("shell", "dumpsys", "gfxinfo", package, "reset")
    if "No process found" in reset:
        raise ValueError("Android could not find a running graphics process for this package")
    print(f"Recording for {seconds:g}s; interact with the app now.", file=sys.stderr, flush=True)
    time.sleep(seconds)
    return invoke("shell", "dumpsys", "gfxinfo", package, "framestats")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--input", help="Read an existing adb gfxinfo framestats dump")
    source.add_argument("--package", help="Capture from the open Android app via adb")
    parser.add_argument("--serial", help="Select adb device when capturing")
    parser.add_argument("--seconds", type=float, default=20, help="Capture length (3–300 seconds)")
    parser.add_argument("--refresh-rate", type=float, required=True, help="Screen refresh rate in Hz during capture")
    args = parser.parse_args()
    try:
        if args.input:
            with open(args.input, encoding="utf-8") as f:
                text = f.read()
        else:
            text = capture(args.package, args.seconds, args.serial)
        result = summarize(parse_frames(text), args.refresh_rate)
    except (OSError, ValueError, subprocess.SubprocessError) as error:
        print(f"Could not measure frames: {error}", file=sys.stderr)
        return 1
    print(json.dumps(result, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
