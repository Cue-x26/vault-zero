package com.flame26.vaultzero.feature

import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.model.FieldType
import com.flame26.vaultzero.domain.repository.SchemaRepository
import com.flame26.vaultzero.feature.fields.FieldListViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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
class FieldListViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val sampleDatabase = DatabaseDefinition(
        id = "db-1",
        name = "Inventory Database",
        description = "Test DB",
        createdAtEpochMillis = 1000L,
        updatedAtEpochMillis = 1000L
    )

    private val fieldName = FieldDefinition(
        id = "f-name",
        databaseId = "db-1",
        name = "Item Name",
        type = FieldType.TEXT,
        position = 0,
        isRequired = true
    )

    private val fieldSku = FieldDefinition(
        id = "f-sku",
        databaseId = "db-1",
        name = "SKU Code",
        type = FieldType.TEXT,
        position = 1,
        isRequired = false
    )

    private val fieldQty = FieldDefinition(
        id = "f-qty",
        databaseId = "db-1",
        name = "Quantity",
        type = FieldType.INTEGER,
        position = 2,
        isRequired = true
    )

    private lateinit var mockSchemaRepo: TestableSchemaRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockSchemaRepo = TestableSchemaRepository(
            db = sampleDatabase,
            initialFields = listOf(fieldQty, fieldName, fieldSku) // intentionally unsorted to test sort
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(): FieldListViewModel {
        return FieldListViewModel(
            databaseId = "db-1",
            schemaRepository = mockSchemaRepo
        )
    }

    @Test
    fun testInitialLoad_sortsByPosition() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals("Inventory Database", state.database?.name)
        assertEquals(3, state.fields.size)
        // Verified sorted by position: 0 -> Item Name, 1 -> SKU Code, 2 -> Quantity
        assertEquals("f-name", state.fields[0].id)
        assertEquals("f-sku", state.fields[1].id)
        assertEquals("f-qty", state.fields[2].id)
    }

    @Test
    fun testReorderFieldInMemory_updatesListAndPositions() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        // Move "Item Name" (index 0) to index 2
        viewModel.reorderFieldInMemory(0, 2)

        val fields = viewModel.uiState.value.fields
        assertEquals(3, fields.size)
        assertEquals("f-sku", fields[0].id)
        assertEquals(0, fields[0].position)

        assertEquals("f-qty", fields[1].id)
        assertEquals(1, fields[1].position)

        assertEquals("f-name", fields[2].id)
        assertEquals(2, fields[2].position)

        // Verify repository NOT called yet during pure in-memory drag step
        assertTrue(mockSchemaRepo.updatedFieldsCalls.isEmpty())
    }

    @Test
    fun testSaveFieldOrder_persistsReorderedListToRepository() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        // Drag SKU (index 1) to top (index 0)
        viewModel.reorderFieldInMemory(1, 0)
        // Finish drag & drop -> persist
        viewModel.saveFieldOrder()
        advanceUntilIdle()

        val persisted = mockSchemaRepo.updatedFieldsCalls.lastOrNull()
        assertNotNull(persisted)
        assertEquals(3, persisted?.size)
        assertEquals("f-sku", persisted?.get(0)?.id)
        assertEquals(0, persisted?.get(0)?.position)
        assertEquals("f-name", persisted?.get(1)?.id)
        assertEquals(1, persisted?.get(1)?.position)
        assertEquals("f-qty", persisted?.get(2)?.id)
        assertEquals(2, persisted?.get(2)?.position)
    }

    @Test
    fun testMoveField_reordersAndPersistsDirectly() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        // Move Quantity (index 2) to index 0 directly (e.g. from accessibility action)
        viewModel.moveField(2, 0)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("f-qty", state.fields[0].id)
        assertEquals(0, state.fields[0].position)
        assertEquals("f-name", state.fields[1].id)
        assertEquals(1, state.fields[1].position)
        assertEquals("f-sku", state.fields[2].id)
        assertEquals(2, state.fields[2].position)

        val persisted = mockSchemaRepo.updatedFieldsCalls.lastOrNull()
        assertNotNull(persisted)
        assertEquals("f-qty", persisted?.get(0)?.id)
    }

    @Test
    fun testMoveField_outOfBounds_ignored() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        mockSchemaRepo.updatedFieldsCalls.clear()

        viewModel.moveField(-1, 2)
        viewModel.moveField(0, 5)
        viewModel.reorderFieldInMemory(10, 0)
        advanceUntilIdle()

        assertEquals("f-name", viewModel.uiState.value.fields[0].id)
        assertTrue(mockSchemaRepo.updatedFieldsCalls.isEmpty())
    }

    @Test
    fun testMoveField_sameIndex_ignored() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        mockSchemaRepo.updatedFieldsCalls.clear()

        viewModel.moveField(1, 1)
        viewModel.reorderFieldInMemory(0, 0)
        advanceUntilIdle()

        assertTrue(mockSchemaRepo.updatedFieldsCalls.isEmpty())
    }

    @Test
    fun testDeleteField_reindexesContiguousPositions() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        // Delete middle field (SKU Code at position 1)
        viewModel.deleteField(fieldSku)
        advanceUntilIdle()

        val fields = viewModel.uiState.value.fields
        assertEquals(2, fields.size)
        assertEquals("f-name", fields[0].id)
        assertEquals(0, fields[0].position)
        assertEquals("f-qty", fields[1].id)
        assertEquals(1, fields[1].position)

        val lastUpdated = mockSchemaRepo.updatedFieldsCalls.lastOrNull()
        assertNotNull(lastUpdated)
        assertEquals(2, lastUpdated?.size)
        assertEquals(0, lastUpdated?.get(0)?.position)
        assertEquals(1, lastUpdated?.get(1)?.position)
    }

    @Test
    fun testPullToRefreshSuccess() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        assertEquals(3, viewModel.uiState.value.fields.size)
        assertFalse(viewModel.uiState.value.isRefreshing)

        val fieldNotes = FieldDefinition(
            id = "f-notes",
            databaseId = "db-1",
            name = "Notes",
            type = FieldType.TEXT,
            position = 3,
            isRequired = false
        )
        mockSchemaRepo.currentFields.add(fieldNotes)

        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isRefreshing)
        assertFalse(state.isLoading)
        assertEquals(4, state.fields.size)
        assertTrue(state.fields.any { it.id == "f-notes" })
    }

    @Test
    fun testPullToRefreshError() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        mockSchemaRepo.shouldThrowOnGetFields = true
        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isRefreshing)
        assertNotNull(state.errorMessage)
        assertTrue(state.errorMessage!!.contains("Failed to get fields"))
    }

    @Test
    fun testPullToRefreshCancellationException_resetsIsRefreshingAndPropagates() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        mockSchemaRepo.shouldThrowCancellationOnGetFields = true
        val job = viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isRefreshing)
        assertNull(state.errorMessage)
        assertTrue(job.isCancelled)
    }

    @Test
    fun testPullToRefreshJobCancellation_resetsIsRefreshingWhenCancelledMidFlight() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        mockSchemaRepo.onGetFieldsForDatabase = {
            delay(1000)
        }
        val job = viewModel.refresh()
        runCurrent()
        assertTrue(viewModel.uiState.value.isRefreshing)

        job.cancel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isRefreshing)
        assertNull(state.errorMessage)
        assertTrue(job.isCancelled)
    }

    @Test
    fun testPullToRefreshThrowable_resetsIsRefreshingAndSetsError() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        mockSchemaRepo.shouldThrowErrorOnGetFields = true
        val job = viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isRefreshing)
        assertNotNull(state.errorMessage)
        assertTrue(state.errorMessage!!.contains("Native assertion failed"))
    }

    internal class TestableSchemaRepository(
        private val db: DatabaseDefinition,
        initialFields: List<FieldDefinition>
    ) : SchemaRepository {
        val currentFields = initialFields.toMutableList()
        val updatedFieldsCalls = mutableListOf<List<FieldDefinition>>()
        var shouldThrowOnGetFields = false
        var shouldThrowCancellationOnGetFields = false
        var shouldThrowErrorOnGetFields = false
        var onGetFieldsForDatabase: (suspend () -> Unit)? = null

        override suspend fun createDatabase(database: DatabaseDefinition) {}
        override suspend fun updateDatabase(database: DatabaseDefinition) {}
        override suspend fun deleteDatabase(id: String) {}
        override suspend fun getDatabase(id: String): DatabaseDefinition? = if (id == db.id) db else null
        override suspend fun getAllDatabases(): List<DatabaseDefinition> = listOf(db)

        override suspend fun createField(field: FieldDefinition) {
            currentFields.add(field)
        }

        override suspend fun updateField(field: FieldDefinition) {
            val idx = currentFields.indexOfFirst { it.id == field.id }
            if (idx >= 0) currentFields[idx] = field
        }

        override suspend fun updateFields(fields: List<FieldDefinition>) {
            updatedFieldsCalls.add(fields)
            fields.forEach { f ->
                val idx = currentFields.indexOfFirst { it.id == f.id }
                if (idx >= 0) currentFields[idx] = f
            }
        }

        override suspend fun deleteField(id: String) {
            currentFields.removeAll { it.id == id }
        }

        override suspend fun getFieldsForDatabase(databaseId: String): List<FieldDefinition> {
            onGetFieldsForDatabase?.invoke()
            if (shouldThrowCancellationOnGetFields) throw CancellationException("GetFields cancelled")
            if (shouldThrowErrorOnGetFields) throw AssertionError("Native assertion failed")
            if (shouldThrowOnGetFields) throw RuntimeException("Failed to get fields")
            return currentFields.toList()
        }
    }
}
