package de.mm20.launcher2.comms.repository

import de.mm20.launcher2.comms.model.DialerContact
import kotlinx.coroutines.flow.Flow

/** The device's contact directory, for the dialer/T9 search and the Contacts tab. */
interface ContactDirectoryRepository {
    /** Empty (not an error) while READ_CONTACTS isn't granted. */
    fun observeContacts(): Flow<List<DialerContact>>
    suspend fun containsNumber(number: String): Boolean
    suspend fun findDuplicateGroups(): List<List<DialerContact>>
    suspend fun deleteContact(id: Long): Boolean
    suspend fun moveContactToAccount(contactId: Long, accountName: String?, accountType: String?): Boolean
    suspend fun mergeContactGroup(group: List<DialerContact>): Boolean
    suspend fun mergeAllDuplicateGroups(): Int
    /** Preflight recovery of a single provider export before a local contact can be deleted. */
    fun canRestoreVcf(content: String): Boolean = false
    suspend fun importVcf(content: String): Int
}
