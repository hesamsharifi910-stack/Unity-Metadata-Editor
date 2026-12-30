package com.example.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ApkMetadataExtractor
import com.example.core.BackupEntry
import com.example.core.BackupManager
import com.example.core.FieldDefinitionItem
import com.example.core.IntegrityReport
import com.example.core.LoadedFileSource
import com.example.core.MetadataEditor
import com.example.core.MetadataErrorReason
import com.example.core.MetadataParseException
import com.example.core.MetadataParser
import com.example.core.MethodDefinitionItem
import com.example.core.ParsedMetadata
import com.example.core.PendingEditValidation
import com.example.core.StringLiteralItem
import com.example.core.TypeDefinitionItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class WorkspaceTab {
    OVERVIEW,
    STRINGS,
    CLASSES,
    METHODS,
    FIELDS
}

enum class StringFilter {
    ALL,
    MODIFIED,
    NON_EMPTY,
    UNICODE
}

data class MetadataUiState(
    val isLoading: Boolean = false,
    val loadingMessage: String = "",
    val activeTab: WorkspaceTab = WorkspaceTab.OVERVIEW,
    val metadata: ParsedMetadata? = null,
    val edits: Map<Int, String> = emptyMap(),
    val errorTitle: String? = null,
    val errorMessage: String? = null,
    val errorReason: MetadataErrorReason? = null,
    val stringQuery: String = "",
    val stringFilter: StringFilter = StringFilter.ALL,
    val filteredStrings: List<StringLiteralItem> = emptyList(),
    val classQuery: String = "",
    val filteredClasses: List<TypeDefinitionItem> = emptyList(),
    val methodQuery: String = "",
    val filteredMethods: List<MethodDefinitionItem> = emptyList(),
    val fieldQuery: String = "",
    val filteredFields: List<FieldDefinitionItem> = emptyList(),
    val editingLiteral: StringLiteralItem? = null,
    val lastIntegrityReport: IntegrityReport? = null,
    val showSaveDialog: Boolean = false,
    val pendingSaveBytes: ByteArray? = null,
    val pendingBackupSave: Boolean = false,
    val suggestedSaveName: String = "global-metadata.edited.dat",
    val backups: List<BackupEntry> = emptyList(),
    val snackbarMessage: String? = null
)

class MetadataViewModel(application: Application) : AndroidViewModel(application) {

    private val editor = MetadataEditor()
    private val backupManager = BackupManager(application)

    private val _uiState = MutableStateFlow(MetadataUiState(backups = backupManager.listBackups()))
    val uiState: StateFlow<MetadataUiState> = _uiState.asStateFlow()

    private var stringFilterJob: Job? = null
    private var classFilterJob: Job? = null
    private var methodFilterJob: Job? = null
    private var fieldFilterJob: Job? = null

