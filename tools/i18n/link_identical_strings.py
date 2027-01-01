#!/usr/bin/env python3
"""Conservatively optimize Android string resources. Dry-run unless --apply.

Proof deliberately avoids approximating Android's complex locale matching:
* Alias only two literal keys whose exact (qualifier -> literal) maps match.
* Remove non-default overrides only if every definition of that key is the
  same literal. Every possible selected fallback is then the same.
No action on non-literals or attributes, and no inferred language fallbacks.
"""
from __future__ import annotations

import argparse
from collections import defaultdict
from dataclasses import dataclass
import json
from fnmatch import fnmatchcase
from pathlib import Path
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from xml.parsers import expat

CATALOG = "core/i18n/src/main/res/"
VALUE_XML = re.compile(r"(?:^|/)res/(values(?:-[^/]+)?)/[^/]+\.xml$")
ALIAS = re.compile(r"@string/([A-Za-z0-9_]+)\Z")
NAME = re.compile(r"[A-Za-z0-9_]+\Z")
BUILD_SOURCE = re.compile(r"(?:\.gradle(?:\.kts)?$|^build-logic/.*\.kt$)")
GENERATED_RESOURCE = re.compile(rb"\b(?:resValue|resValues)\b")

def relevant(path):
    return VALUE_XML.search(path) or BUILD_SOURCE.search(path)


@dataclass(frozen=True)
class Definition:
    path: str
    qualifier: str
    name: str
    literal: bytes | None
    alias: str | None
    start: int
    end: int
    body_start: int
    body_end: int


def git(repo, *args, data=None):
    return subprocess.check_output(["git", "-C", str(repo), *args], input=data)


def read_files(repo, ref):
    """Scan all repo-owned value XML, including overlays outside the catalog."""
    if ref:
        entries = {}
        for record in git(repo, "ls-tree", "-r", "-z", ref).split(b"\0"):
            if not record:
                continue
            meta, path = record.split(b"\t", 1)
            path = path.decode()
            if relevant(path):
                mode, kind, oid = meta.decode().split()
                if kind != "blob" or mode not in ("100644", "100755"):
                    raise ValueError(f"unsupported resource file {path}")
                entries[path] = oid
        # A persistent Git process avoids one shell process per XML.
        process = subprocess.Popen(
            ["git", "-C", str(repo), "cat-file", "--batch"],
            stdin=subprocess.PIPE, stdout=subprocess.PIPE,
        )
        result = {}
        try:
            for path, oid in entries.items():
                process.stdin.write(oid.encode() + b"\n")
                process.stdin.flush()
                header = process.stdout.readline().split()
                if len(header) != 3 or header[1] != b"blob":
                    raise ValueError(f"missing blob for {path}")
                size = int(header[2])
                content = process.stdout.read(size)
                if len(content) != size or process.stdout.read(1) != b"\n":
                    raise ValueError(f"invalid blob for {path}")
                result[path] = content
        finally:
            process.stdin.close()
            process.stdout.close()
            if process.wait():
                raise ValueError("git cat-file failed")
        return result

    # Don't silently optimize from a sparse checkout with missing overlays.
    listed = set(git(repo, "ls-files", "-z", "--cached", "--others", "--exclude-standard").split(b"\0"))
    result = {}
    for raw in listed:
        if not raw:
            continue
        path = raw.decode()
        if VALUE_XML.search(path):
            f = repo / path
            if f.is_symlink() or not f.is_file():
                raise ValueError(f"resource missing or symlink: {path}; use a complete checkout or --ref")
            result[path] = f.read_bytes()
    return result


def tag_end(data, start):
    quote = None
    for i in range(start, len(data)):
        c = data[i:i+1]
        if quote:
            if c == quote:
                quote = None
        elif c in (b"'", b'"'):
            quote = c
        elif c == b">":
            return i + 1
    raise ValueError("unterminated XML tag")


