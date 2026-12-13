package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppPreferencesRepository
import com.example.engine.TrackExtractionEngine
import com.example.model.CapturedTrackInput
import com.example.model.ExtractionConfig
import com.example.model.ExtractionMode
import com.example.model.FieldOrder
import com.example.model.InputSourceKind
import com.example.model.MetadataField
import com.example.model.RawMetadataBundle
import com.example.model.RepostBroadcastState
import com.example.model.RepostHistoryEntry
import com.example.model.StationRule
import com.example.service.MediaRepostService
import com.example.service.MediaRepostStateHolder
import com.example.service.NotificationListenerBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class AppTab {
    WORKBENCH,
    RULES,
    HISTORY
}

data class MainUiState(
    val activeTab: AppTab = AppTab.WORKBENCH,
    val isListenerPermissionGranted: Boolean = false,
    val isListenerConnected: Boolean = false,
    val capturedNotifications: List<CapturedTrackInput> = emptyList(),
    val recentInputs: List<CapturedTrackInput> = emptyList(),
    val selectedInputId: String? = null,
    val selectedArtworkKey: String? = null,
    val rawBundle: RawMetadataBundle = RawMetadataBundle(),
    val config: ExtractionConfig = ExtractionConfig(),
    val cleanTitle: String = "",
    val cleanArtist: String = "",
    val cleanAlbum: String = "",
    val matchedDelimiter: String? = null,
    val regexError: String? = null,
    val artistRegexError: String? = null,
    val titleRegexError: String? = null,
    val activeRuleName: String? = null,
    val rules: List<StationRule> = emptyList(),
    val history: List<RepostHistoryEntry> = emptyList(),
    val autoRepostOnIntake: Boolean = true,
    val broadcastState: RepostBroadcastState = RepostBroadcastState()
)

class WorkbenchViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = AppPreferencesRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(
        MainUiState(
            isListenerPermissionGranted = NotificationListenerBridge.isListenerPermissionGranted(application),
            isListenerConnected = NotificationListenerBridge.isConnected.value
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _snackbarMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarMessage: SharedFlow<String> = _snackbarMessage.asSharedFlow()

    init {
        viewModelScope.launch {
            combine(
                repository.rulesFlow,
                repository.historyFlow,
                repository.autoRepostOnIntakeFlow,
                MediaRepostStateHolder.state
            ) { rules, history, autoRepost, broadcast ->
                Quadruple(rules, history, autoRepost, broadcast)
            }.collect { (rules, history, autoRepost, broadcast) ->
                _uiState.update { current ->
                    current.copy(
                        rules = rules,
                        history = history,
                        autoRepostOnIntake = autoRepost,
                        broadcastState = broadcast
                    )
                }
            }
        }

        viewModelScope.launch {
            combine(
                NotificationListenerBridge.isConnected,
                NotificationListenerBridge.capturedNotifications
            ) { connected, captured ->
                connected to captured
            }.collect { (connected, captured) ->
                _uiState.update { current ->
                    val manualItems = current.recentInputs.filter { it.sourceKind != InputSourceKind.NOTIFICATION }
                    val mergedRecent = (captured + manualItems)
                        .distinctBy { it.id }
                        .sortedByDescending { it.timestampMs }
                        .take(25)

                    val baseUpdated = current.copy(
                        isListenerConnected = connected,
                        isListenerPermissionGranted = connected || NotificationListenerBridge.isListenerPermissionGranted(getApplication()),
                        capturedNotifications = captured,
                        recentInputs = mergedRecent
                    )

                    // Auto-populate workbench if it is currently empty and a notification was captured
                    if (
                        baseUpdated.rawBundle.rawTitle.isBlank() &&
                        baseUpdated.rawBundle.rawText.isBlank() &&
                        baseUpdated.rawBundle.rawSubText.isBlank() &&
                        captured.isNotEmpty()
                    ) {
                        val first = captured.first()
                        applyBundleToState(baseUpdated, first.metadata, first.id, first.artworkKey)
                    } else {
                        baseUpdated
                    }
                }
            }
        }
    }

    fun refreshListenerPermission() {
        val granted = NotificationListenerBridge.isListenerPermissionGranted(getApplication())
        val connected = NotificationListenerBridge.isConnected.value
        _uiState.update {
            it.copy(
                isListenerPermissionGranted = granted || connected,
                isListenerConnected = connected
            )
        }
    }

    fun readActiveNotifications() {
        refreshListenerPermission()
        val count = NotificationListenerBridge.requestActiveNotificationsScan()
        when {
            count < 0 -> {
                emitMessage("Enable Notification Access first so MediaNotiRepost can read active media notifications")
            }

            count == 0 -> {
                emitMessage("No active media notifications found right now")
            }

            else -> {
                val newest = NotificationListenerBridge.capturedNotifications.value.firstOrNull()
                if (newest != null) {
                    selectRecentInput(newest)
                }
                val label = if (count == 1) "1 active media notification" else "$count active media notifications"
                emitMessage("Captured $label")
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun handleIncomingShare(sharedText: String, sharedSubject: String? = null) {
        val cleaned = sharedText.trim()
        if (cleaned.isEmpty()) return

        val lines = cleaned.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val bundle = if (lines.size >= 2) {
            RawMetadataBundle(
                sourceLabel = sharedSubject?.trim().orEmpty().ifBlank { lines.first() },
                rawTitle = sharedSubject?.trim().orEmpty().ifBlank { lines.first() },
                rawText = lines.drop(1).firstOrNull().orEmpty(),
                rawSubText = lines.drop(2).firstOrNull().orEmpty(),
                rawBigText = cleaned
            )
        } else {
            RawMetadataBundle(
                sourceLabel = sharedSubject?.trim().orEmpty().ifBlank { "Shared Radio" },
                rawTitle = sharedSubject?.trim().orEmpty(),
                rawText = cleaned,
                rawBigText = cleaned
            )
        }

        ingestTrackInput(
            bundle = bundle,
            sourceKind = InputSourceKind.SHARED,
            allowAutoRepost = true
        )
    }

    fun pasteClipboardText(clipboardText: String) {
        val trimmed = clipboardText.trim()
        if (trimmed.isEmpty()) {
            emitMessage("Clipboard is empty")
            return
        }

        val lines = trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val bundle = if (lines.size >= 2) {
            RawMetadataBundle(
                sourceLabel = lines.first(),
                rawTitle = lines.first(),
                rawText = lines[1],
                rawSubText = lines.getOrNull(2).orEmpty(),
                rawBigText = trimmed
            )
        } else {
            RawMetadataBundle(
                sourceLabel = "Clipboard",
                rawTitle = "",
                rawText = trimmed,
                rawBigText = trimmed
            )
        }

        ingestTrackInput(
            bundle = bundle,
            sourceKind = InputSourceKind.CLIPBOARD,
            allowAutoRepost = true
        )
        emitMessage("Loaded track from clipboard")
    }

    fun createBlankManualEntry() {
        val blank = RawMetadataBundle(sourceLabel = "Manual Entry")
        val input = CapturedTrackInput(
            id = UUID.randomUUID().toString(),
            metadata = blank,
            timestampMs = System.currentTimeMillis(),
            sourceKind = InputSourceKind.MANUAL
        )
        _uiState.update { state ->
            state.copy(
                activeTab = AppTab.WORKBENCH,
                recentInputs = (listOf(input) + state.recentInputs).take(25),
                selectedInputId = input.id,
                selectedArtworkKey = null,
                rawBundle = blank,
                cleanTitle = "",
                cleanArtist = "",
                cleanAlbum = "",
                matchedDelimiter = null,
                regexError = null,
                activeRuleName = null
            )
        }
    }

    fun selectRecentInput(input: CapturedTrackInput) {
        _uiState.update { state ->
            applyBundleToState(state, input.metadata, input.id, input.artworkKey)
        }
    }

    fun updateRawField(field: MetadataField, value: String) {
        _uiState.update { state ->
            val updatedBundle = when (field) {
                MetadataField.TITLE -> state.rawBundle.copy(rawTitle = value)
                MetadataField.TEXT -> state.rawBundle.copy(rawText = value)
                MetadataField.SUB_TEXT -> state.rawBundle.copy(rawSubText = value)
                MetadataField.INFO_TEXT -> state.rawBundle.copy(rawInfoText = value)
                MetadataField.BIG_TEXT -> state.rawBundle.copy(rawBigText = value)
            }
            applyExtraction(state.copy(rawBundle = updatedBundle))
        }
    }

    fun updateSourceLabel(value: String) {
        _uiState.update { state ->
            val updatedBundle = state.rawBundle.copy(sourceLabel = value)
            applyExtraction(state.copy(rawBundle = updatedBundle))
        }
    }

    fun splitField(field: MetadataField) {
        _uiState.update { state ->
            val updatedConfig = state.config.copy(sourceField = field)
            applyExtraction(state.copy(config = updatedConfig))
        }
    }

    fun useFieldAsArtist(field: MetadataField) {
        _uiState.update { state ->
            val cleaned = TrackExtractionEngine.cleanText(
                state.rawBundle.valueFor(field),
                state.config
            )
            state.copy(cleanArtist = cleaned)
        }
    }

    fun useFieldAsTitle(field: MetadataField) {
        _uiState.update { state ->
            val cleaned = TrackExtractionEngine.cleanText(
                state.rawBundle.valueFor(field),
                state.config
            )
            state.copy(cleanTitle = cleaned)
        }
    }

    fun updateConfig(transform: (ExtractionConfig) -> ExtractionConfig) {
        _uiState.update { state ->
            val updated = transform(state.config)
            applyExtraction(state.copy(config = updated))
        }
    }

    fun swapCleanArtistAndTitle() {
        _uiState.update { state ->
            val updatedConfig = when (state.config.mode) {
                ExtractionMode.EASY_SPLIT -> state.config.copy(
                    fieldOrder = if (state.config.fieldOrder == FieldOrder.ARTIST_TITLE) {
                        FieldOrder.TITLE_ARTIST
                    } else {
                        FieldOrder.ARTIST_TITLE
                    }
                )

                ExtractionMode.FIELD_REGEX -> state.config.copy(
                    artistField = state.config.titleField,
                    artistRegex = state.config.titleRegex,
                    titleField = state.config.artistField,
                    titleRegex = state.config.artistRegex
                )
            }
            applyExtraction(
                state.copy(
                    cleanArtist = state.cleanTitle,
                    cleanTitle = state.cleanArtist,
                    config = updatedConfig
                )
            )
        }
    }

    fun updateCleanTitle(value: String) {
        _uiState.update { it.copy(cleanTitle = value) }
    }

    fun updateCleanArtist(value: String) {
        _uiState.update { it.copy(cleanArtist = value) }
    }

    fun updateCleanAlbum(value: String) {
        _uiState.update { it.copy(cleanAlbum = value) }
    }

    fun setAutoRepostOnIntake(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAutoRepostOnIntake(enabled)
        }
    }

    fun repostCurrentTrack() {
        val state = _uiState.value
        val title = state.cleanTitle.trim()
        val artist = state.cleanArtist.trim()
        val album = state.cleanAlbum.trim()
        val sourceApp = state.rawBundle.sourceLabel.trim().ifBlank { album.ifBlank { "Manual" } }

        if (title.isBlank() && artist.isBlank()) {
            emitMessage("Enter a song title or artist before reposting")
            return
        }

        repostTrack(
            title = title,
            artist = artist,
            album = album,
            sourceApp = sourceApp,
            artworkKey = state.selectedArtworkKey
        )
    }

    fun repostFromHistory(entry: RepostHistoryEntry) {
        _uiState.update { state ->
            state.copy(
                cleanTitle = entry.cleanTitle,
                cleanArtist = entry.cleanArtist,
                cleanAlbum = entry.cleanAlbum,
                rawBundle = state.rawBundle.copy(sourceLabel = entry.sourceApp)
            )
        }
        repostTrack(
            title = entry.cleanTitle,
            artist = entry.cleanArtist,
            album = entry.cleanAlbum,
            sourceApp = entry.sourceApp,
            artworkKey = null
        )
    }

    fun stopRepost() {
        MediaRepostService.stop(getApplication())
        emitMessage("Stopped clean media broadcast")
    }

    fun saveCurrentWorkbenchAsRule(ruleName: String, sourceFilter: String) {
        val state = _uiState.value
        val trimmedName = ruleName.trim().ifBlank {
            state.rawBundle.sourceLabel.trim().ifBlank { "Custom Station" }
        }
        val trimmedFilter = sourceFilter.trim().ifBlank {
            state.rawBundle.sourcePackage.trim()
                .ifBlank { state.rawBundle.sourceLabel.trim().lowercase() }
                .ifBlank { "*" }
        }
        val newRule = StationRule(
            id = "rule_${UUID.randomUUID()}",
            name = trimmedName,
            sourceFilter = trimmedFilter,
            enabled = true,
            config = state.config,
            sampleBundle = state.rawBundle
        )
        saveRule(newRule)
        emitMessage("Saved rule \"$trimmedName\"")
    }

    fun toggleRuleEnabled(ruleId: String, enabled: Boolean) {
        viewModelScope.launch {
            val updated = _uiState.value.rules.map { rule ->
                if (rule.id == ruleId) rule.copy(enabled = enabled) else rule
            }
            repository.saveRules(updated)
        }
    }

    fun saveRule(rule: StationRule) {
        viewModelScope.launch {
            val current = _uiState.value.rules
            val exists = current.any { it.id == rule.id }
            val updated = if (exists) {
                current.map { if (it.id == rule.id) rule else it }
            } else {
                listOf(rule) + current
            }
            repository.saveRules(updated)
        }
    }

    fun deleteRule(ruleId: String) {
        viewModelScope.launch {
            val updated = _uiState.value.rules.filterNot { it.id == ruleId }
            repository.saveRules(updated)
            emitMessage("Rule deleted")
        }
    }

    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val (json, summary) = repository.exportBackupJson()
                    val resolver = getApplication<Application>().contentResolver
                    resolver.openOutputStream(uri)?.use { stream ->
                        stream.write(json.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    } ?: throw IllegalStateException("Unable to open destination file")
                    summary
                }
            }
            result.onSuccess { summary ->
                emitMessage("Saved backup (${summary.rulesCount} rules, ${summary.historyCount} history)")
            }.onFailure { error ->
                emitMessage("Backup failed: ${error.localizedMessage ?: "unable to write file"}")
            }
        }
    }

    fun restoreBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = getApplication<Application>().contentResolver
                    val rawJson = resolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                        it.readText()
                    } ?: throw IllegalStateException("Unable to read selected file")
                    repository.importBackupJson(rawJson).getOrThrow()
                }
            }
            result.onSuccess { summary ->
                emitMessage("Restored ${summary.rulesCount} rules and ${summary.historyCount} history entries")
            }.onFailure { error ->
                emitMessage("Restore failed: ${error.localizedMessage ?: "invalid backup file"}")
            }
        }
    }

    fun testRuleInWorkbench(rule: StationRule) {
        val bundle = if (
            rule.sampleBundle.rawText.isBlank() &&
            rule.sampleBundle.rawSubText.isBlank() &&
            rule.sampleBundle.rawTitle.isBlank()
        ) {
            RawMetadataBundle(
                sourceLabel = rule.name,
                rawTitle = rule.name,
                rawText = "Artist Name - Song Title [LIVE]"
            )
        } else {
            rule.sampleBundle
        }

        val input = CapturedTrackInput(
            id = UUID.randomUUID().toString(),
            metadata = bundle,
            timestampMs = System.currentTimeMillis(),
            sourceKind = InputSourceKind.PRESET
        )

        _uiState.update { state ->
            val extracted = TrackExtractionEngine.extract(bundle, rule.config)
            state.copy(
                activeTab = AppTab.WORKBENCH,
                recentInputs = (listOf(input) + state.recentInputs).take(25),
                selectedInputId = input.id,
                selectedArtworkKey = null,
                rawBundle = bundle,
                config = rule.config,
                cleanTitle = extracted.cleanTitle,
                cleanArtist = extracted.cleanArtist,
                cleanAlbum = extracted.cleanAlbum,
                matchedDelimiter = extracted.matchedDelimiter,
                regexError = extracted.regexError,
                activeRuleName = rule.name
            )
        }
        emitMessage("Loaded \"${rule.name}\" into Workbench")
    }

    fun deleteHistoryEntry(id: String) {
        viewModelScope.launch {
            repository.deleteHistoryEntry(id)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
            emitMessage("Cleared repost history")
        }
    }

    private fun ingestTrackInput(
        bundle: RawMetadataBundle,
        sourceKind: InputSourceKind,
        allowAutoRepost: Boolean
    ) {
        val input = CapturedTrackInput(
            id = UUID.randomUUID().toString(),
            metadata = bundle,
            timestampMs = System.currentTimeMillis(),
            sourceKind = sourceKind
        )

        val matchedRule = TrackExtractionEngine.findMatchingRule(bundle, _uiState.value.rules)
        val effectiveConfig = matchedRule?.config ?: _uiState.value.config
        val extracted = TrackExtractionEngine.extract(bundle, effectiveConfig)

        _uiState.update { state ->
            state.copy(
                activeTab = AppTab.WORKBENCH,
                recentInputs = (listOf(input) + state.recentInputs).take(25),
                selectedInputId = input.id,
                selectedArtworkKey = null,
                rawBundle = bundle,
                config = effectiveConfig,
                cleanTitle = extracted.cleanTitle,
                cleanArtist = extracted.cleanArtist,
                cleanAlbum = extracted.cleanAlbum,
                matchedDelimiter = extracted.matchedDelimiter,
                regexError = extracted.regexError,
                activeRuleName = matchedRule?.name
            )
        }

        if (allowAutoRepost && _uiState.value.autoRepostOnIntake) {
            if (extracted.cleanTitle.isNotBlank() || extracted.cleanArtist.isNotBlank()) {
                repostTrack(
                    title = extracted.cleanTitle,
                    artist = extracted.cleanArtist,
                    album = extracted.cleanAlbum,
                    sourceApp = bundle.sourceLabel.ifBlank { sourceKind.badge },
                    artworkKey = null
                )
            }
        }
    }

    private fun applyBundleToState(
        state: MainUiState,
        bundle: RawMetadataBundle,
        selectedInputId: String?,
        artworkKey: String?
    ): MainUiState {
        val matchedRule = TrackExtractionEngine.findMatchingRule(bundle, state.rules)
        val effectiveConfig = matchedRule?.config ?: state.config
        val extracted = TrackExtractionEngine.extract(bundle, effectiveConfig)
        return state.copy(
            selectedInputId = selectedInputId,
            selectedArtworkKey = artworkKey,
            rawBundle = bundle,
            config = effectiveConfig,
            cleanTitle = extracted.cleanTitle,
            cleanArtist = extracted.cleanArtist,
            cleanAlbum = extracted.cleanAlbum,
            matchedDelimiter = extracted.matchedDelimiter,
            regexError = extracted.regexError,
            artistRegexError = extracted.artistRegexError,
            titleRegexError = extracted.titleRegexError,
            activeRuleName = matchedRule?.name
        )
    }

    private fun applyExtraction(state: MainUiState): MainUiState {
        val extracted = TrackExtractionEngine.extract(state.rawBundle, state.config)
        return state.copy(
            cleanTitle = extracted.cleanTitle,
            cleanArtist = extracted.cleanArtist,
            cleanAlbum = extracted.cleanAlbum,
            matchedDelimiter = extracted.matchedDelimiter,
            regexError = extracted.regexError,
            artistRegexError = extracted.artistRegexError,
            titleRegexError = extracted.titleRegexError
        )
    }

    private fun repostTrack(
        title: String,
        artist: String,
        album: String,
        sourceApp: String,
        artworkKey: String?
    ) {
        MediaRepostService.startOrUpdate(
            context = getApplication(),
            title = title,
            artist = artist,
            album = album,
            sourceApp = sourceApp,
            artworkKey = artworkKey
        )

        viewModelScope.launch {
            repository.appendHistory(
                RepostHistoryEntry(
                    id = UUID.randomUUID().toString(),
                    timestampMs = System.currentTimeMillis(),
                    sourceApp = sourceApp,
                    cleanArtist = artist,
                    cleanTitle = title,
                    cleanAlbum = album
                )
            )
        }
        emitMessage("Broadcasting: ${artist.ifBlank { "Unknown" }} — ${title.ifBlank { "Track" }}")
    }

    private fun emitMessage(message: String) {
        _snackbarMessage.tryEmit(message)
    }

    private data class Quadruple<A, B, C, D>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D
    )
}
