package com.example.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PhoneCallback
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhoneCallback
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.HistoryCategory
import com.example.model.HistoryEntry
import com.example.model.HistoryFilter
import com.example.model.HistorySeverity
import com.example.ui.components.formatTimeShort
import com.example.ui.components.ringerModeLabel
import com.example.ui.theme.BrandTealDark
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    uiState: MainUiState,
    onFilterSelected: (HistoryFilter) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearHistory: () -> Unit,
    generateExportPayload: suspend (isJson: Boolean) -> String,
    onLogExportOutcome: (format: String, success: Boolean, error: String?) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var showDetails by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var pendingExportJson by remember { mutableStateOf(false) }

    val exportSuccessMsg = stringResource(R.string.history_export_success)
    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        if (uri != null) {
            val formatName = if (pendingExportJson) "JSON" else "CSV"
            scope.launch {
                try {
                    val payload = generateExportPayload(pendingExportJson)
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(payload.toByteArray(Charsets.UTF_8))
                    } ?: error("Unable to open output stream.")
                    onLogExportOutcome(formatName, true, null)
                    snackbarHostState.showSnackbar(exportSuccessMsg)
                } catch (ex: Exception) {
                    val msg = ex.message ?: "Export error"
                    onLogExportOutcome(formatName, false, msg)
                    snackbarHostState.showSnackbar(
                        context.getString(R.string.history_export_failure, msg)
                    )
                }
            }
        }
    }

    val todayLabel = stringResource(R.string.history_date_today)
    val yesterdayLabel = stringResource(R.string.history_date_yesterday)
    val visibleEntries = if (showDetails) {
        uiState.filteredHistoryEntries
    } else {
        uiState.historyEntries.filter { entry ->
            entry.category != HistoryCategory.IGNORED_EVENT &&
                entry.severity != HistorySeverity.DIAGNOSTIC
        }
    }
    val groupedEntries = remember(visibleEntries, todayLabel, yesterdayLabel) {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val yesterday = today.minusDays(1)
        val dateFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(Locale.getDefault())
        visibleEntries.groupBy { entry ->
            val date = Instant.ofEpochMilli(entry.timestampMillis).atZone(zone).toLocalDate()
            when (date) {
                today -> todayLabel
                yesterday -> yesterdayLabel
                else -> dateFormatter.format(date)
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("🕘 " + stringResource(R.string.history_title)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = BrandTealDark,
                    titleContentColor = androidx.compose.ui.graphics.Color.White,
                    navigationIconContentColor = androidx.compose.ui.graphics.Color.White
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back_action)
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = { showDetails = !showDetails },
                        modifier = Modifier.testTag("history_details_button")
                    ) {
                        Text(stringResource(R.string.history_details_button))
                    }
                    if (showDetails) {
                    IconButton(
                        onClick = { showExportDialog = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("history_export_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FileDownload,
                            contentDescription = stringResource(R.string.history_export_action)
                        )
                    }
                    IconButton(
                        onClick = { showClearDialog = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("history_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = stringResource(R.string.history_clear_action)
                        )
                    }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize()
            ) {
                if (showDetails) {
                OutlinedTextField(
                    value = uiState.historySearchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text(stringResource(R.string.history_search_hint)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (uiState.historySearchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }, modifier = Modifier.minimumInteractiveComponentSize()) {
                                Icon(
                                    imageVector = Icons.Filled.Clear,
                                    contentDescription = stringResource(R.string.cd_clear_search)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("history_search_input")
                )

                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(HistoryFilter.entries) { filter ->
                        FilterChip(
                            selected = uiState.historyFilter == filter,
                            onClick = { onFilterSelected(filter) },
                            label = { Text(filterLabel(filter)) },
                            modifier = Modifier.testTag("history_filter_${filter.name.lowercase()}")
                        )
                    }
                }

                }
                if (visibleEntries.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp)
                            .testTag("history_empty_state"),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )
                        Text(
                            text = stringResource(R.string.history_empty_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.history_empty_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("history_list"),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        groupedEntries.forEach { (dateLabel, entries) ->
                            item(key = "header_$dateLabel") {
                                Text(
                                    text = dateLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                                )
                            }
                            items(entries, key = { "${it.id}_${it.timestampMillis}_${it.eventType}" }) { entry ->
                                HistoryEntryCard(entry = entry, showDetails = showDetails)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.history_clear_dialog_title)) },
            text = { Text(stringResource(R.string.history_clear_dialog_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showClearDialog = false
                        onClearHistory()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_clear_history_button")
                ) {
                    Text(stringResource(R.string.history_clear_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.dialog_cancel))
                }
            }
        )
    }

    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = { Text(stringResource(R.string.history_export_dialog_title)) },
            text = { Text(stringResource(R.string.history_export_dialog_body)) },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            showExportDialog = false
                            pendingExportJson = true
                            createDocumentLauncher.launch("urgent_call_history.json")
                        }
                    ) {
                        Text(stringResource(R.string.history_export_json))
                    }
                    Button(
                        onClick = {
                            showExportDialog = false
                            pendingExportJson = false
                            createDocumentLauncher.launch("urgent_call_history.csv")
                        }
                    ) {
                        Text(stringResource(R.string.history_export_csv))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showExportDialog = false }) {
                    Text(stringResource(R.string.dialog_cancel))
                }
            }
        )
    }
}

