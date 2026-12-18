# Translating new strings

Every user-visible string of a new or changed feature must be translated into all supported languages
(the `values-*` folders of `core/i18n`). English is in `values/`, Greek and the others in `values-<code>/`.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:cbca035509faf8e13fb6038e30853a565bfff3ac4c61ea7ce2582b7fed42fba1 -->

From the repository root, create a scratch directory and extract missing strings and plurals. Replace `el` with the locale you are translating.

```sh
tools_dir="$PWD/tools/i18n"
mkdir -p scratch/missing scratch/done
cd scratch
python3 "$tools_dir/extract.py" el
```

Translate the keys from `missing/el.json` into `done/el.part1.json` (key → translation) and those from `missing/el.plurals.json` into `done/el.plurals.json` (key → quantity → translation). Preserve placeholders and markup.

Run `python3 "$tools_dir/build.py" el` from the same scratch directory. It checks string placeholders and adds new entries to `core/i18n/src/main/res/values-el/strings_telos_translations.xml`. Existing entries are preserved on repeat runs. An explicit second argument names a separate output file and **replaces** its contents.

<!-- /coderabbit-ai-generated:v1 -->

Do not add a new `strings_<feature>.xml` per locale. Put English in `values/strings_telos_extra.xml` (or the generated translations catalog) and the same keys in each `values-*/strings_telos_extra.xml` or `strings_telos_translations.xml`.

Run both scripts from the folder that has `missing/` and `done/`. Languages: el, de, es, fr, it, pt, pt-rBR, ru, tr, nl, pl, cs, sk, sl,
hr, bg, ro, hu, da, sv, fi, et, lv, lt, ga, mt, uk, nb-rNO, zh-rCN, zh-rTW, ja, ko, ar, hi, bn (and the older ones that came with the project).
