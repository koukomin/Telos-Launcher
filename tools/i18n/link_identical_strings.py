#!/usr/bin/env python3
"""Shrink packaged strings by linking duplicates and dropping English copies.

Android already falls back to values/ when a locale omits a key. Copying the
English sentence into every values-* file inflates the APK. This tool:

1. In values/, rewrites duplicate English texts as @string/<canonical> aliases.
2. In values-*/ (including gender variants), removes strings whose text is the
   same as English, or the same as the base locale for *-feminine/*-masculine.

Run from the repository root: python3 tools/i18n/link_identical_strings.py
"""

from __future__ import annotations

import glob
import os
import re
import sys
import xml.etree.ElementTree as ET

from resource_catalog import RESOURCE_ROOT

STRING_BLOCK = re.compile(
    r"[ \t]*<string\b[^>]*\bname=\"([^\"]+)\"[^>]*>.*?</string>\s*",
    re.DOTALL,
)


def load_strings(folder: str) -> dict[str, str]:
    out: dict[str, str] = {}
    path = os.path.join(RESOURCE_ROOT, folder)
    for xml_path in glob.glob(os.path.join(path, "*.xml")):
        try:
            root = ET.parse(xml_path).getroot()
        except ET.ParseError:
            continue
        for el in root:
            if el.tag != "string" or el.get("translatable") == "false":
                continue
            name = el.get("name")
            if not name:
                continue
            inner = (el.text or "") + "".join(ET.tostring(c, encoding="unicode") for c in el)
            out[name] = inner
    return out


def norm(text: str) -> str:
    return (
        text.replace("\\'", "'")
        .replace('\\"', '"')
        .replace("\\n", "\n")
        .replace("\\@", "@")
        .strip()
    )


def canonical_name(keys: list[str]) -> str:
    ranked = sorted(
        keys,
        key=lambda k: (
            0 if k.startswith("hc_") else 1,
            0 if k.startswith("action_") else 1,
            0 if k.startswith("preference_") else 1,
            len(k),
            k,
        ),
    )
    return ranked[0]


def strip_names_from_file(path: str, names: set[str]) -> int:
    if not names:
        return 0
    original = open(path, encoding="utf-8").read()
    removed = 0

    def repl(match: re.Match[str]) -> str:
        nonlocal removed
        if match.group(1) in names:
            removed += 1
            return ""
        return match.group(0)

    updated = STRING_BLOCK.sub(repl, original)
    if removed:
        # Drop files that only have an empty <resources> wrapper.
        if re.search(r"<resources[^>]*>\s*</resources>", updated):
            os.remove(path)
            return removed
        open(path, "w", encoding="utf-8").write(updated)
    return removed


def alias_values_duplicates(english: dict[str, str]) -> dict[str, str]:
    """Map extra keys -> canonical key for identical English text."""
    groups: dict[str, list[str]] = {}
    for name, text in english.items():
        if text.strip().startswith("@string/"):
            continue
        n = norm(text)
        if len(n) < 2:
            continue
        groups.setdefault(n, []).append(name)
    aliases: dict[str, str] = {}
    for keys in groups.values():
        if len(keys) < 2:
            continue
        canon = canonical_name(keys)
        for key in keys:
            if key != canon:
                aliases[key] = canon
    return aliases


def rewrite_aliases_in_values(aliases: dict[str, str]) -> int:
    changed = 0
    for xml_path in glob.glob(os.path.join(RESOURCE_ROOT, "values", "*.xml")):
        original = open(xml_path, encoding="utf-8").read()

        def repl(match: re.Match[str]) -> str:
            nonlocal changed
            name = match.group(1)
            if name not in aliases:
                return match.group(0)
            indent = match.group(0)[: match.group(0).find("<")]
            changed += 1
            return f'{indent}<string name="{name}">@string/{aliases[name]}</string>\n'

        updated = STRING_BLOCK.sub(repl, original)
        if updated != original:
            open(xml_path, "w", encoding="utf-8").write(updated)
    return changed


def locale_folders() -> list[str]:
    folders = []
    for path in sorted(glob.glob(os.path.join(RESOURCE_ROOT, "values-*"))):
        if os.path.isdir(path):
            folders.append(os.path.basename(path))
    return folders


def base_folder(folder: str) -> str | None:
    name = folder.removeprefix("values-")
    if name.endswith("-feminine"):
        return "values-" + name[: -len("-feminine")]
    if name.endswith("-masculine"):
        return "values-" + name[: -len("-masculine")]
    return None


def main() -> int:
    english = load_strings("values")
    aliases = alias_values_duplicates(english)
    aliased = rewrite_aliases_in_values(aliases)
    print(f"aliased duplicate English keys in values/: {aliased}")

    english = load_strings("values")  # reload after aliases
    removed_total = 0
    for folder in locale_folders():
        loc_strings = load_strings(folder)
        parent_name = base_folder(folder)
        parent = load_strings(parent_name) if parent_name and os.path.isdir(os.path.join(RESOURCE_ROOT, parent_name)) else {}
        drop: set[str] = set()
        for name, text in loc_strings.items():
            if text.strip().startswith("@string/"):
                continue
            en = english.get(name)
            if en is None:
                continue
            nloc, nen = norm(text), norm(en)
            if nloc == nen:
                drop.add(name)
                continue
            if parent and name in parent and norm(parent[name]) == nloc:
                drop.add(name)
        folder_removed = 0
        for xml_path in glob.glob(os.path.join(RESOURCE_ROOT, folder, "*.xml")):
            folder_removed += strip_names_from_file(xml_path, drop)
        removed_total += folder_removed
        if folder_removed:
            print(f"  {folder}: removed {folder_removed} inherited/identical strings")
    print(f"removed locale copies: {removed_total}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