@Composable
private fun filterLabel(filter: HistoryFilter): String = when (filter) {
    HistoryFilter.ALL -> stringResource(R.string.history_filter_all)
    HistoryFilter.CALLS -> stringResource(R.string.history_filter_calls)
    HistoryFilter.EMERGENCY -> stringResource(R.string.history_filter_emergency)
    HistoryFilter.PERMISSIONS -> stringResource(R.string.history_filter_permissions)
    HistoryFilter.IGNORED -> stringResource(R.string.history_filter_ignored)
    HistoryFilter.ERRORS -> stringResource(R.string.history_filter_errors)
    HistoryFilter.TESTS -> stringResource(R.string.history_filter_tests)
    HistoryFilter.SETTINGS -> stringResource(R.string.history_filter_settings)
}

@Composable
private fun HistoryEntryCard(entry: HistoryEntry, showDetails: Boolean = false) {
    var expanded by remember { mutableStateOf(false) }

    val icon = categoryIcon(entry.category, entry.severity)
    val iconTint = when (entry.severity) {
        HistorySeverity.ERROR -> MaterialTheme.colorScheme.error
        HistorySeverity.WARNING -> MaterialTheme.colorScheme.primary
        HistorySeverity.SUCCESS -> MaterialTheme.colorScheme.tertiary
        HistorySeverity.INFO -> MaterialTheme.colorScheme.secondary
        HistorySeverity.DIAGNOSTIC -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .testTag("history_entry_${entry.eventType}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val categoryText = historyCategoryLabel(entry.category)
                Icon(
                    imageVector = icon,
                    contentDescription = categoryText,
                    tint = iconTint
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = localizedHistoryMessage(entry),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = if (showDetails) {
                            "${formatTimeShort(entry.timestampMillis)} · $categoryText · ${entry.result}"
                        } else {
                            formatTimeShort(entry.timestampMillis)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = stringResource(R.string.cd_expand_details),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = expanded && showDetails) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MetaRow(stringResource(R.string.history_meta_type), entry.eventType)
                    if (!entry.reason.isNullOrBlank()) {
                        MetaRow(stringResource(R.string.history_meta_reason), entry.reason!!)
                    }
                    if (!entry.sourcePackage.isNullOrBlank()) {
                        MetaRow(stringResource(R.string.history_meta_package), entry.sourcePackage!!)
                    }
                    if (entry.previousMode != null || entry.resultingMode != null) {
                        val prevLabel = entry.previousMode?.let { ringerModeLabel(it) } ?: "?"
                        val nextLabel = entry.resultingMode?.let { ringerModeLabel(it) } ?: "?"
                        val modeDesc = "$prevLabel → $nextLabel"
                        MetaRow(stringResource(R.string.history_meta_modes), modeDesc)
                    }
                    if (entry.activeProgressCount != null) {
                        MetaRow(stringResource(R.string.history_meta_progress), entry.activeProgressCount.toString())
                    }
                    if (!entry.emergencySessionId.isNullOrBlank()) {
                        MetaRow(stringResource(R.string.history_meta_session), entry.emergencySessionId!!)
                    }
                }
            }
        }
    }
}

@Composable
private fun MetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

private fun categoryIcon(category: HistoryCategory, severity: HistorySeverity): ImageVector {
    if (severity == HistorySeverity.ERROR) return Icons.Filled.Error
    return when (category) {
        HistoryCategory.CALL_DETECTION -> Icons.AutoMirrored.Filled.PhoneCallback
        HistoryCategory.EMERGENCY_MODE -> Icons.Filled.NotificationsActive
        HistoryCategory.RINGER_CHANGE -> Icons.Filled.CheckCircle
        HistoryCategory.RESTORATION -> Icons.Filled.Restore
        HistoryCategory.COOLDOWN -> Icons.Filled.HourglassBottom
        HistoryCategory.PERMISSION -> Icons.Filled.Security
        HistoryCategory.SETUP -> Icons.Filled.Settings
        HistoryCategory.SETTING -> Icons.Filled.Settings
        HistoryCategory.TEST -> Icons.Filled.Science
        HistoryCategory.RECOVERY -> Icons.Filled.Restore
        HistoryCategory.IGNORED_EVENT -> Icons.Filled.Block
        HistoryCategory.ERROR -> Icons.Filled.Warning
        HistoryCategory.USER_ACTION -> Icons.Filled.Info
    }
}
