package com.flame26.vaultzero.feature

import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.repository.SchemaRepository
import com.flame26.vaultzero.feature.databases.DatabaseListViewModel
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
class DatabaseListViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val sampleDatabase1 = DatabaseDefinition(
        id = "db-1",
        name = "Alpha Database",
        description = "First test database",
        createdAtEpochMillis = 1000L,
        updatedAtEpochMillis = 1000L
    )

    private val sampleDatabase2 = DatabaseDefinition(
        id = "db-2",
        name = "Beta Database",
        description = "Second test database",
        createdAtEpochMillis = 2000L,
        updatedAtEpochMillis = 2000L
    )

    private lateinit var mockSchemaRepo: FakeSchemaRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockSchemaRepo = FakeSchemaRepository(mutableListOf(sampleDatabase1, sampleDatabase2))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(): DatabaseListViewModel = DatabaseListViewModel(
        schemaRepository = mockSchemaRepo
    )

    @Test
    fun testInitialLoad() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertFalse(state.isRefreshing)
        assertEquals(2, state.databases.size)
        assertEquals("Alpha Database", state.databases[0].name)
    }

    @Test
    fun testPullToRefreshSuccess() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        // Add a new database directly to repo to simulate external changes
        val sampleDatabase3 = DatabaseDefinition(
            id = "db-3",
            name = "Gamma Database",
            description = "Third test database",
            createdAtEpochMillis = 3000L,
            updatedAtEpochMillis = 3000L
        )
        mockSchemaRepo.databases.add(sampleDatabase3)

        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isRefreshing)
        assertFalse(state.isLoading)
        assertEquals(3, state.databases.size)
        assertTrue(state.databases.any { it.id == "db-3" })
    }

    @Test
    fun testPullToRefreshError() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        mockSchemaRepo.shouldThrowOnGetAll = true
        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isRefreshing)
        assertNotNull(state.errorMessage)
        assertTrue(state.errorMessage!!.contains("Database load failed"))
    }

    @Test
    fun testPullToRefreshCancellationException_resetsIsRefreshingAndPropagates() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        mockSchemaRepo.shouldThrowCancellationOnGetAll = true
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

        mockSchemaRepo.onGetAllDatabases = {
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

        mockSchemaRepo.shouldThrowErrorOnGetAll = true
        val job = viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isRefreshing)
        assertNotNull(state.errorMessage)
        assertTrue(state.errorMessage!!.contains("Native assertion failed"))
    }

    private class FakeSchemaRepository(
        val databases: MutableList<DatabaseDefinition>
    ) : SchemaRepository {
        var shouldThrowOnGetAll: Boolean = false
        var shouldThrowCancellationOnGetAll: Boolean = false
        var shouldThrowErrorOnGetAll: Boolean = false
        var onGetAllDatabases: (suspend () -> Unit)? = null

        override suspend fun createDatabase(database: DatabaseDefinition) {
            databases.add(database)
        }

        override suspend fun updateDatabase(database: DatabaseDefinition) {
            val idx = databases.indexOfFirst { it.id == database.id }
            if (idx >= 0) databases[idx] = database
        }

        override suspend fun deleteDatabase(id: String) {
            databases.removeAll { it.id == id }
        }

        override suspend fun getDatabase(id: String): DatabaseDefinition? = databases.find { it.id == id }

        override suspend fun getAllDatabases(): List<DatabaseDefinition> {
            onGetAllDatabases?.invoke()
            if (shouldThrowCancellationOnGetAll) throw CancellationException("GetAllDatabases cancelled")
            if (shouldThrowErrorOnGetAll) throw AssertionError("Native assertion failed")
            if (shouldThrowOnGetAll) throw RuntimeException("Database load failed")
            return databases.toList()
        }

        override suspend fun createField(field: FieldDefinition) {}
        override suspend fun updateField(field: FieldDefinition) {}
        override suspend fun updateFields(fields: List<FieldDefinition>) {}
        override suspend fun deleteField(id: String) {}
        override suspend fun getFieldsForDatabase(databaseId: String): List<FieldDefinition> = emptyList()
    }
}
