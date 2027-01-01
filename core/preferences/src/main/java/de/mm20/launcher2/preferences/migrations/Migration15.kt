package de.mm20.launcher2.preferences.migrations

import androidx.datastore.core.DataMigration
import de.mm20.launcher2.preferences.FloatingLauncherEdge
import de.mm20.launcher2.preferences.LauncherSettingsData

/**
 * Settings deduplication: fold legacy synonym keys into their canonical key
 * without losing a user value.
 *
 * - `iconsPackThemed` (deprecated) -> `iconsThemed` (OR: either opt-in wins).
 * - Legacy contact/calendar switches and the floating launcher edge/position
 *   are applied only if their newer keys are absent in the serialized file.
 *   Migration4 already converted old contact settings; a still-false legacy
 *   switch must not undo a later explicit local-provider enable.
 * - A stored canonical default is a real choice, not proof the setting has
 *   never been touched. The flat serializer knows which keys actually exist.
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

/**
 * Compatibility for a legacy flat file with missing canonical keys. Keep its schema and
 * obsolete values intact until earlier migrations (notably Migration4/10) have run.
 * Explicitly saved canonical keys always win, even if they contain default values.
 */
@Suppress("DEPRECATION")
internal fun fillMissingDedupFields(
    data: LauncherSettingsData,
    serializedKeys: Set<String>,
): LauncherSettingsData {
    if (data.schemaVersion >= 15) return data
    val floating = data.floatingLauncher
    val legacyFloating = "floatingLauncherSide" !in serializedKeys &&
        "floatingLauncherHandleY" !in serializedKeys &&
        floating.floatingLauncherPosition.isFinite()
    return data.copy(
        // Preserve the requested OR semantics also while restoring older backups, whose
        // remaining schema migrations must still run at their normal DataStore startup.
        icons = data.icons.copy(iconsThemed = data.icons.iconsThemed || data.icons.iconsPackThemed),
        contactSearch = if ("contactSearchProviders" !in serializedKeys && !data.contactSearch.contactSearchEnabled) {
            data.contactSearch.copy(contactSearchProviders = data.contactSearch.contactSearchProviders - "local")
        } else data.contactSearch,
        calendarSearch = if ("calendarSearchProviders" !in serializedKeys && !data.calendarSearch.calendarSearchEnabled) {
            data.calendarSearch.copy(calendarSearchProviders = data.calendarSearch.calendarSearchProviders - "local")
        } else data.calendarSearch,
        floatingLauncher = if (legacyFloating) floating.copy(
            floatingLauncherSide = floating.floatingLauncherEdge,
            floatingLauncherHandleY = floating.floatingLauncherPosition.coerceIn(0.05f, 0.95f),
        ) else floating,
    )
}

@Suppress("DEPRECATION")
internal fun migrateSettingsDedup(currentData: LauncherSettingsData): LauncherSettingsData {
    if (currentData.schemaVersion >= 15) return currentData
    return currentData.copy(
        schemaVersion = 15,
        icons = currentData.icons.copy(
            iconsThemed = currentData.icons.iconsThemed || currentData.icons.iconsPackThemed,
            iconsPackThemed = false,
        ),
        // The serialized-field compatibility pass handled missing keys. Never fold a
        // stale synonym into a canonical value now: it may be a newer explicit choice.
        contactSearch = currentData.contactSearch.copy(contactSearchEnabled = true),
        calendarSearch = currentData.calendarSearch.copy(calendarSearchEnabled = true),
        floatingLauncher = currentData.floatingLauncher.copy(
            floatingLauncherEdge = FloatingLauncherEdge.Right,
            floatingLauncherPosition = 0.5f,
        ),
    )
}


internal fun migrateRestoredSettingsDedup(restored: LauncherSettingsData): LauncherSettingsData =
    if (restored.schemaVersion == 14) migrateSettingsDedup(restored) else restored
