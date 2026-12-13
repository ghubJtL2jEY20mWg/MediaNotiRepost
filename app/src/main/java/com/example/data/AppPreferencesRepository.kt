package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ExtractionConfig
import com.example.model.ExtractionMode
import com.example.model.FieldOrder
import com.example.model.MetadataField
import com.example.model.RawMetadataBundle
import com.example.model.RepostHistoryEntry
import com.example.model.SplitMethod
import com.example.model.StationRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.appDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "medianotirepost_prefs"
)

data class BackupSummary(
    val rulesCount: Int,
    val historyCount: Int
)

class AppPreferencesRepository(private val context: Context) {

    private object Keys {
        val RULES_JSON = stringPreferencesKey("station_rules_json")
        val HISTORY_JSON = stringPreferencesKey("repost_history_json")
        val AUTO_REPOST_INTAKE = booleanPreferencesKey("auto_repost_intake")
    }

    val rulesFlow: Flow<List<StationRule>> = context.appDataStore.data.map { prefs ->
        val rawJson = prefs[Keys.RULES_JSON]
        if (rawJson.isNullOrBlank()) emptyList() else parseRules(rawJson)
    }

    val historyFlow: Flow<List<RepostHistoryEntry>> = context.appDataStore.data.map { prefs ->
        val rawJson = prefs[Keys.HISTORY_JSON]
        if (rawJson.isNullOrBlank()) emptyList() else parseHistory(rawJson)
    }

    val autoRepostOnIntakeFlow: Flow<Boolean> = context.appDataStore.data.map { prefs ->
        prefs[Keys.AUTO_REPOST_INTAKE] ?: true
    }

    suspend fun saveRules(rules: List<StationRule>) {
        context.appDataStore.edit { prefs ->
            prefs[Keys.RULES_JSON] = serializeRulesArray(rules).toString()
        }
    }

    suspend fun appendHistory(entry: RepostHistoryEntry) {
        context.appDataStore.edit { prefs ->
            val current = prefs[Keys.HISTORY_JSON]?.let { parseHistory(it) } ?: emptyList()
            val updated = (listOf(entry) + current).take(100)
            prefs[Keys.HISTORY_JSON] = serializeHistoryArray(updated).toString()
        }
    }

    suspend fun deleteHistoryEntry(id: String) {
        context.appDataStore.edit { prefs ->
            val current = prefs[Keys.HISTORY_JSON]?.let { parseHistory(it) } ?: emptyList()
            prefs[Keys.HISTORY_JSON] = serializeHistoryArray(current.filterNot { it.id == id }).toString()
        }
    }

    suspend fun clearHistory() {
        context.appDataStore.edit { prefs ->
            prefs[Keys.HISTORY_JSON] = "[]"
        }
    }

    suspend fun setAutoRepostOnIntake(enabled: Boolean) {
        context.appDataStore.edit { prefs ->
            prefs[Keys.AUTO_REPOST_INTAKE] = enabled
        }
    }

    suspend fun exportBackupJson(): Pair<String, BackupSummary> {
        val rules = rulesFlow.first()
        val history = historyFlow.first()
        val autoRepost = autoRepostOnIntakeFlow.first()

        val root = JSONObject().apply {
            put("app", "MediaNotiRepost")
            put("version", 1)
            put("exportedAtMs", System.currentTimeMillis())
            put("autoRepostOnIntake", autoRepost)
            put("rules", serializeRulesArray(rules))
            put("history", serializeHistoryArray(history))
        }

        return root.toString(2) to BackupSummary(
            rulesCount = rules.size,
            historyCount = history.size
        )
    }

