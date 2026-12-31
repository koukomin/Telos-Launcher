#!/usr/bin/env bash
# Generate the Telos baseline profile and (optionally) run the startup
# benchmark on a connected physical device. One command:
#
#   tools/performance/baseline-profile.sh [--benchmark]
#
# Requirements: a physical device (not an emulator) with USB debugging,
# unlocked screen, Telos set as the default home app, and adb on PATH.
# Set ANDROID_SERIAL to pick a device when several are connected.
set -euo pipefail

cd "$(dirname "$0")/../.."

command -v adb >/dev/null || { echo "error: adb not on PATH" >&2; exit 1; }

mapfile -t devices < <(adb devices | awk 'NR>1 && $2=="device" {print $1}')
if [[ -n "${ANDROID_SERIAL:-}" ]]; then
    serial="$ANDROID_SERIAL"
elif [[ ${#devices[@]} -eq 1 ]]; then
    serial="${devices[0]}"
else
    echo "error: expected exactly one authorized device, found ${#devices[@]};" >&2
    echo "connect one device or set ANDROID_SERIAL" >&2
    exit 1
fi
export ANDROID_SERIAL="$serial"

model="$(adb -s "$serial" shell getprop ro.product.model | tr -d '\r')"
api="$(adb -s "$serial" shell getprop ro.build.version.sdk | tr -d '\r')"
echo "Device: $model (API $api, serial $serial)"
echo "Reminder: physical device, unlocked, Telos as default home app."
echo "Record device/API/date with the generated profile for reproducibility."

# Builds and installs the non-minified release variant and runs
# StartupProfileGenerator (package com.dimitris.telos.release).
./gradlew :app:app:generateBaselineProfile

echo
echo "Profile generated. Review the diff before committing, and do not"
echo "blindly replace the hand-written app/app/src/main/baseline-prof.txt"
echo "(see the profgen wildcard note in that file):"
git status --short
git diff --stat

if [[ "${1:-}" == "--benchmark" ]]; then
    echo
    echo "Running startup benchmark (CompilationMode.None vs Partial)..."
    ./gradlew :baselineprofile:connectedDefaultBenchmarkAndroidTest
    echo "Benchmark JSON results are under baselineprofile/build/outputs/."
fi
