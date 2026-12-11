package de.mm20.launcher2.ktx

import moe.shizuku.server.IShizukuService
import org.junit.Assert.assertEquals
import org.junit.Test

class ShizukuProcessTransactionTest {
    @Test
    fun directProcessUsesTheGeneratedAidlTransaction() {
        val transaction = IShizukuService.Stub::class.java
            .getDeclaredField("TRANSACTION_newProcess")
            .apply { isAccessible = true }
        assertEquals(transaction.getInt(null), ShizukuProcesses.NEW_PROCESS_TRANSACTION)
    }
}