    fun selectTab(tab: WorkspaceTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun loadDatFile(uri: Uri) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    loadingMessage = "در حال خواندن و بررسی هدر global-metadata.dat…",
                    errorTitle = null,
                    errorMessage = null,
                    errorReason = null
                )
            }
            val resolver = getApplication<Application>().contentResolver
            val fileName = resolveDisplayName(uri) ?: "global-metadata.dat"

            try {
                val parsed = withContext(Dispatchers.IO) {
                    val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw MetadataParseException(
                            MetadataErrorReason.IO_ERROR,
                            "امکان باز کردن فایل انتخاب‌شده وجود ندارد."
                        )
                    // Parse first to verify validity before creating a backup copy.
                    val tempParsed = MetadataParser.parse(
                        bytes = bytes,
                        fileName = fileName,
                        source = LoadedFileSource.DAT_FILE
                    )
                    val backup = backupManager.createBackup(fileName, bytes)
                    ParsedMetadata(
                        fileName = tempParsed.fileName,
                        source = tempParsed.source,
                        originalBytes = tempParsed.originalBytes,
                        header = tempParsed.header,
                        stringLiterals = tempParsed.stringLiterals,
                        typeDefinitions = tempParsed.typeDefinitions,
                        methods = tempParsed.methods,
                        fields = tempParsed.fields,
                        typeDefStride = tempParsed.typeDefStride,
                        methodStride = tempParsed.methodStride,
                        fieldStride = tempParsed.fieldStride,
                        backupPath = backup.absolutePath
                    )
                }
                applyLoadedMetadata(parsed)
            } catch (e: MetadataParseException) {
                publishParseError(e)
            } catch (e: OutOfMemoryError) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorTitle = "حافظه کافی نیست",
                        errorMessage = "حجم این فایل برای بارگذاری کامل در حافظه گوشی بیش از حد زیاد است."
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorTitle = "خطا در خواندن فایل",
                        errorMessage = e.localizedMessage ?: "خطای نامشخص در باز کردن فایل رخ داد."
                    )
                }
            }
        }
    }

    fun loadApkFile(uri: Uri) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    loadingMessage = "در حال جست‌وجو و استخراج global-metadata.dat از APK…",
                    errorTitle = null,
                    errorMessage = null,
                    errorReason = null
                )
            }
            val resolver = getApplication<Application>().contentResolver
            val apkName = resolveDisplayName(uri) ?: "game.apk"
            val displayName = "${apkName.removeSuffix(".apk")}_global-metadata.dat"

            try {
                val parsed = withContext(Dispatchers.IO) {
                    val bytes = ApkMetadataExtractor.extractMetadataBytes(resolver, uri)
                    val tempParsed = MetadataParser.parse(
                        bytes = bytes,
                        fileName = displayName,
                        source = LoadedFileSource.APK_EXTRACTED
                    )
                    val backup = backupManager.createBackup(displayName, bytes)
                    ParsedMetadata(
                        fileName = tempParsed.fileName,
                        source = tempParsed.source,
                        originalBytes = tempParsed.originalBytes,
                        header = tempParsed.header,
                        stringLiterals = tempParsed.stringLiterals,
                        typeDefinitions = tempParsed.typeDefinitions,
                        methods = tempParsed.methods,
                        fields = tempParsed.fields,
                        typeDefStride = tempParsed.typeDefStride,
                        methodStride = tempParsed.methodStride,
                        fieldStride = tempParsed.fieldStride,
                        backupPath = backup.absolutePath
                    )
                }
                applyLoadedMetadata(parsed)
            } catch (e: MetadataParseException) {
                publishParseError(e)
            } catch (e: OutOfMemoryError) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorTitle = "حافظه کافی نیست",
                        errorMessage = "حجم فایل متادیتای داخل APK بیش از حافظه در دسترس است."
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorTitle = "خطا در استخراج از APK",
                        errorMessage = e.localizedMessage ?: "ساختار فایل APK قابل خواندن نبود."
                    )
                }
            }
        }
    }

    fun loadBackup(entry: BackupEntry) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    loadingMessage = "در حال بارگذاری نسخه پشتیبان…",
                    errorTitle = null,
                    errorMessage = null
                )
            }
            try {
                val parsed = withContext(Dispatchers.IO) {
                    val bytes = backupManager.readBackupBytes(entry.absolutePath)
                    MetadataParser.parse(
                        bytes = bytes,
                        fileName = entry.fileName.removeSuffix(".bak"),
                        source = LoadedFileSource.DAT_FILE,
                        backupPath = entry.absolutePath
                    )
                }
                applyLoadedMetadata(parsed)
            } catch (e: MetadataParseException) {
                publishParseError(e)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorTitle = "خطا در بارگذاری پشتیبان",
                        errorMessage = e.localizedMessage ?: "خطای نامشخص رخ داد."
                    )
                }
            }
        }
    }

    private fun applyLoadedMetadata(parsed: ParsedMetadata) {
        _uiState.update {
            it.copy(
                isLoading = false,
                loadingMessage = "",
                metadata = parsed,
                edits = emptyMap(),
                activeTab = WorkspaceTab.OVERVIEW,
                errorTitle = null,
                errorMessage = null,
                errorReason = null,
                stringQuery = "",
                stringFilter = StringFilter.ALL,
                filteredStrings = parsed.stringLiterals,
                classQuery = "",
                filteredClasses = parsed.typeDefinitions,
                methodQuery = "",
                filteredMethods = parsed.methods,
                fieldQuery = "",
                filteredFields = parsed.fields,
                editingLiteral = null,
                lastIntegrityReport = null,
                showSaveDialog = false,
                pendingSaveBytes = null,
                suggestedSaveName = editor.suggestEditedFileName(parsed.fileName),
                backups = backupManager.listBackups(),
                snackbarMessage = "فایل با موفقیت خوانده شد و نسخه پشتیبان اصلی ذخیره گردید."
            )
        }
    }

    private fun publishParseError(e: MetadataParseException) {
        val title = when (e.reason) {
            MetadataErrorReason.INVALID_MAGIC_OR_ENCRYPTED -> "فایل محافظت‌شده یا رمزنگاری‌شده"
            MetadataErrorReason.UNSUPPORTED_VERSION -> "نسخه متادیتا پشتیبانی نمی‌شود"
            MetadataErrorReason.APK_METADATA_NOT_FOUND -> "فایل متادیتا در APK یافت نشد"
            MetadataErrorReason.EMPTY_OR_TOO_SMALL -> "فایل ناقص یا خالی"
            MetadataErrorReason.CORRUPTED_HEADER,
            MetadataErrorReason.CORRUPTED_TABLES -> "فایل خراب یا دستکاری‌شده"
            MetadataErrorReason.IO_ERROR -> "خطا در دسترسی به فایل"
        }
        _uiState.update {
            it.copy(
                isLoading = false,
                loadingMessage = "",
                errorTitle = title,
                errorMessage = e.persianMessage,
                errorReason = e.reason
            )
        }
    }

    fun closeCurrentFile() {
        _uiState.update {
            MetadataUiState(backups = backupManager.listBackups())
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorTitle = null, errorMessage = null, errorReason = null) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun onStringQueryChange(query: String) {
        _uiState.update { it.copy(stringQuery = query) }
        scheduleStringFilter()
    }

    fun onStringFilterChange(filter: StringFilter) {
        _uiState.update { it.copy(stringFilter = filter) }
        scheduleStringFilter(immediate = true)
    }

    private fun scheduleStringFilter(immediate: Boolean = false) {
        stringFilterJob?.cancel()
        stringFilterJob = viewModelScope.launch {
            if (!immediate) delay(160)
            val snapshot = _uiState.value
            val metadata = snapshot.metadata ?: return@launch
            val q = snapshot.stringQuery.trim()
            val filter = snapshot.stringFilter
            val edits = snapshot.edits

            val filtered = withContext(Dispatchers.Default) {
                metadata.stringLiterals.filter { item ->
                    val currentText = edits[item.index] ?: item.originalText
                    val matchesFilter = when (filter) {
                        StringFilter.ALL -> true
                        StringFilter.MODIFIED -> edits.containsKey(item.index)
                        StringFilter.NON_EMPTY -> currentText.isNotBlank()
                        StringFilter.UNICODE -> Formatters.containsNonAscii(currentText)
                    }
                    if (!matchesFilter) return@filter false
                    if (q.isEmpty()) return@filter true
                    currentText.contains(q, ignoreCase = true) ||
                        item.originalText.contains(q, ignoreCase = true) ||
                        item.index.toString() == q
                }
            }
            _uiState.update { it.copy(filteredStrings = filtered) }
        }
    }

    fun onClassQueryChange(query: String) {
        _uiState.update { it.copy(classQuery = query) }
        classFilterJob?.cancel()
        classFilterJob = viewModelScope.launch {
            delay(160)
            val metadata = _uiState.value.metadata ?: return@launch
            val q = query.trim()
            val filtered = withContext(Dispatchers.Default) {
                if (q.isEmpty()) metadata.typeDefinitions
                else metadata.typeDefinitions.filter {
                    it.fullName.contains(q, ignoreCase = true) || it.index.toString() == q
                }
            }
            _uiState.update { it.copy(filteredClasses = filtered) }
        }
    }

    fun onMethodQueryChange(query: String) {
        _uiState.update { it.copy(methodQuery = query) }
        methodFilterJob?.cancel()
        methodFilterJob = viewModelScope.launch {
            delay(160)
            val metadata = _uiState.value.metadata ?: return@launch
            val q = query.trim()
            val filtered = withContext(Dispatchers.Default) {
                if (q.isEmpty()) metadata.methods
                else metadata.methods.filter {
                    it.name.contains(q, ignoreCase = true) ||
                        it.declaringTypeName.contains(q, ignoreCase = true)
                }
            }
            _uiState.update { it.copy(filteredMethods = filtered) }
        }
    }

    fun onFieldQueryChange(query: String) {
        _uiState.update { it.copy(fieldQuery = query) }
        fieldFilterJob?.cancel()
        fieldFilterJob = viewModelScope.launch {
            delay(160)
            val metadata = _uiState.value.metadata ?: return@launch
            val q = query.trim()
            val filtered = withContext(Dispatchers.Default) {
                if (q.isEmpty()) metadata.fields
                else metadata.fields.filter {
                    it.name.contains(q, ignoreCase = true) || it.index.toString() == q
                }
            }
            _uiState.update { it.copy(filteredFields = filtered) }
        }
    }

    fun openEditDialog(item: StringLiteralItem) {
        _uiState.update { it.copy(editingLiteral = item) }
    }

    fun dismissEditDialog() {
        _uiState.update { it.copy(editingLiteral = null) }
    }

    fun validateLiteralEdit(item: StringLiteralItem, newText: String): PendingEditValidation {
        return editor.validateEdit(item, newText)
    }

    fun applyLiteralEdit(item: StringLiteralItem, newText: String): Boolean {
        val validation = editor.validateEdit(item, newText)
        if (!validation.isAllowed) return false

        _uiState.update { state ->
            val updatedEdits = state.edits.toMutableMap()
            if (newText == item.originalText) {
                updatedEdits.remove(item.index)
            } else {
                updatedEdits[item.index] = newText
            }
            state.copy(
                edits = updatedEdits,
                editingLiteral = null,
                snackbarMessage = if (newText == item.originalText) {
                    "متن #${item.index} به مقدار اصلی بازگردانده شد."
                } else {
                    "تغییر متن #${item.index} ثبت شد (هنوز روی فایل ذخیره نشده است)."
                }
            )
        }
        scheduleStringFilter(immediate = true)
        return true
    }

    fun discardAllEdits() {
        _uiState.update {
            it.copy(
                edits = emptyMap(),
                snackbarMessage = "همه تغییرات ذخیره‌نشده لغو شدند."
            )
        }
        scheduleStringFilter(immediate = true)
    }

    fun prepareSaveWithIntegrityCheck() {
        val state = _uiState.value
        val metadata = state.metadata ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    loadingMessage = "در حال بررسی یکپارچگی فایل ویرایش‌شده (magic number و جدول‌ها)…"
                )
            }
            val result = withContext(Dispatchers.Default) {
                val editedBytes = editor.buildEditedBytes(metadata, state.edits)
                val report = editor.verifyIntegrity(metadata, editedBytes, state.edits.size)
                editedBytes to report
            }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    loadingMessage = "",
                    pendingSaveBytes = result.first,
                    lastIntegrityReport = result.second,
                    suggestedSaveName = editor.suggestEditedFileName(metadata.fileName),
                    showSaveDialog = true
                )
            }
        }
    }

    fun dismissSaveDialog() {
        _uiState.update { it.copy(showSaveDialog = false, pendingSaveBytes = null) }
    }

    fun writePendingBytesToUri(uri: Uri) {
        val bytes = _uiState.value.pendingSaveBytes ?: return
        val report = _uiState.value.lastIntegrityReport
        if (report == null || !report.isValid) {
            _uiState.update {
                it.copy(
                    showSaveDialog = false,
                    pendingSaveBytes = null,
                    snackbarMessage = "ذخیره متوقف شد: بررسی یکپارچگی فایل ناموفق بود."
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(isLoading = true, loadingMessage = "در حال ذخیره فایل جدید…", showSaveDialog = false)
            }
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(bytes)
                        out.flush()
                    } ?: error("خروجی قابل باز کردن نیست.")
                }.isSuccess
            }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    loadingMessage = "",
                    pendingSaveBytes = null,
                    snackbarMessage = if (ok) {
                        "فایل ویرایش‌شده با موفقیت ذخیره شد. فایل اصلی دست‌نخورده باقی ماند."
                    } else {
                        "خطا در نوشتن فایل در مسیر انتخاب‌شده."
                    }
                )
            }
        }
    }

    fun writeOriginalBackupToUri(uri: Uri) {
        val metadata = _uiState.value.metadata ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(isLoading = true, loadingMessage = "در حال ذخیره نسخه پشتیبان اصلی…")
            }
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(metadata.originalBytes)
                        out.flush()
                    } ?: error("خروجی قابل باز کردن نیست.")
                }.isSuccess
            }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    loadingMessage = "",
                    snackbarMessage = if (ok) {
                        "نسخه پشتیبان اصلی با موفقیت ذخیره شد."
                    } else {
                        "خطا در ذخیره نسخه پشتیبان."
                    }
                )
            }
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            getApplication<Application>().contentResolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }
}
