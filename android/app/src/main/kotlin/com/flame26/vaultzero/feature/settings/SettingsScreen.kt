@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.flame26.vaultzero.feature.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.flame26.vaultzero.BuildConfig
import com.flame26.vaultzero.core.designsystem.AppRadius
import com.flame26.vaultzero.core.designsystem.AppSpacing
import com.flame26.vaultzero.core.designsystem.AppThemeMode
import com.flame26.vaultzero.core.designsystem.ThemePreset
import com.flame26.vaultzero.core.error.ErrorSanitizer
import com.flame26.vaultzero.core.storage.TempStorageService
import com.flame26.vaultzero.feature.common.VaultAppBar
import com.flame26.vaultzero.feature.common.VaultCard
import com.flame26.vaultzero.feature.common.VaultDestructiveDialog
import com.flame26.vaultzero.feature.common.VaultIconBadge
import com.flame26.vaultzero.feature.common.VaultSectionHeader
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToImportPreview: (filePath: String, isExcel: Boolean) -> Unit,
    tempStorageService: TempStorageService? = null
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val resolvedTempStorage = remember(context, tempStorageService) {
        tempStorageService ?: TempStorageService(context)
    }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var themePickerOpen by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.actionMessage) {
        uiState.actionMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearActionMessage()
        }
    }

    val csvPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let {
            scope.launch {
                val path = resolvedTempStorage.copyUriToImportTempFile(it, ".csv")?.absolutePath
                if (path != null) {
                    onNavigateToImportPreview(path, false)
                } else {
                    snackbarHostState.showSnackbar("Failed to open CSV file")
                }
            }
        }
    }

    val excelPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let {
            scope.launch {
                val path = resolvedTempStorage.copyUriToImportTempFile(it, ".xlsx")?.absolutePath
                if (path != null) {
                    onNavigateToImportPreview(path, true)
                } else {
                    snackbarHostState.showSnackbar("Failed to open Excel file")
                }
            }
        }
    }

    val restorePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let {
            scope.launch {
                try {
                    val json = resolvedTempStorage.readTextBounded(it)
                    viewModel.stageRestore(json)
                } catch (e: Exception) {
                    val msg = ErrorSanitizer.sanitize(e.message ?: "Could not read backup file")
                    snackbarHostState.showSnackbar(msg)
                }
            }
        }
    }

    fun shareBackup(file: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Vault Zero Backup")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share Backup"))
    }

    Scaffold(
        topBar = {
            VaultAppBar(
                title = "Settings",
                subtitle = "Appearance & Data Management",
                onNavigateBack = onNavigateBack
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            val isExpanded = maxWidth >= 900.dp
            val isMedium = maxWidth in 720.dp..899.dp

            if (isExpanded) {
                // Two-pane master-detail layout for tablets (>= 900dp)
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(AppSpacing.xxl),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.xxl)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.xl)
                    ) {
                        AppearanceSection(
                            currentPreset = uiState.preferences.themePreset,
                            currentMode = uiState.preferences.themeMode,
                            onOpenThemePicker = { themePickerOpen = true },
                            onSelectMode = { viewModel.setThemeMode(it) }
                        )
                        AboutFooter()
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.xl)
                    ) {
                        DataManagementSection(
                            isLoading = uiState.isLoading || uiState.isRestoring,
                            onBackup = { viewModel.exportBackup { shareBackup(it) } },
                            onRestore = { restorePicker.launch("*/*") },
                            onImportCsv = { csvPicker.launch("*/*") },
                            onImportExcel = { excelPicker.launch("*/*") }
                        )
                    }
                }
            } else {
                // Single column layout
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = if (isMedium) 640.dp else 500.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(AppSpacing.lg),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.xl)
                    ) {
                        AppearanceSection(
                            currentPreset = uiState.preferences.themePreset,
                            currentMode = uiState.preferences.themeMode,
                            onOpenThemePicker = { themePickerOpen = true },
                            onSelectMode = { viewModel.setThemeMode(it) }
                        )

                        DataManagementSection(
                            isLoading = uiState.isLoading || uiState.isRestoring,
                            onBackup = { viewModel.exportBackup { shareBackup(it) } },
                            onRestore = { restorePicker.launch("*/*") },
                            onImportCsv = { csvPicker.launch("*/*") },
                            onImportExcel = { excelPicker.launch("*/*") }
                        )

                        AboutFooter()
                    }
                }
            }
        }
    }

    if (themePickerOpen) {
        ThemePickerSheet(
            selectedPreset = uiState.preferences.themePreset,
            onSelectPreset = { viewModel.setThemePreset(it) },
            onDismissRequest = { themePickerOpen = false }
        )
    }

    uiState.pendingRestoreSummary?.let { summary ->
        val dbCount = summary.databaseCount
        val recCount = summary.recordCount
        VaultDestructiveDialog(
            title = "Restore Vault?",
            message = "This will restore $dbCount databases and $recCount records. All current databases, fields, and records will be replaced.",
            warningMessage = "Current local data will be overwritten.",
            confirmText = "Restore",
            onConfirm = { viewModel.confirmRestore {} },
            onDismissRequest = { viewModel.clearPendingRestore() }
        )
    }
}

