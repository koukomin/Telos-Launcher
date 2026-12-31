package de.mm20.launcher2.ui.system

import de.mm20.launcher2.i18n.R as I18nR
import org.junit.Assert.assertEquals
import org.junit.Test

class SystemShizukuSetupTest {

    @Test fun devOptionsStepsMatchManufacturer() {
        assertEquals(I18nR.string.telos_shizuku_devopts_steps_samsung, devOptionsStepsRes("samsung"))
        assertEquals(I18nR.string.telos_shizuku_devopts_steps_xiaomi, devOptionsStepsRes("Xiaomi"))
        assertEquals(I18nR.string.telos_shizuku_devopts_steps_xiaomi, devOptionsStepsRes("POCO"))
        assertEquals(I18nR.string.telos_shizuku_devopts_steps_oplus, devOptionsStepsRes("OnePlus"))
        assertEquals(I18nR.string.telos_shizuku_devopts_steps_oplus, devOptionsStepsRes("OPPO"))
        assertEquals(I18nR.string.telos_shizuku_devopts_steps_oplus, devOptionsStepsRes("realme"))
        assertEquals(I18nR.string.telos_shizuku_devopts_steps_generic, devOptionsStepsRes("Google"))
        assertEquals(I18nR.string.telos_shizuku_devopts_steps_generic, devOptionsStepsRes("Nothing"))
    }

    @Test fun systemTabIndexRoutesShizukuAndOtherTabs() {
        assertEquals(0, systemTabIndex(""))
        assertEquals(1, systemTabIndex("tweaks"))
        assertEquals(2, systemTabIndex("shield"))
        assertEquals(3, systemTabIndex("shizuku"))
        assertEquals(3, systemTabIndex("SHIZUKU"))
        assertEquals(4, systemTabIndex("battery"))
    }
}