def definitions(path, data):
    if b"<!DOCTYPE" in data.upper() or b"<!ENTITY" in data.upper():
        raise ValueError(f"unsupported XML declaration: {path}")
    root = ET.fromstring(data)
    if root.tag != "resources":
        raise ValueError(f"unexpected XML root {path}")
    parser = expat.ParserCreate()
    depth, spans, opening = 0, [], None

    def start(_name, _attrs):
        nonlocal depth, opening
        if depth == 1:
            opening = parser.CurrentByteIndex
        depth += 1

    def end(_name):
        nonlocal depth
        depth -= 1
        if depth == 1:
            body_start = tag_end(data, opening)
            if data[opening:body_start].rstrip().endswith(b"/>"):
                spans.append((opening, body_start, body_start, body_start))
            else:
                body_end = parser.CurrentByteIndex
                spans.append((opening, tag_end(data, body_end), body_start, body_end))

    parser.StartElementHandler = start
    parser.EndElementHandler = end
    parser.Parse(data, True)
    if len(spans) != len(root):
        raise ValueError(f"could not map XML spans: {path}")
    qualifier = VALUE_XML.search(path).group(1)
    for el, (start_at, end_at, body_start, body_end) in zip(root, spans):
        if el.tag != "string" and not (el.tag == "item" and el.get("type") == "string"):
            continue
        name = el.get("name")
        if not name or not NAME.fullmatch(name):
            raise ValueError(f"invalid string resource name: {path}")
        value = el.text or ""
        raw = data[body_start:body_end]
        alias = ALIAS.fullmatch(value) if not len(el) and el.tag == "string" else None
        # Exact byte-level bodies; no normalization. Exclude formatting tokens,
        # escaped strings, refs, markup, CDATA/comments, whitespace and attributes.
        literal = None
        if (
            el.tag == "string" and set(el.attrib) == {"name"}
            and not root.attrib and not len(el) and value
            and value == value.strip()
            and not any(c in value for c in ("%", "\\", "\n", "\r", "\t", '"', "'"))
            and not value.startswith(("@", "?"))
            and b"<" not in raw
            and not re.search(r" {2,}", value)
        ):
            literal = raw
        yield Definition(path, qualifier, name, literal, alias.group(1) if alias else None,
                         start_at, end_at, body_start, body_end)


