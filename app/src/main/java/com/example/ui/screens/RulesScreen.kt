package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.engine.TrackExtractionEngine
import com.example.model.ExtractionConfig
import com.example.model.ExtractionMode
import com.example.model.FieldOrder
import com.example.model.MetadataField
import com.example.model.RawMetadataBundle
import com.example.model.SplitMethod
import com.example.model.StationRule
import com.example.ui.components.ToggleSwitchRow
import com.example.ui.theme.RobotoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun RulesScreen(
    rules: List<StationRule>,
    onToggleRule: (String, Boolean) -> Unit,
    onSaveRule: (StationRule) -> Unit,
    onDeleteRule: (String) -> Unit,
    onSaveBackup: (Uri) -> Unit,
    onRestoreBackup: (Uri) -> Unit,
    onLoadInWorkbench: (StationRule) -> Unit,
    modifier: Modifier = Modifier
) {
    var editingRule by remember { mutableStateOf<StationRule?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    val saveBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) onSaveBackup(uri)
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onRestoreBackup(uri)
    }

    val launchSaveBackup: () -> Unit = {
        val dateStamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        saveBackupLauncher.launch("uncute_media_noti_repost_backup_$dateStamp.json")
    }

    val launchRestoreBackup: () -> Unit = {
        restoreBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Station Rules",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${rules.count { it.enabled }} active of ${rules.size} rules",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Button(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("add_rule_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("New Rule")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = launchSaveBackup,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("save_backup_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Upload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.btn_save_backup),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = launchRestoreBackup,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("restore_backup_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.btn_restore_backup),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (rules.isEmpty()) {
                EmptyRulesPlaceholder(
                    onCreateRule = { showCreateDialog = true },
                    onRestoreBackup = launchRestoreBackup
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(items = rules, key = { it.id }) { rule ->
                        StationRuleCard(
                            rule = rule,
                            onToggle = { enabled -> onToggleRule(rule.id, enabled) },
                            onEdit = { editingRule = rule },
                            onDelete = { onDeleteRule(rule.id) },
                            onLoadInWorkbench = { onLoadInWorkbench(rule) }
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        RuleEditorDialog(
            initialRule = null,
            onDismiss = { showCreateDialog = false },
            onSave = { newRule ->
                onSaveRule(newRule)
                showCreateDialog = false
            }
        )
    }

    editingRule?.let { target ->
        RuleEditorDialog(
            initialRule = target,
            onDismiss = { editingRule = null },
            onSave = { updated ->
                onSaveRule(updated)
                editingRule = null
            }
        )
    }
}

@Composable
private fun StationRuleCard(
    rule: StationRule,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onLoadInWorkbench: () -> Unit
) {
    var showLiveTest by remember { mutableStateOf(false) }
    var testInputText by remember(rule.id) {
        mutableStateOf(
            rule.sampleBundle.valueFor(rule.config.sourceField)
                .ifBlank { rule.sampleBundle.rawText }
                .ifBlank { "Now Playing: Khruangbin - Time (You and I) [LIVE]" }
        )
    }

    val liveTestBundle = remember(testInputText, rule.config.sourceField, rule.sampleBundle) {
        val base = rule.sampleBundle.copy(sourceLabel = rule.sampleBundle.sourceLabel.ifBlank { rule.name })
        when (rule.config.sourceField) {
            MetadataField.TITLE -> base.copy(rawTitle = testInputText)
            MetadataField.TEXT -> base.copy(rawText = testInputText)
            MetadataField.SUB_TEXT -> base.copy(rawSubText = testInputText)
            MetadataField.INFO_TEXT -> base.copy(rawInfoText = testInputText)
            MetadataField.BIG_TEXT -> base.copy(rawBigText = testInputText)
        }
    }
    val liveResult = remember(liveTestBundle, rule.config) {
        TrackExtractionEngine.extract(liveTestBundle, rule.config)
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (rule.enabled) {
                MaterialTheme.colorScheme.outlineVariant
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("rule_card_${rule.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = rule.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Filter: ${rule.sourceFilter.ifBlank { "*" }}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Switch(
                    checked = rule.enabled,
                    onCheckedChange = onToggle,
                    modifier = Modifier.testTag("rule_switch_${rule.id}")
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when (rule.config.mode) {
                    ExtractionMode.OFF -> {
                        RuleTagChip("Off")
                    }
                    ExtractionMode.FIELD_REGEX -> {
                        RuleTagChip("Field + Regex")
                        RuleTagChip("Artist: ${rule.config.artistField.displayLabel.removePrefix("Raw ")}")
                        RuleTagChip("Title: ${rule.config.titleField.displayLabel.removePrefix("Raw ")}")
                    }
                    ExtractionMode.EASY_SPLIT -> {
                        RuleTagChip(rule.config.sourceField.displayLabel.removePrefix("Raw "))
                        RuleTagChip(
                            when (rule.config.splitMethod) {
                                SplitMethod.AUTO -> "Auto Split"
                                SplitMethod.CUSTOM_DELIMITER -> "Delim \"${rule.config.customDelimiter}\""
                                SplitMethod.REGEX -> "Regex"
                            }
                        )
                        RuleTagChip(rule.config.fieldOrder.displayLabel)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = { showLiveTest = !showLiveTest },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("rule_live_test_${rule.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Science,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (showLiveTest) "Hide Test" else "Live Test")
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = onLoadInWorkbench,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("rule_workbench_${rule.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Load rule in Workbench",
                            tint = MaterialTheme.colorScheme.secondary
                        )
                    }
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("rule_edit_${rule.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit rule"
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("rule_delete_${rule.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete rule",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            AnimatedVisibility(visible = showLiveTest) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = testInputText,
                            onValueChange = { testInputText = it },
                            label = { Text("Live Test (${rule.config.sourceField.displayLabel})") },
                            textStyle = TextStyle(fontFamily = RobotoFontFamily, fontSize = 12.sp),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("rule_live_test_input_${rule.id}")
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Title: ${liveResult.cleanTitle.ifBlank { "—" }}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Artist: ${liveResult.cleanArtist.ifBlank { "—" }}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            if (liveResult.regexError != null) {
                                Text(
                                    text = liveResult.regexError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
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
private fun RuleTagChip(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun EmptyRulesPlaceholder(
    onCreateRule: () -> Unit,
    onRestoreBackup: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp)
            )
            Text(
                text = stringResource(R.string.empty_rules_title),
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = stringResource(R.string.empty_rules_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onCreateRule) {
                    Text("Create Rule")
                }
                OutlinedButton(onClick = onRestoreBackup) {
                    Text("Restore JSON")
                }
            }
        }
    }
}

@Composable
private fun RuleEditorDialog(
    initialRule: StationRule?,
    onDismiss: () -> Unit,
    onSave: (StationRule) -> Unit
) {
    var name by remember { mutableStateOf(initialRule?.name ?: "") }
    var sourceFilter by remember { mutableStateOf(initialRule?.sourceFilter ?: "") }
    var config by remember { mutableStateOf(initialRule?.config ?: ExtractionConfig()) }
    var sampleText by remember {
        mutableStateOf(
            initialRule?.sampleBundle?.valueFor(initialRule.config.sourceField)
                ?.ifBlank { initialRule.sampleBundle.rawText }
                ?: "Now Playing: Artist Name - Song Title [LIVE]"
        )
    }

    val previewBundle = remember(name, sampleText, config.sourceField) {
        val base = RawMetadataBundle(sourceLabel = name.ifBlank { "Station" }, rawTitle = name.ifBlank { "Station FM" })
        when (config.sourceField) {
            MetadataField.TITLE -> base.copy(rawTitle = sampleText)
            MetadataField.TEXT -> base.copy(rawText = sampleText)
            MetadataField.SUB_TEXT -> base.copy(rawSubText = sampleText)
            MetadataField.INFO_TEXT -> base.copy(rawInfoText = sampleText)
            MetadataField.BIG_TEXT -> base.copy(rawBigText = sampleText)
        }
    }
    val previewResult = remember(previewBundle, config) {
        TrackExtractionEngine.extract(previewBundle, config)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialRule == null) "New Station Rule" else "Edit Station Rule") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Station Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_rule_name")
                )
                OutlinedTextField(
                    value = sourceFilter,
                    onValueChange = { sourceFilter = it },
                    label = { Text("Match Keywords (comma-separated or *)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_rule_filter")
                )

                Text("Extraction Mode", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ExtractionMode.entries.forEach { mode ->
                        val chipWeight = when (mode) {
                            ExtractionMode.OFF -> 0.58f
                            ExtractionMode.EASY_SPLIT -> 1.0f
                            ExtractionMode.FIELD_REGEX -> 1.48f
                        }
                        FilterChip(
                            selected = config.mode == mode,
                            onClick = { config = config.copy(mode = mode) },
                            label = {
                                Text(
                                    text = mode.displayLabel,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.weight(chipWeight)
                        )
                    }
                }

                if (config.mode == ExtractionMode.EASY_SPLIT) {
                    Text("Source Field", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MetadataField.activeFields.forEach { field ->
                            FilterChip(
                                selected = config.sourceField == field,
                                onClick = { config = config.copy(sourceField = field) },
                                label = { Text(field.displayLabel.removePrefix("Raw ")) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Text("Split Method", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SplitMethod.entries.forEach { method ->
                            FilterChip(
                                selected = config.splitMethod == method,
                                onClick = { config = config.copy(splitMethod = method) },
                                label = { Text(method.displayLabel) }
                            )
                        }
                    }

                    if (config.splitMethod == SplitMethod.CUSTOM_DELIMITER) {
                        OutlinedTextField(
                            value = config.customDelimiter,
                            onValueChange = { config = config.copy(customDelimiter = it) },
                            label = { Text("Custom Delimiter") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (config.splitMethod == SplitMethod.REGEX) {
                        OutlinedTextField(
                            value = config.regexPattern,
                            onValueChange = { config = config.copy(regexPattern = it) },
                            label = { Text("Regex Pattern") },
                            singleLine = true,
                            isError = previewResult.regexError != null,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Text("Field Order", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FieldOrder.entries.forEach { order ->
                            FilterChip(
                                selected = config.fieldOrder == order,
                                onClick = { config = config.copy(fieldOrder = order) },
                                label = { Text(order.displayLabel) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                } else if (config.mode == ExtractionMode.FIELD_REGEX) {
                    Text("Artist Source Field", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MetadataField.activeFields.forEach { field ->
                            FilterChip(
                                selected = config.artistField == field,
                                onClick = { config = config.copy(artistField = field) },
                                label = { Text(field.displayLabel.removePrefix("Raw ")) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = config.artistRegex,
                        onValueChange = { config = config.copy(artistRegex = it) },
                        label = { Text("Artist RegexExtract (optional)") },
                        singleLine = true,
                        isError = previewResult.artistRegexError != null,
                        textStyle = TextStyle(fontFamily = RobotoFontFamily, fontSize = 12.sp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("Title Source Field", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MetadataField.activeFields.forEach { field ->
                            FilterChip(
                                selected = config.titleField == field,
                                onClick = { config = config.copy(titleField = field) },
                                label = { Text(field.displayLabel.removePrefix("Raw ")) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = config.titleRegex,
                        onValueChange = { config = config.copy(titleRegex = it) },
                        label = { Text("Title RegexExtract (optional)") },
                        singleLine = true,
                        isError = previewResult.titleRegexError != null,
                        textStyle = TextStyle(fontFamily = RobotoFontFamily, fontSize = 12.sp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (config.mode != ExtractionMode.OFF) {
                    ToggleSwitchRow(
                        title = "Strip \"Now Playing:\" prefixes",
                        checked = config.stripNowPlayingPrefix,
                        onCheckedChange = { config = config.copy(stripNowPlayingPrefix = it) },
                        testTag = "dialog_strip_prefix"
                    )
                    ToggleSwitchRow(
                        title = "Strip [LIVE] / (Radio Edit) tags",
                        checked = config.stripBracketedTags,
                        onCheckedChange = { config = config.copy(stripBracketedTags = it) },
                        testTag = "dialog_strip_tags"
                    )
                }

                OutlinedTextField(
                    value = sampleText,
                    onValueChange = { sampleText = it },
                    label = { Text("Live Preview Input") },
                    textStyle = TextStyle(fontFamily = RobotoFontFamily, fontSize = 12.sp),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "Preview → ${previewResult.cleanArtist.ifBlank { "?" }} — ${previewResult.cleanTitle.ifBlank { "?" }}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val saved = StationRule(
                        id = initialRule?.id ?: "rule_${UUID.randomUUID()}",
                        name = name.trim().ifBlank { "Custom Station" },
                        sourceFilter = sourceFilter.trim().ifBlank { "*" },
                        enabled = initialRule?.enabled ?: true,
                        config = config,
                        sampleBundle = previewBundle
                    )
                    onSave(saved)
                },
                modifier = Modifier.testTag("dialog_save_rule_button")
            ) {
                Text("Save Rule")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
