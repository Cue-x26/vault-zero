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
import com.flame26.vaultzero.domain.repository.RecordRepository
import com.flame26.vaultzero.domain.repository.SchemaRepository
import com.flame26.vaultzero.domain.service.ExportService
import com.flame26.vaultzero.feature.records.RecordListViewModel
import com.flame26.vaultzero.feature.records.RecordSortOrder
import com.flame26.vaultzero.feature.records.RecordViewMode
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
class RecordListViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val sampleDatabase = DatabaseDefinition(
        id = "db-1",
        name = "Test Database",
        description = "Test DB Description",
        createdAtEpochMillis = 1000L,
        updatedAtEpochMillis = 1000L
    )

    private val nameField = FieldDefinition(
        id = "f-name",
        databaseId = "db-1",
        name = "Name",
        type = FieldType.TEXT,
        position = 0,
        isRequired = true
    )

    private val ageField = FieldDefinition(
        id = "f-age",
        databaseId = "db-1",
        name = "Age",
        type = FieldType.INTEGER,
        position = 1,
        isRequired = false
    )

    private val fakeFields = listOf(nameField, ageField)

    private val record1 = Record(
        id = "rec-1",
        databaseId = "db-1",
        values = mapOf(
            "f-name" to TextFieldValue("v-1", "rec-1", "f-name", "Alice"),
            "f-age" to TextFieldValue("v-2", "rec-1", "f-age", "30")
        ),
        createdAtEpochMillis = 2000L,
        updatedAtEpochMillis = 2000L
    )

    private val record2 = Record(
        id = "rec-2",
        databaseId = "db-1",
        values = mapOf(
            "f-name" to TextFieldValue("v-3", "rec-2", "f-name", "Bob"),
            "f-age" to TextFieldValue("v-4", "rec-2", "f-age", "25")
        ),
        createdAtEpochMillis = 3000L,
        updatedAtEpochMillis = 3000L
    )

    private val record3 = Record(
        id = "rec-3",
        databaseId = "db-1",
        values = mapOf(
            "f-name" to TextFieldValue("v-5", "rec-3", "f-name", "Charlie"),
            "f-age" to TextFieldValue("v-6", "rec-3", "f-age", "35")
        ),
        createdAtEpochMillis = 1000L,
        updatedAtEpochMillis = 1000L
    )

    private lateinit var context: Context
    private lateinit var tempStorageService: TempStorageService
    private lateinit var mockSchemaRepo: FakeSchemaRepository
    private lateinit var mockRecordRepo: FakeRecordRepository
    private lateinit var exportService: ExportService

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        tempStorageService = TempStorageService(context)
        mockSchemaRepo = FakeSchemaRepository(sampleDatabase, fakeFields)
        mockRecordRepo = FakeRecordRepository(listOf(record1, record2, record3))
        val mockEngine = DefaultRustEngine(
            loader = { Result.success(Unit) },
            bridge = BaseMockVaultCoreBridge(),
            ioDispatcher = testDispatcher
        )
        exportService = ExportService(mockRecordRepo, tempStorageService, mockEngine) { "/fake/path/vault.db" }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(): RecordListViewModel = RecordListViewModel(
        databaseId = "db-1",
        schemaRepository = mockSchemaRepo,
        recordRepository = mockRecordRepo,
        exportService = exportService,
        defaultDispatcher = testDispatcher,
        ioDispatcher = testDispatcher
    )

    @Test
    fun testInitialLoadAndFiltering() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(3, state.records.size)
        assertEquals(3, state.filteredRecords.size)
        // Default sort is NewestFirst: record2 (3000L), record1 (2000L), record3 (1000L)
        assertEquals("rec-2", state.filteredRecords[0].id)
        assertEquals("rec-1", state.filteredRecords[1].id)
        assertEquals("rec-3", state.filteredRecords[2].id)
    }

    @Test
    fun testSearchFiltering() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.setSearchQuery("alice")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(1, state.filteredRecords.size)
        assertEquals("rec-1", state.filteredRecords[0].id)

        // Clear search
        viewModel.setSearchQuery("")
        advanceUntilIdle()
        assertEquals(3, viewModel.uiState.value.filteredRecords.size)
    }

    @Test
    fun testSortingOrders() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        // OldestFirst: record3 (1000L), record1 (2000L), record2 (3000L)
        viewModel.setSortOrder(RecordSortOrder.OldestFirst)
        advanceUntilIdle()
        assertEquals("rec-3", viewModel.uiState.value.filteredRecords[0].id)
        assertEquals("rec-1", viewModel.uiState.value.filteredRecords[1].id)
        assertEquals("rec-2", viewModel.uiState.value.filteredRecords[2].id)

        // PrimaryAscending: Alice (rec-1), Bob (rec-2), Charlie (rec-3)
        viewModel.setSortOrder(RecordSortOrder.PrimaryAscending)
        advanceUntilIdle()
        assertEquals("rec-1", viewModel.uiState.value.filteredRecords[0].id)
        assertEquals("rec-2", viewModel.uiState.value.filteredRecords[1].id)
        assertEquals("rec-3", viewModel.uiState.value.filteredRecords[2].id)

        // PrimaryDescending: Charlie (rec-3), Bob (rec-2), Alice (rec-1)
        viewModel.setSortOrder(RecordSortOrder.PrimaryDescending)
        advanceUntilIdle()
        assertEquals("rec-3", viewModel.uiState.value.filteredRecords[0].id)
        assertEquals("rec-2", viewModel.uiState.value.filteredRecords[1].id)
        assertEquals("rec-1", viewModel.uiState.value.filteredRecords[2].id)
    }

    @Test
    fun testViewModeToggle() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        assertEquals(RecordViewMode.CARDS, viewModel.uiState.value.viewMode)

        viewModel.toggleViewMode()
        assertEquals(RecordViewMode.SPREADSHEET, viewModel.uiState.value.viewMode)

        viewModel.toggleViewMode()
        assertEquals(RecordViewMode.CARDS, viewModel.uiState.value.viewMode)

        viewModel.setViewMode(RecordViewMode.SPREADSHEET)
        assertEquals(RecordViewMode.SPREADSHEET, viewModel.uiState.value.viewMode)
    }

    @Test
    fun testIsolatedCellUpdate() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        // Update Alice's name to "Alicia"
        viewModel.updateRecordCell("rec-1", "f-name", "Alicia")
        advanceUntilIdle()

        // Verify repository received the update
        val saved = mockRecordRepo.savedRecords.lastOrNull()
        assertNotNull(saved)
        assertEquals("rec-1", saved?.id)
        assertEquals("Alicia", saved?.values?.get("f-name")?.rawValue)

        // Verify state was updated in memory without full reload
        val rec1 = viewModel.uiState.value.records.first { it.id == "rec-1" }
        assertEquals("Alicia", rec1.values["f-name"]?.rawValue)

        // Verify other records remained untouched
        val rec2 = viewModel.uiState.value.records.first { it.id == "rec-2" }
        assertEquals("Bob", rec2.values["f-name"]?.rawValue)
    }

    @Test
    fun testDeleteRecord() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.deleteRecord("rec-2")
        advanceUntilIdle()

        assertEquals(2, viewModel.uiState.value.records.size)
        assertTrue(viewModel.uiState.value.records.none { it.id == "rec-2" })
        assertEquals("Record deleted", viewModel.uiState.value.actionMessage)
    }

    @Test
    fun testPullToRefreshSuccess() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        assertEquals(3, viewModel.uiState.value.records.size)
        assertFalse(viewModel.uiState.value.isRefreshing)

        val record4 = Record(
            id = "rec-4",
            databaseId = "db-1",
            values = mapOf(
                "f-name" to TextFieldValue("v-7", "rec-4", "f-name", "Diana")
            ),
            createdAtEpochMillis = 4000L,
            updatedAtEpochMillis = 4000L
        )
        mockRecordRepo.currentRecords.add(record4)

        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isRefreshing)
        assertFalse(state.isLoading)
        assertEquals(4, state.records.size)
        assertEquals(4, state.filteredRecords.size)
        assertEquals("rec-4", state.filteredRecords[0].id)
    }

    @Test
    fun testPullToRefreshError() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        mockRecordRepo.shouldThrowOnGetRecordsPage = true
        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isRefreshing)
        assertNotNull(state.errorMessage)
        assertTrue(state.errorMessage!!.contains("Records load failed"))
    }

    @Test
    fun testPullToRefreshCancellationException_resetsIsRefreshingAndPropagates() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        mockRecordRepo.shouldThrowCancellationOnGetRecords = true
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

        mockRecordRepo.onGetRecordsForDatabase = {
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

        mockRecordRepo.shouldThrowErrorOnGetRecords = true
        val job = viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isRefreshing)
        assertNotNull(state.errorMessage)
        assertTrue(state.errorMessage!!.contains("Native assertion failed"))
    }

    @Test
    fun testCompleteRecordLoadingWithoutPagination() = runTest(testDispatcher) {
        // Create 195 records (matching the user-reported problem)
        val records195 = (1..195).map { i ->
            Record(
                id = "rec-$i",
                databaseId = "db-1",
                values = mapOf(
                    "f-name" to TextFieldValue("v-name-$i", "rec-$i", "f-name", "User $i"),
                    "f-age" to TextFieldValue("v-age-$i", "rec-$i", "f-age", "${20 + (i % 50)}")
                ),
                createdAtEpochMillis = 1000L + i,
                updatedAtEpochMillis = 1000L + i
            )
        }
        val customRecordRepo = FakeRecordRepository(records195)
        val viewModel = RecordListViewModel(
            databaseId = "db-1",
            schemaRepository = mockSchemaRepo,
            recordRepository = customRecordRepo,
            exportService = exportService,
            defaultDispatcher = testDispatcher,
            ioDispatcher = testDispatcher
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        // All 195 records immediately loaded without scroll-triggered pagination
        assertEquals(195, state.records.size)
        assertEquals(195, state.filteredRecords.size)
        assertFalse(state.hasMore)

        // Searching across all 195 records works immediately
        viewModel.setSearchQuery("User 195")
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.filteredRecords.size)
        assertEquals("rec-195", viewModel.uiState.value.filteredRecords[0].id)

        // Reset search
        viewModel.setSearchQuery("")
        advanceUntilIdle()
        assertEquals(195, viewModel.uiState.value.filteredRecords.size)

        // Sorting works across all 195 records
        viewModel.setSortOrder(RecordSortOrder.OldestFirst)
        advanceUntilIdle()
        assertEquals("rec-1", viewModel.uiState.value.filteredRecords.first().id)
        assertEquals("rec-195", viewModel.uiState.value.filteredRecords.last().id)

        // Calling loadMore() does nothing (hasMore is false)
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(195, viewModel.uiState.value.records.size)
    }

    @Test
    fun testMultiPageKeysetPaginationForLargeDataset() = runTest(testDispatcher) {
        val records260 = (1..260).map { i ->
            Record(
                id = "rec-${i.toString().padStart(3, '0')}",
                databaseId = "db-1",
                values = mapOf(
                    "f-name" to TextFieldValue("v-name-$i", "rec-$i", "f-name", "User $i")
                ),
                createdAtEpochMillis = 1000L + i,
                updatedAtEpochMillis = 1000L + i
            )
        }
        val customRecordRepo = FakeRecordRepository(records260)
        val viewModel = RecordListViewModel(
            databaseId = "db-1",
            schemaRepository = mockSchemaRepo,
            recordRepository = customRecordRepo,
            exportService = exportService,
            defaultDispatcher = testDispatcher,
            ioDispatcher = testDispatcher
        )
        advanceUntilIdle()

        val initialState = viewModel.uiState.value
        assertFalse(initialState.isLoading)
        assertEquals(RecordListViewModel.INITIAL_PAGE_SIZE, initialState.records.size)
        assertTrue(initialState.hasMore)

        // Next page fetches remaining records cleanly via keyset cursor
        viewModel.loadMore()
        advanceUntilIdle()

        val finalState = viewModel.uiState.value
        assertEquals(260, finalState.records.size)
        assertEquals(260, finalState.records.map { it.id }.toSet().size)
        assertFalse(finalState.hasMore)
        assertFalse(finalState.isFetchingMore)
    }

    @Test
    fun testSortingUsesCreatedTimestampAndDeterministicIdTieBreakers() = runTest(testDispatcher) {
        // Older created record that was edited later (higher updatedAt) + equal timestamps + equal primary values
        val oldEdited = Record(
            id = "rec-a",
            databaseId = "db-1",
            values = mapOf("f-name" to TextFieldValue("v-a", "rec-a", "f-name", "Same")),
            createdAtEpochMillis = 1000L,
            updatedAtEpochMillis = 9999L
        )
        val tiedOne = Record(
            id = "rec-b",
            databaseId = "db-1",
            values = mapOf("f-name" to TextFieldValue("v-b", "rec-b", "f-name", "Same")),
            createdAtEpochMillis = 5000L,
            updatedAtEpochMillis = 5000L
        )
        val tiedTwo = Record(
            id = "rec-c",
            databaseId = "db-1",
            values = mapOf("f-name" to TextFieldValue("v-c", "rec-c", "f-name", "Same")),
            createdAtEpochMillis = 5000L,
            updatedAtEpochMillis = 4000L
        )

        val customRepo = FakeRecordRepository(listOf(oldEdited, tiedOne, tiedTwo))
        val viewModel = RecordListViewModel(
            databaseId = "db-1",
            schemaRepository = mockSchemaRepo,
            recordRepository = customRepo,
            exportService = exportService,
            defaultDispatcher = testDispatcher,
            ioDispatcher = testDispatcher
        )
        advanceUntilIdle()

        // NewestFirst follows createdAt DESC, id DESC (matches SQLite pagination cursor)
        assertEquals(listOf("rec-c", "rec-b", "rec-a"), viewModel.uiState.value.filteredRecords.map { it.id })

        // OldestFirst follows createdAt ASC, id ASC
        viewModel.setSortOrder(RecordSortOrder.OldestFirst)
        advanceUntilIdle()
        assertEquals(listOf("rec-a", "rec-b", "rec-c"), viewModel.uiState.value.filteredRecords.map { it.id })

        // PrimaryAscending tie-breaks deterministically by id ASC
        viewModel.setSortOrder(RecordSortOrder.PrimaryAscending)
        advanceUntilIdle()
        assertEquals(listOf("rec-a", "rec-b", "rec-c"), viewModel.uiState.value.filteredRecords.map { it.id })

        // PrimaryDescending tie-breaks deterministically by id DESC
        viewModel.setSortOrder(RecordSortOrder.PrimaryDescending)
        advanceUntilIdle()
        assertEquals(listOf("rec-c", "rec-b", "rec-a"), viewModel.uiState.value.filteredRecords.map { it.id })
    }

    @Test
    fun testPaginatedSearchAndSortSwitchAcrossPagesOver200Records() = runTest(testDispatcher) {
        // 260 records: rec-001 (oldest) .. rec-260 (newest). Page 1 loads rec-260..rec-061.
        // rec-005 lives on page 2 and was edited recently (updatedAt > rec-260), testing both timestamp & page boundary.
        val records = (1..260).map { i ->
            val id = "rec-${i.toString().padStart(3, '0')}"
            val created = 1000L + i * 10L
            val updated = if (i == 5) 999_999L else created
            val label = if (i == 5) "ArchiveNeedle" else "Entry-${(261 - i).toString().padStart(3, '0')}"
            Record(
                id = id,
                databaseId = "db-1",
                values = mapOf("f-name" to TextFieldValue("v-$i", id, "f-name", label)),
                createdAtEpochMillis = created,
                updatedAtEpochMillis = updated
            )
        }
        val customRepo = FakeRecordRepository(records)
        val viewModel = RecordListViewModel(
            databaseId = "db-1",
            schemaRepository = mockSchemaRepo,
            recordRepository = customRepo,
            exportService = exportService,
            defaultDispatcher = testDispatcher,
            ioDispatcher = testDispatcher
        )
        advanceUntilIdle()

        // Page 1 holds the 200 newest-created records
        assertEquals(200, viewModel.uiState.value.records.size)
        assertTrue(viewModel.uiState.value.hasMore)

        // Switching sort order before loading page 2 works on loaded records
        viewModel.setSortOrder(RecordSortOrder.OldestFirst)
        advanceUntilIdle()
        assertEquals("rec-061", viewModel.uiState.value.filteredRecords.first().id)

        // Searching for an entry on page 2 returns empty while only page 1 is loaded
        viewModel.setSearchQuery("ArchiveNeedle")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.filteredRecords.isEmpty())
        assertTrue(viewModel.uiState.value.hasMore)

        // Loading page 2 brings rec-005 into view and preserves both active search filter & OldestFirst sort
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(260, viewModel.uiState.value.records.size)
        assertFalse(viewModel.uiState.value.hasMore)
        assertEquals(listOf("rec-005"), viewModel.uiState.value.filteredRecords.map { it.id })

        // Clearing search preserves OldestFirst across all 260 records (rec-001 first, rec-260 last)
        viewModel.setSearchQuery("")
        advanceUntilIdle()
        assertEquals("rec-001", viewModel.uiState.value.filteredRecords.first().id)
        assertEquals("rec-260", viewModel.uiState.value.filteredRecords.last().id)

        // Switching back to NewestFirst puts rec-260 (highest createdAt) first, not rec-005 (edited older record)
        viewModel.setSortOrder(RecordSortOrder.NewestFirst)
        advanceUntilIdle()
        assertEquals("rec-260", viewModel.uiState.value.filteredRecords.first().id)
        assertEquals("rec-001", viewModel.uiState.value.filteredRecords.last().id)
    }

    // Fakes for testing
    private class FakeSchemaRepository(
        private val db: DatabaseDefinition,
        private val fields: List<FieldDefinition>
    ) : SchemaRepository {
        override suspend fun createDatabase(database: DatabaseDefinition) {}
        override suspend fun updateDatabase(database: DatabaseDefinition) {}
        override suspend fun deleteDatabase(id: String) {}
        override suspend fun getDatabase(id: String): DatabaseDefinition? = if (id == db.id) db else null
        override suspend fun getAllDatabases(): List<DatabaseDefinition> = listOf(db)

        override suspend fun createField(field: FieldDefinition) {}
        override suspend fun updateField(field: FieldDefinition) {}
        override suspend fun updateFields(fields: List<FieldDefinition>) {}
        override suspend fun deleteField(id: String) {}
        override suspend fun getFieldsForDatabase(databaseId: String): List<FieldDefinition> = fields
    }

    private class FakeRecordRepository(
        records: List<Record>
    ) : RecordRepository {
        val currentRecords = records.toMutableList()
        val savedRecords = mutableListOf<Record>()
        var shouldThrowOnGetRecords: Boolean = false
        var shouldThrowOnGetRecordsPage: Boolean = false
        var shouldThrowCancellationOnGetRecords: Boolean = false
        var shouldThrowErrorOnGetRecords: Boolean = false
        var onGetRecordsForDatabase: (suspend () -> Unit)? = null

        override suspend fun saveRecord(record: Record) {
            savedRecords.add(record)
            val idx = currentRecords.indexOfFirst { it.id == record.id }
            if (idx >= 0) {
                currentRecords[idx] = record
            } else {
                currentRecords.add(record)
            }
        }

        override suspend fun saveRecordsBatch(records: List<Record>) {
            records.forEach { saveRecord(it) }
        }

        override suspend fun deleteRecord(id: String) {
            currentRecords.removeAll { it.id == id }
        }

        override suspend fun getRecord(id: String): Record? = currentRecords.find { it.id == id }

        override suspend fun getRecordsForDatabase(databaseId: String): List<Record> {
            onGetRecordsForDatabase?.invoke()
            if (shouldThrowCancellationOnGetRecords) throw CancellationException("GetRecords cancelled")
            if (shouldThrowErrorOnGetRecords) throw AssertionError("Native assertion failed")
            if (shouldThrowOnGetRecords || shouldThrowOnGetRecordsPage) throw RuntimeException("Records load failed")
            return currentRecords
        }

        override suspend fun getRecordsPage(
            databaseId: String,
            limit: Int,
            after: RecordCursor?
        ): RecordPage {
            onGetRecordsForDatabase?.invoke()
            if (shouldThrowCancellationOnGetRecords) throw CancellationException("GetRecords cancelled")
            if (shouldThrowErrorOnGetRecords) throw AssertionError("Native assertion failed")
            if (shouldThrowOnGetRecords || shouldThrowOnGetRecordsPage) throw RuntimeException("Records load failed")

            val ordered = currentRecords
                .filter { it.databaseId == databaseId }
                .sortedWith(
                    compareByDescending<Record> { it.createdAtEpochMillis }
                        .thenByDescending { it.id }
                )

            val filtered = if (after == null) {
                ordered
            } else {
                ordered.filter {
                    it.createdAtEpochMillis < after.createdAtEpochMillis ||
                        (it.createdAtEpochMillis == after.createdAtEpochMillis && it.id < after.id)
                }
            }

            val pageItems = filtered.take(limit)
            val hasMore = filtered.size > limit
            val nextCursor = pageItems.lastOrNull()?.let {
                RecordCursor(createdAtEpochMillis = it.createdAtEpochMillis, id = it.id)
            }
            return RecordPage(
                records = pageItems,
                nextCursor = nextCursor,
                hasMore = hasMore
            )
        }
    }
}
