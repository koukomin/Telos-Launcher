<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:2113dbc164a84167c78e9fcf92ce3f61eeb1286c87378810066253ad11a3f0ef -->

# Translating new strings

Every user-visible string must be translated into the supported locales in `core/i18n/src/main/res`. English resources live in `values/`; translated resources live in `values-<code>/`.

## Prepare a batch

From the repository root, start a scratch directory outside the checkout:

```bash
telos_repo="$(pwd)"
telos_batch="$(mktemp -d)"
cd "$telos_batch"
mkdir -p missing done
python3 "$telos_repo/tools/i18n/extract.py" el
```

Repeat extraction for each target locale. It writes the strings and plurals to `missing/<code>.json` and `missing/<code>.plurals.json` and leaves `done/` untouched.

## Add translations

1. Write translated strings in `done/<code>.part1.json` as key-to-text pairs. You can use several numbered part files. Write plurals in `done/<code>.plurals.json` as a map from each key to its quantity forms. Include an `other` form for each plural.
2. From the same batch directory, run `python3 "$telos_repo/tools/i18n/build.py" el` for Greek, and repeat for each locale. Check its output for invalid placeholders and plurals.
3. Review the changes under `core/i18n/src/main/res` and run `./gradlew :core:i18n:packageDebugResources` from the repository root.

Translate the target of a string alias such as `@string/hc_apply`. The extractor omits aliases because Android resolves the translated target at runtime.

The builder appends only missing keys to `values-<code>/strings_telos_translations.xml`; it preserves existing entries in all locale XML files. To revise existing text, edit its source resource. For new manual entries use `strings_telos_extra.xml` or the translation catalog, with the same keys in English and the supported locales.

<!-- /coderabbit-ai-generated:v1 -->
