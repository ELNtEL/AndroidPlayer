package com.wondle.player.eq

/** Bands in a curve. */
const val MAX_BANDS = 10

/** The curve plus the three tone controls. Matches kMaxBands in params.h. */
const val ENGINE_BANDS = MAX_BANDS + 3

/** Values before the first band. Matches kHeader in eq_jni.cpp. */
const val ENGINE_HEADER = 5
val FREQUENCY_RANGE = 20.0..20_000.0
val GAIN_RANGE = -12.0..12.0
val Q_RANGE = 0.1..10.0
val PREAMP_RANGE = -24.0..12.0
val TONE_RANGE = -6.0..6.0

/** The order must match FilterType in biquad.h. */
enum class FilterType(val label: String, val short: String, val hasGain: Boolean = true) {
    Peak("Peak", "PK"),
    LowShelf("Low shelf", "LS"),
    HighShelf("High shelf", "HS"),
    LowPass("Low-pass", "LP", hasGain = false),
    HighPass("High-pass", "HP", hasGain = false),
}

data class EqBand(
    val type: FilterType = FilterType.Peak,
    val frequency: Double = 1_000.0,
    val gainDb: Double = 0.0,
    val q: Double = 1.0,
    val enabled: Boolean = true,
) {
    fun clamped() = copy(
        frequency = frequency.orIfNotFinite(1_000.0).coerceIn(FREQUENCY_RANGE),
        gainDb = gainDb.orIfNotFinite(0.0).coerceIn(GAIN_RANGE),
        q = q.orIfNotFinite(1.0).coerceIn(Q_RANGE),
    )
}

private fun Double.orIfNotFinite(fallback: Double) = if (isFinite()) this else fallback

/** The part of the equalizer that a profile stores. */
data class EqSettings(
    val bands: List<EqBand> = GRAPHIC_FLAT,
    val preampDb: Double = 0.0,
    val autoPreamp: Boolean = true,
) {
    fun clamped() = copy(
        bands = bands.take(MAX_BANDS).map { it.clamped() },
        preampDb = preampDb.orIfNotFinite(0.0).coerceIn(PREAMP_RANGE),
    )

    fun withBand(index: Int, change: (EqBand) -> EqBand) =
        copy(bands = bands.mapIndexed { i, band -> if (i == index) change(band).clamped() else band })

    /** True if the ten simple sliders can show these settings exactly. */
    val isGraphic: Boolean
        get() = bands.size == GRAPHIC_FREQUENCIES.size && bands.withIndex().all { (i, b) ->
            b.enabled && b.type == FilterType.Peak && b.frequency == GRAPHIC_FREQUENCIES[i] && b.q == GRAPHIC_Q
        }
}

val GRAPHIC_FREQUENCIES = listOf(31.0, 62.0, 125.0, 250.0, 500.0, 1_000.0, 2_000.0, 4_000.0, 8_000.0, 16_000.0)
const val GRAPHIC_Q = 1.41

fun graphicBands(gains: List<Double>): List<EqBand> =
    GRAPHIC_FREQUENCIES.zip(gains) { f, g -> EqBand(FilterType.Peak, f, g, GRAPHIC_Q) }

private val GRAPHIC_FLAT = graphicBands(List(10) { 0.0 })

data class EqProfile(val name: String, val settings: EqSettings)

private fun preset(name: String, vararg gains: Double) = EqProfile(name, EqSettings(graphicBands(gains.toList())))

val BUILT_IN_PROFILES = listOf(
    preset("Flat", 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
    preset("Bass", 6.0, 5.5, 4.0, 2.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
    preset("Vocal", -3.0, -2.5, -1.5, 0.0, 1.5, 3.0, 3.5, 2.0, 0.0, -1.0),
    preset("Treble", 0.0, 0.0, 0.0, 0.0, 0.0, 0.5, 2.0, 3.5, 5.0, 5.5),
    preset("Loudness", 6.0, 4.5, 2.0, 0.0, -1.0, -1.0, 0.0, 1.5, 3.5, 4.5),
)

/** The Low, Mid and Hi sliders on the player. They work on top of the curve and never change it. */
data class Tone(val low: Double = 0.0, val mid: Double = 0.0, val high: Double = 0.0) {
    fun clamped() = Tone(low.tidy(), mid.tidy(), high.tidy())

    private fun Double.tidy() = orIfNotFinite(0.0).coerceIn(TONE_RANGE)

    fun toBands() = listOf(
        EqBand(FilterType.LowShelf, 150.0, low, 0.7, enabled = low != 0.0),
        EqBand(FilterType.Peak, 1_000.0, mid, 0.6, enabled = mid != 0.0),
        EqBand(FilterType.HighShelf, 5_000.0, high, 0.7, enabled = high != 0.0),
    )
}

/** Everything the engine needs, and what is remembered for each audio output. */
data class EqState(
    val settings: EqSettings = EqSettings(),
    val enabled: Boolean = true,
    val levelMatch: Boolean = false,
    /** Plays 6 dB louder, with the limiter holding back the peaks. Works with the equalizer off too. */
    val loud: Boolean = false,
    /** Name of the profile these settings came from, or null once edited. */
    val profileName: String? = "Flat",
    val tone: Tone = Tone(),
) {
    /** Layout shared with readParams in eq_jni.cpp. */
    fun toNative(): DoubleArray {
        val values = DoubleArray(ENGINE_HEADER + ENGINE_BANDS * 5)
        values[0] = if (enabled) 1.0 else 0.0
        values[1] = if (settings.autoPreamp) 1.0 else 0.0
        values[2] = if (levelMatch) 1.0 else 0.0
        values[3] = settings.preampDb
        values[4] = if (loud) 1.0 else 0.0
        fun write(i: Int, b: EqBand) {
            val at = ENGINE_HEADER + i * 5
            values[at] = if (b.enabled) 1.0 else 0.0
            values[at + 1] = b.type.ordinal.toDouble()
            values[at + 2] = b.frequency
            values[at + 3] = b.gainDb
            values[at + 4] = b.q
        }
        settings.bands.take(MAX_BANDS).forEachIndexed(::write)
        tone.toBands().forEachIndexed { i, band -> write(MAX_BANDS + i, band) }
        return values
    }
}
