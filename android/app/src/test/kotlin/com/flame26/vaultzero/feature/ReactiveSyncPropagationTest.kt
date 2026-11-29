package com.flame26.vaultzero.feature

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.flame26.vaultzero.core.BaseMockVaultCoreBridge
import com.flame26.vaultzero.core.engine.DefaultRustEngine
import com.flame26.vaultzero.core.storage.TempStorageService
import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.model.FieldType
import com.flame26.vaultzero.domain.model.Record
import com.flame26.vaultzero.domain.model.RecordCursor
import com.flame26.vaultzero.domain.model.RecordPage
import com.flame26.vaultzero.domain.model.TextFieldValue
import com.flame26.vaultzero.domain.repository.RecordChangeEvent
import com.flame26.vaultzero.domain.repository.RecordRepository
import com.flame26.vaultzero.domain.repository.SchemaChangeEvent
import com.flame26.vaultzero.domain.repository.SchemaRepository
import com.flame26.vaultzero.domain.service.ExportService
import com.flame26.vaultzero.feature.databases.DatabaseListViewModel
import com.flame26.vaultzero.feature.fields.FieldListViewModel
import com.flame26.vaultzero.feature.records.RecordListViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class ReactiveSyncPropagationTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var tempStorageService: TempStorageService
    private lateinit var schemaRepository: ReactiveFakeSchemaRepository
    private lateinit var recordRepository: ReactiveFakeRecordRepository
    private lateinit var exportService: ExportService

    private val initialDb = DatabaseDefinition(
        id = "db-sync-1",
        name = "Initial Database",
        description = "Initial Description",
        createdAtEpochMillis = 1000L,
        updatedAtEpochMillis = 1000L
    )

    private val field1 = FieldDefinition(
        id = "f-1",
        databaseId = "db-sync-1",
        name = "Title",
        type = FieldType.TEXT,
        position = 0,
        isRequired = true
    )

    private val field2 = FieldDefinition(
        id = "f-2",
        databaseId = "db-sync-1",
        name = "Notes",
        type = FieldType.TEXT,
        position = 1,
        isRequired = false
    )

    private val record1 = Record(
        id = "rec-1",
        databaseId = "db-sync-1",
        values = mapOf(
            "f-1" to TextFieldValue("v-1", "rec-1", "f-1", "Alpha"),
            "f-2" to TextFieldValue("v-2", "rec-1", "f-2", "First notes")
        ),
        createdAtEpochMillis = 2000L,
        updatedAtEpochMillis = 2000L
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        tempStorageService = TempStorageService(context)

        schemaRepository = ReactiveFakeSchemaRepository(
            initialDatabases = mutableListOf(initialDb),
            initialFields = mutableListOf(field1, field2)
        )
        recordRepository = ReactiveFakeRecordRepository(
            initialRecords = mutableListOf(record1)
        )
        val mockEngine = DefaultRustEngine(
            loader = { Result.success(Unit) },
            bridge = BaseMockVaultCoreBridge(),
            ioDispatcher = testDispatcher
        )
        exportService = ExportService(recordRepository, tempStorageService, mockEngine) { "/fake/path/vault.db" }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // 1. Reactive Database CRUD propagation to DatabaseListViewModel
    @Test
    fun testDatabaseCreationPropagatesInRealTime() = runTest(testDispatcher) {
        val databaseVm = DatabaseListViewModel(schemaRepository)
        advanceUntilIdle()

        assertEquals(1, databaseVm.uiState.value.databases.size)
        assertEquals("Initial Database", databaseVm.uiState.value.databases[0].name)

        // Create new database via schema repository
        val newDb = DatabaseDefinition(
            id = "db-sync-2",
            name = "Second Database",
            description = "Second Description",
            createdAtEpochMillis = 3000L,
            updatedAtEpochMillis = 3000L
        )
        schemaRepository.createDatabase(newDb)
        advanceUntilIdle()

        // DatabaseListViewModel must immediately reflect the new database
        val state = databaseVm.uiState.value
        assertEquals(2, state.databases.size)
        assertTrue(state.databases.any { it.id == "db-sync-2" && it.name == "Second Database" })
    }

    @Test
    fun testDatabaseUpdateAndDeletionPropagatesInRealTime() = runTest(testDispatcher) {
        val databaseVm = DatabaseListViewModel(schemaRepository)
        advanceUntilIdle()

        // Update database name
        val updatedDb = initialDb.copy(name = "Updated Title DB")
        schemaRepository.updateDatabase(updatedDb)
        advanceUntilIdle()

        assertEquals("Updated Title DB", databaseVm.uiState.value.databases[0].name)

        // Delete database
        schemaRepository.deleteDatabase(initialDb.id)
        advanceUntilIdle()

        assertTrue(databaseVm.uiState.value.databases.isEmpty())
    }

    // 2. Reactive Field changes propagate to BOTH FieldListViewModel and RecordListViewModel
    @Test
    fun testFieldChangesPropagateToBothFieldListAndRecordListViewModels() = runTest(testDispatcher) {
        val fieldVm = FieldListViewModel("db-sync-1", schemaRepository)
        val recordVm = RecordListViewModel("db-sync-1", schemaRepository, recordRepository, exportService, testDispatcher, testDispatcher)
        advanceUntilIdle()

        assertEquals(2, fieldVm.uiState.value.fields.size)
        assertEquals(2, recordVm.uiState.value.fields.size)

        // Create a new field
        val newField = FieldDefinition(
            id = "f-3",
            databaseId = "db-sync-1",
            name = "Priority",
            type = FieldType.TEXT,
            position = 2,
            isRequired = false
        )
        schemaRepository.createField(newField)
        advanceUntilIdle()

        // Both ViewModels must receive the created field
        assertEquals(3, fieldVm.uiState.value.fields.size)
        assertEquals("Priority", fieldVm.uiState.value.fields[2].name)

        assertEquals(3, recordVm.uiState.value.fields.size)
        assertEquals("Priority", recordVm.uiState.value.fields[2].name)

        // Update a field
        val updatedField = newField.copy(name = "Urgency")
        schemaRepository.updateField(updatedField)
        advanceUntilIdle()

        assertEquals("Urgency", fieldVm.uiState.value.fields[2].name)
        assertEquals("Urgency", recordVm.uiState.value.fields[2].name)

        // Reorder fields
        val reordered = listOf(
            field2.copy(position = 0),
            field1.copy(position = 1),
            updatedField.copy(position = 2)
        )
        schemaRepository.updateFields(reordered)
        advanceUntilIdle()

        assertEquals("Notes", fieldVm.uiState.value.fields[0].name)
        assertEquals("Title", fieldVm.uiState.value.fields[1].name)
        assertEquals("Notes", recordVm.uiState.value.fields[0].name)
        assertEquals("Title", recordVm.uiState.value.fields[1].name)

        // Delete a field
        schemaRepository.deleteField("f-2")
        advanceUntilIdle()

        assertEquals(2, fieldVm.uiState.value.fields.size)
        assertFalse(fieldVm.uiState.value.fields.any { it.id == "f-2" })

        assertEquals(2, recordVm.uiState.value.fields.size)
        assertFalse(recordVm.uiState.value.fields.any { it.id == "f-2" })
        // Value for deleted field should also be purged from record in memory
        val rec = recordVm.uiState.value.records.first { it.id == "rec-1" }
        assertNull(rec.values["f-2"])
    }

    // 3. Reactive Record CRUD propagation to RecordListViewModel
    @Test
    fun testRecordSaveAndEditPropagateInRealTime() = runTest(testDispatcher) {
        val recordVm = RecordListViewModel("db-sync-1", schemaRepository, recordRepository, exportService, testDispatcher, testDispatcher)
        advanceUntilIdle()

        assertEquals(1, recordVm.uiState.value.records.size)

        // Add a new record
        val newRecord = Record(
            id = "rec-2",
            databaseId = "db-sync-1",
            values = mapOf("f-1" to TextFieldValue("v-3", "rec-2", "f-1", "Beta")),
            createdAtEpochMillis = 3000L,
            updatedAtEpochMillis = 3000L
        )
        recordRepository.saveRecord(newRecord)
        advanceUntilIdle()

        // Must display in records and filteredRecords
        assertEquals(2, recordVm.uiState.value.records.size)
        assertEquals(2, recordVm.uiState.value.filteredRecords.size)
        assertEquals("rec-2", recordVm.uiState.value.filteredRecords[0].id)

        // Edit existing record
        val editedRecord = newRecord.copy(
            values = mapOf("f-1" to TextFieldValue("v-3", "rec-2", "f-1", "Beta Updated")),
            updatedAtEpochMillis = 4000L
        )
        recordRepository.saveRecord(editedRecord)
        advanceUntilIdle()

        assertEquals(2, recordVm.uiState.value.records.size)
        val rec2 = recordVm.uiState.value.records.first { it.id == "rec-2" }
        assertEquals("Beta Updated", rec2.values["f-1"]?.rawValue)

        // Delete record
        recordRepository.deleteRecord("rec-2")
        advanceUntilIdle()

        assertEquals(1, recordVm.uiState.value.records.size)
        assertFalse(recordVm.uiState.value.records.any { it.id == "rec-2" })
    }

    // Fake Reactive Repositories for Test Isolation
    private class ReactiveFakeSchemaRepository(
        private val initialDatabases: MutableList<DatabaseDefinition> = mutableListOf(),
        private val initialFields: MutableList<FieldDefinition> = mutableListOf()
    ) : SchemaRepository {

        private val _schemaChanges = MutableSharedFlow<SchemaChangeEvent>(extraBufferCapacity = 64)
        override val schemaChanges: Flow<SchemaChangeEvent> = _schemaChanges.asSharedFlow()

        override fun notifyChange(event: SchemaChangeEvent) {
            _schemaChanges.tryEmit(event)
        }

        override suspend fun createDatabase(database: DatabaseDefinition) {
            initialDatabases.add(database)
            _schemaChanges.tryEmit(SchemaChangeEvent.DatabaseCreated(database))
        }

        override suspend fun updateDatabase(database: DatabaseDefinition) {
            val idx = initialDatabases.indexOfFirst { it.id == database.id }
            if (idx >= 0) initialDatabases[idx] = database
            _schemaChanges.tryEmit(SchemaChangeEvent.DatabaseUpdated(database))
        }

        override suspend fun deleteDatabase(id: String) {
            initialDatabases.removeAll { it.id == id }
            _schemaChanges.tryEmit(SchemaChangeEvent.DatabaseDeleted(id))
        }

        override suspend fun getDatabase(id: String): DatabaseDefinition? =
            initialDatabases.find { it.id == id }

        override suspend fun getAllDatabases(): List<DatabaseDefinition> =
            initialDatabases.toList()

        override suspend fun createField(field: FieldDefinition) {
            initialFields.add(field)
            _schemaChanges.tryEmit(SchemaChangeEvent.FieldCreated(field))
        }

        override suspend fun updateField(field: FieldDefinition) {
            val idx = initialFields.indexOfFirst { it.id == field.id }
            if (idx >= 0) initialFields[idx] = field
            _schemaChanges.tryEmit(SchemaChangeEvent.FieldUpdated(field))
        }

        override suspend fun updateFields(fields: List<FieldDefinition>) {
            for (f in fields) {
                val idx = initialFields.indexOfFirst { it.id == f.id }
                if (idx >= 0) initialFields[idx] = f
            }
            val dbId = fields.firstOrNull()?.databaseId ?: ""
            _schemaChanges.tryEmit(SchemaChangeEvent.FieldsUpdated(dbId, fields))
        }

        override suspend fun deleteField(id: String) {
            val field = initialFields.find { it.id == id }
            val dbId = field?.databaseId ?: ""
            initialFields.removeAll { it.id == id }
            _schemaChanges.tryEmit(SchemaChangeEvent.FieldDeleted(databaseId = dbId, fieldId = id))
        }

        override suspend fun getFieldsForDatabase(databaseId: String): List<FieldDefinition> =
            initialFields.filter { it.databaseId == databaseId }.sortedBy { it.position }
    }

    private class ReactiveFakeRecordRepository(
        private val initialRecords: MutableList<Record> = mutableListOf()
    ) : RecordRepository {

        private val _recordChanges = MutableSharedFlow<RecordChangeEvent>(extraBufferCapacity = 64)
        override val recordChanges: Flow<RecordChangeEvent> = _recordChanges.asSharedFlow()

        override fun notifyChange(event: RecordChangeEvent) {
            _recordChanges.tryEmit(event)
        }

        override suspend fun saveRecord(record: Record) {
            val idx = initialRecords.indexOfFirst { it.id == record.id }
            if (idx >= 0) {
                initialRecords[idx] = record
            } else {
                initialRecords.add(record)
            }
            _recordChanges.tryEmit(RecordChangeEvent.RecordSaved(record))
        }

        override suspend fun saveRecordsBatch(records: List<Record>) {
            records.forEach { saveRecord(it) }
        }

        override suspend fun deleteRecord(id: String) {
            initialRecords.removeAll { it.id == id }
            _recordChanges.tryEmit(RecordChangeEvent.RecordDeleted(recordId = id))
        }

        override suspend fun getRecord(id: String): Record? =
            initialRecords.find { it.id == id }

        override suspend fun getRecordsForDatabase(databaseId: String): List<Record> =
            initialRecords.filter { it.databaseId == databaseId }

        override suspend fun getRecordsPage(
            databaseId: String,
            limit: Int,
            after: RecordCursor?
        ): RecordPage = RecordPage(
            records = initialRecords.filter { it.databaseId == databaseId }.take(limit),
            nextCursor = null,
            hasMore = false
        )
    }
}
