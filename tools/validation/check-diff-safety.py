#!/usr/bin/env python3
"""
AI Diff & Anti-Pattern Safety Guard for Telos Launcher.
Fast static guardrails (<0.2s) scanning changed files and git diffs for:
1. Prohibited temporary/backup files (*.telos_backup, *.bak, *.orig, root-level patch_*.py / fix_*.py).
2. Malformed Android string XML resources or unescaped apostrophes in strings*.xml.
3. Android 12+ manifest android:exported attribute missing on components with intent-filters in AndroidManifest.xml.
4. Added TODO()/FIXME stubs in production Kotlin/Java code.
5. Hardcoded literal strings in Compose Text() calls without stringResource.
"""

import argparse
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT_DIR = Path(__file__).resolve().parents[2]

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"

def get_changed_files(base: str | None = None, head: str = "HEAD") -> list[str] | None:
    cmd = ["git", "diff", "--name-only", "-z"]
    if base:
        cmd.extend([base, head])
    else:
        cmd.extend(["HEAD"])
    cmd.extend(["--"])
    try:
        out = subprocess.check_output(cmd, cwd=ROOT_DIR, text=True,
                                      stderr=subprocess.STDOUT)
        return [f for f in out.split("\0") if f]
    except Exception as e:
        # Fail closed: an unreadable diff must not look like a clean one.
        print(f"\u274c Could not compute changed files ({' '.join(cmd)}): {e}")
        return None

def check_file_guardrails(changed_files: list[str]) -> bool:
    failed = False

    # Check 1: Prohibited backup or patch files
    for rel_path in changed_files:
        path = Path(rel_path)
        name = path.name
        if name.endswith(".telos_backup") or name.endswith(".bak") or name.endswith(".orig"):
            print(f"❌ Prohibited File Detected: {rel_path} (backup files must not be committed)")
            failed = True
        if (rel_path.startswith("patch_") or rel_path.startswith("fix_")) and rel_path.endswith(".py") and "/" not in rel_path:
            print(f"❌ Prohibited Root Script Detected: {rel_path} (root patch/fix scripts must not be committed)")
            failed = True

    # Check 2: XML syntax & unescaped quotes in changed strings*.xml
    string_files = [f for f in changed_files if ("res/values" in f or "res/values-" in f) and Path(f).name.startswith("strings") and f.endswith(".xml")]
    for rel_path in string_files:
        full_path = ROOT_DIR / rel_path
        if not full_path.exists():
            continue
        try:
            tree = ET.parse(full_path)
            root = tree.getroot()
            for child in root.findall("string"):
                string_name = child.get("name", "unknown")
                text = child.text or ""
                stripped = text.strip()
                if not (stripped.startswith('"') and stripped.endswith('"')):
                    for i, char in enumerate(text):
                        if char == "'":
                            if i == 0 or text[i - 1] != "\\":
                                print(f"❌ Unescaped Apostrophe in XML: {rel_path} -> <string name=\"{string_name}\">: '{text}'")
                                failed = True
                                break
        except ET.ParseError as e:
            print(f"❌ Malformed XML in {rel_path}: {e}")
            failed = True

    # Check 3: AndroidManifest.xml android:exported verification for Android 12+
    manifest_files = [f for f in changed_files if Path(f).name == "AndroidManifest.xml"]
    for rel_path in manifest_files:
        full_path = ROOT_DIR / rel_path
        if not full_path.exists():
            continue
        try:
            tree = ET.parse(full_path)
            root = tree.getroot()
            app_node = root.find("application")
            if app_node is not None:
                component_tags = ["activity", "activity-alias", "service", "receiver"]
                for tag in component_tags:
                    for comp in app_node.findall(tag):
                        intent_filters = comp.findall("intent-filter")
                        if intent_filters:
                            exported_attr = comp.get(f"{ANDROID_NS}exported")
                            comp_name = comp.get(f"{ANDROID_NS}name", comp.get("name", "unknown"))
                            if exported_attr is None:
                                print(f"❌ Missing android:exported on {tag} with <intent-filter>: {rel_path} -> {comp_name}")
                                failed = True
        except ET.ParseError as e:
            print(f"❌ Malformed AndroidManifest.xml in {rel_path}: {e}")
            failed = True

    return not failed

