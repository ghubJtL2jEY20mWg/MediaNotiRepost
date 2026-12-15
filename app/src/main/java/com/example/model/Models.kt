package com.example.model

enum class MetadataField(val displayLabel: String) {
    TITLE("Raw Title"),
    TEXT("Raw Artist"),
    SUB_TEXT("Raw SubText"),
    INFO_TEXT("Raw InfoText"),
    BIG_TEXT("Raw BigText");

    companion object {
        val activeFields: List<MetadataField> = listOf(TITLE, TEXT)
    }
}

enum class ExtractionMode(val displayLabel: String) {
    OFF("Off"),
    EASY_SPLIT("Easy Split"),
    FIELD_REGEX("Field + RegexExtract")
}

enum class SplitMethod(val displayLabel: String) {
    AUTO("Auto-detect"),
    CUSTOM_DELIMITER("Custom Delimiter"),
    REGEX("Regex")
}

enum class FieldOrder(val displayLabel: String) {
    ARTIST_TITLE("Artist → Title"),
    TITLE_ARTIST("Title → Artist")
}

enum class InputSourceKind(val badge: String) {
    NOTIFICATION("Notification"),
    SHARED("Shared"),
    CLIPBOARD("Clipboard"),
    MANUAL("Manual"),
    PRESET("Station Test")
}

data class RawMetadataBundle(
    val sourceLabel: String = "",
    val sourcePackage: String = "",
    val rawTitle: String = "",
    val rawText: String = "",
    val rawSubText: String = "",
    val rawInfoText: String = "",
    val rawBigText: String = ""
) {
    fun valueFor(field: MetadataField): String = when (field) {
        MetadataField.TITLE -> rawTitle
        MetadataField.TEXT -> rawText
        MetadataField.SUB_TEXT -> rawSubText
        MetadataField.INFO_TEXT -> rawInfoText
        MetadataField.BIG_TEXT -> rawBigText
    }
}

data class CapturedTrackInput(
    val id: String,
    val metadata: RawMetadataBundle,
    val timestampMs: Long,
    val sourceKind: InputSourceKind
) {
    val displayName: String
        get() = metadata.sourceLabel.ifBlank {
            metadata.sourcePackage.ifBlank { sourceKind.badge }
        }

    val shortSummary: String
        get() {
            val primary = metadata.rawText.ifBlank {
                metadata.rawSubText.ifBlank {
                    metadata.rawTitle.ifBlank { metadata.rawBigText }
                }
            }
            val label = displayName
            return if (primary.isNotBlank()) "$label · $primary" else label
        }
}

data class ExtractionConfig(
    val mode: ExtractionMode = ExtractionMode.EASY_SPLIT,
    val sourceField: MetadataField = MetadataField.TEXT,
    val splitMethod: SplitMethod = SplitMethod.AUTO,
    val customDelimiter: String = " - ",
    val regexPattern: String = """^(.+?)\s*[-–—|:/]\s*(.+)$""",
    val fieldOrder: FieldOrder = FieldOrder.ARTIST_TITLE,
    val artistField: MetadataField = MetadataField.TEXT,
    val artistRegex: String = "",
    val titleField: MetadataField = MetadataField.TITLE,
    val titleRegex: String = "",
    val stripNowPlayingPrefix: Boolean = true,
    val stripBracketedTags: Boolean = true
)

data class ExtractionResult(
    val cleanTitle: String = "",
    val cleanArtist: String = "",
    val matchedDelimiter: String? = null,
    val regexError: String? = null,
    val artistRegexError: String? = null,
    val titleRegexError: String? = null
)

data class StationRule(
    val id: String,
    val name: String,
    val sourceFilter: String,
    val enabled: Boolean = true,
    val config: ExtractionConfig = ExtractionConfig(),
    val sampleBundle: RawMetadataBundle = RawMetadataBundle()
)

data class RepostHistoryEntry(
    val id: String,
    val timestampMs: Long,
    val sourceApp: String,
    val cleanArtist: String,
    val cleanTitle: String
)

data class PlaybackTiming(
    val durationMs: Long = -1L,
    val positionMs: Long = -1L,
    val playbackSpeed: Float = 1.0f,
    val isPlaying: Boolean = true,
    val positionUpdateTimeMs: Long = 0L
) {
    val hasFiniteDuration: Boolean
        get() = durationMs in 1_000L..86_400_000L
}

data class RepostBroadcastState(
    val isActive: Boolean = false,
    val title: String = "",
    val artist: String = "",
    val sourceApp: String = "",
    val updatedAtMs: Long = 0L
)
