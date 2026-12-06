package de.mm20.launcher2.keepasstl

import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val keepassKeyboardModule = module {
    single { KeepassKeyboardBridge(androidContext()) }
}
