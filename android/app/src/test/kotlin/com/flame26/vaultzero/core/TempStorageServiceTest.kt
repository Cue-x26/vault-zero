package com.flame26.vaultzero.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.flame26.vaultzero.core.storage.TempStorageService
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
class TempStorageServiceTest {

    private lateinit var context: Context
    private lateinit var testTempDir: File
    private lateinit var tempStorageService: TempStorageService

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        testTempDir = File(context.cacheDir, "test_temp_${System.currentTimeMillis()}")
        testTempDir.mkdirs()
        tempStorageService = TempStorageService(context, customTempDir = testTempDir)
    }

    @After
    fun tearDown() {
        testTempDir.deleteRecursively()
    }

    @Test
    fun testIsVaultZeroTempFile() {
        val exportCsv = File(testTempDir, "vault_zero_mydb_2026.csv")
        val exportXlsx = File(testTempDir, "vault_zero_mydb_2026.xlsx")
        val importCsv = File(testTempDir, "import_12345.csv")
        val importXlsx = File(testTempDir, "import_temp.xlsx")
        val dotTmp = File(testTempDir, "prefs.tmp")
        val unrelated = File(testTempDir, "other_file.txt")

        exportCsv.writeText("csv")
        exportXlsx.writeText("xlsx")
        importCsv.writeText("import")
        importXlsx.writeText("import")
        dotTmp.writeText("tmp")
        unrelated.writeText("unrelated")

        assertTrue(tempStorageService.isVaultZeroTempFile(exportCsv))
        assertTrue(tempStorageService.isVaultZeroTempFile(exportXlsx))
        assertTrue(tempStorageService.isVaultZeroTempFile(importCsv))
        assertTrue(tempStorageService.isVaultZeroTempFile(importXlsx))
        assertTrue(tempStorageService.isVaultZeroTempFile(dotTmp))
        assertFalse(tempStorageService.isVaultZeroTempFile(unrelated))
    }

    @Test
    fun testTempStorageFootprintIncludesImportFiles() = runBlocking {
        val importFile = File(testTempDir, "import_test.csv")
        importFile.writeText("1234567890") // 10 bytes

        val exportFile = File(testTempDir, "vault_zero_test.csv")
        exportFile.writeText("12345") // 5 bytes

        val footprint = tempStorageService.getTempStorageFootprintBytes()
        assertEquals(15L, footprint)
    }

    @Test
    fun testPruneStaleImportFiles() = runBlocking {
        val staleImportFile = File(testTempDir, "import_old.csv")
        staleImportFile.writeText("stale data")
        // Set timestamp to 2 days ago
        staleImportFile.setLastModified(System.currentTimeMillis() - 48 * 60 * 60 * 1000L)

        val freshImportFile = File(testTempDir, "import_new.csv")
        freshImportFile.writeText("fresh data")

        val bytesReclaimed = tempStorageService.pruneStaleExportFiles(maxAgeMillis = 24 * 60 * 60 * 1000L)
        assertTrue(bytesReclaimed > 0)
        assertFalse(staleImportFile.exists())
        assertTrue(freshImportFile.exists())
    }

    @Test
    fun testReadStreamBoundedUtf8RejectsOversizedAndBinaryInputs() {
        val validJson = """{"backupFormatVersion":1}"""
        val parsed = tempStorageService.readStreamBoundedUtf8(
            ByteArrayInputStream(validJson.toByteArray()),
            maxBytes = 1024L
        )
        assertEquals(validJson, parsed)

        val oversizedBytes = ByteArray(1025) { 'a'.code.toByte() }
        var oversizedMsg: String? = null
        try {
            tempStorageService.readStreamBoundedUtf8(ByteArrayInputStream(oversizedBytes), maxBytes = 1024L)
        } catch (e: IllegalArgumentException) {
            oversizedMsg = e.message
        }
        assertTrue(oversizedMsg?.contains("exceeds maximum supported size") == true)

        val binaryBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00, 0x14)
        var binaryMsg: String? = null
        try {
            tempStorageService.readStreamBoundedUtf8(ByteArrayInputStream(binaryBytes), maxBytes = 1024L)
        } catch (e: IllegalArgumentException) {
            binaryMsg = e.message
        }
        assertTrue(binaryMsg?.contains("binary") == true)
    }
}
