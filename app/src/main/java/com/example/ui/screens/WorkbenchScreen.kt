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
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import com.example.model.CapturedTrackInput
import com.example.model.ExtractionConfig
import com.example.model.ExtractionMode
import com.example.model.FieldOrder
import com.example.model.MetadataField
import com.example.model.SplitMethod
import com.example.ui.components.OnAirMonitorCard
import com.example.ui.components.RawFieldEditorItem
import com.example.ui.components.SectionHeader
import com.example.ui.components.ToggleSwitchRow
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.MainUiState

@Composable
fun WorkbenchScreen(
    state: MainUiState,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onReadActiveNotifications: () -> Unit,
    onOpenNotificationListenerSettings: () -> Unit,
    onSelectRecentInput: (CapturedTrackInput) -> Unit,
    onSourceLabelChange: (String) -> Unit,
    onRawFieldChange: (MetadataField, String) -> Unit,
    onConfigChange: ((ExtractionConfig) -> ExtractionConfig) -> Unit,
    onSwapArtistTitle: () -> Unit,
    onCleanTitleChange: (String) -> Unit,
    onCleanArtistChange: (String) -> Unit,
    onCleanAlbumChange: (String) -> Unit,
    onAutoRepostToggle: (Boolean) -> Unit,
    onSaveRule: (String, String) -> Unit,
    onRepostNow: () -> Unit,
    onStopRepost: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showSaveRuleDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (!hasNotificationPermission) {
                PermissionWarningCard(onRequestPermission = onRequestNotificationPermission)
            }

            OnAirMonitorCard(
                broadcastState = state.broadcastState,
                onStop = onStopRepost
            )

            // 1. Notification Listener & Auto-Repost Card
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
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
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val listenerBadge = when {
                        state.isListenerConnected -> "Connected"
                        state.isListenerPermissionGranted -> "Enabled"
                        else -> "Access Needed"
                    }
                    SectionHeader(
                        title = stringResource(R.string.section_listener),
                        icon = Icons.Rounded.NotificationsActive,
                        badge = listenerBadge
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onReadActiveNotifications,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("read_active_notifications_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.btn_read_active_notifications),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = onOpenNotificationListenerSettings,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("notification_access_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.btn_notification_access_settings),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    ToggleSwitchRow(
                        title = stringResource(R.string.toggle_auto_repost_intake),
                        subtitle = stringResource(R.string.toggle_auto_repost_subtitle),
                        checked = state.autoRepostOnIntake,
                        onCheckedChange = onAutoRepostToggle,
                        testTag = "auto_repost_intake_switch"
                    )

                    if (state.capturedNotifications.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            text = "Captured Media Notifications",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            state.capturedNotifications.forEach { item ->
                                FilterChip(
                                    selected = item.id == state.selectedInputId,
                                    onClick = { onSelectRecentInput(item) },
                                    label = {
                                        Text(
                                            text = item.shortSummary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 260.dp)
                                        )
                                    },
                                    modifier = Modifier.testTag("recent_input_chip_${item.id}")
                                )
                            }
                        }
                    }
                }
            }

            // 2. Raw Metadata Field Editor
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    SectionHeader(
                        title = stringResource(R.string.section_raw_fields),
                        icon = Icons.Rounded.EditNote
                    )

                    OutlinedTextField(
                        value = state.rawBundle.sourceLabel,
                        onValueChange = onSourceLabelChange,
                        label = { Text(stringResource(R.string.label_source_station)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("source_station_input")
                    )

                    RawFieldEditorItem(
                        field = MetadataField.TITLE,
                        label = stringResource(R.string.label_raw_title),
                        value = state.rawBundle.rawTitle,
                        activeRoleLabel = activeRoleForField(MetadataField.TITLE, state.config),
                        onValueChange = { onRawFieldChange(MetadataField.TITLE, it) }
                    )

                    RawFieldEditorItem(
                        field = MetadataField.TEXT,
                        label = stringResource(R.string.label_raw_text),
                        value = state.rawBundle.rawText,
                        activeRoleLabel = activeRoleForField(MetadataField.TEXT, state.config),
                        onValueChange = { onRawFieldChange(MetadataField.TEXT, it) }
                    )

                    RawFieldEditorItem(
                        field = MetadataField.SUB_TEXT,
                        label = stringResource(R.string.label_raw_subtext),
                        value = state.rawBundle.rawSubText,
                        activeRoleLabel = activeRoleForField(MetadataField.SUB_TEXT, state.config),
                        onValueChange = { onRawFieldChange(MetadataField.SUB_TEXT, it) }
                    )

                    RawFieldEditorItem(
                        field = MetadataField.INFO_TEXT,
                        label = stringResource(R.string.label_raw_infotext),
                        value = state.rawBundle.rawInfoText,
                        activeRoleLabel = activeRoleForField(MetadataField.INFO_TEXT, state.config),
                        onValueChange = { onRawFieldChange(MetadataField.INFO_TEXT, it) }
                    )

                    RawFieldEditorItem(
                        field = MetadataField.BIG_TEXT,
                        label = stringResource(R.string.label_raw_bigtext),
                        value = state.rawBundle.rawBigText,
                        activeRoleLabel = activeRoleForField(MetadataField.BIG_TEXT, state.config),
                        onValueChange = { onRawFieldChange(MetadataField.BIG_TEXT, it) },
                        singleLine = false
                    )
                }
            }

            // 3. Extraction Controls Card
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SectionHeader(
                        title = stringResource(R.string.section_extraction),
                        icon = Icons.Rounded.Tune,
                        badge = when (state.config.mode) {
                            ExtractionMode.EASY_SPLIT -> state.matchedDelimiter?.let { "Split: $it" }
                            ExtractionMode.FIELD_REGEX -> "Field + Regex"
                        }
                    )

                    Text(
                        text = "Extraction Mode",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ExtractionMode.entries.forEach { mode ->
                            FilterChip(
                                selected = state.config.mode == mode,
                                onClick = { onConfigChange { it.copy(mode = mode) } },
                                label = {
                                    Text(
                                        text = mode.displayLabel,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("extraction_mode_${mode.name.lowercase()}")
                            )
                        }
                    }

                    if (state.config.mode == ExtractionMode.EASY_SPLIT) {
                        Text(
                            text = "Source Field",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetadataField.entries.forEach { field ->
                                FilterChip(
                                    selected = state.config.sourceField == field,
                                    onClick = { onConfigChange { it.copy(sourceField = field) } },
                                    label = { Text(field.displayLabel.removePrefix("Raw ")) },
                                    modifier = Modifier.testTag("source_field_chip_${field.name.lowercase()}")
                                )
                            }
                        }

                        Text(
                            text = "Split Method",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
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

                        AnimatedVisibility(visible = state.config.splitMethod == SplitMethod.CUSTOM_DELIMITER) {
                            OutlinedTextField(
                                value = state.config.customDelimiter,
                                onValueChange = { delim ->
                                    onConfigChange { it.copy(customDelimiter = delim) }
                                },
                                label = { Text("Custom Delimiter (e.g. \" - \", \" / \", \" by \")") },
                                textStyle = TextStyle(fontFamily = MonoFontFamily, fontSize = 14.sp),
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("custom_delimiter_input")
                            )
                        }

                        AnimatedVisibility(visible = state.config.splitMethod == SplitMethod.REGEX) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                OutlinedTextField(
                                    value = state.config.regexPattern,
                                    onValueChange = { pattern ->
                                        onConfigChange { it.copy(regexPattern = pattern) }
                                    },
                                    label = { Text("Regex with 2 Capture Groups") },
                                    isError = state.regexError != null,
                                    textStyle = TextStyle(fontFamily = MonoFontFamily, fontSize = 13.sp),
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("regex_pattern_input")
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

                        Text(
                            text = "Field Order",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                    } else {
                        // Independent Field + RegexExtract Mode
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Artist Source Field",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    MetadataField.entries.forEach { field ->
                                        FilterChip(
                                            selected = state.config.artistField == field,
                                            onClick = { onConfigChange { it.copy(artistField = field) } },
                                            label = { Text(field.displayLabel.removePrefix("Raw ")) },
                                            modifier = Modifier.testTag("artist_field_chip_${field.name.lowercase()}")
                                        )
                                    }
                                }
                                OutlinedTextField(
                                    value = state.config.artistRegex,
                                    onValueChange = { regex ->
                                        onConfigChange { it.copy(artistRegex = regex) }
                                    },
                                    label = { Text("Artist RegexExtract (optional)") },
                                    placeholder = { Text("""^(.+?)\s*-\s*  (blank = full field)""") },
                                    isError = state.artistRegexError != null,
                                    textStyle = TextStyle(fontFamily = MonoFontFamily, fontSize = 13.sp),
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("artist_regex_input")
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
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Title Source Field",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    MetadataField.entries.forEach { field ->
                                        FilterChip(
                                            selected = state.config.titleField == field,
                                            onClick = { onConfigChange { it.copy(titleField = field) } },
                                            label = { Text(field.displayLabel.removePrefix("Raw ")) },
                                            modifier = Modifier.testTag("title_field_chip_${field.name.lowercase()}")
                                        )
                                    }
                                }
                                OutlinedTextField(
                                    value = state.config.titleRegex,
                                    onValueChange = { regex ->
                                        onConfigChange { it.copy(titleRegex = regex) }
                                    },
                                    label = { Text("Title RegexExtract (optional)") },
                                    placeholder = { Text("""-\s*(.+)$  (blank = full field)""") },
                                    isError = state.titleRegexError != null,
                                    textStyle = TextStyle(fontFamily = MonoFontFamily, fontSize = 13.sp),
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("title_regex_input")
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

                    FilledTonalButton(
                        onClick = onSwapArtistTitle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("swap_artist_title_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.btn_swap_artist_title))
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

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
                    ToggleSwitchRow(
                        title = stringResource(R.string.toggle_station_to_album),
                        checked = state.config.moveStationToAlbum,
                        onCheckedChange = { checked ->
                            onConfigChange { it.copy(moveStationToAlbum = checked) }
                        },
                        testTag = "toggle_station_to_album"
                    )
                }
            }

            // 4. Clean Output & Broadcast Actions Card
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SectionHeader(
                        title = stringResource(R.string.section_clean_output),
                        icon = Icons.Rounded.PlayArrow
                    )

                    OutlinedTextField(
                        value = state.cleanTitle,
                        onValueChange = onCleanTitleChange,
                        label = { Text(stringResource(R.string.label_clean_title)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("clean_title_input")
                    )

                    OutlinedTextField(
                        value = state.cleanArtist,
                        onValueChange = onCleanArtistChange,
                        label = { Text(stringResource(R.string.label_clean_artist)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("clean_artist_input")
                    )

                    OutlinedTextField(
                        value = state.cleanAlbum,
                        onValueChange = onCleanAlbumChange,
                        label = { Text(stringResource(R.string.label_clean_album)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("clean_album_input")
                    )

                    Spacer(Modifier.height(4.dp))

                    Button(
                        onClick = onRepostNow,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(vertical = 14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("repost_media_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Radio,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.btn_repost_now),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showSaveRuleDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("save_station_rule_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BookmarkAdd,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.btn_save_rule))
                        }

                        FilledTonalButton(
                            onClick = onStopRepost,
                            enabled = state.broadcastState.isActive,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("stop_media_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.btn_stop_repost))
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showSaveRuleDialog) {
        SaveStationRuleDialog(
            initialName = state.rawBundle.sourceLabel.ifBlank { state.cleanAlbum },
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

