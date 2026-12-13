package com.example.engine

import com.example.model.ExtractionConfig
import com.example.model.ExtractionMode
import com.example.model.ExtractionResult
import com.example.model.FieldOrder
import com.example.model.MetadataField
import com.example.model.RawMetadataBundle
import com.example.model.SplitMethod
import com.example.model.StationRule
import java.util.regex.PatternSyntaxException

object TrackExtractionEngine {

    private val NOW_PLAYING_PREFIX_REGEX = Regex(
        pattern = """^(?:now\s+playing|currently\s+playing|on\s+air|playing\s+now|playing|up\s+next|live\s+now|listening\s+to)\s*[:\-–—]?\s*""",
        option = RegexOption.IGNORE_CASE
    )

    private val BRACKETED_TAG_REGEX = Regex(
        pattern = """\s*(?:\[[^\]]*(?:live|fm|hd|am|radio|edit|explicit|clean|remaster|mix|version|official|session|mono|stereo|stream|\d{2,3}\.\d)[^\]]*\]|\([^)]*(?:live|fm|hd|radio\s*edit|radio\s*mix|explicit|clean|remaster|single\s*edit|album\s*version|official|session)[^)]*\))""",
        option = RegexOption.IGNORE_CASE
    )

    private val AUTO_DELIMITERS = listOf(
        " — ",
        " – ",
        " - ",
        " | ",
        " / ",
        " : ",
        " by ",
        "—",
        "–",
        "|",
        "/",
        ":",
        "-"
    )

    private val BY_WORD_REGEX = Regex("""\s+by\s+""", RegexOption.IGNORE_CASE)

    fun extract(
        bundle: RawMetadataBundle,
        config: ExtractionConfig
    ): ExtractionResult {
        return when (config.mode) {
            ExtractionMode.EASY_SPLIT -> extractEasySplit(bundle, config)
            ExtractionMode.FIELD_REGEX -> extractFieldRegex(bundle, config)
        }
    }

    private fun extractFieldRegex(
        bundle: RawMetadataBundle,
        config: ExtractionConfig
    ): ExtractionResult {
        val artistRaw = bundle.valueFor(config.artistField)
        val titleRaw = bundle.valueFor(config.titleField)

        val (artistExtracted, artistErr) = applyRegexExtract(artistRaw, config.artistRegex, config)
        val (titleExtracted, titleErr) = applyRegexExtract(titleRaw, config.titleRegex, config)

        val cleanArtist = cleanText(artistExtracted, config)
        val cleanTitle = cleanText(titleExtracted, config)
        val cleanAlbum = resolveAlbum(
            bundle = bundle,
            config = config,
            cleanTitle = cleanTitle,
            cleanArtist = cleanArtist,
            usedFields = setOf(config.artistField, config.titleField)
        )

        return ExtractionResult(
            cleanTitle = cleanTitle,
            cleanArtist = cleanArtist,
            cleanAlbum = cleanAlbum,
            matchedDelimiter = "Field + Regex",
            artistRegexError = artistErr,
            titleRegexError = titleErr
        )
    }

    private fun applyRegexExtract(
        rawValue: String,
        pattern: String,
        config: ExtractionConfig
    ): Pair<String, String?> {
        val trimmedInput = rawValue.trim()
        if (trimmedInput.isEmpty()) return "" to null

        val prepared = if (config.stripNowPlayingPrefix) {
            stripNowPlayingPrefix(trimmedInput)
        } else {
            trimmedInput
        }

        val trimmedPattern = pattern.trim()
        if (trimmedPattern.isEmpty()) {
            return prepared to null
        }

        return try {
            val regex = Regex(trimmedPattern)
            val match = regex.find(prepared)
            if (match != null) {
                val extracted = if (match.groupValues.size > 1) {
                    match.groupValues.drop(1).firstOrNull { it.isNotBlank() } ?: match.value
                } else {
                    match.value
                }
                extracted to null
            } else {
                "" to null
            }
        } catch (e: PatternSyntaxException) {
            prepared to (e.description ?: "Invalid regex pattern")
        }
    }

