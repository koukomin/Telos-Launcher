package de.mm20.launcher2.ui.keyboard

import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val keyboardModule = module {
    single { OfflineSttModelManager(androidContext()) }
    factory { OfflineSpeechEngine(androidContext(), get()) }
}
