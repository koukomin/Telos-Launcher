package de.mm20.launcher2.preferences.migrations

import androidx.datastore.core.DataMigration
import de.mm20.launcher2.preferences.FloatingLauncherEdge
import de.mm20.launcher2.preferences.LauncherSettingsData

/**
 * Settings deduplication: fold legacy synonym keys into their canonical key
 * without losing a user value.
 *
 * - `iconsPackThemed` (deprecated) -> `iconsThemed` (OR: either opt-in wins).
 * - `contactSearchEnabled` / `calendarSearchEnabled` (deprecated booleans) ->
 *   the provider sets: an explicit old "off" removes the `local` provider,
 *   which is what the canonical UI reads. An old "on" changes nothing.
 * - Floating launcher `floatingLauncherEdge`/`floatingLauncherPosition`
 *   (pre-zones) -> `floatingLauncherSide`/`floatingLauncherHandleY`, but only
 *   when the canonical pair is still at its defaults and the legacy pair is
 *   not, so a newer sidebar setup is never overwritten.
 *
 * Legacy fields stay in the schema (old backups must remain readable); they
 * are reset to defaults here so no stale synonym can win later. Deliberately
 * NOT merged: `webAppTrackingParamStrippingEnabled` vs
 * `linkRouter.stripTrackingParams` (different scopes) and
 * `clockWidgetShowSeconds` vs tweaks `clockSeconds` (widget vs status bar).
 */
internal class Migration15 : DataMigration<LauncherSettingsData> {
    override suspend fun cleanUp() {}

    override suspend fun shouldMigrate(currentData: LauncherSettingsData): Boolean {
        return currentData.schemaVersion < 15
    }

    override suspend fun migrate(currentData: LauncherSettingsData): LauncherSettingsData =
        migrateSettingsDedup(currentData)
}

@Suppress("DEPRECATION")
internal fun migrateSettingsDedup(currentData: LauncherSettingsData): LauncherSettingsData {
    val floating = currentData.floatingLauncher
    val legacyFloatingWins =
        floating.floatingLauncherSide == FloatingLauncherEdge.Right &&
            floating.floatingLauncherHandleY == 0.5f &&
            (floating.floatingLauncherEdge != FloatingLauncherEdge.Right ||
                floating.floatingLauncherPosition != 0.5f)
    return currentData.copy(
        schemaVersion = 15,
        icons = currentData.icons.copy(
            iconsThemed = currentData.icons.iconsThemed || currentData.icons.iconsPackThemed,
            iconsPackThemed = false,
        ),
        contactSearch = currentData.contactSearch.copy(
            contactSearchProviders = if (currentData.contactSearch.contactSearchEnabled) {
                currentData.contactSearch.contactSearchProviders
            } else {
                currentData.contactSearch.contactSearchProviders - "local"
            },
            contactSearchEnabled = true,
        ),
        calendarSearch = currentData.calendarSearch.copy(
            calendarSearchProviders = if (currentData.calendarSearch.calendarSearchEnabled) {
                currentData.calendarSearch.calendarSearchProviders
            } else {
                currentData.calendarSearch.calendarSearchProviders - "local"
            },
            calendarSearchEnabled = true,
        ),
        floatingLauncher = floating.copy(
            floatingLauncherSide = if (legacyFloatingWins) {
                floating.floatingLauncherEdge
            } else {
                floating.floatingLauncherSide
            },
            floatingLauncherHandleY = if (legacyFloatingWins) {
                floating.floatingLauncherPosition.coerceIn(0.05f, 0.95f)
            } else {
                floating.floatingLauncherHandleY
            },
            floatingLauncherEdge = FloatingLauncherEdge.Right,
            floatingLauncherPosition = 0.5f,
        ),
    )
}
