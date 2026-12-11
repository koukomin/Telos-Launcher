package de.mm20.launcher2.ui.keyboard

import android.content.Context

internal object KeyboardLanguagePreferences {
    private const val FILE = "telos_keyboard_languages"
    private const val ACTIVE = "active"
    private const val PREVIOUS = "previous"

    private fun preferences(context: Context) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun active(context: Context): KeyboardLanguage =
        KeyboardLanguage.directLayout(preferences(context).getString(ACTIVE, null)) ?: KeyboardLanguage.Greek

    fun previous(context: Context): KeyboardLanguage =
        KeyboardLanguage.directLayout(preferences(context).getString(PREVIOUS, null)) ?: KeyboardLanguage.English

    fun select(context: Context, language: KeyboardLanguage) {
        require(language.hasDirectLayout)
        val old = active(context)
        if (old != language) {
            preferences(context).edit().putString(ACTIVE, language.tag).putString(PREVIOUS, old.tag).apply()
        }
    }
}
