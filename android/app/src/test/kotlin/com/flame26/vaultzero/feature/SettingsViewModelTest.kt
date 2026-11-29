package com.flame26.vaultzero.feature

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.flame26.vaultzero.core.designsystem.AppThemeMode
import com.flame26.vaultzero.core.designsystem.ThemePreset
import com.flame26.vaultzero.core.engine.DefaultRustEngine
import com.flame26.vaultzero.core.engine.SystemNativeLibraryLoader
import com.flame26.vaultzero.core.preferences.PreferencesRepository
import com.flame26.vaultzero.core.storage.TempStorageService
import com.flame26.vaultzero.data.repository.RustBackupRestoreService
import com.flame26.vaultzero.data.repository.RustRecordRepository
import com.flame26.vaultzero.data.repository.RustSchemaRepository
import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.model.FieldType
import com.flame26.vaultzero.feature.settings.SettingsViewModel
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var dbFile: File
    private lateinit var rustEngine: DefaultRustEngine
    private lateinit var schemaRepo: RustSchemaRepository
    private lateinit var prefsRepo: PreferencesRepository
    private lateinit var viewModel: SettingsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        dbFile = tempFolder.newFile("settings_vm_test.db")
        rustEngine = DefaultRustEngine(loader = SystemNativeLibraryLoader(), ioDispatcher = testDispatcher)
        assertTrue(rustEngine.isLoaded)

        val dbPathProvider = { dbFile.absolutePath }
        schemaRepo = RustSchemaRepository(rustEngine, dbPathProvider)
        val recordRepo = RustRecordRepository(rustEngine, dbPathProvider)
        val backupService = RustBackupRestoreService(
            rustEngine = rustEngine,
            dbPathProvider = dbPathProvider,
            appVersion = "1.1.0",
            schemaRepository = schemaRepo,
            recordRepository = recordRepo
        )
        prefsRepo = PreferencesRepository(context, tempFolder.newFolder("prefs"), ioDispatcher = testDispatcher)
        viewModel = SettingsViewModel(prefsRepo, backupService, TempStorageService(context), ioDispatcher = testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private suspend fun seedDatabase() {
        rustEngine.dbInit(dbFile.absolutePath).getOrThrow()
        schemaRepo.createDatabase(
            DatabaseDefinition(
                id = "db-1",
                name = "Test Vault",
                fields = listOf(FieldDefinition("f-1", "db-1", "Title", FieldType.TEXT, 0))
            )
        )
    }

    @Test
    fun testThemePresetAndModeUpdatePreferences() = runTest(testDispatcher) {
        viewModel.setThemePreset(ThemePreset.EMERALD_GREEN)
        viewModel.setThemeMode(AppThemeMode.DARK)
        advanceUntilIdle()

        assertEquals(ThemePreset.EMERALD_GREEN, viewModel.uiState.value.preferences.themePreset)
        assertEquals(AppThemeMode.DARK, viewModel.uiState.value.preferences.themeMode)
    }

    @Test
    fun testExportStageValidateAndConfirmRestoreViaRust() = runTest(testDispatcher) {
        seedDatabase()
        try {
            var exportedFile: File? = null
            viewModel.exportBackup { exportedFile = it }
            advanceUntilIdle()

            assertNotNull(exportedFile)
            assertTrue(exportedFile!!.exists())
            val backupJson = exportedFile!!.readText()

            viewModel.stageRestore(backupJson)
            advanceUntilIdle()

            val staged = viewModel.uiState.value.pendingRestoreSummary
            assertNotNull(staged)
            assertEquals(1, staged!!.databaseCount)
            assertEquals(1, staged.fieldCount)
            assertFalse(viewModel.uiState.value.isLoading)

            var restoreDone = false
            viewModel.confirmRestore { restoreDone = true }
            advanceUntilIdle()

            assertTrue(restoreDone)
            assertNull(viewModel.uiState.value.pendingRestoreSummary)
            assertTrue(viewModel.uiState.value.actionMessage!!.contains("restored successfully"))
        } finally {
            rustEngine.dbClose(dbFile.absolutePath)
        }
    }

    @Test
    fun testStageInvalidBackupShowsSanitizedError() = runTest(testDispatcher) {
        viewModel.stageRestore("""{"backupFormatVersion":99,"databases":[],"fields":[],"records":[]}""")
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.pendingRestoreSummary)
        assertNotNull(viewModel.uiState.value.actionMessage)
        assertTrue(viewModel.uiState.value.actionMessage!!.contains("Invalid backup file"))
    }
}
