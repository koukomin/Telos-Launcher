# Translating new strings

Every user-visible string of a new or changed feature must be translated into all supported languages
(the `values-*` folders of `core/i18n`). English is in `values/`, Greek and the others in `values-<code>/`.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:3b8ad8168cebd692bfc66a4c88d3400d70765126c2f3bbad51f2cccb56e694a7 -->

From the repository root, prepare a local batch (Greek example):

```sh
mkdir -p scratch/missing scratch/done
cd scratch
python3 ../tools/i18n/extract.py el
```

Translate entries from `missing/el.json` into `done/el.part1.json` (key → text)
and from `missing/el.plurals.json` into `done/el.plurals.json` (key → quantity → text).
Keep placeholders and markup intact.

From `scratch/`, run `python3 ../tools/i18n/build.py el strings_local_batch.xml`.
The script writes a **replacement** file in the locale resource directory.
Use a fresh filename: the default would overwrite the existing translations catalog.
Review skipped keys, check plural placeholders manually, merge the new entries into
the existing locale catalog and remove the temporary XML before committing.

<!-- /coderabbit-ai-generated:v1 -->

Do not add a new `strings_<feature>.xml` per locale. Put English in `values/strings_telos_extra.xml` (or the generated translations catalog) and the same keys in each `values-*/strings_telos_extra.xml` or `strings_telos_translations.xml`.

Run both scripts from the folder that has `missing/` and `done/`. Languages: el, de, es, fr, it, pt, pt-rBR, ru, tr, nl, pl, cs, sk, sl,
hr, bg, ro, hu, da, sv, fi, et, lv, lt, ga, mt, uk, nb-rNO, zh-rCN, zh-rTW, ja, ko, ar, hi, bn (and the older ones that came with the project).
