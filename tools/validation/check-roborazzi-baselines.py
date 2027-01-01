#!/usr/bin/env python3
"""Enforce Roborazzi baseline inventory and distinguish bootstrap from verify."""
import argparse
import os
from pathlib import Path
import struct
import subprocess
import sys
import xml.etree.ElementTree as ET
import zlib

BASELINE = Path("app/ui/src/test/screenshots")
TEST_RESULTS = Path("app/ui/build/test-results/testDefaultDebugUnitTest")
PREFIX = "de.mm20.launcher2.ui.screenshot."
CASES = {
    "SearchEmptyStateScreenshotTest": (
        "searchEmptyState_light",
        "searchEmptyState_dark",
        "searchEmptyState_blankQuery_light",
        "searchEmptyState_longQuery_dark",
    ),
    "CommonComponentsScreenshotTest": (
        "banner_light",
        "banner_dark",
        "smallMessage_light",
        "smallMessage_dark",
        "telosSearchBar_empty_light",
        "telosSearchBar_filled_dark",
        "bannerAndSmallMessage_fontScale2_light",
    ),
}
EXPECTED = {
    f"{PREFIX}{class_name}.{method}.png"
    for class_name, methods in CASES.items() for method in methods
}


def inventory(directory):
    if directory.is_symlink() or (directory.exists() and not directory.is_dir()):
        raise ValueError(f"invalid baseline directory: {directory}")
    if not directory.exists():
        return set()
    result = set()
    for path in directory.iterdir():
        if path.is_symlink() or not path.is_file():
            raise ValueError(f"unexpected non-file in baseline directory: {path.name}")
        result.add(path.name)
    return result


def require_expected(names):
    missing = EXPECTED - names
    extra = names - EXPECTED
    if missing or extra:
        raise ValueError(f"baseline inventory mismatch; missing={sorted(missing)}; extra={sorted(extra)}")


def choose_mode(event, manual_mode, base_names, head_names):
    if event == "workflow_dispatch":
        if manual_mode not in ("record", "verify"):
            raise ValueError("manual mode must be record or verify")
        if manual_mode == "verify":
            require_expected(head_names)
        elif head_names - EXPECTED:
            raise ValueError(f"unexpected existing files: {sorted(head_names - EXPECTED)}")
        return manual_mode
    if event != "pull_request":
        raise ValueError(f"unexpected workflow event: {event}")
    if not base_names and not head_names:
        # Temporary bootstrap while no committed baseline exists on either ref.
        return "record"
    # If even one file existed on base (or head), never silently fall back.
    require_expected(head_names)
    return "verify"


def git_base_inventory(base_sha):
    if not base_sha:
        raise ValueError("pull-request base SHA required")
    result = subprocess.check_output([
        "git", "ls-tree", "-r", "-z", "--name-only", base_sha, "--", str(BASELINE)
    ])
    return {name.decode("utf-8") for name in result.split(b"\0") if name}


def validate_png(path):
    data = path.read_bytes()
    if not data.startswith(b"\x89PNG\r\n\x1a\n"):
        raise ValueError(f"invalid PNG signature: {path.name}")
    offset = 8
    first = True
    image_data = bytearray()
    while offset + 12 <= len(data):
        size = struct.unpack_from(">I", data, offset)[0]
        kind = data[offset + 4:offset + 8]
        end = offset + 12 + size
        if end > len(data):
            raise ValueError(f"truncated PNG chunk: {path.name}")
        payload = data[offset + 8:end - 4]
        crc = struct.unpack_from(">I", data, end - 4)[0]
        if zlib.crc32(kind + payload) != crc:
            raise ValueError(f"PNG CRC mismatch: {path.name}")
        if first:
            if kind != b"IHDR" or size != 13:
                raise ValueError(f"missing PNG IHDR: {path.name}")
            width, height = struct.unpack_from(">II", payload)
            if not width or not height:
                raise ValueError(f"empty PNG dimensions: {path.name}")
            first = False
        elif kind == b"IHDR":
            raise ValueError(f"duplicate PNG IHDR: {path.name}")
        if kind == b"IDAT" and size:
            image_data.extend(payload)
        if kind == b"IEND":
            if size or not image_data or end != len(data):
                raise ValueError(f"invalid PNG end: {path.name}")
            try:
                inflater = zlib.decompressobj()
                inflated = inflater.decompress(image_data, 128 * 1024 * 1024)
                if not inflated or not inflater.eof or inflater.unconsumed_tail or inflater.unused_data:
                    raise ValueError(f"invalid or oversized PNG image data: {path.name}")
            except zlib.error as exc:
                raise ValueError(f"invalid PNG image data: {path.name}") from exc
            return
        offset = end
    raise ValueError(f"missing PNG IEND: {path.name}")


def validate_baselines(directory):
    names = inventory(directory)
    require_expected(names)
    for name in sorted(names):
        validate_png(directory / name)


def prepare_record(directory):
    names = inventory(directory)
    extra = names - EXPECTED
    if extra:
        raise ValueError(f"unexpected existing files: {sorted(extra)}")
    directory.mkdir(parents=True, exist_ok=True)
    # Ephemeral CI checkout only. Delete known images so a stale checked-in
    # image cannot satisfy an absent/failed recording; never commit or upload
    # the directory unless every one of the eleven new images validates.
    for name in names:
        (directory / name).unlink()


def validate_executed_tests(directory):
    for class_name, methods in CASES.items():
        qualified = PREFIX + class_name
        path = directory / f"TEST-{qualified}.xml"
        root = ET.parse(path).getroot()
        observed = []
        for case in root.iter("testcase"):
            if case.get("classname") != qualified:
                continue
            method = case.get("name")
            if any(case.find(tag) is not None for tag in ("skipped", "failure", "error")):
                raise ValueError(f"screenshot test not successful: {qualified}.{method}")
            observed.append(method)
        if sorted(observed) != sorted(methods):
            raise ValueError(f"screenshot test execution mismatch: {qualified}; observed={observed}")


def verify_unchanged():
    # PNG inventory is independently checked, including ignored files.
    # This rejects a verify task that creates/replaces/deletes a baseline.
    subprocess.check_call(["git", "diff", "--exit-code", "HEAD", "--", str(BASELINE)])
    if subprocess.check_output([
        "git", "status", "--porcelain", "--untracked-files=all", "--", str(BASELINE)
    ]):
        raise ValueError("verify modified the baseline working tree")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=("select-mode", "prepare-record", "validate-record", "validate-verify"))
    parser.add_argument("--event")
    parser.add_argument("--manual-mode", default="")
    parser.add_argument("--base-sha", default="")
    args = parser.parse_args()
    if args.command == "select-mode":
        base_names = git_base_inventory(args.base_sha) if args.event == "pull_request" else set()
        mode = choose_mode(args.event, args.manual_mode, base_names, inventory(BASELINE))
        if mode == "verify":
            validate_baselines(BASELINE)
        print(mode)
    elif args.command == "prepare-record":
        if os.environ.get("GITHUB_ACTIONS") != "true":
            raise ValueError("baseline preparation is allowed only in GitHub Actions")
        prepare_record(BASELINE)
    else:
        validate_baselines(BASELINE)
        validate_executed_tests(TEST_RESULTS)
        if args.command == "validate-verify":
            verify_unchanged()
        print(f"Validated {len(EXPECTED)} exact PNG baselines and screenshot tests")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, subprocess.CalledProcessError, ET.ParseError) as error:
        print(f"Roborazzi baseline validation failed: {error}", file=sys.stderr)
        sys.exit(1)
