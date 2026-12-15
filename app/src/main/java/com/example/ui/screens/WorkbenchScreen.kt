package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.CapturedTrackInput
import com.example.model.ExtractionConfig
import com.example.model.ExtractionMode
import com.example.model.FieldOrder
import com.example.model.MetadataField
import com.example.model.SplitMethod
import com.example.ui.components.CompactTextField
import com.example.ui.components.OnAirMonitorCard
import com.example.ui.components.RawMetadataFieldRow
import com.example.ui.components.SectionHeader
import com.example.ui.components.ToggleSwitchRow
import com.example.viewmodel.MainUiState

@Composable
fun WorkbenchScreen(
    state: MainUiState,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onOpenNotificationListenerSettings: () -> Unit,
    onSelectRecentInput: (CapturedTrackInput) -> Unit,
    onConfigChange: ((ExtractionConfig) -> ExtractionConfig) -> Unit,
    onSaveRule: (String, String) -> Unit,
    onStartBroadcasting: () -> Unit,
    onStopBroadcasting: () -> Unit,
    onExitApp: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showSaveRuleDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!hasNotificationPermission) {
                PermissionWarningCard(onRequestPermission = onRequestNotificationPermission)
            }

            OnAirMonitorCard(
                broadcastState = state.broadcastState
            )

            // 2. Unified Listener & Notification + Extraction Controls Card
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                ),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (state.isListenerConnected) {
                        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    }
                )
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val listenerBadge = when {
                        state.isListenerConnected -> "Connected"
                        state.isListenerPermissionGranted -> "Enabled"
                        else -> "Access Needed"
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SectionHeader(
                            title = stringResource(R.string.section_clean_output),
                            icon = Icons.Rounded.NotificationsActive,
                            badge = listenerBadge,
                            onBadgeClick = onOpenNotificationListenerSettings,
                            badgeTestTag = "notification_access_settings_button"
                        )

                        if (state.capturedNotifications.isNotEmpty()) {
                            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    state.capturedNotifications.forEach { item ->
                                        key(item.id) {
                                            FilterChip(
                                                selected = item.id == state.selectedInputId,
                                                onClick = { onSelectRecentInput(item) },
                                                label = {
                                                    Text(
                                                        text = item.displayName,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.widthIn(max = 220.dp)
                                                    )
                                                },
                                                modifier = Modifier
                                                    .height(28.dp)
                                                    .testTag("recent_input_chip_${item.id}")
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                RawMetadataFieldRow(
                                    label = "Clean Title",
                                    value = state.cleanTitle,
                                    testTag = "clean_title_input",
                                    maxLines = 1
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                RawMetadataFieldRow(
                                    label = "Clean Artist",
                                    value = state.cleanArtist,
                                    testTag = "clean_artist_input",
                                    maxLines = 1
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                                RawMetadataFieldRow(
                                    label = "Raw Title",
                                    value = state.rawBundle.rawTitle,
                                    activeRoleLabel = activeRoleForField(MetadataField.TITLE, state.config),
                                    testTag = "raw_input_title",
                                    maxLines = 1
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                RawMetadataFieldRow(
                                    label = "Raw Artist",
                                    value = state.rawBundle.rawText,
                                    activeRoleLabel = activeRoleForField(MetadataField.TEXT, state.config),
                                    testTag = "raw_input_text",
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    val isRunning = state.broadcastState.isActive || state.autoRepostOnIntake
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showSaveRuleDialog = true },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier
                                .weight(1.15f)
                                .height(38.dp)
                                .testTag("save_station_rule_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BookmarkAdd,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.btn_save_rule),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (isRunning) {
                            FilledTonalButton(
                                onClick = onStopBroadcasting,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                ),
                                modifier = Modifier
                                    .weight(0.95f)
                                    .height(38.dp)
                                    .testTag("stop_media_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.btn_stop_repost),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else {
                            Button(
                                onClick = onStartBroadcasting,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .weight(0.95f)
                                    .height(38.dp)
                                    .testTag("repost_media_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.btn_start_repost),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onExitApp,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier
                                .weight(0.9f)
                                .height(38.dp)
                                .testTag("exit_app_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PowerSettingsNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.btn_exit_app),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SectionHeader(
                            title = stringResource(R.string.section_extraction),
                            icon = Icons.Rounded.Tune,
                            badge = when (state.config.mode) {
                                ExtractionMode.OFF -> "Off"
                                ExtractionMode.EASY_SPLIT -> state.matchedDelimiter?.let { "Split: $it" }
                                ExtractionMode.FIELD_REGEX -> "Field + Regex"
                            }
                        )

                    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                        Text(
                            text = "Extraction Mode",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
                                    selected = state.config.mode == mode,
                                    onClick = { onConfigChange { it.copy(mode = mode) } },
                                    label = {
                                        Text(
                                            text = mode.displayLabel,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(chipWeight)
                                        .testTag("extraction_mode_${mode.name.lowercase()}")
                                )
                            }
                        }
                    }

                    if (state.config.mode == ExtractionMode.EASY_SPLIT) {
                        Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                            Text(
                                text = "Source Field",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                MetadataField.activeFields.forEach { field ->
                                    FilterChip(
                                        selected = state.config.sourceField == field,
                                        onClick = { onConfigChange { it.copy(sourceField = field) } },
                                        label = { Text(field.displayLabel.removePrefix("Raw ")) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("source_field_chip_${field.name.lowercase()}")
                                    )
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                            Text(
                                text = "Split Method",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SplitMethod.entries.forEach { method ->
                                    FilterChip(
                                        selected = state.config.splitMethod == method,
                                        onClick = { onConfigChange { it.copy(splitMethod = method) } },
                                        label = {
                                            Text(
                                                text = method.displayLabel,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("split_method_${method.name.lowercase()}")
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(visible = state.config.splitMethod == SplitMethod.CUSTOM_DELIMITER) {
                            CompactTextField(
                                value = state.config.customDelimiter,
                                onValueChange = { delim ->
                                    onConfigChange { it.copy(customDelimiter = delim) }
                                },
                                label = "Custom Delimiter",
                                placeholder = "e.g. \" - \", \" / \", \" by \"",
                                testTag = "custom_delimiter_input"
                            )
                        }

                        AnimatedVisibility(visible = state.config.splitMethod == SplitMethod.REGEX) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                CompactTextField(
                                    value = state.config.regexPattern,
                                    onValueChange = { pattern ->
                                        onConfigChange { it.copy(regexPattern = pattern) }
                                    },
                                    label = "Regex with 2 Capture Groups",
                                    isError = state.regexError != null,
                                    testTag = "regex_pattern_input"
                                )
                                if (state.regexError != null) {
                                    Text(
                                        text = state.regexError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                            Text(
                                text = "Field Order",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FieldOrder.entries.forEach { order ->
                                    FilterChip(
                                        selected = state.config.fieldOrder == order,
                                        onClick = { onConfigChange { it.copy(fieldOrder = order) } },
                                        label = { Text(order.displayLabel) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("field_order_${order.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    } else if (state.config.mode == ExtractionMode.FIELD_REGEX) {
                        // Independent Field + RegexExtract Mode
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Artist Source Field",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    MetadataField.activeFields.forEach { field ->
                                        FilterChip(
                                            selected = state.config.artistField == field,
                                            onClick = { onConfigChange { it.copy(artistField = field) } },
                                            label = { Text(field.displayLabel.removePrefix("Raw ")) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("artist_field_chip_${field.name.lowercase()}")
                                        )
                                    }
                                }
                                CompactTextField(
                                    value = state.config.artistRegex,
                                    onValueChange = { regex ->
                                        onConfigChange { it.copy(artistRegex = regex) }
                                    },
                                    label = "Artist RegexExtract (optional)",
                                    placeholder = """^(.+?)\s*-\s*  (blank = full field)""",
                                    isError = state.artistRegexError != null,
                                    testTag = "artist_regex_input"
                                )
                                if (state.artistRegexError != null) {
                                    Text(
                                        text = state.artistRegexError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "Title Source Field",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    MetadataField.activeFields.forEach { field ->
                                        FilterChip(
                                            selected = state.config.titleField == field,
                                            onClick = { onConfigChange { it.copy(titleField = field) } },
                                            label = { Text(field.displayLabel.removePrefix("Raw ")) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("title_field_chip_${field.name.lowercase()}")
                                        )
                                    }
                                }
                                CompactTextField(
                                    value = state.config.titleRegex,
                                    onValueChange = { regex ->
                                        onConfigChange { it.copy(titleRegex = regex) }
                                    },
                                    label = "Title RegexExtract (optional)",
                                    placeholder = """-\s*(.+)$  (blank = full field)""",
                                    isError = state.titleRegexError != null,
                                    testTag = "title_regex_input"
                                )
                                if (state.titleRegexError != null) {
                                    Text(
                                        text = state.titleRegexError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }

                        if (state.config.mode != ExtractionMode.OFF) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                                ToggleSwitchRow(
                                    title = stringResource(R.string.toggle_strip_prefix),
                                    checked = state.config.stripNowPlayingPrefix,
                                    onCheckedChange = { checked ->
                                        onConfigChange { it.copy(stripNowPlayingPrefix = checked) }
                                    },
                                    testTag = "toggle_strip_prefix"
                                )
                                ToggleSwitchRow(
                                    title = stringResource(R.string.toggle_strip_tags),
                                    checked = state.config.stripBracketedTags,
                                    onCheckedChange = { checked ->
                                        onConfigChange { it.copy(stripBracketedTags = checked) }
                                    },
                                    testTag = "toggle_strip_tags"
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }

    if (showSaveRuleDialog) {
        SaveStationRuleDialog(
            initialName = state.rawBundle.sourceLabel,
            initialFilter = state.rawBundle.sourceLabel.lowercase(),
            onDismiss = { showSaveRuleDialog = false },
            onConfirm = { name, filter ->
                onSaveRule(name, filter)
                showSaveRuleDialog = false
            }
        )
    }
}

@Composable
private fun PermissionWarningCard(onRequestPermission: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("notification_permission_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.NotificationsActive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.permission_banner_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = stringResource(R.string.permission_banner_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                )
            }
            Button(
                onClick = onRequestPermission,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("grant_notification_permission_button")
            ) {
                Text("Allow")
            }
        }
    }
}

@Composable
private fun SaveStationRuleDialog(
    initialName: String,
    initialFilter: String,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var filter by remember { mutableStateOf(initialFilter) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save Station Rule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Station Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_rule_name_input")
                )
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    label = { Text("Match Keywords (comma-separated or *)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_rule_filter_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, filter) },
                modifier = Modifier.testTag("confirm_save_rule_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private fun activeRoleForField(field: MetadataField, config: ExtractionConfig): String? {
    return when (config.mode) {
        ExtractionMode.OFF -> null
        ExtractionMode.EASY_SPLIT -> if (config.sourceField == field) "Split Source" else null
        ExtractionMode.FIELD_REGEX -> {
            val isArtist = config.artistField == field
            val isTitle = config.titleField == field
            when {
                isArtist && isTitle -> "Artist & Title Source"
                isArtist -> "Artist Source"
                isTitle -> "Title Source"
                else -> null
            }
        }
    }
}