@Composable
private fun AppearanceSection(
    currentPreset: ThemePreset,
    currentMode: AppThemeMode,
    onOpenThemePicker: () -> Unit,
    onSelectMode: (AppThemeMode) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
        VaultSectionHeader(title = "APPEARANCE")

        VaultCard(contentPadding = PaddingValues(0.dp)) {
            Column {
                // Theme Color Tile
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenThemePicker)
                        .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    VaultIconBadge(icon = Icons.Outlined.Palette)
                    Spacer(modifier = Modifier.width(AppSpacing.md))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Theme Color",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Spacer(modifier = Modifier.height(AppSpacing.xxs))
                        Text(
                            text = "${currentPreset.label} — ${currentPreset.description}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .background(color = currentPreset.seedColor, shape = CircleShape)
                                .border(
                                    width = 1.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                    shape = CircleShape
                                )
                        )
                        Icon(
                            imageVector = Icons.Outlined.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(start = 64.dp, end = AppSpacing.lg),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                    thickness = 1.dp
                )

                // Theme Mode Tile Header
                val modeSubtitle = when (currentMode) {
                    AppThemeMode.SYSTEM -> "System (Follows device setting)"
                    AppThemeMode.LIGHT -> "Light appearance"
                    AppThemeMode.DARK -> "Dark appearance"
                }
                val modeIcon = when (currentMode) {
                    AppThemeMode.DARK -> Icons.Outlined.DarkMode
                    AppThemeMode.LIGHT -> Icons.Outlined.LightMode
                    AppThemeMode.SYSTEM -> Icons.Outlined.BrightnessAuto
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    VaultIconBadge(icon = modeIcon)
                    Spacer(modifier = Modifier.width(AppSpacing.md))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Theme Mode",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Spacer(modifier = Modifier.height(AppSpacing.xxs))
                        Text(
                            text = modeSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Theme Mode Segmented Button
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = AppSpacing.lg, end = AppSpacing.lg, bottom = AppSpacing.md)
                ) {
                    val modes = listOf(
                        Triple(AppThemeMode.SYSTEM, "System", Icons.Outlined.BrightnessAuto),
                        Triple(AppThemeMode.LIGHT, "Light", Icons.Outlined.LightMode),
                        Triple(AppThemeMode.DARK, "Dark", Icons.Outlined.DarkMode)
                    )
                    modes.forEachIndexed { index, (mode, label, icon) ->
                        SegmentedButton(
                            selected = currentMode == mode,
                            onClick = { onSelectMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                            icon = {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(SegmentedButtonDefaults.IconSize)
                                )
                            },
                            label = {
                                Text(
                                    text = label,
                                    maxLines = 1,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DataManagementSection(
    isLoading: Boolean,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
    onImportCsv: () -> Unit,
    onImportExcel: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
        VaultSectionHeader(title = "DATA SAFETY & BACKUP")
        VaultCard(contentPadding = PaddingValues(0.dp)) {
            Column {
                SettingsActionTile(
                    icon = Icons.Outlined.Backup,
                    title = "Backup Vault",
                    description = "Export a copy of your vault data",
                    onClick = onBackup,
                    isLoading = isLoading
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 64.dp, end = AppSpacing.lg),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                    thickness = 1.dp
                )
                SettingsActionTile(
                    icon = Icons.Outlined.Restore,
                    title = "Restore Vault",
                    description = "Replace current data with a backup",
                    onClick = onRestore,
                    isLoading = isLoading
                )
            }
        }

        Spacer(modifier = Modifier.height(AppSpacing.sm))

        VaultSectionHeader(title = "IMPORT DATA")
        VaultCard(contentPadding = PaddingValues(0.dp)) {
            Column {
                SettingsActionTile(
                    icon = Icons.Outlined.TableChart,
                    title = "Import CSV",
                    description = "Import a CSV file into a new database",
                    onClick = onImportCsv,
                    isLoading = isLoading
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 64.dp, end = AppSpacing.lg),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                    thickness = 1.dp
                )
                SettingsActionTile(
                    icon = Icons.Outlined.Description,
                    title = "Import Excel",
                    description = "Import an Excel (.xlsx) file into a new database",
                    onClick = onImportExcel,
                    isLoading = isLoading
                )
            }
        }
    }
}

@Composable
private fun SettingsActionTile(
    icon: ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit,
    isLoading: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !isLoading, onClick = onClick)
            .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        VaultIconBadge(icon = icon)
        Spacer(modifier = Modifier.width(AppSpacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
            )
            Spacer(modifier = Modifier.height(AppSpacing.xxs))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AboutFooter(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = AppSpacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .background(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Shield,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(modifier = Modifier.height(AppSpacing.md))
        Text(
            text = "Vault Zero",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(AppSpacing.xxs))
        Text(
            text = "Version ${BuildConfig.VERSION_NAME} • Offline & Private",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(AppSpacing.xs))
        Box(modifier = Modifier.widthIn(max = 320.dp)) {
            Text(
                text = "100% offline local SQLite storage. Zero telemetry, zero cloud services. Your data never leaves your device.",
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                ),
                textAlign = TextAlign.Center
            )
        }
    }
}
