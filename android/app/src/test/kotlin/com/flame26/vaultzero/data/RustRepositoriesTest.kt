package com.flame26.vaultzero.data

import com.flame26.vaultzero.core.BaseMockVaultCoreBridge
import com.flame26.vaultzero.core.engine.DefaultRustEngine
import com.flame26.vaultzero.core.engine.NativeLibraryLoader
import com.flame26.vaultzero.core.engine.RustEngine
import com.flame26.vaultzero.core.storage.TempStorageService
import com.flame26.vaultzero.data.repository.RustBackupRestoreService
import com.flame26.vaultzero.data.repository.RustRecordRepository
import com.flame26.vaultzero.data.repository.RustSchemaRepository
import com.flame26.vaultzero.domain.repository.SchemaChangeEvent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.model.FieldType
import com.flame26.vaultzero.domain.model.FieldValue
import com.flame26.vaultzero.domain.model.Record
import com.flame26.vaultzero.domain.model.RecordCursor
import com.flame26.vaultzero.domain.service.ExportService
import com.flame26.vaultzero.domain.service.ImportService
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import uniffi.vault_core.CoreDatabaseDefinition
import uniffi.vault_core.CoreFieldDefinition
import uniffi.vault_core.CoreRecord
import uniffi.vault_core.CoreRecordCursor
import uniffi.vault_core.CoreRecordPage

