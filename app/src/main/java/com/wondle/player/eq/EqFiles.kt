package com.wondle.player.eq

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Reads and writes our JSON format, and reads AutoEq's text format. */
object EqFiles {
    private const val FORMAT = "wondle-player-eq"

    data class Imported(val profiles: List<EqProfile>, val warnings: List<String> = emptyList())

    fun settingsToJson(settings: EqSettings): JSONObject = JSONObject()
        .put("autoPreamp", settings.autoPreamp)
        .put("preampDb", settings.preampDb)
        .put(
            "bands",
            JSONArray(
                settings.bands.map {
                    JSONObject()
                        .put("enabled", it.enabled)
                        .put("type", it.type.name)
                        .put("frequency", it.frequency)
                        .put("gainDb", it.gainDb)
                        .put("q", it.q)
                },
            ),
        )

    fun settingsFromJson(json: JSONObject): EqSettings {
        val bands = json.getJSONArray("bands")
        return EqSettings(
            bands = List(minOf(bands.length(), MAX_BANDS)) { i ->
                val band = bands.getJSONObject(i)
                val type = band.getString("type")
                EqBand(
                    type = FilterType.entries.find { it.name.equals(type, ignoreCase = true) }
                        ?: throw JSONException("Unknown filter type \"$type\""),
                    frequency = band.getDouble("frequency"),
                    gainDb = band.optDouble("gainDb", 0.0),
                    q = band.optDouble("q", 1.0),
                    enabled = band.optBoolean("enabled", true),
                )
            },
            preampDb = json.optDouble("preampDb", 0.0),
            autoPreamp = json.optBoolean("autoPreamp", true),
        ).clamped()
    }

    fun stateToJson(state: EqState): String = settingsToJson(state.settings)
        .put("on", state.enabled)
        .put("levelMatch", state.levelMatch)
        .put("loud", state.loud)
        .put("profile", state.profileName ?: JSONObject.NULL)
        .put("toneLow", state.tone.low)
        .put("toneMid", state.tone.mid)
        .put("toneHigh", state.tone.high)
        .toString()

    fun stateFromJson(text: String): EqState {
        val json = JSONObject(text)
        return EqState(
            settings = settingsFromJson(json),
            enabled = json.optBoolean("on", true),
            levelMatch = json.optBoolean("levelMatch", false),
            loud = json.optBoolean("loud", false),
            profileName = if (json.isNull("profile")) null else json.getString("profile"),
            // Missing in settings saved by versions before 0.8.
            tone = Tone(json.optDouble("toneLow", 0.0), json.optDouble("toneMid", 0.0), json.optDouble("toneHigh", 0.0))
                .clamped(),
        )
    }

    fun export(profiles: List<EqProfile>): String = JSONObject()
        .put("format", FORMAT)
        .put("version", 1)
        .put("profiles", JSONArray(profiles.map { settingsToJson(it.settings).put("name", it.name) }))
        .toString(2)

    /** @throws IllegalArgumentException with a message fit to show the user. */
    fun import(text: String, fileName: String): Imported {
        val content = text.removePrefix("\uFEFF").trim()
        return if (content.startsWith("{")) importJson(content) else importAutoEq(content, fileName)
    }

    private fun importJson(text: String): Imported = try {
        val json = JSONObject(text)
        require(json.optString("format") == FORMAT) { "This JSON file isn't an equalizer export from PixMedia" }
        val profiles = json.getJSONArray("profiles")
        require(profiles.length() > 0) { "The file contains no profiles" }
        Imported(
            List(profiles.length()) { i ->
                val profile = profiles.getJSONObject(i)
                EqProfile(profile.optString("name").trim().ifEmpty { "Imported" }, settingsFromJson(profile))
            },
        )
    } catch (e: JSONException) {
        throw IllegalArgumentException("The file is damaged: ${e.message}", e)
    }

    private val PREAMP = Regex("""^Preamp:\s*([-+]?[\d.]+)\s*dB""", RegexOption.IGNORE_CASE)
    private val FILTER = Regex(
        """^Filter\s*\d*:\s*(ON|OFF)\s+([A-Z]+)\s+Fc\s+([\d.]+)\s*Hz(?:\s+Gain\s+([-+]?[\d.]+)\s*dB)?(?:\s+Q\s+([\d.]+))?""",
        RegexOption.IGNORE_CASE,
    )

    /** For example: "Filter 1: ON PK Fc 105 Hz Gain 5.2 dB Q 0.70". */
    private fun importAutoEq(text: String, fileName: String): Imported {
        val warnings = mutableListOf<String>()
        var preamp: Double? = null
        val bands = mutableListOf<EqBand>()
        for (line in text.lines().map { it.trim() }) {
            PREAMP.find(line)?.let { preamp = it.groupValues[1].toDoubleOrNull() }
            val match = FILTER.find(line) ?: continue
            val (on, code, frequency, gain, q) = match.destructured
            val type = when (code.uppercase()) {
                "PK", "PEQ" -> FilterType.Peak
                "LSC", "LS", "LSQ" -> FilterType.LowShelf
                "HSC", "HS", "HSQ" -> FilterType.HighShelf
                "LP", "LPQ" -> FilterType.LowPass
                "HP", "HPQ" -> FilterType.HighPass
                else -> {
                    warnings += "skipped unsupported filter type $code"
                    continue
                }
            }
            val band = EqBand(
                type = type,
                frequency = frequency.toDoubleOrNull() ?: continue,
                gainDb = gain.toDoubleOrNull() ?: 0.0,
                q = q.toDoubleOrNull() ?: 0.707,
                enabled = on.equals("ON", ignoreCase = true),
            )
            if (band.clamped() != band) warnings += "adjusted a filter outside the allowed range"
            bands += band.clamped()
        }
        require(bands.isNotEmpty()) { "No equalizer filters found in this file" }
        if (bands.size > MAX_BANDS) warnings += "kept the first $MAX_BANDS of ${bands.size} filters"
        val name = fileName.substringBeforeLast('.')
            .replace(Regex("""[\s_-]*ParametricEQ$""", RegexOption.IGNORE_CASE), "").trim()
        return Imported(
            listOf(
                EqProfile(
                    name.ifEmpty { "AutoEq" },
                    EqSettings(bands.take(MAX_BANDS), preamp ?: 0.0, autoPreamp = preamp == null).clamped(),
                ),
            ),
            warnings.distinct(),
        )
    }
}
