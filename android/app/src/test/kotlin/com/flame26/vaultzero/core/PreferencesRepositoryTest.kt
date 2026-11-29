package com.flame26.vaultzero.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.flame26.vaultzero.core.designsystem.AppThemeMode
import com.flame26.vaultzero.core.designsystem.ThemePreset
import com.flame26.vaultzero.core.preferences.PreferencesRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class PreferencesRepositoryTest {

    private lateinit var context: Context
    private lateinit var testFilesDir: File
    private lateinit var repository: PreferencesRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        testFilesDir = File(context.filesDir, "test_prefs_${System.currentTimeMillis()}")
        testFilesDir.mkdirs()
        repository = PreferencesRepository(context, customFilesDir = testFilesDir)
    }

    @After
    fun tearDown() {
        testFilesDir.deleteRecursively()
    }

    @Test
    fun testPreferencesSaveAndLoad() = runBlocking {
        assertEquals(AppThemeMode.SYSTEM, repository.preferences.value.themeMode)
        assertEquals(ThemePreset.ROYAL_PURPLE, repository.preferences.value.themePreset)

        val modeRes = repository.setThemeMode(AppThemeMode.DARK)
        assertTrue(modeRes.isSuccess)
        assertEquals(AppThemeMode.DARK, repository.preferences.value.themeMode)

        val presetRes = repository.setThemePreset(ThemePreset.EMERALD_GREEN)
        assertTrue(presetRes.isSuccess)
        assertEquals(ThemePreset.EMERALD_GREEN, repository.preferences.value.themePreset)

        // Create new repository pointing to same directory and load
        val newRepo = PreferencesRepository(context, customFilesDir = testFilesDir)
        assertFalse(newRepo.isLoaded.value)
        val loaded = newRepo.loadPreferences()
        assertTrue(newRepo.isLoaded.value)
        assertEquals(AppThemeMode.DARK, loaded.themeMode)
        assertEquals(ThemePreset.EMERALD_GREEN, loaded.themePreset)
    }

    @Test
    fun testIsLoadedBecomesTrueEvenOnCorruptJson() = runBlocking {
        File(testFilesDir, "vault_zero_preferences.json").writeText("{not-valid-json")
        val corruptRepo = PreferencesRepository(context, customFilesDir = testFilesDir)
        assertFalse(corruptRepo.isLoaded.value)
        val loaded = corruptRepo.loadPreferences()
        assertTrue(corruptRepo.isLoaded.value)
        assertEquals(AppThemeMode.SYSTEM, loaded.themeMode)
        assertEquals(ThemePreset.ROYAL_PURPLE, loaded.themePreset)
    }

    @Test
    fun testDiskWriteFailurePreservesInMemoryConsistency() = runBlocking {
        // Initialize with default state
        assertEquals(AppThemeMode.SYSTEM, repository.preferences.value.themeMode)

        // Make the directory non-writable (or delete it and make a non-directory file blocking it)
        testFilesDir.deleteRecursively()
        // Create a regular file with the same name as testFilesDir to force parent directory creation/write failure
        testFilesDir.createNewFile()

        val result = repository.setThemeMode(AppThemeMode.LIGHT)
        // Operation should fail
        assertTrue(result.isFailure)
        // In-memory state must NOT be desynchronized to LIGHT; should remain SYSTEM!
        assertEquals(AppThemeMode.SYSTEM, repository.preferences.value.themeMode)
    }

    @Test
    fun testLegacyFlutterPreferencesFallbackMigration() = runBlocking {
        // Create an app_flutter directory adjacent to testFilesDir
        val parentDir = testFilesDir.parentFile!!
        val flutterDir = File(parentDir, "app_flutter")
        flutterDir.mkdirs()
        val legacyFile = File(flutterDir, "vault_zero_preferences.json")
        legacyFile.writeText("""{"themeMode":"dark","themePreset":"oceanBlue"}""")

        try {
            // New repository in an empty testFilesDir (no local vault_zero_preferences.json)
            val newRepo = PreferencesRepository(context, customFilesDir = testFilesDir)
            val loaded = newRepo.loadPreferences()

            assertEquals(AppThemeMode.DARK, loaded.themeMode)
            assertEquals(ThemePreset.OCEAN_BLUE, loaded.themePreset)

            // Verify it was migrated and persisted to testFilesDir
            val newFile = File(testFilesDir, "vault_zero_preferences.json")
            assertTrue(newFile.exists())
            assertTrue(newFile.readText().contains("oceanBlue"))
        } finally {
            flutterDir.deleteRecursively()
        }
    }
}
