package de.mm20.launcher2.downloads

import de.mm20.launcher2.downloads.logic.CookieFileStore
import de.mm20.launcher2.downloads.logic.CookieFiles
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CookieFileStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private fun cookie(domain: String, includeSubdomains: Boolean = false, name: String = "test"): String =
        "$domain\t${if (includeSubdomains) "TRUE" else "FALSE"}\t/\tTRUE\t0\t$name\tfixture"

    private fun document(vararg rows: String) = (listOf(CookieFiles.HEADER) + rows).joinToString("\n", postfix = "\n")

    @Test fun delayedPickedFileCannotReviveCookiesAfterClear() {
        val file = File(folder.root, "cookies.txt")
        val store = CookieFileStore(file)
        assertEquals(1, store.importText(document(cookie("example.com")), store.beginMutation()))
        val readingRequest = store.beginMutation()
        val readStarted = java.util.concurrent.CountDownLatch(1)
        val readFinished = java.util.concurrent.CountDownLatch(1)
        val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
        try {
            val pending = worker.submit<Int?> {
                readStarted.countDown()
                check(readFinished.await(2, java.util.concurrent.TimeUnit.SECONDS))
                store.importText(document(cookie("example.net")), readingRequest)
            }
            assertTrue(readStarted.await(2, java.util.concurrent.TimeUnit.SECONDS))
            assertTrue(store.clear())
            readFinished.countDown()
            assertNull(pending.get(2, java.util.concurrent.TimeUnit.SECONDS))
            assertFalse(file.exists())
            assertFalse(store.hasCookies)
        } finally {
            readFinished.countDown()
            worker.shutdownNow()
        }
    }

    @Test fun newerBrowserRequestSupersedesEarlierDocumentReadAndPreservesExplicitDomainRows() {
        val file = File(folder.root, "cookies.txt")
        val store = CookieFileStore(file)
        val broadImported = cookie(".example.com", includeSubdomains = true)
        val specificOld = cookie("login.bank.co.uk", name = "old")
        assertEquals(2, store.importText(document(broadImported, specificOld), store.beginMutation()))
        val prior = store.beginMutation()
        val latest = store.beginMutation()
        assertEquals(1, store.addHeader("https://login.bank.co.uk/account", "sid=fixture", latest))
        assertNull(store.importText(document(cookie("example.org")), prior))
        val saved = file.readText()
        assertTrue(saved.contains(broadImported))
        assertTrue(saved.contains("login.bank.co.uk\tFALSE\t/\tTRUE\t0\tsid\tfixture"))
        assertFalse(saved.contains(specificOld))
        assertFalse(saved.contains(".co.uk\tTRUE\t"))
        assertEquals(2, CookieFiles.countCookies(saved))
        assertEquals(listOf("cookies.txt"), folder.root.listFiles()!!.map { it.name })
    }

    @Test fun canceledRequestCannotCommitEvenIfProviderReturnsLater() {
        val file = File(folder.root, "cookies.txt")
        val store = CookieFileStore(file)
        val request = store.beginMutation()
        assertTrue(store.cancelMutation(request))
        assertNull(store.importText(document(cookie("example.com")), request))
        assertFalse(file.exists())
    }

    @Test fun oversizedSavedFileDoesNotGetReplacedByBoundedBrowserAddition() {
        val file = File(folder.root, "cookies.txt")
        file.writeBytes(ByteArray(CookieFiles.MAX_BYTES + 1) { 7 })
        val store = CookieFileStore(file)
        assertEquals(0, store.addHeader("https://example.com/", "sid=fixture", store.beginMutation()))
        assertEquals(CookieFiles.MAX_BYTES.toLong() + 1L, file.length())
        assertEquals(7, file.inputStream().use { it.read() })
    }

    @Test fun invalidImportKeepsExistingCookieFile() {
        val file = File(folder.root, "cookies.txt")
        val store = CookieFileStore(file)
        val old = document(cookie("example.com"))
        assertEquals(1, store.importText(old, store.beginMutation()))
        assertEquals(0, store.importText("not a cookie file", store.beginMutation()))
        assertEquals(old, file.readText())
    }
}
