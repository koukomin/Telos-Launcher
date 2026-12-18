<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:e70782f71fa285a5dc1fdc390a20c2c00afd22c0a08dd6289146b77dfa04861e -->

# Translating new strings

From the repository root, run `python3 scratch/translate_all.py` to refresh the missing lists
in `scratch/missing/` for the languages in that script. It leaves `scratch/done/` untouched.
Translate the target of an Android string alias once. The extractor skips the alias itself.
The builder adds missing entries and preserves existing translations across the locale’s XML files.
To revise an existing translation, edit its resource directly.

<!-- /coderabbit-ai-generated:v1 -->

Every user-visible string of a new or changed feature must be translated into all supported languages
(the `values-*` folders of `core/i18n`). English is in `values/`, Greek and the others in `values-<code>/`.

1. Work in a scratch folder with `missing/` and `done/` subfolders and run, for every language code:
   `python3 tools/i18n/extract.py <code>` (writes `missing/<code>.json`: key -> English text, only keys the language does not have yet).
2. Translate each key (a tool or a person), write `done/<code>.part1.json` (key -> translation),
   and for plurals `done/<code>.plurals.json` (key -> {quantity: text}).
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:ee1534a3f7e8b54a8dca639a86c96f44f61acf361564511a8808dfef0291cf0e -->

3. Run `python3 tools/i18n/build.py <code>` to append missing entries to
   `core/i18n/src/main/res/values-<code>/strings_telos_translations.xml`. The builder preserves existing
   keys and reports skipped entries. Check its output for mismatched placeholders and invalid plurals.
   Each plural needs an `other` form. Extraction omits aliases such as `@string/hc_apply` because
   Android resolves the translated target at runtime.

<!-- /coderabbit-ai-generated:v1 -->

Do not add a new `strings_<feature>.xml` per locale. Put English in `values/strings_telos_extra.xml` (or the generated translations catalog) and the same keys in each `values-*/strings_telos_extra.xml` or `strings_telos_translations.xml`.

Run both scripts from the folder that has `missing/` and `done/`. Languages: el, de, es, fr, it, pt, pt-rBR, ru, tr, nl, pl, cs, sk, sl,
hr, bg, ro, hu, da, sv, fi, et, lv, lt, ga, mt, uk, nb-rNO, zh-rCN, zh-rTW, ja, ko, ar, hi, bn (and the older ones that came with the project).
