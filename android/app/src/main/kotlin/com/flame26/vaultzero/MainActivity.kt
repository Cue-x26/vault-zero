package com.flame26.vaultzero

import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import com.flame26.vaultzero.app.VaultZeroApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val app = application as VaultZeroApplication
        val prefsRepo = app.container.preferencesRepository

        // Hold first draw frame via OnPreDrawListener (without blocking the main thread)
        // until async preferences finish loading, avoiding a 1-frame default-theme flash.
        val content: View = findViewById(android.R.id.content)
        if (!prefsRepo.isLoaded.value) {
            content.viewTreeObserver.addOnPreDrawListener(
                object : ViewTreeObserver.OnPreDrawListener {
                    override fun onPreDraw(): Boolean {
                        return if (prefsRepo.isLoaded.value) {
                            content.viewTreeObserver.removeOnPreDrawListener(this)
                            true
                        } else {
                            false
                        }
                    }
                }
            )
            lifecycleScope.launch {
                prefsRepo.isLoaded.first { it }
                content.invalidate()
            }
        }

        setContent {
            val prefsLoaded by prefsRepo.isLoaded.collectAsState()
            if (prefsLoaded) {
                VaultZeroApp(
                    container = app.container,
                    initErrorFlow = app.initError,
                    onRetryInit = app::retryInitialization
                )
            }
        }
    }
}
