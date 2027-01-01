# Translating new strings

Every user-visible string of a new or changed feature must be translated into all supported languages
(the `values-*` folders of `core/i18n`). English is in `values/`, Greek and the others in `values-<code>/`.

1. Work in a scratch folder with `missing/` and `done/` subfolders and run, for every language code:
   `python3 tools/i18n/extract.py <code>` (writes `missing/<code>.json`: key -> English text, only keys the language does not have yet).
2. Translate each key (a tool or a person), write `done/<code>.part1.json` (key -> translation),
   and for plurals `done/<code>.plurals.json` (key -> {quantity: text}).
3. `python3 tools/i18n/build.py <code>` checks that the placeholders (%s, %d, %1$s, tags) are unchanged and writes
   `core/i18n/src/main/res/values-<code>/strings_telos_translations.xml`.

Do not add a new `strings_<feature>.xml` per locale. Put English in `values/strings_telos_extra.xml` (or the generated translations catalog) and the same keys in each `values-*/strings_telos_extra.xml` or `strings_telos_translations.xml`.

## Safe resource optimization

Do not copy English into every `values-*` file just to satisfy coverage. Translate
the actual UI; an alias or fallback is appropriate only when the effective
localized meaning and value are the same.

From the repository root:

```sh
python3 tools/i18n/link_identical_strings.py               # dry-run, JSON report
python3 tools/i18n/link_identical_strings.py --ref <SHA>   # immutable tree audit
python3 tools/i18n/link_identical_strings.py --apply       # proven overrides only
python3 -m unittest discover -s tools/i18n -p 'test_link_identical_strings.py'
```

The optimizer removes only redundant plain-literal locale/configuration
overrides for a key when *every* existing definition of that key, including
the default, has identical exact XML body bytes. The base definition and
resource name stay present. Thus whichever qualifier Android selects after
removal, the result stays the same, without presuming that a particular
language, region, grammatical gender, API or other configuration falls back
to a specific folder. It intentionally retains different regional/gender
values even when one matches English.

The report also lists resource-key groups with identical exact qualifier and
literal maps. This is not permission to change semantic ownership: equal
labels can represent distinct meanings or need different translations later.
Aliasing is report-only by default. When reviewing an explicitly shared
semantic label, a JSON file such as `{"feature_share":"hc_share"}` may be
passed as `--alias-map reviewed-aliases.json` to audit; only add
`--apply` after reviewing the diff and verifying the compiled APK. The
optimizer rejects mismatched qualifier maps, alias chains and cycles. Use
repeatable `--protect-key 'feature_*'` patterns to protect any context or
resource from both kinds of edits.

Markup (including xliff), attributes, escaped or formatted text, significant
whitespace, existing aliases and their targets, duplicate declarations,
missing default definitions, and names declared outside the primary catalog
are excluded or rejected conservatively. Generated Gradle resource declarations
require an explicit merged-resource audit. A sparse checkout cannot be used
for `--apply`; use a complete checkout and review the resulting Git diff.
External dependency or generated overlays must still be checked in the
assembled app: the script proves equivalence for repository-owned resources,
not every possible downstream overlay or runtime use of unresolved references.

Reported byte reduction is **raw XML** only, not APK savings. AAPT2 already
deduplicates byte-identical string-pool entries, so aliases may provide no
binary size benefit. Compare the same variant and ABI before/after, including
`resources.arsc`, compiled configurations and APK size, and test affected
languages/regions/genders before shipping. Keep aliases only if measured
benefit and semantic compatibility justify them.

Run both translation scripts from the folder that has `missing/` and `done/`.
Languages: el, de, es, fr, it, pt, pt-rBR, ru, tr, nl, pl, cs, sk, sl,
hr, bg, ro, hu, da, sv, fi, et, lv, lt, ga, mt, uk, nb-rNO, zh-rCN, zh-rTW, ja, ko, ar, hi, bn (and the older ones that came with the project).
