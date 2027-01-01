#!/usr/bin/env python3
"""Stage and validate a complete same-run payload for each independent release channel.

Each channel has one publisher and a disjoint immutable tag namespace.
SHA256SUMS covers every downloadable binary and Android APK v4 signature.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess
from zipfile import ZipFile

ABIS = ("arm64-v8a", "armeabi-v7a", "x86_64")
MANIFEST = "SHA256SUMS.txt"
# Public signing certificate of the existing distributed APKs. A key rotation
# must be deliberate and reviewed, rather than silently breaking installations.
SIGNER_SHA256 = "7bb1f24adb5bb7758245b896bb337051e7c6939d32cd105aa532a853d0d4ccca"


def release_identity(tag):
    """Return channel, numeric version and source SHA (host tags only)."""
    if re.fullmatch(r"v[0-9]+\.[0-9]+\.[0-9]+", tag):
        return "android", tag[1:], None
    match = re.fullmatch(r"(desktop|linux-de)-v(2\.0\.[1-9][0-9]*)-([0-9a-f]{40})", tag)
    if not match or int(match[2].rsplit(".", 1)[-1]) >= 65535:
        raise ValueError(f"Invalid release tag: {tag}")
    return match.groups()


def artifact_layout(tag):
    channel, version, _ = release_identity(tag)
    layout = {}
    if channel == "android":
        for abi in ABIS:
            apk = f"telos-{abi}.apk"
            layout[f"telos-{abi}"] = {apk, f"{apk}.idsig"}
    elif channel == "desktop":
        for arch in ("x64", "arm64"):
            layout[f"telos-desktop-win-{arch}"] = {
                f"telos-android-vm-win-{arch}-{version}-portable.zip",
                f"telos-android-vm-win-{arch}-{version}-setup.exe",
            }
            layout[f"telos-desktop-osx-{arch}"] = {
                f"telos-android-vm-osx-{arch}-{version}.dmg",
            }
            layout[f"telos-desktop-linux-{arch}"] = {
                f"telos-android-vm-linux-{arch}-{version}-portable.tar.gz",
                f"telos-android-vm-linux-{arch}-{version}.AppImage",
            }
    else:
        layout[f"telos-linux-de-{version}"] = {
            f"telos-linux-de-{version}-linux.tar.gz",
        }
    return layout


def expected_files(tag):
    return set().union(*artifact_layout(tag).values())


def require_names(actual, expected, label):
    missing = expected - actual
    extra = actual - expected
    if missing or extra:
        raise ValueError(f"{label}: missing {sorted(missing)}, unexpected {sorted(extra)}")


def require_regular_file(path):
    if path.is_symlink() or not path.is_file() or path.stat().st_size <= 0:
        raise ValueError(f"Missing, empty or non-regular asset: {path}")


def file_digest(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def stage(tag, artifact_dir, output_dir):
    layout = artifact_layout(tag)
    require_names({p.name for p in artifact_dir.iterdir()}, set(layout), "Artifacts")
    # Validate all inputs before copying, and never merge colliding filenames.
    for artifact, names in layout.items():
        directory = artifact_dir / artifact
        if directory.is_symlink() or not directory.is_dir():
            raise ValueError(f"Invalid artifact directory: {directory}")
        require_names({p.name for p in directory.iterdir()}, names, artifact)
        for name in names:
            require_regular_file(directory / name)

    output_dir.mkdir(parents=True, exist_ok=False)
    for artifact, names in layout.items():
        for name in sorted(names):
            shutil.copyfile(artifact_dir / artifact / name, output_dir / name)
    manifest = output_dir / MANIFEST
    manifest.write_text(
        "".join(f"{file_digest(output_dir / name)}  {name}\n"
                for name in sorted(expected_files(tag))),
        encoding="ascii",
    )
    verify_local(tag, output_dir)


def parse_manifest(tag, manifest_bytes):
    checksums = {}
    for line in manifest_bytes.decode("ascii").splitlines():
        # All asset names are controlled by artifact_layout; no path traversal,
        # duplicate lines, ambiguity or self-referential manifest entry.
        match = re.fullmatch(r"([0-9a-f]{64})  ([A-Za-z0-9_.-]+)", line)
        if not match:
            raise ValueError(f"Invalid checksum line: {line!r}")
        digest, name = match.groups()
        if name in checksums:
            raise ValueError(f"Duplicate checksum: {name}")
        checksums[name] = digest
    require_names(set(checksums), expected_files(tag), MANIFEST)
    return checksums


def verify_local(tag, directory):
    require_names({p.name for p in directory.iterdir()},
                  expected_files(tag) | {MANIFEST}, "Staged release")
    for path in directory.iterdir():
        require_regular_file(path)
    checksums = parse_manifest(tag, (directory / MANIFEST).read_bytes())
    for name, digest in checksums.items():
        if file_digest(directory / name) != digest:
            raise ValueError(f"Checksum mismatch: {name}")
    return checksums


def verify_remote(tag, manifest_bytes, assets, local_sizes=None):
    """Validate GitHub's uploaded asset inventory against the complete manifest."""
    checksums = parse_manifest(tag, manifest_bytes)
    checksums[MANIFEST] = hashlib.sha256(manifest_bytes).hexdigest()
    by_name = {}
    for asset in assets:
        name = asset["name"]
        if name in by_name:
            raise ValueError(f"Duplicate remote asset: {name}")
        by_name[name] = asset
    require_names(set(by_name), set(checksums), "Uploaded release")
    for name, digest in checksums.items():
        asset = by_name[name]
        size = asset.get("size")
        if asset.get("state") != "uploaded" or type(size) is not int or size <= 0:
            raise ValueError(f"Asset not fully uploaded: {name}")
        if asset.get("digest") != f"sha256:{digest}":
            raise ValueError(f"Remote SHA-256 mismatch (or unavailable): {name}")
        if local_sizes is not None and size != local_sizes[name]:
            raise ValueError(f"Remote size mismatch: {name}")
        if name == MANIFEST and size != len(manifest_bytes):
            raise ValueError(f"Manifest size mismatch: {name}")


