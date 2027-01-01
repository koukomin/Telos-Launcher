#!/usr/bin/env python3
"""Print Gradle unit-test tasks for modules touched by a git diff.

Usage: affected-unit-tests.py <base-ref> [head-ref]

A module is "affected" when a changed file lives under a directory that
contains a build.gradle.kts and that module has unit tests under src/test
(or src/commonTest for the JVM/KMP module). Changes to shared build files
(version catalog, root/settings build scripts, convention plugins in
build-logic, gradle wrapper) affect every module with unit tests.
When old app/ui sources are removed after extraction, test their feature owners too.

The unit-test task name depends on the module's flavors: modules using the
telos.android.library.compose convention (or declaring a "default" product
flavor themselves) have testDefaultDebugUnitTest, flavorless Android
libraries have testDebugUnitTest, and plain JVM modules have test.
"""
import os
import subprocess
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))

SHARED = {
    "gradle/libs.versions.toml",
    "build.gradle.kts",
    "settings.gradle.kts",
    "gradle.properties",
}
SKIP_DIRS = {".git", "build", ".gradle", "node_modules", "build-logic", "docs"}


def changed_files(base, head):
    out = subprocess.run(
        ["git", "diff", "--name-only", f"{base}...{head}"],
        cwd=ROOT, capture_output=True, text=True,
    )
    if out.returncode != 0:
        print(f"git diff failed: {out.stderr.strip()}", file=sys.stderr)
        raise SystemExit(2)
    return [line.strip() for line in out.stdout.splitlines() if line.strip()]


def module_dirs():
    result = []
    for root, dirs, files in os.walk(ROOT):
        dirs[:] = [d for d in dirs if d not in SKIP_DIRS]
        rel = os.path.relpath(root, ROOT)
        if "build.gradle.kts" in files and rel != ".":
            result.append(rel.replace(os.sep, "/"))
    return sorted(result)


def has_unit_tests(module_dir):
    for test_dir in ("src/test", "src/commonTest"):
        test_root = os.path.join(ROOT, module_dir, test_dir)
        for _, _, files in os.walk(test_root):
            if any(f.endswith((".kt", ".java")) for f in files):
                return True
    return False


def unit_test_task(module_dir):
    with open(os.path.join(ROOT, module_dir, "build.gradle.kts"),
              encoding="utf-8", errors="ignore") as f:
        build = f.read()
    if "telos.android.library.compose" in build or 'create("default")' in build:
        task = "testDefaultDebugUnitTest"
    elif "productFlavors" in build:
        raise ValueError(f"Unknown product flavors in {module_dir}")
    elif "com.android.library" in build or "telos.android.library" in build \
            or "com.android.application" in build \
            or "telos.android.application" in build:
        task = "testDebugUnitTest"
    elif "kotlin.jvm" in build or "org.jetbrains.kotlin.jvm" in build or "java-library" in build:
        task = "test"
    else:
        raise ValueError(f"Unknown unit test task for {module_dir}")
    return ":" + module_dir.replace(os.sep, ":") + ":" + task


def main():
    base = sys.argv[1] if len(sys.argv) > 1 else "origin/main"
    head = sys.argv[2] if len(sys.argv) > 2 else "HEAD"
    files = changed_files(base, head)
    modules = module_dirs()
    shared_change = any(
        f in SHARED or f.startswith(("gradle/wrapper/", "build-logic/"))
        for f in files
    )
    # Longest matching module wins, so a file in a nested module does not
    # also mark its parent module as affected.
    touched = set()
    for f in files:
        owners = [m for m in modules if f == m or f.startswith(m + "/")]
        if owners:
            touched.add(max(owners, key=len))
    moved_sources = [
        f.removeprefix("app/ui/")
        for f in files
        if f.startswith("app/ui/src/") and not os.path.exists(os.path.join(ROOT, f))
    ]
    touched.update(
        m for m in modules if m.startswith("feature/") and any(
            os.path.isfile(os.path.join(ROOT, m, f)) for f in moved_sources
        )
    )
    affected = [
        m for m in modules
        if has_unit_tests(m) and (shared_change or m in touched)
    ]
    for module in affected:
        print(unit_test_task(module))
    print(
        f"# {len(affected)} affected module(s) with unit tests",
        file=sys.stderr,
    )


if __name__ == "__main__":
    main()