def check_git_diff_content(base: str | None = None, head: str = "HEAD") -> bool:
    revision = [base, head] if base else ["HEAD"]
    result = subprocess.run(
        ["git", "diff", "--no-ext-diff", *revision, "--", "*.kt", "*.kts", "*.java"],
        cwd=ROOT_DIR, capture_output=True, text=True,
    )
    if result.returncode != 0:
        print(f"\u274c Could not read git diff: {result.stderr.strip()[:300]}")
        return False

    added_lines = "\n".join(
        line for line in result.stdout.splitlines()
        if line.startswith("+") and not line.startswith("+++")
    )
    if not added_lines:
        return True

    failed = False

    # Anti-pattern 1: TODO() or FIXME stubs added in diff
    todo_matches = re.findall(r"(?m)^\+.*?\b(TODO|FIXME)\s*\(", added_lines)
    if todo_matches:
        print(f"❌ Anti-Pattern Detected: Added {len(todo_matches)} TODO()/FIXME stub(s) in diff.")
        failed = True

    # CodeQL Guard 1: Implicit/Mutable PendingIntent missing FLAG_IMMUTABLE
    added = [line for line in result.stdout.splitlines() if line.startswith("+") and not line.startswith("+++")]
    i = 0
    while i < len(added):
        line = added[i]
        if re.search(r"PendingIntent\.get(?:Activity|Broadcast|Service|ForegroundService)\(", line):
            window = "\n".join(added[i : i + 8])
            if "FLAG_IMMUTABLE" not in window and "codeql-safe:" not in window:
                print(f"❌ CodeQL Security Violation: PendingIntent lacks FLAG_IMMUTABLE -> {line.strip()}")
                failed = True
        i += 1

    # CodeQL Guard 2: Zip Slip (missing canonicalPath validation)
    # Imports and putNextEntry only describe/write archives. For a fixed-name read,
    # the ZIP member is not used as a destination path.
    archive_lines = [
        line for line in added_lines.splitlines()
        if not re.match(r"^\+\s*import\s", line)
        and not re.fullmatch(r"\+\s*\w+\.putNextEntry\(new ZipEntry\([^()]+\)\);", line)
    ]
    zip_slip_matches = re.findall(
        r"(?m)^\+.*(ZipInputStream|ZipEntry|TarArchiveEntry).*", "\n".join(archive_lines),
    )
    if zip_slip_matches:
        # Check if canonicalPath/canonicalFile validation exists in the same diff or file (heuristically)
        if not re.search(r"(?m)^\+.*(canonicalPath|canonicalFile|normalize\(\)).*", added_lines):
            print(f"❌ CodeQL Security Violation: Archive extraction lacks canonical path validation (Zip Slip risk) -> Detected {len(zip_slip_matches)} entries.")
            failed = True

    # CodeQL Guard 3: Cleartext HTTP
    http_matches = re.findall(r"(?m)^\+.*\"http://([^\"]+)\".*", added_lines)
    for host in http_matches:
        if not any(safe in host for safe in ["localhost", "127.0.0.1", "schemas.android.com"]):
            print(f"❌ CodeQL Security Violation: Cleartext HTTP URL detected -> http://{host}")
            failed = True

    # Anti-pattern 2: Hardcoded Text("literal string") without stringResource
    hardcoded_text = re.findall(r"(?m)^\+\s*Text\(\s*\"([^\"]{3,})\"\s*[\),]", added_lines)
    if hardcoded_text:
        ignored = ["http", "0x", "123", "ABC", "Google", "Telos", "✓", "😊", "🎙️"]
        suspicious = [s for s in hardcoded_text if not any(ig in s for ig in ignored)]
        if suspicious:
            print(f"⚠️ Warning: Found potential hardcoded string(s) in Compose Text(): {suspicious[:3]}")

    return not failed

def main():
    parser = argparse.ArgumentParser(description="Check added lines and file guardrails in a Git diff.")
    parser.add_argument("--base", help="Compare a committed base to --head.")
    parser.add_argument("--head", default="HEAD")
    args = parser.parse_args()

    changed_files = get_changed_files(args.base, args.head)
    if changed_files is None:
        sys.exit(1)

    file_pass = check_file_guardrails(changed_files)
    diff_pass = check_git_diff_content(args.base, args.head)

    if file_pass and diff_pass:
        print("✅ Git diff safety check PASSED!")
        sys.exit(0)
    else:
        sys.exit(1)

if __name__ == "__main__":
    main()
