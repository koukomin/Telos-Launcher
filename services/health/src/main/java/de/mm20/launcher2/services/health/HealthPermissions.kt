package de.mm20.launcher2.services.health

import androidx.health.connect.client.PermissionController

/**
 * Health Connect permission-request contract behind a domain entry point,
 * so UI code does not import Health Connect types (stage 3 of
 * docs/dev-notes/app-ui-split-plan.md).
 */
object HealthPermissions {

    fun requestContract() = PermissionController.createRequestPermissionResultContract()
}