    private fun extractEasySplit(
        bundle: RawMetadataBundle,
        config: ExtractionConfig
    ): ExtractionResult {
        val rawSource = bundle.valueFor(config.sourceField).trim()
        val preparedSource = if (config.stripNowPlayingPrefix) {
            stripNowPlayingPrefix(rawSource)
        } else {
            rawSource
        }

        if (preparedSource.isBlank()) {
            val fallbackTitle = cleanText(bundle.rawTitle, config)
            val fallbackArtist = cleanText(bundle.rawText, config)
            return ExtractionResult(
                cleanTitle = fallbackTitle,
                cleanArtist = fallbackArtist,
                cleanAlbum = resolveAlbum(bundle, config, fallbackTitle, fallbackArtist, setOf(config.sourceField))
            )
        }

        var firstPart = ""
        var secondPart = ""
        var matchedDelimiter: String? = null
        var regexError: String? = null

        when (config.splitMethod) {
            SplitMethod.AUTO -> {
                val split = autoSplit(preparedSource)
                if (split != null) {
                    firstPart = split.first
                    secondPart = split.second
                    matchedDelimiter = split.delimiter
                } else {
                    firstPart = preparedSource
                    secondPart = ""
                }
            }

            SplitMethod.CUSTOM_DELIMITER -> {
                val delim = config.customDelimiter
                if (delim.isNotEmpty()) {
                    val idx = preparedSource.indexOf(delim, ignoreCase = delim.trim().equals("by", ignoreCase = true))
                    if (idx >= 0) {
                        firstPart = preparedSource.substring(0, idx)
                        secondPart = preparedSource.substring(idx + delim.length)
                        matchedDelimiter = delim
                    } else {
                        firstPart = preparedSource
                    }
                } else {
                    firstPart = preparedSource
                }
            }

            SplitMethod.REGEX -> {
                try {
                    val regex = Regex(config.regexPattern)
                    val match = regex.find(preparedSource)
                    if (match != null && match.groupValues.size >= 3) {
                        firstPart = match.groupValues[1]
                        secondPart = match.groupValues[2]
                        matchedDelimiter = "Regex"
                    } else if (match != null && match.groupValues.size == 2) {
                        firstPart = match.groupValues[1]
                        matchedDelimiter = "Regex"
                    } else {
                        firstPart = preparedSource
                    }
                } catch (e: PatternSyntaxException) {
                    regexError = e.description ?: "Invalid regex pattern"
                    firstPart = preparedSource
                }
            }
        }

        val (rawArtist, rawTitle) = if (secondPart.isBlank()) {
            val companion = when (config.sourceField) {
                MetadataField.TITLE -> bundle.rawText.ifBlank { bundle.rawSubText }
                MetadataField.TEXT -> bundle.rawTitle.ifBlank { bundle.rawSubText }
                else -> bundle.rawTitle.ifBlank { bundle.rawText }
            }
            if (config.fieldOrder == FieldOrder.ARTIST_TITLE) {
                if (config.sourceField == MetadataField.TITLE) companion to firstPart
                else firstPart to companion
            } else {
                if (config.sourceField == MetadataField.TITLE) companion to firstPart
                else companion to firstPart
            }
        } else {
            when (config.fieldOrder) {
                FieldOrder.ARTIST_TITLE -> firstPart to secondPart
                FieldOrder.TITLE_ARTIST -> secondPart to firstPart
            }
        }

        val cleanArtist = cleanText(rawArtist, config)
        val cleanTitle = cleanText(rawTitle, config)
        val cleanAlbum = resolveAlbum(bundle, config, cleanTitle, cleanArtist, setOf(config.sourceField))

        return ExtractionResult(
            cleanTitle = cleanTitle,
            cleanArtist = cleanArtist,
            cleanAlbum = cleanAlbum,
            matchedDelimiter = matchedDelimiter,
            regexError = regexError
        )
    }

