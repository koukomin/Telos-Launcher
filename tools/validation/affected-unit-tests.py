#!/usr/bin/env python3
"""Print Gradle unit-test tasks for modules touched by a git diff.

Usage: affected-unit-tests.py <base-ref> [head-ref]

A module is "affected" when a changed file lives under a directory that
contains a build.gradle.kts and that module has unit tests under src/test.
When an old app/ui source is removed after extraction, test its feature owner too.
Changes to shared build files (version catalog, root/settings build scripts,
gradle wrapper) affect every module with unit tests.
"""
import os
import re
import subprocess
import sys

SHARED = {
    "gradle/libs.versions.toml",
    "build.gradle.kts",
    "settings.gradle.kts",
    "gradle.properties",
}


def changed_files(base, head):
    out = subprocess.run(
        ["git", "diff", "--name-only", f"{base}...{head}"],
        capture_output=True, text=True, check=True,
    )
    return [line.strip() for line in out.stdout.splitlines() if line.strip()]


def module_dirs():
    result = []
    for root, dirs, files in os.walk("."):
        dirs[:] = [d for d in dirs if d not in {".git", "build", ".gradle"}]
        if "build.gradle.kts" in files and root != ".":
            result.append(os.path.normpath(root))
    return sorted(result)


def has_unit_tests(module_dir):
    test_root = os.path.join(module_dir, "src", "test")
    for _, _, files in os.walk(test_root):
        if any(f.endswith((".kt", ".java")) for f in files):
            return True
    return False


def gradle_path(module_dir):
    return ":" + module_dir.replace(os.sep, ":")


def unit_test_task(module_dir):
    # The Compose convention declares default/fdroid flavors. Most Android
    # service/data/core libraries use the unflavored Android convention.
    with open(os.path.join(module_dir, "build.gradle.kts"), encoding="utf-8") as file:
        script = file.read()
    if 'id("telos.android.library.compose")' in script:
        variant = "DefaultDebug"
    elif re.search(r'\bproductFlavors\s*\{', script):
        if not re.search(r'\bcreate\(\s*"default"\s*\)', script):
            raise ValueError(f"{module_dir}: no default flavor, select a unit-test variant explicitly")
        variant = "DefaultDebug"
    elif any(plugin in script for plugin in (
        'id("telos.android.library")', 'id("telos.android.application")',
        'id("com.android.library")', 'id("com.android.application")',
    )):
        variant = "Debug"
    else:
        raise ValueError(f"{module_dir}: unknown unit-test convention")
    return f"{gradle_path(module_dir)}:test{variant}UnitTest"


def main():
    base = sys.argv[1] if len(sys.argv) > 1 else "origin/main"
    head = sys.argv[2] if len(sys.argv) > 2 else "HEAD"
    files = changed_files(base, head)
    modules = module_dirs()
    shared_change = any(
        f in SHARED or f.startswith("gradle/wrapper/") for f in files
    )
    # The source moved in an earlier commit, so this deletion alone would
    # otherwise schedule only :app:ui tests and miss the extracted tests.
    moved_sources = [
        f.removeprefix("app/ui/")
        for f in files
        if f.startswith("app/ui/src/") and not os.path.exists(f)
    ]
    affected = []
    for module in modules:
        if not has_unit_tests(module):
            continue
        moved_owner = module.startswith("feature/") and any(
            os.path.isfile(os.path.join(module, f)) for f in moved_sources
        )
        if shared_change or moved_owner or any(
            f == module or f.startswith(module + "/") for f in files
        ):
            affected.append(module)
    for module in affected:
        print(unit_test_task(module))
    print(
        f"# {len(affected)} affected module(s) with unit tests",
        file=sys.stderr,
    )


if __name__ == "__main__":
    main()