def pending_uploads(tag, directory, remote):
    """Retry only missing or mismatched assets in a verified draft inventory."""
    checksums = verify_local(tag, directory)
    checksums[MANIFEST] = file_digest(directory / MANIFEST)
    by_name = {}
    for entry in remote:
        name = entry["name"]
        if name not in checksums or name in by_name:
            raise ValueError(f"Unexpected or duplicate draft asset: {name}")
        by_name[name] = entry
    missing = []
    for name in sorted(checksums):
        item = by_name.get(name, {})
        if (item.get("state") != "uploaded"
                or item.get("digest") != "sha256:" + checksums[name]
                or item.get("size") != (directory / name).stat().st_size):
            missing.append(name)
    return missing

def verify_signer_output(output):
    for scheme in ("v2", "v3", "v4"):
        if not re.search(rf"^Verified using {scheme} scheme .*: true$", output, re.MULTILINE):
            raise ValueError(f"APK signature scheme {scheme} did not verify")
    # apksigner verifies the APK's supported SDK range; v1 need not be used by
    # modern Android. Require v2/v3 and explicit sidecar verification for v4.
    if not re.search(r"^Number of signers: 1$", output, re.MULTILINE):
        raise ValueError("Expected exactly one APK signer")
    digests = {v.lower() for v in re.findall(
        r"certificate SHA-256 digest:\s*([0-9a-fA-F]{64})", output)}
    if digests != {SIGNER_SHA256}:
        raise ValueError("APK does not match the existing release signing certificate")


def run_tool(command):
    return subprocess.check_output([str(x) for x in command], text=True)


def verify_apks(tag, directory, build_tools, version_code):
    for abi in ABIS:
        apk = directory / f"telos-{abi}.apk"
        sidecar = directory / f"{apk.name}.idsig"
        require_regular_file(apk)
        require_regular_file(sidecar)
        subprocess.run([str(build_tools / "zipalign"), "-c", "-P", "16", "4", str(apk)],
                       check=True)
        output = run_tool([build_tools / "apksigner", "verify", "--verbose", "--print-certs",
                           "--v4-signature-file", sidecar, apk])
        verify_signer_output(output)
        badging = run_tool([build_tools / "aapt", "dump", "badging", apk])
        if not any(line.startswith("package: ") and
                   "name='com.dimitris.telos.release'" in line and
                   f"versionName='{tag[1:]}'" in line and
                   f"versionCode='{version_code}'" in line
                   for line in badging.splitlines()):
            raise ValueError(f"APK package or version mismatch: {apk.name}")
        with ZipFile(apk) as archive:
            native = [n for n in archive.namelist()
                      if n.startswith("lib/") and n.endswith(".so")]
        if {n.split("/")[1] for n in native} != {abi}:
            raise ValueError(f"APK ABI mismatch: {apk.name}")
        if any(n.rsplit("/", 1)[-1] == "libarti_android.so" for n in native):
            raise ValueError(f"Standalone Arti library must not ship: {apk.name}")
        print(f"Verified package, ABI, alignment, signer and v2/v3/v4: {apk.name}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)
    s = sub.add_parser("stage")
    s.add_argument("tag")
    s.add_argument("artifacts", type=Path)
    s.add_argument("output", type=Path)
    s.add_argument("--build-tools", type=Path)
    s.add_argument("--version-code", type=int)
    r = sub.add_parser("verify-remote")
    r.add_argument("tag")
    r.add_argument("manifest", type=Path)
    r.add_argument("assets_json", type=Path)
    r.add_argument("--local", type=Path)
    p = sub.add_parser("pending")
    p.add_argument("tag")
    p.add_argument("assets_json", type=Path)
    p.add_argument("local", type=Path)
    args = parser.parse_args()
    if args.command == "stage":
        channel, _, _ = release_identity(args.tag)
        if channel == "android" and (args.build_tools is None or args.version_code is None):
            parser.error("Android staging requires --build-tools and --version-code")
        if channel != "android" and (args.build_tools is not None or args.version_code is not None):
            parser.error("Desktop staging does not accept Android SDK options")
        stage(args.tag, args.artifacts, args.output)
        if channel == "android":
            verify_apks(args.tag, args.output, args.build_tools, args.version_code)
        print(f"Complete release: {len(expected_files(args.tag))} binaries/signatures + manifest")
    else:
        pages = json.loads(args.assets_json.read_text())
        # gh api --paginate --slurp produces one array per page.
        assets = [asset for page in pages for asset in page]
        if args.command == "pending":
            for name in pending_uploads(args.tag, args.local, assets):
                print(name)
            return
        if args.local:
            verify_local(args.tag, args.local)
            if args.manifest.read_bytes() != (args.local / MANIFEST).read_bytes():
                raise ValueError("Supplied manifest does not match local staged manifest")
            sizes = {p.name: p.stat().st_size for p in args.local.iterdir()}
        else:
            sizes = None
        verify_remote(args.tag, args.manifest.read_bytes(), assets, sizes)
        print(f"Verified all {len(assets)} uploaded assets, including {MANIFEST}")


if __name__ == "__main__":
    main()