    suspend fun importBackupJson(rawJson: String): Result<BackupSummary> {
        return runCatching {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty()) {
                throw IllegalArgumentException("Backup file is empty")
            }

            if (trimmed.startsWith("[")) {
                // Plain rules array format
                val rules = parseRules(trimmed)
                context.appDataStore.edit { prefs ->
                    prefs[Keys.RULES_JSON] = serializeRulesArray(rules).toString()
                }
                BackupSummary(rulesCount = rules.size, historyCount = 0)
            } else {
                val root = JSONObject(trimmed)
                val rulesArray = root.optJSONArray("rules")
                val historyArray = root.optJSONArray("history")
                if (rulesArray == null && historyArray == null) {
                    throw IllegalArgumentException("No rules or history found in backup file")
                }

                val parsedRules = rulesArray?.let { parseRulesArray(it) }
                val parsedHistory = historyArray?.let { parseHistoryArray(it) }
                val hasAutoRepost = root.has("autoRepostOnIntake")
                val autoRepost = root.optBoolean("autoRepostOnIntake", true)

                context.appDataStore.edit { prefs ->
                    if (parsedRules != null) {
                        prefs[Keys.RULES_JSON] = serializeRulesArray(parsedRules).toString()
                    }
                    if (parsedHistory != null) {
                        prefs[Keys.HISTORY_JSON] = serializeHistoryArray(parsedHistory.take(100)).toString()
                    }
                    if (hasAutoRepost) {
                        prefs[Keys.AUTO_REPOST_INTAKE] = autoRepost
                    }
                }

                BackupSummary(
                    rulesCount = parsedRules?.size ?: 0,
                    historyCount = parsedHistory?.size ?: 0
                )
            }
        }
    }

    private fun serializeRulesArray(rules: List<StationRule>): JSONArray {
        val array = JSONArray()
        for (rule in rules) {
            val obj = JSONObject().apply {
                put("id", rule.id)
                put("name", rule.name)
                put("sourceFilter", rule.sourceFilter)
                put("enabled", rule.enabled)
                put("mode", rule.config.mode.name)
                put("sourceField", rule.config.sourceField.name)
                put("splitMethod", rule.config.splitMethod.name)
                put("customDelimiter", rule.config.customDelimiter)
                put("regexPattern", rule.config.regexPattern)
                put("fieldOrder", rule.config.fieldOrder.name)
                put("artistField", rule.config.artistField.name)
                put("artistRegex", rule.config.artistRegex)
                put("titleField", rule.config.titleField.name)
                put("titleRegex", rule.config.titleRegex)
                put("stripNowPlayingPrefix", rule.config.stripNowPlayingPrefix)
                put("stripBracketedTags", rule.config.stripBracketedTags)
                put("moveStationToAlbum", rule.config.moveStationToAlbum)
                put("sampleSourceLabel", rule.sampleBundle.sourceLabel)
                put("sampleRawTitle", rule.sampleBundle.rawTitle)
                put("sampleRawText", rule.sampleBundle.rawText)
                put("sampleRawSubText", rule.sampleBundle.rawSubText)
                put("sampleRawInfoText", rule.sampleBundle.rawInfoText)
                put("sampleRawBigText", rule.sampleBundle.rawBigText)
            }
            array.put(obj)
        }
        return array
    }

    private fun parseRules(json: String): List<StationRule> {
        return try {
            parseRulesArray(JSONArray(json))
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseRulesArray(array: JSONArray): List<StationRule> {
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val mode = runCatching {
                    ExtractionMode.valueOf(obj.optString("mode", ExtractionMode.EASY_SPLIT.name))
                }.getOrDefault(ExtractionMode.EASY_SPLIT)
                val sourceField = runCatching {
                    MetadataField.valueOf(obj.optString("sourceField", MetadataField.TEXT.name))
                }.getOrDefault(MetadataField.TEXT)
                val splitMethod = runCatching {
                    SplitMethod.valueOf(obj.optString("splitMethod", SplitMethod.AUTO.name))
                }.getOrDefault(SplitMethod.AUTO)
                val fieldOrder = runCatching {
                    FieldOrder.valueOf(obj.optString("fieldOrder", FieldOrder.ARTIST_TITLE.name))
                }.getOrDefault(FieldOrder.ARTIST_TITLE)
                val artistField = runCatching {
                    MetadataField.valueOf(obj.optString("artistField", MetadataField.TEXT.name))
                }.getOrDefault(MetadataField.TEXT)
                val titleField = runCatching {
                    MetadataField.valueOf(obj.optString("titleField", MetadataField.TITLE.name))
                }.getOrDefault(MetadataField.TITLE)

                add(
                    StationRule(
                        id = obj.optString("id", "rule_$i"),
                        name = obj.optString("name", "Station Rule"),
                        sourceFilter = obj.optString("sourceFilter", "*"),
                        enabled = obj.optBoolean("enabled", true),
                        config = ExtractionConfig(
                            mode = mode,
                            sourceField = sourceField,
                            splitMethod = splitMethod,
                            customDelimiter = obj.optString("customDelimiter", " - "),
                            regexPattern = obj.optString("regexPattern", """^(.+?)\s*[-–—|:/]\s*(.+)$"""),
                            fieldOrder = fieldOrder,
                            artistField = artistField,
                            artistRegex = obj.optString("artistRegex", ""),
                            titleField = titleField,
                            titleRegex = obj.optString("titleRegex", ""),
                            stripNowPlayingPrefix = obj.optBoolean("stripNowPlayingPrefix", true),
                            stripBracketedTags = obj.optBoolean("stripBracketedTags", true),
                            moveStationToAlbum = obj.optBoolean("moveStationToAlbum", true)
                        ),
                        sampleBundle = RawMetadataBundle(
                            sourceLabel = obj.optString("sampleSourceLabel", ""),
                            rawTitle = obj.optString("sampleRawTitle", ""),
                            rawText = obj.optString("sampleRawText", ""),
                            rawSubText = obj.optString("sampleRawSubText", ""),
                            rawInfoText = obj.optString("sampleRawInfoText", ""),
                            rawBigText = obj.optString("sampleRawBigText", "")
                        )
                    )
                )
            }
        }
    }

    private fun serializeHistoryArray(entries: List<RepostHistoryEntry>): JSONArray {
        val array = JSONArray()
        for (entry in entries) {
            array.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("timestampMs", entry.timestampMs)
                    put("sourceApp", entry.sourceApp)
                    put("cleanArtist", entry.cleanArtist)
                    put("cleanTitle", entry.cleanTitle)
                    put("cleanAlbum", entry.cleanAlbum)
                }
            )
        }
        return array
    }

    private fun parseHistory(json: String): List<RepostHistoryEntry> {
        return try {
            parseHistoryArray(JSONArray(json))
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseHistoryArray(array: JSONArray): List<RepostHistoryEntry> {
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                add(
                    RepostHistoryEntry(
                        id = obj.optString("id", "hist_$i"),
                        timestampMs = obj.optLong("timestampMs", 0L),
                        sourceApp = obj.optString("sourceApp", ""),
                        cleanArtist = obj.optString("cleanArtist", ""),
                        cleanTitle = obj.optString("cleanTitle", ""),
                        cleanAlbum = obj.optString("cleanAlbum", "")
                    )
                )
            }
        }
    }
}
