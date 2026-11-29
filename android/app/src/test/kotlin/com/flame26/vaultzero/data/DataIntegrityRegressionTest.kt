package com.flame26.vaultzero.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.flame26.vaultzero.core.engine.DefaultRustEngine
import com.flame26.vaultzero.core.engine.SystemNativeLibraryLoader
import com.flame26.vaultzero.core.storage.TempStorageService
import com.flame26.vaultzero.data.repository.RustBackupRestoreService
import com.flame26.vaultzero.data.repository.RustRecordRepository
import com.flame26.vaultzero.data.repository.RustSchemaRepository
import com.flame26.vaultzero.domain.model.ChoiceConfig
import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.model.FieldType
import com.flame26.vaultzero.domain.model.FieldValue
import com.flame26.vaultzero.domain.model.Record
import com.flame26.vaultzero.domain.model.VaultBackup
import com.flame26.vaultzero.domain.repository.SchemaChangeEvent
import com.flame26.vaultzero.domain.service.ExportService
import com.flame26.vaultzero.feature.records.RecordListViewModel
import com.flame26.vaultzero.feature.records.RecordSortOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class DataIntegrityRegressionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var dbFile: File
    private lateinit var rustEngine: DefaultRustEngine
    private lateinit var schemaRepo: RustSchemaRepository
    private lateinit var recordRepo: RustRecordRepository
    private lateinit var backupService: RustBackupRestoreService

    @Before
    fun setup() {
        runBlocking {
            context = ApplicationProvider.getApplicationContext()
            dbFile = tempFolder.newFile("integrity_test.db")
            rustEngine = DefaultRustEngine(loader = SystemNativeLibraryLoader())
            assertTrue("Native vault_core library must be loaded", rustEngine.isLoaded)
            rustEngine.dbInit(dbFile.absolutePath).getOrThrow()

            val dbPathProvider = { dbFile.absolutePath }
            schemaRepo = RustSchemaRepository(rustEngine, dbPathProvider)
            recordRepo = RustRecordRepository(rustEngine, dbPathProvider)
            backupService = RustBackupRestoreService(
                rustEngine = rustEngine,
                dbPathProvider = dbPathProvider,
                appVersion = "1.1.0",
                schemaRepository = schemaRepo,
                recordRepository = recordRepo
            )
        }
    }

    @After
    fun tearDown() {
        runBlocking {
            rustEngine.dbClose(dbFile.absolutePath)
        }
    }

    @Test
    fun testCrossDatabaseRecordUpdateRejected() = runBlocking {
        val db1Id = UUID.randomUUID().toString()
        val db2Id = UUID.randomUUID().toString()

        val f1 = FieldDefinition(UUID.randomUUID().toString(), db1Id, "Title1", FieldType.TEXT, 0)
        val f2 = FieldDefinition(UUID.randomUUID().toString(), db2Id, "Title2", FieldType.TEXT, 0)

        schemaRepo.createDatabase(DatabaseDefinition(id = db1Id, name = "DB One", fields = listOf(f1)))
        schemaRepo.createDatabase(DatabaseDefinition(id = db2Id, name = "DB Two", fields = listOf(f2)))

        val recordId = UUID.randomUUID().toString()
        val originalRecord = Record(
            id = recordId,
            databaseId = db1Id,
            values = mapOf(f1.id to FieldValue.Text(UUID.randomUUID().toString(), recordId, f1.id, "Original 1"))
        )
        recordRepo.saveRecord(originalRecord)

        val maliciousRecord = Record(
            id = recordId,
            databaseId = db2Id,
            values = mapOf(f2.id to FieldValue.Text(UUID.randomUUID().toString(), recordId, f2.id, "Hijacked"))
        )

        try {
            recordRepo.saveRecord(maliciousRecord)
            fail("Expected IllegalStateException for cross-database record update")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains(db1Id))
        }

        val retrieved = recordRepo.getRecord(recordId)
        assertNotNull(retrieved)
        assertEquals(db1Id, retrieved!!.databaseId)
        assertEquals("Original 1", (retrieved.values[f1.id] as FieldValue.Text).textValue)
    }

    @Test
    fun testCrossDatabaseBatchUpdateRejectedAtomically() = runBlocking {
        val db1Id = UUID.randomUUID().toString()
        val db2Id = UUID.randomUUID().toString()

        val f1 = FieldDefinition(UUID.randomUUID().toString(), db1Id, "Field1", FieldType.TEXT, 0)
        val f2 = FieldDefinition(UUID.randomUUID().toString(), db2Id, "Field2", FieldType.TEXT, 0)

        schemaRepo.createDatabase(DatabaseDefinition(id = db1Id, name = "DB One", fields = listOf(f1)))
        schemaRepo.createDatabase(DatabaseDefinition(id = db2Id, name = "DB Two", fields = listOf(f2)))

        val recordId = UUID.randomUUID().toString()
        recordRepo.saveRecord(
            Record(
                id = recordId,
                databaseId = db1Id,
                values = mapOf(f1.id to FieldValue.Text(UUID.randomUUID().toString(), recordId, f1.id, "Original 1"))
            )
        )

        val extraValidRecordId = UUID.randomUUID().toString()
        val batchRecords = listOf(
            Record(
                id = extraValidRecordId,
                databaseId = db1Id,
                values = mapOf(f1.id to FieldValue.Text(UUID.randomUUID().toString(), extraValidRecordId, f1.id, "New Item"))
            ),
            Record(
                id = recordId,
                databaseId = db2Id,
                values = mapOf(f2.id to FieldValue.Text(UUID.randomUUID().toString(), recordId, f2.id, "Batch Hijack"))
            )
        )

        try {
            recordRepo.saveRecordsBatch(batchRecords)
            fail("Expected failure on cross-database batch update")
        } catch (_: IllegalStateException) {
        }

        // Verify entire batch rolled back (neither extraValidRecordId inserted nor recordId hijacked)
        val allInDb1 = recordRepo.getRecordsForDatabase(db1Id)
        assertEquals(1, allInDb1.size)
        assertEquals(recordId, allInDb1[0].id)
    }

    @Test
    fun testAtomicFieldReorderAndFieldDeletionDatabaseIdPropagation() = runBlocking {
        val dbId = UUID.randomUUID().toString()
        val f1 = FieldDefinition("f-1", dbId, "First", FieldType.TEXT, position = 0)
        val f2 = FieldDefinition("f-2", dbId, "Second", FieldType.TEXT, position = 1)
        schemaRepo.createDatabase(DatabaseDefinition(id = dbId, name = "Schema Test", fields = listOf(f1, f2)))

        // Swap positions atomically
        schemaRepo.updateFields(listOf(f2.copy(position = 0), f1.copy(position = 1)))
        val reordered = schemaRepo.getFieldsForDatabase(dbId)
        assertEquals(listOf("f-2", "f-1"), reordered.map { it.id })

        // Attempt transactional reorder including a non-existent field ID: first update must roll back!
        try {
            schemaRepo.updateFields(
                listOf(
                    f1.copy(position = 0, name = "Should Roll Back"),
                    FieldDefinition("non-existent", dbId, "Ghost", FieldType.TEXT, position = 2)
                )
            )
            fail("Expected error when updating non-existent field")
        } catch (_: IllegalStateException) {
        }

        val afterFailedReorder = schemaRepo.getFieldsForDatabase(dbId)
        assertEquals(listOf("f-2", "f-1"), afterFailedReorder.map { it.id })
        assertEquals("First", afterFailedReorder.first { it.id == "f-1" }.name)

        // Delete field and verify SchemaChangeEvent.FieldDeleted carries owning databaseId
        val events = mutableListOf<SchemaChangeEvent>()
        val collectJob = launch(Dispatchers.Unconfined) {
            schemaRepo.schemaChanges.collect { events.add(it) }
        }
        schemaRepo.deleteField("f-2")
        collectJob.cancel()

        assertTrue(events.any { it == SchemaChangeEvent.FieldDeleted(databaseId = dbId, fieldId = "f-2") })
        assertEquals(listOf("f-1"), schemaRepo.getFieldsForDatabase(dbId).map { it.id })
    }

    @Test
    fun testBackupValidationVersionBoundsAndInvalidTypes() {
        val invalidVersionJson0 = """
            {
                "backupFormatVersion": 0,
                "exportDate": "2026-10-12T00:00:00.000Z",
                "databases": [],
                "fields": [],
                "records": []
            }
        """.trimIndent()

        try {
            VaultBackup.fromJson(invalidVersionJson0)
            fail("Expected exception for backupFormatVersion < 1")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Unsupported backup version"))
        }

        val futureVersionJson = """
            {
                "backupFormatVersion": 999,
                "exportDate": "2026-10-12T00:00:00.000Z",
                "databases": [],
                "fields": [],
                "records": []
            }
        """.trimIndent()

        try {
            VaultBackup.fromJson(futureVersionJson)
            fail("Expected exception for backupFormatVersion > current")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Unsupported backup version"))
        }

        val invalidDateValueJson = """
            {
                "backupFormatVersion": 1,
                "exportDate": "2026-10-12T00:00:00.000Z",
                "databases": [{"id": "db1", "name": "DB 1", "createdAt": "2026-10-12T00:00:00.000Z", "updatedAt": "2026-10-12T00:00:00.000Z"}],
                "fields": [{"id": "f1", "databaseId": "db1", "name": "When", "type": "date", "position": 0, "createdAt": "2026-10-12T00:00:00.000Z", "updatedAt": "2026-10-12T00:00:00.000Z"}],
                "records": [{
                    "id": "r1",
                    "databaseId": "db1",
                    "createdAt": "2026-10-12T00:00:00.000Z",
                    "updatedAt": "2026-10-12T00:00:00.000Z",
                    "values": {
                        "f1": {"id": "v1", "recordId": "r1", "fieldId": "f1", "type": "date", "value": "not-a-date"}
                    }
                }]
            }
        """.trimIndent()

        try {
            VaultBackup.fromJson(invalidDateValueJson)
            fail("Expected rejection of invalid date value")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Invalid timestamp"))
        }
    }

    @Test
    fun testKotlinAndRustRejectMissingCreatedAtOrUpdatedAtConsistently() = runBlocking {
        val missingTimestampsJson = """
            {
                "backupFormatVersion": 1,
                "appVersion": "1.1.0",
                "exportDate": "2026-10-12T00:00:00.000Z",
                "databases": [{"id": "db1", "name": "DB 1"}],
                "fields": [],
                "records": []
            }
        """.trimIndent()

        var kotlinRejected = false
        try {
            VaultBackup.fromJson(missingTimestampsJson)
        } catch (e: IllegalArgumentException) {
            kotlinRejected = e.message?.contains("timestamp", ignoreCase = true) == true
        }
        assertTrue("Kotlin VaultBackup.fromJson must reject missing createdAt", kotlinRejected)

        val rustRes = rustEngine.backupValidateJson(missingTimestampsJson)
        assertTrue("Rust backupValidateJson must reject missing createdAt", rustRes.isFailure)
    }

    @Test
    fun testUnifiedRustBackupValidationRejectsCorruptPayloadsAndPreservesExistingData() = runBlocking {
        val dbId = UUID.randomUUID().toString()
        val fId = UUID.randomUUID().toString()
        schemaRepo.createDatabase(
            DatabaseDefinition(
                id = dbId,
                name = "Existing DB",
                fields = listOf(FieldDefinition(id = fId, databaseId = dbId, name = "F1", type = FieldType.TEXT, position = 0))
            )
        )
        val recId = UUID.randomUUID().toString()
        recordRepo.saveRecord(
            Record(
                id = recId,
                databaseId = dbId,
                values = mapOf(fId to FieldValue.Text(UUID.randomUUID().toString(), recId, fId, "Keep Me Safe"))
            )
        )

        val validBackupJson = backupService.exportVault()
        val summary = backupService.validateBackupSummary(validBackupJson)
        assertEquals(1, summary.databaseCount)
        assertEquals(1, summary.fieldCount)
        assertEquals(1, summary.recordCount)
        assertEquals("1.1.0", summary.appVersion)

        // Inject invalid backup referencing missing field (validation & restore must both fail atomically)
        val brokenRestoreJson = """
            {
                "backupFormatVersion": 1,
                "appVersion": "1.1.0",
                "exportDate": "2026-10-12T00:00:00.000Z",
                "databases": [{"id": "new_db", "name": "New DB", "createdAt": "2026-10-12T00:00:00.000Z", "updatedAt": "2026-10-12T00:00:00.000Z"}],
                "fields": [],
                "records": [
                    {
                        "id": "new_rec",
                        "databaseId": "new_db",
                        "createdAt": "2026-10-12T00:00:00.000Z",
                        "updatedAt": "2026-10-12T00:00:00.000Z",
                        "values": {
                            "missing_field": {
                                "id": "val1",
                                "recordId": "new_rec",
                                "fieldId": "missing_field",
                                "type": "text",
                                "value": "orphaned"
                            }
                        }
                    }
                ]
            }
        """.trimIndent()

        try {
            backupService.validateBackupSummary(brokenRestoreJson)
            fail("Expected Rust backup validation to fail")
        } catch (_: IllegalStateException) {
        }

        try {
            backupService.restoreVault(brokenRestoreJson)
            fail("Expected restore failure on broken backup")
        } catch (_: IllegalStateException) {
        }

        // Verify original data remained 100% intact
        val dbs = schemaRepo.getAllDatabases()
        assertEquals(1, dbs.size)
        assertEquals("Existing DB", dbs[0].name)

        val rec = recordRepo.getRecord(recId)
        assertNotNull(rec)
        assertEquals("Keep Me Safe", (rec!!.values[fId] as FieldValue.Text).textValue)
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun testRealRustKeysetPaginationWith260RecordsAndDuplicateTimestamps() {
        val testDispatcher = StandardTestDispatcher()
        Dispatchers.setMain(testDispatcher)
        try {
            runTest(testDispatcher) {
                val realEngine = DefaultRustEngine(loader = SystemNativeLibraryLoader(), ioDispatcher = testDispatcher)
                val pagDb = tempFolder.newFile("pag_260_real.db")
                realEngine.dbInit(pagDb.absolutePath).getOrThrow()
                val dbPathProvider = { pagDb.absolutePath }
                val sRepo = RustSchemaRepository(realEngine, dbPathProvider)
                val rRepo = RustRecordRepository(realEngine, dbPathProvider)
                val expService = ExportService(rRepo, TempStorageService(context), realEngine, dbPathProvider)

                val fName = FieldDefinition("f-name", "db-260", "Name", FieldType.TEXT, 0)
                sRepo.createDatabase(DatabaseDefinition("db-260", "Large DB", fields = listOf(fName)))

                val batch = (0 until 260).map { i ->
                    val ts = when {
                        i < 20 -> 90_000L // 20 duplicate newest timestamps
                        i < 40 -> 50_000L // 20 duplicate middle timestamps
                        else -> 1_000L + i * 100L
                    }
                    val recId = "rec-${i.toString().padStart(3, '0')}"
                    Record(
                        id = recId,
                        databaseId = "db-260",
                        values = mapOf(fName.id to FieldValue.Text("v-$i", recId, fName.id, "Entry $i")),
                        createdAtEpochMillis = ts,
                        updatedAtEpochMillis = ts
                    )
                }
                rRepo.saveRecordsBatch(batch)

                val vm = RecordListViewModel(
                    databaseId = "db-260",
                    schemaRepository = sRepo,
                    recordRepository = rRepo,
                    exportService = expService,
                    defaultDispatcher = testDispatcher,
                    ioDispatcher = testDispatcher
                )
                advanceUntilIdle()

                // Page 1 must contain the 200 newest records (including all 20 at 90_000L at the very top)
                val page1 = vm.uiState.value
                assertEquals(200, page1.records.size)
                assertTrue(page1.hasMore)
                assertEquals(20, page1.filteredRecords.take(20).count { it.createdAtEpochMillis == 90_000L })

                // Load remaining 60 records
                vm.loadMore()
                advanceUntilIdle()

                val allLoaded = vm.uiState.value
                assertEquals(260, allLoaded.records.size)
                assertEquals(260, allLoaded.records.map { it.id }.toSet().size)
                assertTrue(!allLoaded.hasMore)

                // Verify search & sort orders work cleanly on paginated results
                vm.setSearchQuery("Entry 0")
                advanceUntilIdle()
                assertTrue(vm.uiState.value.filteredRecords.isNotEmpty())

                vm.setSearchQuery("")
                vm.setSortOrder(RecordSortOrder.OldestFirst)
                advanceUntilIdle()
                assertEquals(1_000L + 40 * 100L, vm.uiState.value.filteredRecords.first().createdAtEpochMillis)

                realEngine.dbClose(pagDb.absolutePath)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun testRealRustBackupRoundTripPreservesOptionalNullsAndChoiceConfig() = runBlocking {
        val dbId = "db-roundtrip"
        val fText = FieldDefinition("f-t", dbId, "Title", FieldType.TEXT, 0, isRequired = true)
        val fOptInt = FieldDefinition("f-i", dbId, "OptionalInt", FieldType.INTEGER, 1, isRequired = false)
        val fChoice = FieldDefinition(
            "f-c",
            dbId,
            "Rarity",
            FieldType.CHOICE,
            2,
            isRequired = false,
            configuration = ChoiceConfig(listOf("Common", "Rare"))
        )
        schemaRepo.createDatabase(DatabaseDefinition(dbId, "RoundTrip DB", fields = listOf(fText, fOptInt, fChoice)))

        recordRepo.saveRecord(
            Record(
                id = "rec-r1",
                databaseId = dbId,
                values = mapOf(
                    fText.id to FieldValue.Text("vt", "rec-r1", fText.id, "Sword"),
                    fChoice.id to FieldValue.Choice("vc", "rec-r1", fChoice.id, "Rare")
                )
            )
        )

        val json1 = backupService.exportVault()
        val parsed = VaultBackup.fromJson(json1)
        assertEquals(1, parsed.records.size)
        assertTrue(!parsed.records[0].values.containsKey(fOptInt.id))

        backupService.restoreVault(json1)
        val json2 = backupService.exportVault()
        val reparsed = VaultBackup.fromJson(json2)
        assertEquals(1, reparsed.databases.size)
        assertEquals(3, reparsed.fields.size)
        assertEquals(listOf("Common", "Rare"), (reparsed.fields.first { it.id == fChoice.id }.configuration as ChoiceConfig).options)
        assertEquals(1, reparsed.records.size)
        assertTrue(!reparsed.records[0].values.containsKey(fOptInt.id))
        assertEquals("Rare", (reparsed.records[0].values[fChoice.id] as FieldValue.Choice).choiceValue)
    }
}
