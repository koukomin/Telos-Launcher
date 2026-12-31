package de.mm20.launcher2.ui.keyboard

import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import de.mm20.launcher2.services.speech.OfflineSpeechEngine
import de.mm20.launcher2.services.speech.OfflineSttModelManager

val keyboardModule = module {
    single { OfflineSttModelManager(androidContext()) }
    factory { OfflineSpeechEngine(androidContext(), get()) }
}
