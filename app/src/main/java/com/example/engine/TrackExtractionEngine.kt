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

    private val SPACED_ALBUM_SEPARATORS = listOf(
        " — ",
        " – ",
        " - ",
        " · ",
        " • ",
        " | "
    )

    private val ALBUM_SEPARATORS = SPACED_ALBUM_SEPARATORS + listOf(
        " / ",
        "—",
        "–",
        "·",
        "•",
        "|",
        "/",
        "-"
    )

    fun stripAlbumFromArtist(artist: String, album: String): String {
        val trimmedArtist = artist.trim()
        val trimmedAlbum = album.trim()
        if (trimmedArtist.isEmpty() || trimmedAlbum.isEmpty()) return trimmedArtist

        for (sep in ALBUM_SEPARATORS) {
            var searchFrom = 0
            while (searchFrom < trimmedArtist.length) {
                val idx = trimmedArtist.indexOf(sep, startIndex = searchFrom)
                if (idx < 0) break
                val left = trimmedArtist.substring(0, idx).trim()
                val right = trimmedArtist.substring(idx + sep.length).trim()
                if (left.isNotEmpty() && right.isNotEmpty() && matchesAlbumSuffix(right, trimmedAlbum)) {
                    return left
                }
                searchFrom = idx + sep.length
            }
        }
        return trimmedArtist
    }

    fun resolvePreferredArtistText(
        rawText: String,
        rawTitle: String,
        sessionTitle: String,
        sessionArtist: String,
        sessionAlbum: String,
        hasFiniteDuration: Boolean
    ): String {
        val trimmedRawText = rawText.trim()
        val trimmedSessionAlbum = sessionAlbum.trim()
        val effectiveTitle = sessionTitle.trim().ifBlank { rawTitle.trim() }
        val cleanedSessionArtist = stripAlbumFromArtist(sessionArtist, trimmedSessionAlbum)

        if (hasFiniteDuration) {
            if (cleanedSessionArtist.isNotBlank()) {
                return if (trimmedSessionAlbum.isBlank() && effectiveTitle.isNotBlank()) {
                    stripTrailingSpacedSeparator(cleanedSessionArtist)
                } else {
                    cleanedSessionArtist
                }
            }
            val cleanedRaw = stripAlbumFromArtist(trimmedRawText, trimmedSessionAlbum)
            return if (effectiveTitle.isNotBlank()) {
                stripTrailingSpacedSeparator(cleanedRaw)
            } else {
                cleanedRaw
            }
        }

        if (trimmedRawText.isBlank()) {
            return cleanedSessionArtist
        }

        return stripAlbumFromArtist(trimmedRawText, trimmedSessionAlbum)
    }

    private fun matchesAlbumSuffix(candidateRight: String, album: String): Boolean {
        if (candidateRight.equals(album, ignoreCase = true)) return true
        val rightBase = candidateRight.trimEnd('.', '…', ' ')
        if (rightBase.length >= 4 && album.startsWith(rightBase, ignoreCase = true)) return true
        if (album.length >= 4 && rightBase.startsWith(album, ignoreCase = true)) return true
        return false
    }

    private fun stripTrailingSpacedSeparator(value: String): String {
        val trimmed = value.trim()
        for (sep in SPACED_ALBUM_SEPARATORS) {
            val idx = trimmed.indexOf(sep)
            if (idx > 0 && idx + sep.length < trimmed.length) {
                val left = trimmed.substring(0, idx).trim()
                if (left.isNotEmpty()) return left
            }
        }
        return trimmed
    }

    fun extract(
        bundle: RawMetadataBundle,
        config: ExtractionConfig
    ): ExtractionResult {
        return when (config.mode) {
            ExtractionMode.OFF -> ExtractionResult(
                cleanTitle = bundle.rawTitle.trim(),
                cleanArtist = bundle.rawText.trim(),
                matchedDelimiter = null
            )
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

        return ExtractionResult(
            cleanTitle = cleanTitle,
            cleanArtist = cleanArtist,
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
                cleanArtist = fallbackArtist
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

        return ExtractionResult(
            cleanTitle = cleanTitle,
            cleanArtist = cleanArtist,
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
