package de.mm20.launcher2.ui.keyboard

import java.text.Normalizer
import java.util.Locale

/**
 * Direct typing layouts for Telos locales. Locales requiring candidate composition have
 * no direct layout yet and are deliberately excluded from the keyboard's language picker.
 */
enum class KeyboardLanguage(
    val tag: String,
    private val layout: String? = QWERTY,
    extraLetters: String = "",
) {
    English("en"),
    EnglishUk("en-GB"),
    EnglishUs("en-US"),
    Greek("el", ";ςερτυθιοπ ασδφγηξκλ ζχψωβνμ", "άέήίόύώϊϋΐΰ"),
    Arabic("ar", "ضصثقفغعهخحج شسيبلاتنمكط ئءؤرىةوزظذد", "أإآًٌٍَُِّْ"),
    Azerbaijani("az", QWERTY, "əğıöşüç"),
    Belarusian("be", "йцукенгшўзх фывапролджэ ячсмітьбю", "ё"),
    Bulgarian("bg", "уеишщксдзц яаожгтнвмч ьюъфхпрлб", "ѝ"),
    Bengali("bn", "ঔঐআঈঊবহগদজড োোিুপরকতচট ংমনতলসযষভঙ ঋএঅইউৌৈীূৃ্ঃঁৎ", "খঘছঝঠঢণথধফশঞড়ঢ়য়"),
    Catalan("ca", QWERTY, "àèéíïòóúüç"),
    Czech("cs", QWERTZ, "áčďéěíňóřšťúůýž"),
    Danish("da", "qwertyuiopå asdfghjklæø zxcvbnm", "é"),
    German("de", "qwertzuiopü asdfghjklöä yxcvbnm", "ß"),
    Esperanto("eo", QWERTY, "ĉĝĥĵŝŭ"),
    Spanish("es", "qwertyuiop asdfghjklñ zxcvbnm", "áéíóúü"),
    Estonian("et", "qwertyuiopü asdfghjklöä zxcvbnm", "õšž"),
    Basque("eu", "qwertyuiop asdfghjklñ zxcvbnm", "çü"),
    Persian("fa", "ضصثقفغعهخحج شسیبلاتنمکگ ظطزرذدپوچژ", "آءۀؤئأإ"),
    Finnish("fi", "qwertyuiopå asdfghjklöä zxcvbnm", "šž"),
    French("fr", "azertyuiop qsdfghjklm wxcvbn", "àâæçéèêëîïôœùûüÿ"),
    Irish("ga", QWERTY, "áéíóú"),
    Hebrew("he", "קראטוןםפ שדגכעיחלךף זסבהנמצתץ"),
    Hindi("hi", "ौैाीूबहगदजड ोे्िुपरकतचट ंमनवलसयषश औऐआऊइईउएअऋःँ़ृ", "ऑओज्ञत्रक्षखघछझठढणथधफ"),
    Croatian("hr", "qwertzuiopš asdfghjklčć yxcvbnmžđ"),
    Hungarian("hu", "qwertzuiopő asdfghjkléá yxcvbnmöüó", "íúű"),
    Interlingua("ia", QWERTY, "àáâèéêìíòóôùú"),
    Indonesian("id"),
    Italian("it", QWERTY, "àèéìòóù"),
    Japanese("ja", null),
    Korean("ko", null),
    Lithuanian("lt", QWERTY, "ąčęėįšųūž"),
    Latvian("lv", QWERTY, "āčēģīķļņšūž"),
    Malay("ms"),
    Maltese("mt", QWERTY, "ċġħż"),
    Norwegian("nb", "qwertyuiopå asdfghjkløæ zxcvbnm", "é"),
    NorwegianNorway("nb-NO", "qwertyuiopå asdfghjkløæ zxcvbnm", "é"),
    Dutch("nl", QWERTY, "áàäéèëíïóöúü"),
    Polish("pl", QWERTY, "ąćęłńóśźż"),
    Portuguese("pt", "qwertyuiop asdfghjklç zxcvbnm", "áàâãéêíóôõúü"),
    PortugueseBrazil("pt-BR", "qwertyuiop asdfghjklç zxcvbnm", "áàâãéêíóôõúü"),
    Romanian("ro", QWERTY, "ăâîșț"),
    Russian("ru", "йцукенгшщзхъ фывапролджэ ячсмитьбю", "ё"),
    Slovak("sk", QWERTZ, "áäčďéíĺľňóôŕšťúýž"),
    Slovenian("sl", "qwertzuiopš asdfghjklč yxcvbnmž"),
    Swedish("sv", "qwertyuiopå asdfghjklöä zxcvbnm", "é"),
    Thai("th", "ๅภถุึคตจขช ๆไำพะัีรนยบล ฟหกดเ้่าสวง ผปแอิืทมใฝ", "ฤฑธํ๊ณฯญฐฃฅศซฎฏโฌ็๋ษฬฦฺ"),
    Turkish("tr", "qwertyuıopğü asdfghjklşi zxcvbnmöç", "âîû"),
    Ukrainian("uk", "йцукенгшщзх фівапролджє ячсмитьбю", "єїґ"),
    Vietnamese("vi", QWERTY, "ăâđêôơư"),
    Chinese("zh", null),
    ChineseSimplified("zh-CN", null),
    ChineseTraditional("zh-TW", null),
    ;

    val locale: Locale = Locale.forLanguageTag(tag)
    val label: String get() = locale.getDisplayName(locale)
    val rows: List<List<String>> = layout?.split(' ')?.map { it.map(Char::toString) }.orEmpty()
    val hasDirectLayout: Boolean get() = rows.isNotEmpty()

    private val extras = extraLetters.map(Char::toString)
    private val activeKeys = rows.flatten().toSet()
    private val alternateKeys = extras.groupBy { extra ->
        val root = Normalizer.normalize(extra, Normalizer.Form.NFD).first().toString()
        root.takeIf { it in activeKeys }
    }
    val extraPage: List<List<String>> =
        alternateKeys[null].orEmpty().distinct().chunked(10)

    fun accents(key: String): List<String> =
        if (tag == "vi" && key in vietnameseVowels) {
            val vowels = listOf(key) + alternateKeys[key].orEmpty()
            (alternateKeys[key].orEmpty() + vowels.flatMap { vowel ->
                vietnameseTones.map { Normalizer.normalize(vowel + it, Normalizer.Form.NFC) }
            }).distinct()
        } else {
            alternateKeys[key].orEmpty()
        }

    companion object {
        fun directLayout(tag: String?): KeyboardLanguage? =
            entries.firstOrNull { it.tag == tag && it.hasDirectLayout }
    }
}

private const val QWERTY = "qwertyuiop asdfghjkl zxcvbnm"
private const val QWERTZ = "qwertzuiop asdfghjkl yxcvbnm"
private val vietnameseTones = listOf("\u0300", "\u0301", "\u0303", "\u0309", "\u0323")
private val vietnameseVowels = setOf("a", "e", "i", "o", "u", "y")
