package com.flame26.vaultzero.feature

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.MonotonicFrameClock
import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.model.FieldType
import com.flame26.vaultzero.domain.repository.SchemaChangeEvent
import com.flame26.vaultzero.domain.repository.SchemaRepository
import com.flame26.vaultzero.feature.fields.DragDropState
import com.flame26.vaultzero.feature.fields.FieldListViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class DragDropPerformanceTest {

    private val testDispatcher = StandardTestDispatcher()

    private val testFrameClock = object : MonotonicFrameClock {
        private var time = 1_000_000_000L
        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
            time += 16_000_000L
            return onFrame(time)
        }
    }

    private val sampleDatabase = DatabaseDefinition(
        id = "db-test",
        name = "Performance DB",
        description = "Test DB",
        createdAtEpochMillis = 1000L,
        updatedAtEpochMillis = 1000L
    )

    private val field1 = FieldDefinition(
        id = "field-1",
        databaseId = "db-test",
        name = "First Field",
        type = FieldType.TEXT,
        position = 0,
        isRequired = true
    )

    private val field2 = FieldDefinition(
        id = "field-2",
        databaseId = "db-test",
        name = "Second Field",
        type = FieldType.INTEGER,
        position = 1,
        isRequired = false
    )

    private val field3 = FieldDefinition(
        id = "field-3",
        databaseId = "db-test",
        name = "Third Field",
        type = FieldType.DECIMAL,
        position = 2,
        isRequired = false
    )

    private lateinit var mockSchemaRepo: DragDropFakeSchemaRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockSchemaRepo = DragDropFakeSchemaRepository(
            db = sampleDatabase,
            initialFields = listOf(field1, field2, field3)
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testDragLifecycle_onDragEndTriggersPersistenceExactlyOnce() = runTest(testDispatcher) {
        var finishCalls = 0
        val moves = mutableListOf<Pair<Int, Int>>()

        val lazyListState = LazyListState(0, 0)
        val dragDropState = DragDropState(
            lazyListState = lazyListState,
            scope = this + testFrameClock,
            onMoveItem = { from, to -> moves.add(from to to) },
            onDragFinished = { finishCalls++ }
        )

        assertFalse(dragDropState.isDragging)
        assertNull(dragDropState.draggingItemKey)

        // 1. Drag starts
        dragDropState.onDragStart("field-1", 0)
        assertTrue(dragDropState.isDragging)
        assertEquals("field-1", dragDropState.draggingItemKey)
        assertEquals(0, dragDropState.draggingItemIndex)
        assertEquals(0f, dragDropState.draggedDistance)
        assertEquals(0, finishCalls)

        // 2. Drag finger moves
        dragDropState.onDrag(25f)
        dragDropState.onDrag(35f)
        assertEquals(60f, dragDropState.draggedDistance)
        assertEquals(0, finishCalls) // Zero persistence during drag

        // 3. Finger release
        dragDropState.onDragEnd()
        assertEquals(1, finishCalls) // Exactly ONE write-through persistence on finger release!

        // Let spring settle complete
        advanceUntilIdle()

        // Verify state is clean and no duplicate finish calls occurred
        assertEquals(1, finishCalls)
        assertFalse(dragDropState.isDragging)
        assertNull(dragDropState.draggingItemKey)
        assertNull(dragDropState.draggingItemIndex)
        assertEquals(0f, dragDropState.draggedDistance)
    }

    @Test
    fun testDragCancel_triggersPersistenceExactlyOnceIfDragged() = runTest(testDispatcher) {
        var finishCalls = 0
        val lazyListState = LazyListState(0, 0)
        val dragDropState = DragDropState(
            lazyListState = lazyListState,
            scope = this + testFrameClock,
            onMoveItem = { _, _ -> },
            onDragFinished = { finishCalls++ }
        )

        dragDropState.onDragStart("field-2", 1)
        dragDropState.onDrag(15f)
        assertEquals(0, finishCalls)

        dragDropState.onDragCancel()
        assertEquals(1, finishCalls)

        // Subsequent cancel or end during settling should not trigger duplicate finish
        dragDropState.onDragCancel()
        dragDropState.onDragEnd()
        assertEquals(1, finishCalls)

        advanceUntilIdle()
        assertEquals(1, finishCalls)
    }

    @Test
    fun testViewModel_dragReorderingIsInMemoryUntilFingerRelease() = runTest(testDispatcher) {
        val viewModel = FieldListViewModel(
            databaseId = "db-test",
            schemaRepository = mockSchemaRepo
        )
        advanceUntilIdle()

        var finishCalls = 0
        val lazyListState = LazyListState(0, 0)
        val dragDropState = DragDropState(
            lazyListState = lazyListState,
            scope = this + testFrameClock,
            onMoveItem = { from, to -> viewModel.reorderFieldInMemory(from, to) },
            onDragFinished = {
                finishCalls++
                viewModel.saveFieldOrder()
            }
        )

        // Start dragging field 0 ("field-1")
        dragDropState.onDragStart("field-1", 0)

        // Simulate item swaps during movement
        viewModel.reorderFieldInMemory(0, 1) // 0 -> 1
        assertEquals("field-2", viewModel.uiState.value.fields[0].id)
        assertEquals("field-1", viewModel.uiState.value.fields[1].id)
        // Verify repository NOT called during in-memory swap!
        assertTrue(mockSchemaRepo.updatedFieldsCalls.isEmpty())

        viewModel.reorderFieldInMemory(1, 2) // 1 -> 2
        assertEquals("field-2", viewModel.uiState.value.fields[0].id)
        assertEquals("field-3", viewModel.uiState.value.fields[1].id)
        assertEquals("field-1", viewModel.uiState.value.fields[2].id)
        assertTrue(mockSchemaRepo.updatedFieldsCalls.isEmpty())

        // Finger release triggers onDragFinished -> single write-through
        dragDropState.onDragEnd()
        advanceUntilIdle()

        assertEquals(1, finishCalls)
        assertEquals(1, mockSchemaRepo.updatedFieldsCalls.size)
        val saved = mockSchemaRepo.updatedFieldsCalls.first()
        assertEquals("field-2", saved[0].id)
        assertEquals(0, saved[0].position)
        assertEquals("field-3", saved[1].id)
        assertEquals(1, saved[1].position)
        assertEquals("field-1", saved[2].id)
        assertEquals(2, saved[2].position)
    }

    @Test
    fun testZeroDistanceDrag_cleansUpImmediatelyWithoutSettleLoop() = runTest(testDispatcher) {
        var finishCalls = 0
        val lazyListState = LazyListState(0, 0)
        val dragDropState = DragDropState(
            lazyListState = lazyListState,
            scope = this + testFrameClock,
            onMoveItem = { _, _ -> },
            onDragFinished = { finishCalls++ }
        )

        dragDropState.onDragStart("field-1", 0)
        assertEquals(0f, dragDropState.draggedDistance)

        // Tap/release with no distance
        dragDropState.onDragEnd()
        assertEquals(1, finishCalls)
        assertFalse(dragDropState.isDragging)
        assertFalse(dragDropState.isSettling)
        assertNull(dragDropState.draggingItemKey)
    }

    private class DragDropFakeSchemaRepository(
        private val db: DatabaseDefinition,
        initialFields: List<FieldDefinition>
    ) : SchemaRepository {
        val currentFields = initialFields.toMutableList()
        val updatedFieldsCalls = mutableListOf<List<FieldDefinition>>()
        private val _schemaChanges = MutableSharedFlow<SchemaChangeEvent>(extraBufferCapacity = 64)
        override val schemaChanges: Flow<SchemaChangeEvent> = _schemaChanges.asSharedFlow()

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
            return currentFields.toList()
        }
    }
}
