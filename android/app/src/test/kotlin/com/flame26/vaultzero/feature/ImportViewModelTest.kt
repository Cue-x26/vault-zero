package com.flame26.vaultzero.feature

import com.flame26.vaultzero.core.BaseMockVaultCoreBridge
import com.flame26.vaultzero.core.engine.DefaultRustEngine
import com.flame26.vaultzero.core.engine.NativeLibraryLoader
import com.flame26.vaultzero.data.repository.RustRecordRepository
import com.flame26.vaultzero.data.repository.RustSchemaRepository
import com.flame26.vaultzero.domain.service.ImportService
import com.flame26.vaultzero.feature.import.ImportViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import uniffi.vault_core.CoreDatabaseDefinition

@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class ImportViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testCsvPreviewImportAndTempFileCleanup() = runTest(testDispatcher) {
        val tempCsv = tempFolder.newFile("import_sample_data.csv").apply {
            writeText("Name,Role\nAlice,Tank\n")
        }

        val bridge = object : BaseMockVaultCoreBridge() {
            override fun csvParseHeaders(filePath: String): List<String> = listOf("Name", "Role")
            override fun csvParsePreviewRows(filePath: String, limit: UInt): List<List<String>> =
                listOf(listOf("Alice", "Tank"))
            override fun csvImport(dbPath: String, filePath: String, targetDatabaseName: String): CoreDatabaseDefinition =
                CoreDatabaseDefinition("db-new", targetDatabaseName, "", emptyList(), 100L, 100L)
        }
        val engine = DefaultRustEngine(NativeLibraryLoader { Result.success(Unit) }, bridge, testDispatcher)
        val dbPath = { "/fake/vault.db" }
        val importService = ImportService(
            RustSchemaRepository(engine, dbPath),
            RustRecordRepository(engine, dbPath),
            engine,
            dbPath,
            ioDispatcher = testDispatcher
        )

        val vm = ImportViewModel(tempCsv.absolutePath, isExcel = false, importService = importService, ioDispatcher = testDispatcher)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertNull(state.errorMessage)
        assertEquals(listOf("Name", "Role"), state.headers)
        assertEquals(1, state.sampleRows.size)
        assertEquals("import_sample_data", state.databaseName)

        vm.setDatabaseName("My Characters")
        var imported = false
        vm.executeImport(onSuccess = { imported = true }, onError = {})
        advanceUntilIdle()

        assertTrue(imported)
        assertTrue(vm.uiState.value.isSuccess)
        assertFalse("Temp import_ file should be deleted after import", tempCsv.exists())
    }

    @Test
    fun testExcelMultiSheetSelectionUpdatesHeadersAndPreview() = runTest(testDispatcher) {
        val xlsxFile = tempFolder.newFile("workbook.xlsx").apply { writeText("zip") }

        val bridge = object : BaseMockVaultCoreBridge() {
            override fun excelGetSheets(filePath: String): List<String> = listOf("Summary", "Details")
            override fun excelParseHeaders(filePath: String, sheetName: String?): List<String> =
                if (sheetName == "Details") listOf("Item", "Cost") else listOf("Title")
            override fun excelParsePreviewRows(filePath: String, sheetName: String?, limit: UInt): List<List<String>> =
                if (sheetName == "Details") listOf(listOf("Sword", "500")) else listOf(listOf("Overview"))
        }
        val engine = DefaultRustEngine(NativeLibraryLoader { Result.success(Unit) }, bridge, testDispatcher)
        val dbPath = { "/fake/vault.db" }
        val importService = ImportService(
            RustSchemaRepository(engine, dbPath),
            RustRecordRepository(engine, dbPath),
            engine,
            dbPath,
            ioDispatcher = testDispatcher
        )

        val vm = ImportViewModel(xlsxFile.absolutePath, isExcel = true, importService = importService, ioDispatcher = testDispatcher)
        advanceUntilIdle()

        assertEquals(listOf("Summary", "Details"), vm.uiState.value.sheetNames)
        assertEquals("Summary", vm.uiState.value.selectedSheet)
        assertEquals(listOf("Title"), vm.uiState.value.headers)
        assertEquals("workbook - Summary", vm.uiState.value.databaseName)

        vm.selectSheet("Details")
        advanceUntilIdle()

        assertEquals("Details", vm.uiState.value.selectedSheet)
        assertEquals(listOf("Item", "Cost"), vm.uiState.value.headers)
        assertEquals(listOf(listOf("Sword", "500")), vm.uiState.value.sampleRows)
        assertEquals("workbook - Details", vm.uiState.value.databaseName)
    }

    @Test
    fun testEmptyCsvHeadersSurfaceErrorState() = runTest(testDispatcher) {
        val emptyCsv = tempFolder.newFile("empty.csv").apply { writeText("") }
        val bridge = object : BaseMockVaultCoreBridge() {
            override fun csvParseHeaders(filePath: String): List<String> = emptyList()
        }
        val engine = DefaultRustEngine(NativeLibraryLoader { Result.success(Unit) }, bridge, testDispatcher)
        val dbPath = { "/fake/vault.db" }
        val importService = ImportService(
            RustSchemaRepository(engine, dbPath),
            RustRecordRepository(engine, dbPath),
            engine,
            dbPath,
            ioDispatcher = testDispatcher
        )

        val vm = ImportViewModel(emptyCsv.absolutePath, isExcel = false, importService = importService, ioDispatcher = testDispatcher)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isLoading)
        assertNotNull(vm.uiState.value.errorMessage)
        assertTrue(vm.uiState.value.errorMessage!!.contains("no columns"))
    }
}
