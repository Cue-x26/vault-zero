package com.flame26.vaultzero.core.preferences

import android.content.Context
import com.flame26.vaultzero.core.designsystem.AppThemeMode
import com.flame26.vaultzero.core.designsystem.ThemePreset
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

data class UserPreferences(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val themePreset: ThemePreset = ThemePreset.ROYAL_PURPLE
)

class PreferencesRepository(
    private val context: Context,
    private val customFilesDir: File? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val fileName = "vault_zero_preferences.json"
    private val mutex = Mutex()

    private val _preferences = MutableStateFlow(UserPreferences())
    val preferences: StateFlow<UserPreferences> = _preferences.asStateFlow()

    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    private fun getFile(): File {
        val dir = customFilesDir ?: context.filesDir
        return File(dir, fileName)
    }

    suspend fun loadPreferences(): UserPreferences = withContext(ioDispatcher) {
        mutex.withLock {
            try {
                val file = getFile()
                if (!file.exists()) {
                    // Fallback migration: Check for legacy Flutter preferences in app_flutter/
                    val baseDir = customFilesDir ?: context.filesDir
                    val legacyFile = File(baseDir.parentFile ?: baseDir, "app_flutter/$fileName")
                    if (legacyFile.exists()) {
                        try {
                            val legacyText = legacyFile.readText(Charsets.UTF_8)
                            val json = JSONObject(legacyText)
                            val modeStr = json.optString("themeMode", "system")
                            val presetStr = json.optString("themePreset", "royalPurple")
                            val migrated = UserPreferences(
                                themeMode = AppThemeMode.fromSerializedName(modeStr),
                                themePreset = ThemePreset.fromSerializedName(presetStr)
                            )
                            savePreferencesMap(mapOf("themeMode" to modeStr, "themePreset" to presetStr))
                            _preferences.value = migrated
                            return@withLock migrated
                        } catch (_: Exception) {}
                    }

                    val defaultPrefs = UserPreferences()
                    _preferences.value = defaultPrefs
                    return@withLock defaultPrefs
                }

                try {
                    val jsonText = file.readText(Charsets.UTF_8)
                    val json = JSONObject(jsonText)

                    val modeStr = json.optString("themeMode", "system")
                    val presetStr = json.optString("themePreset", "royalPurple")

                    val loaded = UserPreferences(
                        themeMode = AppThemeMode.fromSerializedName(modeStr),
                        themePreset = ThemePreset.fromSerializedName(presetStr)
                    )
                    _preferences.value = loaded
                    loaded
                } catch (_: Exception) {
                    val fallback = UserPreferences()
                    _preferences.value = fallback
                    fallback
                }
            } finally {
                _isLoaded.value = true
            }
        }
    }

    suspend fun setThemeMode(mode: AppThemeMode): Result<Unit> = withContext(ioDispatcher) {
        mutex.withLock {
            val current = _preferences.value
            val updated = current.copy(themeMode = mode)
            try {
                savePreferencesMap(mapOf("themeMode" to mode.serializedName))
                _preferences.value = updated
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun setThemePreset(preset: ThemePreset): Result<Unit> = withContext(ioDispatcher) {
        mutex.withLock {
            val current = _preferences.value
            val updated = current.copy(themePreset = preset)
            try {
                savePreferencesMap(mapOf("themePreset" to preset.serializedName))
                _preferences.value = updated
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    private fun savePreferencesMap(data: Map<String, Any>) {
        val file = getFile()
        val existingJson = if (file.exists()) {
            try {
                JSONObject(file.readText(Charsets.UTF_8))
            } catch (_: Exception) {
                JSONObject()
            }
        } else {
            JSONObject()
        }

        for ((k, v) in data) {
            existingJson.put(k, v)
        }

        val parentDir = file.parentFile ?: throw java.io.IOException("No parent directory for preferences file")
        if (!parentDir.exists()) {
            parentDir.mkdirs()
        }

        val tempFile = File(parentDir, "${file.name}.tmp")
        try {
            tempFile.writeText(existingJson.toString(2), Charsets.UTF_8)
            if (!tempFile.renameTo(file)) {
                // If renameTo fails on some filesystems, copy & delete
                tempFile.copyTo(file, overwrite = true)
                tempFile.delete()
            }
        } catch (e: Exception) {
            if (tempFile.exists()) {
                tempFile.delete()
            }
            throw e
        }
    }
}
