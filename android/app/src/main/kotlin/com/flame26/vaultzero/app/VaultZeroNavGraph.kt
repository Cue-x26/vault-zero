package com.flame26.vaultzero.app

import android.net.Uri
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.flame26.vaultzero.core.designsystem.VaultZeroTheme
import com.flame26.vaultzero.feature.common.VaultErrorView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import com.flame26.vaultzero.feature.databases.DatabaseListScreen
import com.flame26.vaultzero.feature.databases.DatabaseListViewModel
import com.flame26.vaultzero.feature.fields.FieldFormScreen
import com.flame26.vaultzero.feature.fields.FieldListScreen
import com.flame26.vaultzero.feature.fields.FieldListViewModel
import com.flame26.vaultzero.feature.import.ImportPreviewScreen
import com.flame26.vaultzero.feature.import.ImportViewModel
import com.flame26.vaultzero.feature.records.RecordFormScreen
import com.flame26.vaultzero.feature.records.RecordFormViewModel
import com.flame26.vaultzero.feature.records.RecordListScreen
import com.flame26.vaultzero.feature.records.RecordListViewModel
import com.flame26.vaultzero.feature.settings.SettingsScreen
import com.flame26.vaultzero.feature.settings.SettingsViewModel

fun NavController.navigateSingleTop(route: String) {
    navigate(route) {
        launchSingleTop = true
    }
}

