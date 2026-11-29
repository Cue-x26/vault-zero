package com.flame26.vaultzero.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.flame26.vaultzero.app.DefaultAppContainer
import com.flame26.vaultzero.core.engine.DefaultRustEngine
import com.flame26.vaultzero.core.engine.NativeLibraryLoader
import com.flame26.vaultzero.core.engine.RustEngine
import com.flame26.vaultzero.core.engine.VaultCoreBridge
import com.flame26.vaultzero.core.engine.toCoreDatabaseDefinition
import com.flame26.vaultzero.core.engine.toCoreFieldDefinition
import com.flame26.vaultzero.core.engine.toCoreFieldValue
import com.flame26.vaultzero.core.engine.toCoreHealth
import com.flame26.vaultzero.core.engine.toCoreRecord
import com.flame26.vaultzero.core.engine.toDomainDatabaseDefinition
import com.flame26.vaultzero.core.engine.toDomainFieldDefinition
import com.flame26.vaultzero.core.engine.toDomainFieldValue
import com.flame26.vaultzero.core.engine.toDomainRecord
import com.flame26.vaultzero.domain.model.ChoiceConfig
import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.model.FieldType
import com.flame26.vaultzero.domain.model.FieldValue
import com.flame26.vaultzero.domain.model.Record
import com.flame26.vaultzero.domain.model.RecordCursor
import com.flame26.vaultzero.domain.model.RecordPage
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import uniffi.vault_core.CoreBackupSummary
import uniffi.vault_core.CoreDatabaseDefinition
import uniffi.vault_core.CoreFieldDefinition
import uniffi.vault_core.CoreRecord
import uniffi.vault_core.CoreRecordPage
import uniffi.vault_core.VaultCoreHealth as UniFFIVaultCoreHealth

open class BaseMockVaultCoreBridge : VaultCoreBridge {
    override fun version(): String = "0.2.0"
    override fun healthCheck(): UniFFIVaultCoreHealth = UniFFIVaultCoreHealth(true, "0.2.0", "sqlite-offline", "operational")
    override fun validateDatabaseName(name: String): String = name.trim()
    override fun validateFieldDefinition(field: CoreFieldDefinition) {}
    override fun validateRecord(fields: List<CoreFieldDefinition>, record: CoreRecord) {}
    override fun normalizeHeaders(headers: List<String>): List<String> = headers.map { it.trim() }
    override fun sanitizeCsvCell(cell: String): String = cell
    override fun sanitizeFileName(name: String): String = name
    override fun sanitizeSheetName(name: String): String = name
    override fun dbInit(dbPath: String) {}
    override fun dbClose(dbPath: String) {}
    override fun dbCreateDatabase(dbPath: String, database: CoreDatabaseDefinition) {}
    override fun dbUpdateDatabase(dbPath: String, database: CoreDatabaseDefinition) {}
    override fun dbDeleteDatabase(dbPath: String, id: String) {}
    override fun dbGetDatabase(dbPath: String, id: String): CoreDatabaseDefinition? = null
    override fun dbGetAllDatabases(dbPath: String): List<CoreDatabaseDefinition> = emptyList()
    override fun dbGetFieldsForDatabase(dbPath: String, databaseId: String): List<CoreFieldDefinition> = emptyList()
    override fun dbCreateField(dbPath: String, field: CoreFieldDefinition) {}
    override fun dbUpdateField(dbPath: String, field: CoreFieldDefinition) {}
    override fun dbUpdateFields(dbPath: String, fields: List<CoreFieldDefinition>) {}
    override fun dbDeleteField(dbPath: String, id: String): String = "db1"
    override fun dbSaveRecord(dbPath: String, record: CoreRecord) {}
    override fun dbSaveRecordsBatch(dbPath: String, records: List<CoreRecord>) {}
    override fun dbGetRecord(dbPath: String, id: String): CoreRecord? = null
    override fun dbGetRecordsPage(
        dbPath: String,
        databaseId: String,
        limit: UInt,
        afterCreatedAt: Long?,
        afterId: String?
    ): CoreRecordPage = CoreRecordPage(emptyList(), null, false)
    override fun dbDeleteRecord(dbPath: String, id: String) {}
    override fun csvParseHeaders(filePath: String): List<String> = emptyList()
    override fun csvParsePreviewRows(filePath: String, limit: UInt): List<List<String>> = emptyList()
    override fun csvImport(dbPath: String, filePath: String, targetDatabaseName: String): CoreDatabaseDefinition =
        CoreDatabaseDefinition("db_import", targetDatabaseName, "", emptyList(), 1000, 1000)
    override fun csvExport(dbPath: String, databaseId: String, outputFilePath: String): String = outputFilePath
    override fun excelGetSheets(filePath: String): List<String> = listOf("Sheet1")
    override fun excelParseHeaders(filePath: String, sheetName: String?): List<String> = emptyList()
    override fun excelParsePreviewRows(filePath: String, sheetName: String?, limit: UInt): List<List<String>> = emptyList()
    override fun excelImport(
        dbPath: String,
        filePath: String,
        sheetName: String?,
        targetDatabaseName: String
    ): CoreDatabaseDefinition =
        CoreDatabaseDefinition("db_excel", targetDatabaseName, "", emptyList(), 1000, 1000)
    override fun excelExport(dbPath: String, databaseId: String, outputFilePath: String): String = outputFilePath
    override fun backupExportJson(dbPath: String, appVersion: String): String = "{}"
    override fun backupValidateJson(jsonContent: String): CoreBackupSummary =
        CoreBackupSummary(1L, "1.1.0", "2026-10-12T00:00:00.000Z", 0u, 0u, 0u)
    override fun backupRestoreJson(dbPath: String, jsonContent: String) {}
}