def analyze(files, reviewed_aliases=None, protect=()):
    reviewed_aliases = reviewed_aliases or {}
    if not isinstance(reviewed_aliases, dict) or not all(isinstance(k, str) and isinstance(v, str) for k,v in reviewed_aliases.items()):
        raise ValueError('reviewed alias map must be a JSON object of source -> target names')
    table = defaultdict(dict)
    outside = set()
    for path, data in sorted(files.items()):
        if not VALUE_XML.search(path):
            if BUILD_SOURCE.search(path) and GENERATED_RESOURCE.search(data):
                raise ValueError(f"generated resource declaration requires merged-resource audit: {path}")
            continue
        for d in definitions(path, data):
            if not path.startswith(CATALOG):
                outside.add(d.name)
                continue
            if d.qualifier in table[d.name]:
                raise ValueError(f"duplicate {d.name} in {d.qualifier}: {path}")
            table[d.name][d.qualifier] = d

    # Alias graph may already contain cycles or configuration-dependent targets.
    # Shield every key with aliases/nonplain declarations and every target that
    # could be selected from a pre-existing alias. No need to evaluate an
    # unsound guessed fallback chain to prove the remaining candidates.
    alias_targets = {d.alias for defs in table.values() for d in defs.values() if d.alias}
    eligible = {
        name: defs for name, defs in table.items()
        if name not in outside and name not in alias_targets
        and not any(fnmatchcase(name, pattern) for pattern in protect)
        and "values" in defs and all(d.literal is not None for d in defs.values())
    }
    groups = defaultdict(list)
    replacements = defaultdict(list)
    aliases, removed = {}, []
    # Remove only globally constant exact values. Resolve this first; alias
    # grouping will no longer require a redundant qualifier on either key.
    effective_maps = {}
    for name, defs in eligible.items():
        values = {d.literal for d in defs.values()}
        keep = dict(defs)
        if len(values) == 1:
            for q, d in defs.items():
                if q == "values":
                    continue
                replacements[d.path].append((d.start, d.end, b""))
                removed.append((name, q))
                del keep[q]
        effective_maps[name] = keep

    for name, defs in effective_maps.items():
        groups[tuple(sorted((q, d.literal) for q, d in defs.items()))].append(name)

    # Equal maps prove current resolved values, not semantic ownership or APK
    # size improvement. AAPT2 already pools identical literal bytes. Report
    # candidates; only a human-reviewed explicit pair may change into aliases.
    alias_groups = [sorted(group) for group in groups.values() if len(group) > 1]
    for group in alias_groups:
        canon = min(group, key=lambda n: (not n.startswith("hc_"), len(n), n))
        aliases.update({name: canon for name in group if name != canon})

    for name, target in sorted(reviewed_aliases.items()):
        if name == target or target in reviewed_aliases:
            raise ValueError(f"reviewed alias chain/cycle: {name} -> {target}")
        if name not in effective_maps or target not in effective_maps:
            raise ValueError(f"unsafe or protected alias: {name} -> {target}")
        if {q:d.literal for q,d in effective_maps[name].items()} != {q:d.literal for q,d in effective_maps[target].items()}:
            raise ValueError(f"alias qualifier/literal mismatch: {name} -> {target}")
        ref = ("@string/" + target).encode()
        for d in effective_maps[name].values():
            replacements[d.path].append((d.body_start, d.body_end, ref))

    updated = {}
    for path, edits in replacements.items():
        current = files[path]
        last = len(current)
        for start, end, value in sorted(edits, reverse=True):
            if not (0 <= start <= end <= last):
                raise ValueError(f"overlapping edits {path}")
            current = current[:start] + value + current[end:]
            last = start
        # Reparse and verify syntax before returning any edits.
        list(definitions(path, current))
        if current != files[path]:
            updated[path] = current
    actual_aliases = sum(v.startswith(b"@string/") for edits in replacements.values() for _, _, v in edits)

    # Independent structural proof of output: keep all resource keys; any
    # removed override must be universally identical, any added alias must
    # point directly at an exact qualifier-compatible literal definition.
    after = defaultdict(dict)
    for path, content in files.items():
        if path.startswith(CATALOG):
            for d in definitions(path, updated.get(path, content)):
                if d.qualifier in after[d.name]:
                    raise ValueError(f"duplicate output {d.name} {d.qualifier}")
                after[d.name][d.qualifier] = d
    if set(after) != set(table):
        raise ValueError("resource keys changed")
    for name, defs in table.items():
        for q, before in defs.items():
            current = after[name].get(q)
            if current is None:
                if q == "values" or len({d.literal for d in defs.values()}) != 1 or before.literal is None:
                    raise ValueError(f"unproven deletion: {name} {q}")
                continue
            if current.literal == before.literal and current.alias == before.alias:
                continue
            if current.alias is None or before.literal is None:
                raise ValueError(f"unproven change: {name} {q}")
            target = current.alias
            if {k:d.literal for k,d in effective_maps[name].items()} != {k:d.literal for k,d in effective_maps[target].items()}:
                raise ValueError(f"unproven alias: {name} -> {target}")
            # Target is always literal; no chain, cycle or locale mismatch.
            if any(d.literal is None for d in after[target].values()):
                raise ValueError(f"alias target changed: {target}")

    stats = {
        "catalog_keys": len(table), "catalog_definitions": sum(map(len, table.values())),
        "qualifier_count": len({q for d in table.values() for q in d}),
        "cross_module_names_protected": len(set(table) & outside),
        "excluded_names_total": len(table) - len(eligible),
        "excluded_reason_counts_nonexclusive": {
            "missing_default": sum("values" not in defs for defs in table.values()),
            "nonliteral_or_attribute_or_format": sum(any(d.literal is None for d in defs.values()) for defs in table.values()),
            "existing_alias_target": len(set(table) & alias_targets),
            "outside_catalog": len(set(table) & outside),
        },
        "equivalent_alias_key_candidates": len(aliases),
        "candidate_alias_groups": alias_groups,
        "reviewed_alias_pairs_applied": len(reviewed_aliases),
        "protected_explicit_keys": sum(any(fnmatchcase(k,p) for p in protect) for k in table),
        "alias_definitions_rewritten": actual_aliases,
        "identical_overrides_removed": len(removed),
        "override_candidates": [{"key": name, "qualifier": q} for name, q in sorted(removed)],
        "changed_files": len(updated),
        "xml_bytes_removed": sum(len(files[p]) - len(v) for p,v in updated.items()),
    }
    return updated, stats


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", type=Path, default=Path(__file__).resolve().parents[2])
    parser.add_argument("--ref", help="audit an immutable git commit/tree without checking it out")
    parser.add_argument("--apply", action="store_true", help="apply the proven edits to a complete checkout")
    parser.add_argument("--alias-map", type=Path, help="reviewed JSON source->target map; aliases are otherwise report-only")
    parser.add_argument("--protect-key", action="append", default=[], metavar="GLOB", help="exclude deliberately distinct or special resource names (repeatable)")
    args = parser.parse_args()
    if args.ref and args.apply:
        parser.error("--ref is read-only")
    files = read_files(args.repo, args.ref)
    reviewed = json.loads(args.alias_map.read_text(encoding="utf-8")) if args.alias_map else {}
    updated, stats = analyze(files, reviewed, args.protect_key)
    print(json.dumps({"mode": "apply" if args.apply else "dry-run", **stats}, indent=2))
    if args.apply:
        # Validate all inputs again before the first write.
        for path, original in files.items():
            if (args.repo / path).read_bytes() != original:
                raise ValueError(f"concurrent modification: {path}")
        for path, value in updated.items():
            (args.repo / path).write_bytes(value)
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (OSError, ValueError, ET.ParseError, expat.ExpatError, subprocess.CalledProcessError) as exc:
        print(f"Linker refused: {exc}", file=sys.stderr)
        sys.exit(1)
