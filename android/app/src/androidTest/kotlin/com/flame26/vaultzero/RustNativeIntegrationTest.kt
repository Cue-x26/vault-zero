package com.flame26.vaultzero

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.flame26.vaultzero.app.DefaultAppContainer
import com.flame26.vaultzero.core.engine.vault_core_health_check
import com.flame26.vaultzero.core.engine.vault_core_version
import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.model.FieldType
import com.flame26.vaultzero.domain.model.FieldValue
import com.flame26.vaultzero.domain.model.Record
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Android instrumentation test for native VaultCore library integration.
 *
 * Verifies inside Android ART that `libvault_core.so` is packaged cleanly,
 * UniFFI symbols link without errors, and full SQLite CRUD/backup round-trips work.
 */
@RunWith(AndroidJUnit4::class)
class RustNativeIntegrationTest {

    @Before
    fun setUp() {
        System.loadLibrary("vault_core")
    }

    @Test
    fun testNativeDirectCalls() {
        val version = vault_core_version()
        assertNotNull(version)
        assertTrue("Version string should not be blank", version.isNotBlank())
        assertTrue(
            "Version should match semver pattern (got '$version')",
            Regex("^\\d+\\.\\d+\\.\\d+.*").matches(version)
        )

        val health = vault_core_health_check()
        assertNotNull(health)
        assertTrue("Engine must report isHealthy == true", health.isHealthy)
        assertEquals(version, health.version)
        assertEquals("sqlite-offline", health.storageEngine)
        assertTrue(health.message.contains("offline-first"))
    }

    @Test
    fun testUniFfiDirectCalls() {
        val version = uniffi.vault_core.vaultCoreVersion()
        assertNotNull(version)
        assertTrue(
            "UniFFI version should match semver pattern (got '$version')",
            Regex("^\\d+\\.\\d+\\.\\d+.*").matches(version)
        )

        val health = uniffi.vault_core.vaultCoreHealthCheck()
        assertNotNull(health)
        assertTrue("UniFFI health.isHealthy must be true", health.isHealthy)
        assertEquals(version, health.version)
        assertEquals("sqlite-offline", health.storageEngine)
        assertTrue(health.message.contains("offline-first"))
    }

    @Test
    fun testAppContainerRustEngineCrudAndBackupCycle() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<VaultZeroApplication>()
        val container = DefaultAppContainer(app)
        val engine = container.rustEngine

        assertTrue("RustEngine in container should report loaded on device", engine.isLoaded)
        val tempDb = File(app.cacheDir, "instrumentation_test_${System.currentTimeMillis()}.db")
        try {
            engine.dbInit(tempDb.absolutePath).getOrThrow()

            val db = DatabaseDefinition(
                id = "inst-db-1",
                name = "Instrumentation DB",
                fields = listOf(FieldDefinition("inst-f-1", "inst-db-1", "Name", FieldType.TEXT, 0))
            )
            engine.dbCreateDatabase(tempDb.absolutePath, db).getOrThrow()
            engine.dbSaveRecord(
                tempDb.absolutePath,
                Record(
                    id = "inst-rec-1",
                    databaseId = "inst-db-1",
                    values = mapOf("inst-f-1" to FieldValue.Text("v1", "inst-rec-1", "inst-f-1", "Device Smoke"))
                )
            ).getOrThrow()

            val page = engine.dbGetRecordsPage(tempDb.absolutePath, "inst-db-1", limit = 10).getOrThrow()
            assertEquals(1, page.records.size)

            val backup = engine.backupExportJson(tempDb.absolutePath, "1.1.0").getOrThrow()
            val summary = engine.backupValidateJson(backup).getOrThrow()
            assertEquals(1, summary.databaseCount)
            assertEquals(1, summary.recordCount)

            engine.dbClose(tempDb.absolutePath).getOrThrow()
        } finally {
            tempDb.delete()
        }
    }
}
