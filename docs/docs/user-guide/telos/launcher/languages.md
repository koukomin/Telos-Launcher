# Languages

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:047a4715516fd834955047dbd0a0125868fe724d0ced136a3b158f44beff1ebd -->

Telos includes resources for 46 languages including English. The choices available in the language picker depend on your Android version.

<!-- /coderabbit-ai-generated:v1 -->

## Supported languages

| Group | Languages |
| --- | --- |
| Greek | Greek (Ελληνικά) |
| European Union | German, French, Italian, Spanish, Portuguese (Portugal), Dutch, Polish, Czech, Slovak, Slovenian, Croatian, Bulgarian, Romanian, Hungarian, Danish, Swedish, Finnish, Estonian, Latvian, Lithuanian, Irish, Maltese |
| Other European | Russian, Ukrainian, Turkish, Norwegian (Bokmål) |
| Asia | Chinese (Simplified and Traditional), Japanese, Korean, Hindi, Bengali, Arabic |
| Also, from the original project | Portuguese (Brazil), Catalan, Basque, Belarusian, Persian, Hebrew, Indonesian, Thai, Vietnamese, Malay, Azerbaijani, Esperanto, Interlingua, English (UK, US) |

## Choosing the language

- **Android 13 and newer:** Android settings > System > Languages > App languages > Telos.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:ce0f8b8e77af482a33ec2d56a6518bf7bdfeab1d0a26077cc716922694d700fc -->

- **Older Android:** Settings > Language and region > **Language** opens an in-app list of 36 language and regional options plus **System default**. The choice is remembered across restarts.

<!-- /coderabbit-ai-generated:v1 -->
- Search matches [Greek with or without accents and in Greeklish](./features/search-catalogue), whatever the app language is.

## How complete are the translations

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:5e16d0278a77946dd837ce22738479e427814e30ff282309e6a50302d171a862 -->

Translation coverage varies by language. If a translation is missing, Android can fall back to the default English text. The documentation site is available in English.

<!-- /coderabbit-ai-generated:v1 -->

## Helping

Translations are the `strings*.xml` files of `core/i18n/src/main/res/values-<language>/`. Fix a wording there and send a pull
request. The file `strings_telos_translations.xml` of each language holds the machine translated Telos texts. The helper
scripts in `tools/i18n/` list the strings a language still misses.
