package com.flame26.vaultzero.feature

import com.flame26.vaultzero.domain.model.ChoiceConfig
import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.model.FieldType
import com.flame26.vaultzero.domain.model.FieldValue
import com.flame26.vaultzero.domain.model.Record
import com.flame26.vaultzero.domain.model.RecordCursor
import com.flame26.vaultzero.domain.model.RecordPage
import com.flame26.vaultzero.domain.repository.RecordRepository
import com.flame26.vaultzero.domain.repository.SchemaChangeEvent
import com.flame26.vaultzero.domain.repository.SchemaRepository
import com.flame26.vaultzero.feature.records.RecordFormViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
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
class RecordFormViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val reqTextField = FieldDefinition("f-name", "db-1", "Name", FieldType.TEXT, 0, isRequired = true)
    private val optIntField = FieldDefinition("f-age", "db-1", "Age", FieldType.INTEGER, 1, isRequired = false)
    private val optDecField = FieldDefinition("f-rating", "db-1", "Rating", FieldType.DECIMAL, 2, isRequired = false)
    private val optDateField = FieldDefinition("f-date", "db-1", "Date", FieldType.DATE, 3, isRequired = false)
    private val optChoiceField = FieldDefinition(
        "f-tier",
        "db-1",
        "Tier",
        FieldType.CHOICE,
        4,
        isRequired = false,
        configuration = ChoiceConfig(listOf("A", "B"))
    )

    private val fields = listOf(reqTextField, optIntField, optDecField, optDateField, optChoiceField)

    private lateinit var schemaRepo: FakeSchemaRepository
    private lateinit var recordRepo: FakeRecordRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        schemaRepo = FakeSchemaRepository(fields)
        recordRepo = FakeRecordRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testOptionalClearedNumericDateAndChoiceValuesPersistAsNull() = runTest(testDispatcher) {
        val existing = Record(
            id = "rec-1",
            databaseId = "db-1",
            values = mapOf(
                "f-name" to FieldValue.Text("v1", "rec-1", "f-name", "Hero"),
                "f-age" to FieldValue.Integer("v2", "rec-1", "f-age", 25L),
                "f-rating" to FieldValue.Decimal("v3", "rec-1", "f-rating", 4.5),
                "f-date" to FieldValue.DateVal("v4", "rec-1", "f-date", 1700000000000L),
                "f-tier" to FieldValue.Choice("v5", "rec-1", "f-tier", "A")
            )
        )
        recordRepo.records.add(existing)

        val vm = RecordFormViewModel("db-1", "rec-1", schemaRepo, recordRepo)
        advanceUntilIdle()
        assertFalse(vm.isDirty())

        // Clear all optional fields
        vm.onFieldValueChange("f-age", null)
        vm.onFieldValueChange("f-rating", "")
        vm.onFieldValueChange("f-date", null)
        vm.onFieldValueChange("f-tier", "")
        assertTrue(vm.isDirty())

        var succeeded = false
        var errorMsg: String? = null
        vm.saveRecord(onSuccess = { succeeded = true }, onError = { errorMsg = it })
        advanceUntilIdle()

        assertTrue(succeeded)
        assertNull(errorMsg)

        val saved = recordRepo.records.first { it.id == "rec-1" }
        assertTrue(saved.values.containsKey("f-name"))
        assertFalse("Cleared optional integer should be absent", saved.values.containsKey("f-age"))
        assertFalse("Cleared optional decimal should be absent", saved.values.containsKey("f-rating"))
        assertFalse("Cleared optional date should be absent", saved.values.containsKey("f-date"))
        assertFalse("Cleared optional choice should be absent", saved.values.containsKey("f-tier"))
    }

    @Test
    fun testRequiredAndMalformedNumericValidationRejectsSave() = runTest(testDispatcher) {
        val vm = RecordFormViewModel("db-1", null, schemaRepo, recordRepo)
        advanceUntilIdle()

        // Missing required Name
        var err1: String? = null
        vm.saveRecord(onSuccess = {}, onError = { err1 = it })
        advanceUntilIdle()
        assertNotNull(err1)
        assertTrue(err1!!.contains("Field \"Name\" is required"))

        // Provide Name, enter malformed decimal
        vm.onFieldValueChange("f-name", "Valid Name")
        vm.onFieldValueChange("f-rating", "not-a-number")
        var err2: String? = null
        vm.saveRecord(onSuccess = {}, onError = { err2 = it })
        advanceUntilIdle()
        assertNotNull(err2)
        assertTrue(err2!!.contains("Invalid decimal"))
        assertTrue(recordRepo.records.isEmpty())
    }

    @Test
    fun testReactiveFieldDeletionUpdatesFormSchema() = runTest(testDispatcher) {
        val vm = RecordFormViewModel("db-1", null, schemaRepo, recordRepo)
        advanceUntilIdle()
        assertEquals(5, vm.uiState.value.fields.size)

        schemaRepo.emit(SchemaChangeEvent.FieldDeleted(databaseId = "db-1", fieldId = "f-rating"))
        advanceUntilIdle()
        assertEquals(4, vm.uiState.value.fields.size)
        assertFalse(vm.uiState.value.fields.any { it.id == "f-rating" })
    }

    private class FakeSchemaRepository(
        private val fields: List<FieldDefinition>
    ) : SchemaRepository {
        private val _changes = MutableSharedFlow<SchemaChangeEvent>(extraBufferCapacity = 16)
        override val schemaChanges = _changes
        suspend fun emit(e: SchemaChangeEvent) = _changes.emit(e)
        override suspend fun createDatabase(database: DatabaseDefinition) {}
        override suspend fun updateDatabase(database: DatabaseDefinition) {}
        override suspend fun deleteDatabase(id: String) {}
        override suspend fun getDatabase(id: String): DatabaseDefinition? = null
        override suspend fun getAllDatabases(): List<DatabaseDefinition> = emptyList()
        override suspend fun createField(field: FieldDefinition) {}
        override suspend fun updateField(field: FieldDefinition) {}
        override suspend fun updateFields(fields: List<FieldDefinition>) {}
        override suspend fun deleteField(id: String) {}
        override suspend fun getFieldsForDatabase(databaseId: String): List<FieldDefinition> = fields
    }

    private class FakeRecordRepository : RecordRepository {
        val records = mutableListOf<Record>()
        override suspend fun saveRecord(record: Record) {
            records.removeAll { it.id == record.id }
            records.add(record)
        }
        override suspend fun saveRecordsBatch(records: List<Record>) {
            records.forEach { saveRecord(it) }
        }
        override suspend fun deleteRecord(id: String) {
            records.removeAll { it.id == id }
        }
        override suspend fun getRecord(id: String): Record? = records.firstOrNull { it.id == id }
        override suspend fun getRecordsForDatabase(databaseId: String): List<Record> =
            records.filter { it.databaseId == databaseId }
        override suspend fun getRecordsPage(databaseId: String, limit: Int, after: RecordCursor?): RecordPage =
            RecordPage(records, null, false)
    }
}