    fun findMatchingRule(
        bundle: RawMetadataBundle,
        rules: List<StationRule>
    ): StationRule? {
        val enabledRules = rules.filter { it.enabled }
        val haystack = listOf(
            bundle.sourceLabel,
            bundle.sourcePackage,
            bundle.rawTitle,
            bundle.rawSubText,
            bundle.rawInfoText
        ).joinToString(" ").lowercase()

        val specificMatch = enabledRules
            .filter { it.sourceFilter.isNotBlank() && it.sourceFilter.trim() != "*" }
            .firstOrNull { rule ->
                rule.sourceFilter
                    .split(",")
                    .map { it.trim().lowercase() }
                    .filter { it.isNotEmpty() }
                    .any { token -> haystack.contains(token) }
            }

        if (specificMatch != null) return specificMatch

        return enabledRules.firstOrNull {
            it.sourceFilter.isBlank() || it.sourceFilter.trim() == "*"
        }
    }

    fun cleanText(value: String, config: ExtractionConfig): String {
        var result = value.trim()
        if (result.isEmpty()) return ""

        if (config.stripNowPlayingPrefix) {
            result = stripNowPlayingPrefix(result)
        }
        if (config.stripBracketedTags) {
            result = result.replace(BRACKETED_TAG_REGEX, "")
        }

        return result
            .replace(Regex("""\s{2,}"""), " ")
            .trim(' ', '-', '–', '—', '|', ':', '/', '"', '\'')
    }

    private fun stripNowPlayingPrefix(value: String): String {
        return value.replace(NOW_PLAYING_PREFIX_REGEX, "").trim()
    }

    private fun resolveAlbum(
        bundle: RawMetadataBundle,
        config: ExtractionConfig,
        cleanTitle: String,
        cleanArtist: String,
        usedFields: Set<MetadataField>
    ): String {
        if (!config.moveStationToAlbum) return ""

        val candidates = buildList {
            if (bundle.sourceLabel.isNotBlank()) add(bundle.sourceLabel.trim())
            if (MetadataField.TITLE !in usedFields && bundle.rawTitle.isNotBlank()) {
                add(bundle.rawTitle.trim())
            }
            if (MetadataField.SUB_TEXT !in usedFields && bundle.rawSubText.isNotBlank()) {
                add(bundle.rawSubText.trim())
            }
            if (MetadataField.INFO_TEXT !in usedFields && bundle.rawInfoText.isNotBlank()) {
                add(bundle.rawInfoText.trim())
            }
        }

        return candidates.firstOrNull { candidate ->
            val trimmed = candidate.trim()
            trimmed.isNotBlank() &&
                !trimmed.equals(cleanTitle, ignoreCase = true) &&
                !trimmed.equals(cleanArtist, ignoreCase = true)
        } ?: ""
    }

    private data class SplitMatch(
        val first: String,
        val second: String,
        val delimiter: String
    )

    private fun autoSplit(input: String): SplitMatch? {
        for (delimiter in AUTO_DELIMITERS) {
            if (delimiter == " by ") {
                val match = BY_WORD_REGEX.find(input)
                if (match != null) {
                    val left = input.substring(0, match.range.first).trim()
                    val right = input.substring(match.range.last + 1).trim()
                    if (left.isNotEmpty() && right.isNotEmpty()) {
                        return SplitMatch(left, right, "by")
                    }
                }
            } else {
                val idx = input.indexOf(delimiter)
                if (idx > 0 && idx + delimiter.length < input.length) {
                    val left = input.substring(0, idx).trim()
                    val right = input.substring(idx + delimiter.length).trim()
                    if (left.isNotEmpty() && right.isNotEmpty()) {
                        return SplitMatch(left, right, delimiter.trim().ifEmpty { delimiter })
                    }
                }
            }
        }
        return null
    }
}