@RunWith(RobolectricTestRunner::class)
class RustRepositoriesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private val testDispatcher = StandardTestDispatcher()
    private val fakeLoader = NativeLibraryLoader { Result.success(Unit) }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    private fun createTestEngine(bridge: BaseMockVaultCoreBridge): RustEngine {
        return DefaultRustEngine(
            loader = fakeLoader,
            bridge = bridge,
            ioDispatcher = testDispatcher
        )
    }

    @Test
    fun testRustSchemaRepositoryCrud() = runTest(testDispatcher) {
        var createDbCalled = false
        var updateDbCalled = false
        var deleteDbCalled = false
        var getDbCalled = false
        var getAllDbsCalled = false
        var createFieldCalled = false
        var updateFieldCount = 0
        var deleteFieldCalled = false
        var getFieldsCalled = false

        val mockBridge = object : BaseMockVaultCoreBridge() {
            override fun dbCreateDatabase(dbPath: String, database: CoreDatabaseDefinition) {
                createDbCalled = true
                assertEquals("db1", database.id)
            }
            override fun dbUpdateDatabase(dbPath: String, database: CoreDatabaseDefinition) {
                updateDbCalled = true
                assertEquals("db1", database.id)
            }
            override fun dbDeleteDatabase(dbPath: String, id: String) {
                deleteDbCalled = true
                assertEquals("db1", id)
            }
            override fun dbGetDatabase(dbPath: String, id: String): CoreDatabaseDefinition {
                getDbCalled = true
                return CoreDatabaseDefinition("db1", "Test DB", "", emptyList(), 100, 200)
            }
            override fun dbGetAllDatabases(dbPath: String): List<CoreDatabaseDefinition> {
                getAllDbsCalled = true
                return listOf(CoreDatabaseDefinition("db1", "Test DB", "", emptyList(), 100, 200))
            }
            override fun dbCreateField(dbPath: String, field: CoreFieldDefinition) {
                createFieldCalled = true
                assertEquals("f1", field.id)
            }
            override fun dbUpdateField(dbPath: String, field: CoreFieldDefinition) {
                updateFieldCount++
            }
            override fun dbUpdateFields(dbPath: String, fields: List<CoreFieldDefinition>) {
                updateFieldCount += fields.size
            }
            override fun dbDeleteField(dbPath: String, id: String): String {
                deleteFieldCalled = true
                assertEquals("f1", id)
                return "db1"
            }
            override fun dbGetFieldsForDatabase(dbPath: String, databaseId: String): List<CoreFieldDefinition> {
                getFieldsCalled = true
                return listOf(
                    CoreFieldDefinition("f1", "db1", "Name", uniffi.vault_core.CoreFieldType.TEXT, 0u, false, emptyList(), 100, 100)
                )
            }
        }

        val engine = createTestEngine(mockBridge)
        val schemaRepo = RustSchemaRepository(engine) { "/fake/path/vault.db" }

        val dbDef = DatabaseDefinition("db1", "Test DB", "", emptyList(), 100, 200)
        schemaRepo.createDatabase(dbDef)
        assertTrue(createDbCalled)

        schemaRepo.updateDatabase(dbDef)
        assertTrue(updateDbCalled)

        val fetched = schemaRepo.getDatabase("db1")
        assertTrue(getDbCalled)
        assertNotNull(fetched)
        assertEquals("Test DB", fetched?.name)

        val all = schemaRepo.getAllDatabases()
        assertTrue(getAllDbsCalled)
        assertEquals(1, all.size)

        val fieldDef = FieldDefinition("f1", "db1", "Name", FieldType.TEXT, 0, false, null, 100, 100)
        schemaRepo.createField(fieldDef)
        assertTrue(createFieldCalled)

        schemaRepo.updateField(fieldDef)
        assertEquals(1, updateFieldCount)

        schemaRepo.updateFields(listOf(fieldDef, fieldDef.copy(id = "f2")))
        assertEquals(3, updateFieldCount)

        val fields = schemaRepo.getFieldsForDatabase("db1")
        assertTrue(getFieldsCalled)
        assertEquals(1, fields.size)

        val events = mutableListOf<SchemaChangeEvent>()
        val collectJob = launch(kotlinx.coroutines.Dispatchers.Unconfined) {
            schemaRepo.schemaChanges.collect { events.add(it) }
        }
        schemaRepo.deleteField("f1")
        assertTrue(deleteFieldCalled)
        assertTrue(events.any { it == SchemaChangeEvent.FieldDeleted(databaseId = "db1", fieldId = "f1") })
        collectJob.cancel()

        schemaRepo.deleteDatabase("db1")
        assertTrue(deleteDbCalled)
    }

    @Test
    fun testRustRecordRepositoryCrudAndPagination() = runTest(testDispatcher) {
        var saveRecordCalled = false
        var batchSavedCount = 0
        var deleteRecordCalled = false
        var getRecordCalled = false
        var pageCallCount = 0

        val mockBridge = object : BaseMockVaultCoreBridge() {
            override fun dbSaveRecord(dbPath: String, record: CoreRecord) {
                saveRecordCalled = true
                assertEquals("rec1", record.id)
            }
            override fun dbSaveRecordsBatch(dbPath: String, records: List<CoreRecord>) {
                batchSavedCount += records.size
            }
            override fun dbDeleteRecord(dbPath: String, id: String) {
                deleteRecordCalled = true
                assertEquals("rec1", id)
            }
            override fun dbGetRecord(dbPath: String, id: String): CoreRecord {
                getRecordCalled = true
                return CoreRecord("rec1", "db1", emptyList(), 100, 200)
            }
            override fun dbGetRecordsPage(
                dbPath: String,
                databaseId: String,
                limit: UInt,
                afterCreatedAt: Long?,
                afterId: String?
            ): CoreRecordPage {
                pageCallCount++
                return if (pageCallCount == 1) {
                    CoreRecordPage(
                        records = listOf(CoreRecord("rec1", "db1", emptyList(), 100, 100)),
                        nextCursor = CoreRecordCursor(100, "rec1"),
                        hasMore = true
                    )
                } else {
                    CoreRecordPage(
                        records = listOf(CoreRecord("rec2", "db1", emptyList(), 200, 200)),
                        nextCursor = null,
                        hasMore = false
                    )
                }
            }
        }

        val engine = createTestEngine(mockBridge)
        val recordRepo = RustRecordRepository(engine) { "/fake/path/vault.db" }

        val record = Record("rec1", "db1", emptyMap(), 100, 200)
        recordRepo.saveRecord(record)
        assertTrue(saveRecordCalled)

        recordRepo.saveRecordsBatch(listOf(record, record.copy(id = "rec2")))
        assertEquals(2, batchSavedCount)

        val fetched = recordRepo.getRecord("rec1")
        assertTrue(getRecordCalled)
        assertNotNull(fetched)
        assertEquals("rec1", fetched?.id)

        // Test keyset pagination through getRecordsForDatabase loop
        val allRecords = recordRepo.getRecordsForDatabase("db1")
        assertEquals(2, pageCallCount)
        assertEquals(2, allRecords.size)
        assertEquals("rec1", allRecords[0].id)
        assertEquals("rec2", allRecords[1].id)

        recordRepo.deleteRecord("rec1")
        assertTrue(deleteRecordCalled)
    }

    @Test
    fun testRustBackupRestoreService() = runTest(testDispatcher) {
        var exportCalled = false
        var restoreCalled = false

        val mockBridge = object : BaseMockVaultCoreBridge() {
            override fun backupExportJson(dbPath: String, appVersion: String): String {
                exportCalled = true
                return """{"version":1,"databases":[],"records":[]}"""
            }
            override fun backupRestoreJson(dbPath: String, jsonContent: String) {
                restoreCalled = true
            }
        }

        val engine = createTestEngine(mockBridge)
        val backupService = RustBackupRestoreService(engine, { "/fake/path/vault.db" }, "0.2.0")

        val json = backupService.exportVault()
        assertTrue(exportCalled)
        assertTrue(json.contains("\"version\":1"))

        backupService.restoreVault(json)
        assertTrue(restoreCalled)
    }

    @Test
    fun testImportAndExportServiceRustDelegation() = runTest(testDispatcher) {
        var csvImportCalled = false
        var excelImportCalled = false
        var csvExportCalled = false
        var excelExportCalled = false

        val mockBridge = object : BaseMockVaultCoreBridge() {
            override fun csvImport(dbPath: String, filePath: String, targetDatabaseName: String): CoreDatabaseDefinition {
                csvImportCalled = true
                return CoreDatabaseDefinition("db_csv", targetDatabaseName, "", emptyList(), 100, 100)
            }
            override fun excelImport(
                dbPath: String,
                filePath: String,
                sheetName: String?,
                targetDatabaseName: String
            ): CoreDatabaseDefinition {
                excelImportCalled = true
                return CoreDatabaseDefinition("db_excel", targetDatabaseName, "", emptyList(), 100, 100)
            }
            override fun csvExport(dbPath: String, databaseId: String, outputFilePath: String): String {
                csvExportCalled = true
                java.io.File(outputFilePath).writeText("header1\nval1")
                return outputFilePath
            }
            override fun excelExport(dbPath: String, databaseId: String, outputFilePath: String): String {
                excelExportCalled = true
                java.io.File(outputFilePath).writeText("PK_FAKE_ZIP")
                return outputFilePath
            }
            override fun dbGetRecordsPage(
                dbPath: String,
                databaseId: String,
                limit: UInt,
                afterCreatedAt: Long?,
                afterId: String?
            ): CoreRecordPage {
                return CoreRecordPage(
                    records = listOf(CoreRecord("rec1", databaseId, emptyList(), 100, 100)),
                    nextCursor = null,
                    hasMore = false
                )
            }
        }

        val engine = createTestEngine(mockBridge)
        val dbPathProvider = { "/fake/path/vault.db" }
        val schemaRepo = RustSchemaRepository(engine, dbPathProvider)
        val recordRepo = RustRecordRepository(engine, dbPathProvider)
        val tempStorageService = TempStorageService(context)

        val importService = ImportService(schemaRepo, recordRepo, engine, dbPathProvider)
        val exportService = ExportService(recordRepo, tempStorageService, engine, dbPathProvider)

        // 1. CSV Import delegation
        val dummyCsv = tempFolder.newFile("test.csv").apply { writeText("Name,Age\nAlice,30") }
        importService.importDatabase("CSV DB", dummyCsv, isExcel = false)
        assertTrue(csvImportCalled)

        // 2. Excel Import delegation
        val dummyXlsx = tempFolder.newFile("test.xlsx").apply { writeText("dummy") }
        importService.importDatabase("Excel DB", dummyXlsx, isExcel = true, sheetName = "Sheet1")
        assertTrue(excelImportCalled)

        // 3. CSV Export delegation
        val dbDef = DatabaseDefinition("db1", "My Database", "", emptyList(), 100, 100)
        val fields = listOf(FieldDefinition("f1", "db1", "Col1", FieldType.TEXT, 0, false, null, 100, 100))
        val exportedCsv = exportService.exportToCsv(dbDef, fields)
        assertTrue(csvExportCalled)
        assertTrue(exportedCsv.exists())

        // 4. Excel Export delegation
        val exportedExcel = exportService.exportToExcel(dbDef, fields)
        assertTrue(excelExportCalled)
        assertTrue(exportedExcel.exists())
    }
}
