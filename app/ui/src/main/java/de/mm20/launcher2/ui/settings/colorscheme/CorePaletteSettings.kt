package de.mm20.launcher2.ui.settings.colorscheme
import de.mm20.launcher2.i18n.R as I18nR

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.themes.colors.merge
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.theme.colorscheme.darkColorSchemeOf
import de.mm20.launcher2.ui.theme.colorscheme.lightColorSchemeOf
import de.mm20.launcher2.ui.theme.colorscheme.systemCorePalette
import hct.Hct
import scheme.SchemeExpressive

import de.mm20.launcher2.themes.colors.Colors
import de.mm20.launcher2.themes.colors.CorePalette

@Composable
internal fun CorePaletteSettings(
    theme: Colors?,
    systemPalette: CorePalette,
    viewModel: ColorSchemesSettingsScreenVM,
) {
            PreferenceCategory(
                title = stringResource(I18nR.string.preference_custom_colors_corepalette),
            ) {
                CorePaletteColorPreference(
                    title = stringResource(I18nR.string.au3_appearance_cs_primary),
                    value = theme?.corePalette?.primary,
                    onValueChange = {
                        viewModel.updateTheme(
                            theme!!.copy(
                                corePalette = theme!!.corePalette.copy(
                                    primary = it
                                )
                            )
                        )
                    },
                    defaultValue = systemPalette.primary,
                )
                CorePaletteColorPreference(
                    title = stringResource(I18nR.string.au3_appearance_cs_secondary),
                    value = theme?.corePalette?.secondary,
                    onValueChange = {
                        viewModel.updateTheme(
                            theme!!.copy(
                                corePalette = theme!!.corePalette.copy(
                                    secondary = it
                                )
                            )
                        )
                    },
                    defaultValue = systemPalette.secondary,
                    autoGenerate = {
                        theme!!.corePalette.primary?.let {
                            SchemeExpressive(
                                Hct.fromInt(it), false, 0.0,
                            ).secondaryPaletteKeyColor
                        }
                    },
                )
                CorePaletteColorPreference(
                    title = stringResource(I18nR.string.au3_appearance_cs_tertiary),
                    value = theme?.corePalette?.tertiary,
                    onValueChange = {
                        viewModel.updateTheme(
                            theme!!.copy(
                                corePalette = theme!!.corePalette.copy(
                                    tertiary = it
                                )
                            )
                        )
                    },
                    defaultValue = systemPalette.tertiary,
                    autoGenerate = {
                        theme!!.corePalette.primary?.let {
                            SchemeExpressive(
                                Hct.fromInt(it), false, 0.0,
                            ).tertiaryPaletteKeyColor
                        }
                    },
                )
                CorePaletteColorPreference(
                    title = stringResource(I18nR.string.au3_appearance_cs_neutral),
                    value = theme?.corePalette?.neutral,
                    onValueChange = {
                        viewModel.updateTheme(
                            theme!!.copy(
                                corePalette = theme!!.corePalette.copy(
                                    neutral = it
                                )
                            )
                        )
                    },
                    defaultValue = systemPalette.neutral,
                    autoGenerate = {
                        theme!!.corePalette.primary?.let {
                            SchemeExpressive(
                                Hct.fromInt(it), false, 0.0,
                            ).neutralPaletteKeyColor
                        }
                    },
                )
                CorePaletteColorPreference(
                    title = stringResource(I18nR.string.au3_appearance_cs_neutral_variant),
                    value = theme?.corePalette?.neutralVariant,
                    onValueChange = {
                        viewModel.updateTheme(
                            theme!!.copy(
                                corePalette = theme!!.corePalette.copy(
                                    neutralVariant = it
                                )
                            )
                        )
                    },
                    defaultValue = systemPalette.neutralVariant,
                    autoGenerate = {
                        theme!!.corePalette.primary?.let {
                            SchemeExpressive(
                                Hct.fromInt(it), false, 0.0,
                            ).neutralVariantPaletteKeyColor
                        }
                    },
                )
                CorePaletteColorPreference(
                    title = stringResource(I18nR.string.au3_appearance_cs_error),
                    value = theme?.corePalette?.error,
                    onValueChange = {
                        viewModel.updateTheme(
                            theme!!.copy(
                                corePalette = theme!!.corePalette.copy(
                                    error = it
                                )
                            )
                        )
                    },
                    defaultValue = systemPalette.error,
                    autoGenerate = {
                        theme!!.corePalette.primary?.let {
                            SchemeExpressive(
                                Hct.fromInt(it), false, 0.0,
                            ).errorPalette.keyColor.toInt()
                        }
                    },
                )
            }
}
