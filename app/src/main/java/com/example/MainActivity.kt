package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.MetadataViewModel
import com.example.ui.components.EditStringDialog
import com.example.ui.components.IntegrityReportDialog
import com.example.ui.components.LoadingOverlay
import com.example.ui.screens.ImportScreen
import com.example.ui.screens.WorkspaceScreen
import com.example.ui.theme.MetadataEditorTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MetadataEditorTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    MetadataEditorApp()
                }
            }
        }
    }
}

@Composable
private fun MetadataEditorApp(
    viewModel: MetadataViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.snackbarMessage) {
        val message = state.snackbarMessage
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.clearSnackbar()
        }
    }

    val datPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.loadDatFile(uri)
    }

    val apkPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.loadApkFile(uri)
    }

    val saveEditedLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            viewModel.writePendingBytesToUri(uri)
        } else {
            viewModel.dismissSaveDialog()
        }
    }

    val saveBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            viewModel.writeOriginalBackupToUri(uri)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val loaded = state.metadata
        if (loaded == null) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbarHostState) }
            ) { innerPadding ->
                ImportScreen(
                    errorTitle = state.errorTitle,
                    errorMessage = state.errorMessage,
                    backups = state.backups,
                    onPickDat = {
                        datPickerLauncher.launch(arrayOf("*/*"))
                    },
                    onPickApk = {
                        apkPickerLauncher.launch(
                            arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*")
                        )
                    },
                    onOpenBackup = viewModel::loadBackup,
                    onDismissError = viewModel::dismissError,
                    contentPadding = innerPadding
                )
            }
        } else {
            WorkspaceScreen(
                state = state,
                metadata = loaded,
                snackbarHostState = snackbarHostState,
                onSelectTab = viewModel::selectTab,
                onCloseFile = viewModel::closeCurrentFile,
                onRequestSave = viewModel::prepareSaveWithIntegrityCheck,
                onExportBackup = {
                    val base = loaded.fileName.removeSuffix(".dat").ifBlank { "global-metadata" }
                    saveBackupLauncher.launch("${base}.original.bak.dat")
                },
                onDiscardEdits = viewModel::discardAllEdits,
                onStringQueryChange = viewModel::onStringQueryChange,
                onStringFilterChange = viewModel::onStringFilterChange,
                onEditString = viewModel::openEditDialog,
                onClassQueryChange = viewModel::onClassQueryChange,
                onMethodQueryChange = viewModel::onMethodQueryChange,
                onFieldQueryChange = viewModel::onFieldQueryChange
            )
        }

        val editingItem = state.editingLiteral
        if (editingItem != null) {
            val currentText = state.edits[editingItem.index] ?: editingItem.originalText
            EditStringDialog(
                item = editingItem,
                currentValue = currentText,
                validate = viewModel::validateLiteralEdit,
                onApply = { newText -> viewModel.applyLiteralEdit(editingItem, newText) },
                onDismiss = viewModel::dismissEditDialog
            )
        }

        val integrityReport = state.lastIntegrityReport
        if (state.showSaveDialog && integrityReport != null) {
            IntegrityReportDialog(
                report = integrityReport,
                suggestedFileName = state.suggestedSaveName,
                onConfirmSave = {
                    saveEditedLauncher.launch(state.suggestedSaveName)
                },
                onDismiss = viewModel::dismissSaveDialog
            )
        }

        if (state.isLoading) {
            LoadingOverlay(message = state.loadingMessage)
        }
    }
}