@Composable
fun VaultZeroApp(
    container: AppContainer,
    initErrorFlow: StateFlow<String?> = remember { MutableStateFlow(null) },
    onRetryInit: () -> Unit = {}
) {
    val prefs by container.preferencesRepository.preferences.collectAsState()
    val initError by initErrorFlow.collectAsState()

    VaultZeroTheme(
        preset = prefs.themePreset,
        themeMode = prefs.themeMode
    ) {
        if (initError != null) {
            Surface(modifier = Modifier.fillMaxSize()) {
                VaultErrorView(
                    message = initError ?: "Failed to initialize storage engine.",
                    onRetry = onRetryInit,
                    title = "Storage Engine Unavailable"
                )
            }
            return@VaultZeroTheme
        }

        val navController = rememberNavController()

        NavHost(
            navController = navController,
            startDestination = "databases",
            enterTransition = {
                fadeIn(animationSpec = tween(300, easing = FastOutSlowInEasing)) +
                    scaleIn(initialScale = 0.85f, animationSpec = tween(300, easing = FastOutSlowInEasing))
            },
            exitTransition = {
                fadeOut(animationSpec = tween(250, easing = FastOutSlowInEasing)) +
                    scaleOut(targetScale = 1.08f, animationSpec = tween(250, easing = FastOutSlowInEasing))
            },
            popEnterTransition = {
                fadeIn(animationSpec = tween(300, easing = FastOutSlowInEasing)) +
                    scaleIn(initialScale = 1.08f, animationSpec = tween(300, easing = FastOutSlowInEasing))
            },
            popExitTransition = {
                fadeOut(animationSpec = tween(250, easing = FastOutSlowInEasing)) +
                    scaleOut(targetScale = 0.85f, animationSpec = tween(250, easing = FastOutSlowInEasing))
            }
        ) {
            // Databases Screen
            composable("databases") {
                val vm: DatabaseListViewModel = viewModel(
                    factory = DatabaseListViewModel.Factory(container.schemaRepository)
                )
                DatabaseListScreen(
                    viewModel = vm,
                    onNavigateToRecords = { dbId -> navController.navigateSingleTop("records/$dbId") },
                    onNavigateToFields = { dbId -> navController.navigateSingleTop("fields/$dbId") },
                    onNavigateToSettings = { navController.navigateSingleTop("settings") },
                    onNavigateToImportPreview = { filePath, isExcel ->
                        val encoded = Uri.encode(filePath)
                        navController.navigateSingleTop("import_preview?filePath=$encoded&isExcel=$isExcel")
                    },
                    tempStorageService = container.tempStorageService
                )
            }

            // Records Screen
            composable(
                route = "records/{databaseId}",
                arguments = listOf(navArgument("databaseId") { type = NavType.StringType })
            ) { backStackEntry ->
                val databaseId = backStackEntry.arguments?.getString("databaseId") ?: ""
                val vm: RecordListViewModel = viewModel(
                    key = "records_$databaseId",
                    factory = RecordListViewModel.Factory(
                        databaseId,
                        container.schemaRepository,
                        container.recordRepository,
                        container.exportService
                    )
                )
                RecordListScreen(
                    viewModel = vm,
                    onNavigateBack = { navController.popBackStack() },
                    onNavigateToCreateRecord = { navController.navigateSingleTop("record_form/$databaseId") },
                    onNavigateToEditRecord = { recordId -> navController.navigateSingleTop("record_form/$databaseId?recordId=$recordId") },
                    onNavigateToManageFields = { navController.navigateSingleTop("fields/$databaseId") }
                )
            }

            // Record Form Screen
            composable(
                route = "record_form/{databaseId}?recordId={recordId}",
                arguments = listOf(
                    navArgument("databaseId") { type = NavType.StringType },
                    navArgument("recordId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) { backStackEntry ->
                val databaseId = backStackEntry.arguments?.getString("databaseId") ?: ""
                val recordId = backStackEntry.arguments?.getString("recordId")
                val vm: RecordFormViewModel = viewModel(
                    key = "record_form_${databaseId}_$recordId",
                    factory = RecordFormViewModel.Factory(
                        databaseId,
                        recordId,
                        container.schemaRepository,
                        container.recordRepository
                    )
                )
                RecordFormScreen(
                    viewModel = vm,
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            // Field List Screen
            composable(
                route = "fields/{databaseId}",
                arguments = listOf(navArgument("databaseId") { type = NavType.StringType })
            ) { backStackEntry ->
                val databaseId = backStackEntry.arguments?.getString("databaseId") ?: ""
                val vm: FieldListViewModel = viewModel(
                    key = "fields_$databaseId",
                    factory = FieldListViewModel.Factory(databaseId, container.schemaRepository)
                )
                FieldListScreen(
                    viewModel = vm,
                    onNavigateBack = { navController.popBackStack() },
                    onNavigateToCreateField = { navController.navigateSingleTop("field_form/$databaseId") },
                    onNavigateToEditField = { fieldId -> navController.navigateSingleTop("field_form/$databaseId?fieldId=$fieldId") }
                )
            }

            // Field Form Screen
            composable(
                route = "field_form/{databaseId}?fieldId={fieldId}",
                arguments = listOf(
                    navArgument("databaseId") { type = NavType.StringType },
                    navArgument("fieldId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) { backStackEntry ->
                val databaseId = backStackEntry.arguments?.getString("databaseId") ?: ""
                val fieldId = backStackEntry.arguments?.getString("fieldId")
                val parentEntry = remember(backStackEntry) {
                    try {
                        navController.getBackStackEntry("fields/$databaseId")
                    } catch (_: Exception) {
                        null
                    }
                }
                val vm: FieldListViewModel = if (parentEntry != null) {
                    viewModel(
                        viewModelStoreOwner = parentEntry,
                        key = "fields_$databaseId",
                        factory = FieldListViewModel.Factory(databaseId, container.schemaRepository)
                    )
                } else {
                    viewModel(
                        key = "field_form_vm_$databaseId",
                        factory = FieldListViewModel.Factory(databaseId, container.schemaRepository)
                    )
                }
                FieldFormScreen(
                    viewModel = vm,
                    fieldId = fieldId,
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            // Settings Screen
            composable("settings") {
                val vm: SettingsViewModel = viewModel(
                    factory = SettingsViewModel.Factory(
                        container.preferencesRepository,
                        container.backupRestoreService,
                        container.tempStorageService
                    )
                )
                SettingsScreen(
                    viewModel = vm,
                    onNavigateBack = { navController.popBackStack() },
                    onNavigateToImportPreview = { filePath, isExcel ->
                        val encoded = Uri.encode(filePath)
                        navController.navigateSingleTop("import_preview?filePath=$encoded&isExcel=$isExcel")
                    },
                    tempStorageService = container.tempStorageService
                )
            }

            // Import Preview Screen
            composable(
                route = "import_preview?filePath={filePath}&isExcel={isExcel}",
                arguments = listOf(
                    navArgument("filePath") { type = NavType.StringType },
                    navArgument("isExcel") { type = NavType.BoolType; defaultValue = false }
                )
            ) { backStackEntry ->
                val encodedPath = backStackEntry.arguments?.getString("filePath") ?: ""
                val filePath = Uri.decode(encodedPath)
                val isExcel = backStackEntry.arguments?.getBoolean("isExcel") ?: false

                val vm: ImportViewModel = viewModel(
                    key = "import_$filePath",
                    factory = ImportViewModel.Factory(filePath, isExcel, container.importService)
                )
                ImportPreviewScreen(
                    viewModel = vm,
                    filePath = filePath,
                    isExcel = isExcel,
                    onNavigateBack = { navController.popBackStack() },
                    onImportSuccess = {
                        navController.popBackStack("databases", inclusive = false)
                    }
                )
            }
        }
    }
}
