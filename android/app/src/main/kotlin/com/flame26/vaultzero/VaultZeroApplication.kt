package com.flame26.vaultzero

import android.app.Application
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.flame26.vaultzero.app.AppContainer
import com.flame26.vaultzero.app.DefaultAppContainer
import com.flame26.vaultzero.core.error.ErrorSanitizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class VaultZeroApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _initError = MutableStateFlow<String?>(null)
    val initError: StateFlow<String?> = _initError.asStateFlow()

    private val processObserver = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            appScope.launch {
                runCatching { container.preferencesRepository.loadPreferences() }
                if (_initError.value != null) {
                    initializeRustStorage()
                }
            }
        }

        override fun onStop(owner: LifecycleOwner) {
            appScope.launch {
                runCatching { container.tempStorageService.pruneStaleExportFiles() }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        container = DefaultAppContainer(this)

        runCatching {
            ProcessLifecycleOwner.get().lifecycle.addObserver(processObserver)
        }

        appScope.launch {
            runCatching { container.preferencesRepository.loadPreferences() }
        }

        appScope.launch {
            initializeRustStorage()
            runCatching { container.tempStorageService.pruneStaleExportFiles() }
        }
    }

    override fun onTerminate() {
        runCatching {
            val dbPath = getDatabasePath(DefaultAppContainer.VAULT_DATABASE_NAME).absolutePath
            runBlocking {
                container.rustEngine.dbClose(dbPath)
            }
        }
        super.onTerminate()
    }

    fun retryInitialization() {
        appScope.launch {
            initializeRustStorage()
        }
    }

    private suspend fun initializeRustStorage() {
        try {
            val dbPath = getDatabasePath(DefaultAppContainer.VAULT_DATABASE_NAME)
            dbPath.parentFile?.mkdirs()
            val result = container.rustEngine.dbInit(dbPath.absolutePath)
            result.fold(
                onSuccess = { _initError.value = null },
                onFailure = { err ->
                    val sanitized = ErrorSanitizer.sanitize(err.message ?: "Failed to initialize database engine")
                    _initError.value = sanitized
                    runCatching { Log.e(TAG, "VaultCore initialization failed: $sanitized", err) }
                }
            )
        } catch (t: Throwable) {
            val sanitized = ErrorSanitizer.sanitize(t.message ?: "Failed to initialize database engine")
            _initError.value = sanitized
            runCatching { Log.e(TAG, "VaultCore initialization crashed: $sanitized", t) }
        }
    }

    companion object {
        private const val TAG = "VaultZeroApplication"
    }
}