@RunWith(RobolectricTestRunner::class)
class RustEngineTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun testFallbackWhenNativeLibraryFailsToLoad() {
        runTest {
            val failingLoader = NativeLibraryLoader {
                Result.failure(UnsatisfiedLinkError("no vault_core in java.library.path"))
            }

            val engine = DefaultRustEngine(
                loader = failingLoader,
                ioDispatcher = StandardTestDispatcher(testScheduler)
            )

            assertFalse("Engine should report not loaded when loader fails", engine.isLoaded)
            assertNotNull("Load error should be recorded", engine.loadError)
            assertTrue(engine.loadError!!.contains("Failed to load 'vault_core'"))

            assertEquals(DefaultRustEngine.FALLBACK_VERSION, engine.getVersion())

            val healthResult = engine.performHealthCheck()
            assertTrue("Health check should fail when native library is absent", healthResult.isFailure)
            val exception = healthResult.exceptionOrNull()
            assertTrue("Exception should be IllegalStateException", exception is IllegalStateException)
            assertTrue(
                "Exception message should mention load failure",
                exception!!.message!!.contains("Failed to load 'vault_core'")
            )
        }
    }

    @Test
    fun testVersionRetrievalAndHealthCheckResponseMappingWhenMocked() {
        runTest {
            val successfulLoader = NativeLibraryLoader { Result.success(Unit) }

            val mockBridge = object : BaseMockVaultCoreBridge() {
                override fun version(): String = "0.2.0-test"

                override fun healthCheck(): UniFFIVaultCoreHealth {
                    return UniFFIVaultCoreHealth(
                        isHealthy = true,
                        version = "0.2.0-test",
                        storageEngine = "sqlite-offline",
                        message = "Mocked VaultCore operational"
                    )
                }
            }

            val engine = DefaultRustEngine(
                loader = successfulLoader,
                bridge = mockBridge,
                ioDispatcher = StandardTestDispatcher(testScheduler)
            )

            assertTrue("Engine should be loaded", engine.isLoaded)
            assertEquals("0.2.0-test", engine.getVersion())

            val healthResult = engine.performHealthCheck()
            assertTrue("Health check should succeed", healthResult.isSuccess)

            val health = healthResult.getOrThrow()
            assertTrue("isHealthy should be true", health.isHealthy)
            assertEquals("0.2.0-test", health.version)
            assertEquals("sqlite-offline", health.storageEngine)
            assertEquals("Mocked VaultCore operational", health.message)
        }
    }

    @Test
    fun testHealthCheckResponseMappingWhenBridgeThrowsVaultCoreException() {
        runTest {
            val successfulLoader = NativeLibraryLoader { Result.success(Unit) }

            val failingBridge = object : BaseMockVaultCoreBridge() {
                override fun version(): String = "0.2.0-test"

                override fun healthCheck(): UniFFIVaultCoreHealth {
                    throw uniffi.vault_core.VaultCoreException.Internal("simulated Rust core internal error")
                }
            }

            val engine = DefaultRustEngine(
                loader = successfulLoader,
                bridge = failingBridge,
                ioDispatcher = StandardTestDispatcher(testScheduler)
            )

            val healthResult = engine.performHealthCheck()
            assertTrue("Health check should be failure when bridge throws", healthResult.isFailure)
            val exception = healthResult.exceptionOrNull()
            assertNotNull(exception)
            assertTrue(
                "Exception message should be sanitized",
                exception!!.message!!.contains("simulated Rust core internal error")
            )
        }
    }

    @Test
    fun testHealthCheckResponseMappingWhenBridgeThrowsInvalidArgumentException() {
        runTest {
            val successfulLoader = NativeLibraryLoader { Result.success(Unit) }

            val failingBridge = object : BaseMockVaultCoreBridge() {
                override fun version(): String = "0.2.0-test"

                override fun healthCheck(): UniFFIVaultCoreHealth {
                    throw uniffi.vault_core.VaultCoreException.InvalidArgument("config_key", "must not be blank")
                }
            }

            val engine = DefaultRustEngine(
                loader = successfulLoader,
                bridge = failingBridge,
                ioDispatcher = StandardTestDispatcher(testScheduler)
            )

            val healthResult = engine.performHealthCheck()
            assertTrue(healthResult.isFailure)
            val exception = healthResult.exceptionOrNull()
            assertNotNull(exception)
            assertTrue(exception!!.message!!.contains("config_key"))
        }
    }

    @Test
    fun testUniFfiHealthExtensionMapping() {
        val uniffiHealth = UniFFIVaultCoreHealth(
            isHealthy = true,
            version = "0.2.0",
            storageEngine = "sqlite-offline",
            message = "VaultCore native engine operational (offline-first)"
        )

        val coreHealth = uniffiHealth.toCoreHealth()
        assertEquals(uniffiHealth.isHealthy, coreHealth.isHealthy)
        assertEquals(uniffiHealth.version, coreHealth.version)
        assertEquals(uniffiHealth.storageEngine, coreHealth.storageEngine)
        assertEquals(uniffiHealth.message, coreHealth.message)
    }

    @Test
    fun testDefaultRustEngineSafeExecutionWithoutNativeLibrary() {
        val defaultEngine = DefaultRustEngine()
        assertNotNull(defaultEngine)
        val version = defaultEngine.getVersion()
        assertNotNull(version)
    }

    @Test
    fun testAppContainerWiring() {
        val container = DefaultAppContainer(context)
        val rustEngine = container.rustEngine

        assertNotNull("RustEngine must be provided by AppContainer", rustEngine)
        assertTrue("rustEngine must implement DefaultRustEngine", rustEngine is DefaultRustEngine)

        val version = rustEngine.getVersion()
        assertNotNull(version)

        assertTrue(
            "schemaRepository must be RustSchemaRepository",
            container.schemaRepository is com.flame26.vaultzero.data.repository.RustSchemaRepository
        )
        assertTrue(
            "recordRepository must be RustRecordRepository",
            container.recordRepository is com.flame26.vaultzero.data.repository.RustRecordRepository
        )
        assertTrue(
            "backupRestoreService must be RustBackupRestoreService",
            container.backupRestoreService is com.flame26.vaultzero.data.repository.RustBackupRestoreService
        )
    }

    @Test
    fun testVaultCoreMappersRoundTrip() {
        // FieldDefinition round-trip
        val field = FieldDefinition(
            id = "f1",
            databaseId = "db1",
            name = "Status",
            type = FieldType.CHOICE,
            position = 2,
            isRequired = true,
            configuration = ChoiceConfig(listOf("Active", "Pending", "Done")),
            createdAtEpochMillis = 1000L,
            updatedAtEpochMillis = 2000L
        )
        val coreField = field.toCoreFieldDefinition()
        val restoredField = coreField.toDomainFieldDefinition()
        assertEquals(field.id, restoredField.id)
        assertEquals(field.name, restoredField.name)
        assertEquals(field.type, restoredField.type)
        assertEquals(field.position, restoredField.position)
        assertEquals(field.isRequired, restoredField.isRequired)
        assertEquals((field.configuration as ChoiceConfig).options, (restoredField.configuration as ChoiceConfig).options)

        // DatabaseDefinition round-trip
        val dbDef = DatabaseDefinition(
            id = "db1",
            name = "Project Tasks",
            description = "Main task tracker",
            fields = listOf(field),
            createdAtEpochMillis = 1000L,
            updatedAtEpochMillis = 2000L
        )
        val coreDb = dbDef.toCoreDatabaseDefinition()
        val restoredDb = coreDb.toDomainDatabaseDefinition()
        assertEquals(dbDef.id, restoredDb.id)
        assertEquals(dbDef.name, restoredDb.name)
        assertEquals(dbDef.description, restoredDb.description)
        assertEquals(1, restoredDb.fields.size)
        assertEquals(field.name, restoredDb.fields[0].name)

        // Record & FieldValues round-trip
        val record = Record(
            id = "rec1",
            databaseId = "db1",
            values = mapOf(
                "f_text" to FieldValue.Text("v1", "rec1", "f_text", "Sample Title"),
                "f_int" to FieldValue.Integer("v2", "rec1", "f_int", 42L),
                "f_dec" to FieldValue.Decimal("v3", "rec1", "f_dec", 3.1415),
                "f_bool" to FieldValue.BooleanVal("v4", "rec1", "f_bool", true),
                "f_choice" to FieldValue.Choice("v5", "rec1", "f_choice", "Active")
            ),
            createdAtEpochMillis = 1000L,
            updatedAtEpochMillis = 2000L
        )
        val coreRecord = record.toCoreRecord()
        val restoredRecord = coreRecord.toDomainRecord()
        assertEquals(record.id, restoredRecord.id)
        assertEquals(record.databaseId, restoredRecord.databaseId)
        assertEquals(5, restoredRecord.values.size)
        assertEquals("Sample Title", (restoredRecord.values["f_text"] as FieldValue.Text).textValue)
        assertEquals(42L, (restoredRecord.values["f_int"] as FieldValue.Integer).intValue)
        assertEquals(3.1415, (restoredRecord.values["f_dec"] as FieldValue.Decimal).decValue, 0.0001)
        assertEquals(true, (restoredRecord.values["f_bool"] as FieldValue.BooleanVal).boolValue)
        assertEquals("Active", (restoredRecord.values["f_choice"] as FieldValue.Choice).choiceValue)
    }

    @Test
    fun testDefaultRustEngineDelegationWithMockBridge() {
        runTest {
            val successfulLoader = NativeLibraryLoader { Result.success(Unit) }

            var createdDbName: String? = null
            var savedRecordId: String? = null

            val mockBridge = object : BaseMockVaultCoreBridge() {
                override fun validateDatabaseName(name: String): String = name.trim().uppercase()

                override fun dbCreateDatabase(dbPath: String, database: CoreDatabaseDefinition) {
                    createdDbName = database.name
                }

                override fun dbSaveRecord(dbPath: String, record: CoreRecord) {
                    savedRecordId = record.id
                }

                override fun csvParseHeaders(filePath: String): List<String> = listOf("ColA", "ColB")
            }

            val engine = DefaultRustEngine(
                loader = successfulLoader,
                bridge = mockBridge,
                ioDispatcher = StandardTestDispatcher(testScheduler)
            )

            // Validate database name
            val nameRes = engine.validateDatabaseName("   sample db   ")
            assertTrue(nameRes.isSuccess)
            assertEquals("SAMPLE DB", nameRes.getOrThrow())

            // Create database
            val dbDef = DatabaseDefinition(
                id = "db_test",
                name = "Test DB",
                description = "Desc",
                fields = emptyList()
            )
            val createRes = engine.dbCreateDatabase("/tmp/test.db", dbDef)
            assertTrue(createRes.isSuccess)
            assertEquals("Test DB", createdDbName)

            // Save record
            val record = Record(id = "r_100", databaseId = "db_test", values = emptyMap())
            val saveRes = engine.dbSaveRecord("/tmp/test.db", record)
            assertTrue(saveRes.isSuccess)
            assertEquals("r_100", savedRecordId)

            // CSV headers
            val csvRes = engine.csvParseHeaders("/tmp/test.csv")
            assertTrue(csvRes.isSuccess)
            assertEquals(listOf("ColA", "ColB"), csvRes.getOrThrow())

            // Close DB
            val closeRes = engine.dbClose("/tmp/test.db")
            assertTrue(closeRes.isSuccess)
        }
    }
}
