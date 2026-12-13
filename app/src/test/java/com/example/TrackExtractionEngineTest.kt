package com.example

import com.example.engine.TrackExtractionEngine
import com.example.model.ExtractionConfig
import com.example.model.ExtractionMode
import com.example.model.FieldOrder
import com.example.model.MetadataField
import com.example.model.RawMetadataBundle
import com.example.model.SplitMethod
import com.example.model.StationRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class TrackExtractionEngineTest {

    @Test
    fun `extracts artist and title while stripping prefixes and LIVE tags`() {
        val bundle = RawMetadataBundle(
            sourceLabel = "KEXP 90.3 FM",
            rawTitle = "KEXP 90.3 FM Seattle",
            rawText = "Now Playing: Khruangbin - Time (You and I) [LIVE]"
        )
        val result = TrackExtractionEngine.extract(bundle, ExtractionConfig())
        assertEquals("Khruangbin", result.cleanArtist)
        assertEquals("Time (You and I)", result.cleanTitle)
        assertEquals("KEXP 90.3 FM", result.cleanAlbum)
    }

    @Test
    fun `extracts Song by Artist order with custom delimiter`() {
        val bundle = RawMetadataBundle(
            sourceLabel = "BBC Sounds",
            rawTitle = "BBC Radio 6 Music",
            rawText = "Midnight City by M83 [FM]"
        )
        val config = ExtractionConfig(
            sourceField = MetadataField.TEXT,
            splitMethod = SplitMethod.CUSTOM_DELIMITER,
            customDelimiter = " by ",
            fieldOrder = FieldOrder.TITLE_ARTIST
        )
        val result = TrackExtractionEngine.extract(bundle, config)
        assertEquals("M83", result.cleanArtist)
        assertEquals("Midnight City", result.cleanTitle)
        assertEquals("BBC Sounds", result.cleanAlbum)
    }

    @Test
    fun `extracts track from SubText`() {
        val bundle = RawMetadataBundle(
            sourceLabel = "Radio Garden",
            rawTitle = "FIP Paris 105.1 FM",
            rawText = "Live Broadcast",
            rawSubText = "Daft Punk – Instant Crush (Radio Edit)"
        )
        val config = ExtractionConfig(sourceField = MetadataField.SUB_TEXT)
        val result = TrackExtractionEngine.extract(bundle, config)
        assertEquals("Daft Punk", result.cleanArtist)
        assertEquals("Instant Crush", result.cleanTitle)
        assertEquals("Radio Garden", result.cleanAlbum)
    }

    @Test
    fun `handles invalid regex gracefully without throwing`() {
        val bundle = RawMetadataBundle(rawText = "Boards of Canada - Roygbiv")
        val config = ExtractionConfig(
            sourceField = MetadataField.TEXT,
            splitMethod = SplitMethod.REGEX,
            regexPattern = "[unclosed"
        )
        val result = TrackExtractionEngine.extract(bundle, config)
        assertNotNull(result.regexError)
    }

    @Test
    fun `matches station rule by keyword or falls back to catch-all`() {
        val rules = listOf(
            StationRule(id = "r1", name = "SiriusXM", sourceFilter = "siriusxm"),
            StationRule(id = "r2", name = "Catch-All", sourceFilter = "*")
        )
        val sirius = RawMetadataBundle(sourceLabel = "SiriusXM", rawText = "Song / Band")
        val unknown = RawMetadataBundle(sourceLabel = "College FM", rawText = "Band - Song")

        assertEquals("r1", TrackExtractionEngine.findMatchingRule(sirius, rules)?.id)
        assertEquals("r2", TrackExtractionEngine.findMatchingRule(unknown, rules)?.id)
    }

    @Test
    fun `regex extraction respects field order`() {
        val bundle = RawMetadataBundle(rawText = "Track: Everything In Its Right Place :: Radiohead")
        val config = ExtractionConfig(
            sourceField = MetadataField.TEXT,
            splitMethod = SplitMethod.REGEX,
            regexPattern = """^Track:\s*(.+?)\s*::\s*(.+)$""",
            fieldOrder = FieldOrder.TITLE_ARTIST
        )
        val result = TrackExtractionEngine.extract(bundle, config)
        assertEquals("Radiohead", result.cleanArtist)
        assertEquals("Everything In Its Right Place", result.cleanTitle)
    }

    @Test
    fun `field regexextract mode extracts artist and title from same field with capture groups`() {
        val bundle = RawMetadataBundle(
            sourceLabel = "com.ounben.amaradio",
            rawTitle = "RADIO BOB - Power Metal",
            rawText = "Unleash the Archers - The Matriarch"
        )
        val config = ExtractionConfig(
            mode = ExtractionMode.FIELD_REGEX,
            artistField = MetadataField.TEXT,
            artistRegex = """^(.+?)\s*-\s*""",
            titleField = MetadataField.TEXT,
            titleRegex = """-\s*(.+)$"""
        )
        val result = TrackExtractionEngine.extract(bundle, config)
        assertEquals("Unleash the Archers", result.cleanArtist)
        assertEquals("The Matriarch", result.cleanTitle)
        assertEquals("com.ounben.amaradio", result.cleanAlbum)
    }

    @Test
    fun `field regexextract mode extracts from separate fields with optional blank regex`() {
        val bundle = RawMetadataBundle(
            sourceLabel = "Station FM",
            rawTitle = "The Matriarch [LIVE]",
            rawSubText = "Artist: Unleash the Archers"
        )
        val config = ExtractionConfig(
            mode = ExtractionMode.FIELD_REGEX,
            artistField = MetadataField.SUB_TEXT,
            artistRegex = """Artist:\s*(.+)$""",
            titleField = MetadataField.TITLE,
            titleRegex = ""
        )
        val result = TrackExtractionEngine.extract(bundle, config)
        assertEquals("Unleash the Archers", result.cleanArtist)
        assertEquals("The Matriarch", result.cleanTitle)
    }
}
