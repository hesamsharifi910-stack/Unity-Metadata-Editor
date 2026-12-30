package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Functions
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.FieldDefinitionItem
import com.example.core.LoadedFileSource
import com.example.core.MethodDefinitionItem
import com.example.core.ParsedMetadata
import com.example.core.StringLiteralItem
import com.example.core.TypeDefinitionItem
import com.example.ui.Formatters
import com.example.ui.MetadataUiState
import com.example.ui.StringFilter
import com.example.ui.WorkspaceTab
import com.example.ui.components.MetricCard
import com.example.ui.components.SearchFieldBar
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily

private data class NavTabItem(
    val tab: WorkspaceTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
)

private val NAV_TABS = listOf(
    NavTabItem(WorkspaceTab.OVERVIEW, R.string.tab_overview, Icons.Filled.Info, Icons.Outlined.Info, "tab_overview"),
    NavTabItem(WorkspaceTab.STRINGS, R.string.tab_strings, Icons.Filled.TextFields, Icons.Outlined.TextFields, "tab_strings"),
    NavTabItem(WorkspaceTab.CLASSES, R.string.tab_classes, Icons.Filled.DataObject, Icons.Outlined.DataObject, "tab_classes"),
    NavTabItem(WorkspaceTab.METHODS, R.string.tab_methods, Icons.Filled.Functions, Icons.Outlined.Functions, "tab_methods"),
    NavTabItem(WorkspaceTab.FIELDS, R.string.tab_fields, Icons.Filled.Code, Icons.Outlined.Code, "tab_fields")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceScreen(
    state: MetadataUiState,
    metadata: ParsedMetadata,
    snackbarHostState: SnackbarHostState,
    onSelectTab: (WorkspaceTab) -> Unit,
    onCloseFile: () -> Unit,
    onRequestSave: () -> Unit,
    onExportBackup: () -> Unit,
    onDiscardEdits: () -> Unit,
    onStringQueryChange: (String) -> Unit,
    onStringFilterChange: (StringFilter) -> Unit,
    onEditString: (StringLiteralItem) -> Unit,
    onClassQueryChange: (String) -> Unit,
    onMethodQueryChange: (String) -> Unit,
    onFieldQueryChange: (String) -> Unit
) {
    // Handle system back cleanly across tabs before closing the file.
    BackHandler {
        if (state.activeTab != WorkspaceTab.OVERVIEW) {
            onSelectTab(WorkspaceTab.OVERVIEW)
        } else {
            onCloseFile()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 700.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onCloseFile,
                            modifier = Modifier.testTag("close_file_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back_icon)
                            )
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = metadata.fileName,
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "نسخه ${metadata.header.version} • ${Formatters.formatBytes(metadata.header.fileSize.toLong())}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        if (state.edits.isNotEmpty()) {
                            IconButton(
                                onClick = onDiscardEdits,
                                modifier = Modifier.testTag("discard_edits_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteSweep,
                                    contentDescription = stringResource(R.string.action_discard_edits),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        IconButton(
                            onClick = onRequestSave,
                            modifier = Modifier.testTag("top_save_button")
                        ) {
                            BadgedBox(
                                badge = {
                                    if (state.edits.isNotEmpty()) {
                                        Badge(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ) {
                                            Text(state.edits.size.toString())
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Save,
                                    contentDescription = stringResource(R.string.cd_save_icon),
                                    tint = if (state.edits.isNotEmpty()) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        NAV_TABS.forEach { nav ->
                            val selected = state.activeTab == nav.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { onSelectTab(nav.tab) },
                                modifier = Modifier.testTag(nav.tag),
                                icon = {
                                    Icon(
                                        imageVector = if (selected) nav.selectedIcon else nav.unselectedIcon,
                                        contentDescription = stringResource(nav.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(nav.labelRes),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        NAV_TABS.forEach { nav ->
                            val selected = state.activeTab == nav.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { onSelectTab(nav.tab) },
                                modifier = Modifier.testTag(nav.tag),
                                icon = {
                                    Icon(
                                        imageVector = if (selected) nav.selectedIcon else nav.unselectedIcon,
                                        contentDescription = stringResource(nav.labelRes)
                                    )
                                },
                                label = { Text(stringResource(nav.labelRes)) }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (state.activeTab) {
                        WorkspaceTab.OVERVIEW -> OverviewTab(
                            metadata = metadata,
                            editCount = state.edits.size,
                            onSaveAs = onRequestSave,
                            onExportBackup = onExportBackup,
                            onJumpToStrings = { onSelectTab(WorkspaceTab.STRINGS) }
                        )
                        WorkspaceTab.STRINGS -> StringsTab(
                            totalCount = metadata.stringLiterals.size,
                            items = state.filteredStrings,
                            edits = state.edits,
                            query = state.stringQuery,
                            activeFilter = state.stringFilter,
                            onQueryChange = onStringQueryChange,
                            onFilterChange = onStringFilterChange,
                            onEditItem = onEditString
                        )
                        WorkspaceTab.CLASSES -> ClassesTab(
                            totalCount = metadata.typeDefinitions.size,
                            items = state.filteredClasses,
                            query = state.classQuery,
                            onQueryChange = onClassQueryChange
                        )
                        WorkspaceTab.METHODS -> MethodsTab(
                            totalCount = metadata.methods.size,
                            items = state.filteredMethods,
                            query = state.methodQuery,
                            onQueryChange = onMethodQueryChange
                        )
                        WorkspaceTab.FIELDS -> FieldsTab(
                            totalCount = metadata.fields.size,
                            items = state.filteredFields,
                            query = state.fieldQuery,
                            onQueryChange = onFieldQueryChange
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewTab(
    metadata: ParsedMetadata,
    editCount: Int,
    onSaveAs: () -> Unit,
    onExportBackup: () -> Unit,
    onJumpToStrings: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(
                            text = if (metadata.source == LoadedFileSource.APK_EXTRACTED) {
                                "استخراج‌شده از APK"
                            } else {
                                "فایل مستقیم .dat"
                            },
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = Formatters.formatHex(metadata.header.sanity),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                    Text(
                        text = metadata.fileName,
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val headerFormatLabel = if (metadata.header.usesTripleHeader) "سه‌تایی" else "جفتی"
                    Text(
                        text = "نسخه هدر: ${metadata.header.version} ($headerFormatLabel) • اندازه هدر: ${metadata.header.headerSize} بایت • گام ساختار: T=${metadata.typeDefStride}B / M=${metadata.methodStride}B / F=${metadata.fieldStride}B",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (metadata.backupPath != null) {
                        StatusPill(
                            text = "نسخه پشتیبان اصلی ایجاد و محافظت شده است",
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            icon = Icons.Outlined.Backup
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricCard(
                    label = "حجم فایل",
                    value = Formatters.formatBytes(metadata.header.fileSize.toLong()),
                    icon = Icons.Outlined.Storage,
                    accentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    label = "نسخه متادیتا",
                    value = "v${metadata.header.version}",
                    icon = Icons.Outlined.Info,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricCard(
                    label = "تعداد متن‌ها",
                    value = Formatters.formatCount(metadata.stringLiterals.size),
                    icon = Icons.Outlined.TextFields,
                    accentColor = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onJumpToStrings() }
                )
                MetricCard(
                    label = "تعداد کلاس‌ها",
                    value = Formatters.formatCount(metadata.typeDefinitions.size),
                    icon = Icons.Outlined.DataObject,
                    accentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricCard(
                    label = "تعداد متدها",
                    value = Formatters.formatCount(metadata.methods.size),
                    icon = Icons.Outlined.Functions,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    label = "تغییرات ثبت‌شده",
                    value = Formatters.formatCount(editCount),
                    icon = Icons.Outlined.Edit,
                    accentColor = if (editCount > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onSaveAs,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("overview_save_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_save_as), maxLines = 1)
                }
                OutlinedButton(
                    onClick = onExportBackup,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("export_backup_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Outlined.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("خروجی پشتیبان", maxLines = 1)
                }
            }
        }

        item {
            Text(
                text = "جدول‌های هدر فایل (${metadata.header.tables.size} جدول)",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        items(metadata.header.tables, key = { it.index }) { table ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = table.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = table.key,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "off: ${Formatters.formatHex(table.offset)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "size: ${Formatters.formatBytes(table.size.toLong())}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (table.isValid) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error
                        )
                        if (table.count != null) {
                            Text(
                                text = "count: ${Formatters.formatCount(table.count)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StringsTab(
    totalCount: Int,
    items: List<StringLiteralItem>,
    edits: Map<Int, String>,
    query: String,
    activeFilter: StringFilter,
    onQueryChange: (String) -> Unit,
    onFilterChange: (StringFilter) -> Unit,
    onEditItem: (StringLiteralItem) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SearchFieldBar(
                query = query,
                onQueryChange = onQueryChange,
                placeholder = stringResource(R.string.search_strings_hint),
                testTag = "search_strings_input"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = activeFilter == StringFilter.ALL,
                    onClick = { onFilterChange(StringFilter.ALL) },
                    label = { Text(stringResource(R.string.filter_all)) },
                    modifier = Modifier.testTag("filter_chip_all"),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
                FilterChip(
                    selected = activeFilter == StringFilter.MODIFIED,
                    onClick = { onFilterChange(StringFilter.MODIFIED) },
                    label = { Text("${stringResource(R.string.filter_modified)} (${edits.size})") },
                    modifier = Modifier.testTag("filter_chip_modified")
                )
                FilterChip(
                    selected = activeFilter == StringFilter.NON_EMPTY,
                    onClick = { onFilterChange(StringFilter.NON_EMPTY) },
                    label = { Text(stringResource(R.string.filter_non_empty)) },
                    modifier = Modifier.testTag("filter_chip_non_empty")
                )
                FilterChip(
                    selected = activeFilter == StringFilter.UNICODE,
                    onClick = { onFilterChange(StringFilter.UNICODE) },
                    label = { Text(stringResource(R.string.filter_persian_or_unicode)) },
                    modifier = Modifier.testTag("filter_chip_unicode")
                )
            }
            Text(
                text = "نمایش ${Formatters.formatCount(items.size)} از ${Formatters.formatCount(totalCount)} متن",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (items.isEmpty()) {
            EmptyListNotice("متنی با این فیلتر یا جست‌وجو پیدا نشد.")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items, key = { it.index }) { literal ->
                    val editedText = edits[literal.index]
                    val isModified = editedText != null
                    val display = editedText ?: literal.originalText
                    val currentBytes = display.toByteArray(Charsets.UTF_8).size

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onEditItem(literal) }
                            .testTag("string_literal_card"),
                        shape = RoundedCornerShape(14.dp),
                        color = if (isModified) {
                            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.25f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isModified) {
                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "#${literal.index}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "$currentBytes/${literal.originalByteLength}B",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (isModified) {
                                        StatusPill(
                                            text = "ویرایش‌شده",
                                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                        )
                                    }
                                }
                                Text(
                                    text = display.ifEmpty { "(رشته خالی)" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (display.isEmpty()) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onEditItem(literal) },
                                modifier = Modifier.testTag("edit_literal_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = stringResource(R.string.cd_edit_icon),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassesTab(
    totalCount: Int,
    items: List<TypeDefinitionItem>,
    query: String,
    onQueryChange: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        SymbolSearchHeader(
            query = query,
            onQueryChange = onQueryChange,
            shownCount = items.size,
            totalCount = totalCount,
            unitLabel = "کلاس / نوع",
            testTag = "search_classes_input"
        )
        if (items.isEmpty()) {
            EmptyListNotice("کلاسی با این نام پیدا نشد.")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(items, key = { it.index }) { typeDef ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = typeDef.name.ifBlank { "<بدون نام>" },
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "#${typeDef.index}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (typeDef.namespace.isNotBlank()) {
                                Text(
                                    text = typeDef.namespace,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MethodsTab(
    totalCount: Int,
    items: List<MethodDefinitionItem>,
    query: String,
    onQueryChange: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        SymbolSearchHeader(
            query = query,
            onQueryChange = onQueryChange,
            shownCount = items.size,
            totalCount = totalCount,
            unitLabel = "متد",
            testTag = "search_methods_input"
        )
        if (items.isEmpty()) {
            EmptyListNotice("متدی با این نام پیدا نشد.")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(items, key = { it.index }) { method ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${method.name.ifBlank { "<بدون نام>" }}()",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "#${method.index}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (method.declaringTypeName.isNotBlank()) {
                                Text(
                                    text = method.declaringTypeName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FieldsTab(
    totalCount: Int,
    items: List<FieldDefinitionItem>,
    query: String,
    onQueryChange: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        SymbolSearchHeader(
            query = query,
            onQueryChange = onQueryChange,
            shownCount = items.size,
            totalCount = totalCount,
            unitLabel = "فیلد",
            testTag = "search_fields_input"
        )
        if (items.isEmpty()) {
            EmptyListNotice("فیلدی با این نام پیدا نشد.")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(items, key = { it.index }) { field ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = field.name.ifBlank { "<بدون نام>" },
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val typeDisplay = if (field.typeIndex == -1) "—" else field.typeIndex.toString()
                            Text(
                                text = "#${field.index} • type:$typeDisplay",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SymbolSearchHeader(
    query: String,
    onQueryChange: (String) -> Unit,
    shownCount: Int,
    totalCount: Int,
    unitLabel: String,
    testTag: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SearchFieldBar(
            query = query,
            onQueryChange = onQueryChange,
            placeholder = stringResource(R.string.search_symbols_hint),
            testTag = testTag
        )
        Text(
            text = "نمایش ${Formatters.formatCount(shownCount)} از ${Formatters.formatCount(totalCount)} $unitLabel",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun EmptyListNotice(message: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
