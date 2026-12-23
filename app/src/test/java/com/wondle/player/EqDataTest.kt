package com.wondle.player

import android.media.AudioDeviceInfo
import com.wondle.player.data.db.EqDao
import com.wondle.player.data.db.OutputEq
import com.wondle.player.data.db.SavedProfile
import com.wondle.player.eq.BUILT_IN_PROFILES
import com.wondle.player.eq.EqBand
import com.wondle.player.eq.EqFiles
import com.wondle.player.eq.EqProfile
import com.wondle.player.eq.EqRepository
import com.wondle.player.eq.EqSettings
import com.wondle.player.eq.EqState
import com.wondle.player.eq.FilterType
import com.wondle.player.eq.Tone
import com.wondle.player.playback.AudioOutput
import com.wondle.player.playback.SPEAKER
import com.wondle.player.playback.audioOutputOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Files, profiles and per-output settings. Robolectric supplies Android's JSON classes. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class EqDataTest {
    private val custom = EqSettings(
        listOf(EqBand(FilterType.HighPass, 25.0, 0.0, 0.7), EqBand(FilterType.Peak, 3_150.5, -4.5, 2.25, enabled = false)),
        preampDb = -3.5, autoPreamp = false,
    )

    @Test fun `profiles survive export and import exactly`() {
        val profiles = BUILT_IN_PROFILES + EqProfile("Mine, \"quoted\" é", custom)
        assertEquals(profiles, EqFiles.import(EqFiles.export(profiles), "x.json").profiles)
        val state = EqState(custom, enabled = false, levelMatch = true, loud = true, profileName = null, tone = Tone(2.0, -1.5, 0.5))
        assertEquals(state, EqFiles.stateFromJson(EqFiles.stateToJson(state)))
    }

    @Test fun `reads an AutoEq file`() {
        val text = """
            Preamp: -6.2 dB
            Filter 1: ON LSC Fc 105 Hz Gain 5.5 dB Q 0.70
            Filter 2: ON PK Fc 2380.5 Hz Gain -3.1 dB Q 1.85
            Filter 3: OFF HSC Fc 10000 Hz Gain +2.0 dB Q 0.70
            Filter 4: ON HP Fc 30 Hz
        """.trimIndent().replace("\n", "\r\n")
        val imported = EqFiles.import("\uFEFF$text", "Sennheiser HD 600 ParametricEQ.txt")
        assertEquals(emptyList<String>(), imported.warnings)
        val profile = imported.profiles.single()
        assertEquals("Sennheiser HD 600", profile.name)
        assertEquals(-6.2, profile.settings.preampDb, 0.0)
        assertFalse(profile.settings.autoPreamp)
        assertEquals(
            listOf(
                EqBand(FilterType.LowShelf, 105.0, 5.5, 0.7),
                EqBand(FilterType.Peak, 2_380.5, -3.1, 1.85),
                EqBand(FilterType.HighShelf, 10_000.0, 2.0, 0.7, enabled = false),
                EqBand(FilterType.HighPass, 30.0, 0.0, 0.707),
            ),
            profile.settings.bands,
        )
    }

    @Test fun `says so when an AutoEq file can't be used completely`() {
        val lines = (1..12).joinToString("\n") { "Filter $it: ON PK Fc ${it * 100} Hz Gain ${if (it == 1) 15 else 1} dB Q 1" }
        val imported = EqFiles.import(lines, "a.txt")
        assertEquals(10, imported.profiles.single().settings.bands.size)
        assertEquals(12.0, imported.profiles.single().settings.bands[0].gainDb, 0.0)
        assertEquals(2, imported.warnings.size)
        assertTrue(imported.profiles.single().settings.autoPreamp) // The file had no preamp line.
    }

    @Test fun `rejects other files with a readable message`() {
        val broken = listOf(
            "", "hello", "{}", "{\"format\":", "\u0000\u0001", "{\"format\":\"wondle-player-eq\",\"profiles\":[]}",
            "{\"format\":\"wondle-player-eq\",\"profiles\":[{\"bands\":[{\"type\":\"Nope\"}]}]}",
        )
        for (text in broken) {
            val error = assertThrows(IllegalArgumentException::class.java) { EqFiles.import(text, "x") }
            assertTrue(error.message!!.isNotBlank())
        }
        val wild = """{"format":"wondle-player-eq","profiles":[{"name":"","bands":[{"type":"peak","frequency":1e9,"gainDb":99,"q":-1}]}]}"""
        assertEquals(EqBand(FilterType.Peak, 20_000.0, 12.0, 0.1), EqFiles.import(wild, "x").profiles.single().settings.bands.single())
    }

    @Test fun `built-in presets fit the sliders, and all but Flat do something`() {
        assertTrue(BUILT_IN_PROFILES.all { it.settings.isGraphic && it.settings.clamped() == it.settings })
        assertEquals(listOf("Flat"), BUILT_IN_PROFILES.filter { p -> p.settings.bands.all { it.gainDb == 0.0 } }.map { it.name })
        assertFalse(custom.isGraphic)
    }

    private class FakeDao : EqDao {
        val profiles = MutableStateFlow(emptyMap<String, SavedProfile>())
        val outputs = mutableMapOf<String, OutputEq>()
        override fun observeProfiles() = kotlinx.coroutines.flow.flow { profiles.collect { emit(it.values.toList()) } }
        override suspend fun saveProfile(profile: SavedProfile) { profiles.value += profile.name to profile }
        override suspend fun deleteProfile(name: String) { profiles.value -= name }
        override suspend fun forOutput(key: String) = outputs[key]
        override suspend fun saveForOutput(eq: OutputEq) { outputs[eq.outputKey] = eq }
    }

    private val dao = FakeDao()
    private val output = MutableStateFlow(SPEAKER)
    private val engine = mutableListOf<EqState>()
    private fun TestScope.repository() = EqRepository(dao, engine::add, output, backgroundScope).also { runCurrent() }

    @Test fun `each output keeps its own settings, even across a restart`() = runTest {
        val repo = repository()
        val buds = AudioOutput("bluetooth:Buds", "Buds")
        repo.select(BUILT_IN_PROFILES[1])
        output.value = buds // Within the save delay: the speaker's change must not be lost.
        runCurrent()
        assertEquals(EqState(), repo.state.value)
        repo.edit { custom }
        repo.setEnabled(false)
        advanceTimeBy(500)
        output.value = SPEAKER
        runCurrent()
        assertEquals("Bass", repo.state.value.profileName)
        assertEquals(repo.state.value, engine.last())

        output.value = buds
        val restarted = repository()
        assertEquals(EqState(custom, enabled = false, profileName = null), restarted.state.value)
    }

    @Test fun `dragging saves once, but reaches the engine every time`() = runTest {
        val repo = repository()
        engine.clear()
        repeat(100) { i -> repo.edit { it.withBand(0) { b -> b.copy(gainDb = (i + 1) / 10.0) } } }
        assertEquals(100, engine.size)
        assertNull(dao.outputs["speaker"])
        advanceTimeBy(500)
        assertEquals(10.0, EqFiles.stateFromJson(dao.outputs.getValue("speaker").json).settings.bands[0].gainDb, 0.0)
        assertNull(repo.state.value.profileName)
    }

    @Test fun `saving and importing never replace what they shouldn't`() = runTest {
        val repo = repository()
        repo.edit { custom }
        assertEquals("bass (mine)", repo.saveAs(" bass "))
        assertEquals("bass (mine)", repo.state.value.profileName)
        val existing = repo.userProfiles.first()
        val added = repo.addImported(listOf(EqProfile("Bass (mine)", EqSettings()), EqProfile("Flat", custom)), existing)
        assertEquals("Bass (mine) (2)", added.name)
        assertEquals(setOf("bass (mine)", "Bass (mine) (2)", "Flat (2)"), repo.userProfiles.first().map { it.name }.toSet())
        assertEquals(custom, repo.userProfiles.first().first { it.name == "bass (mine)" }.settings)
        repo.delete("Bass (mine) (2)")
        assertNull(repo.state.value.profileName)
        dao.saveProfile(SavedProfile("damaged", "{"))
        assertEquals(2, repo.userProfiles.first().size)
    }

    @Test fun `outputs are told apart`() {
        assertEquals("bluetooth:Buds", audioOutputOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "Buds").key)
        assertEquals("bluetooth:Buds", audioOutputOf(AudioDeviceInfo.TYPE_BLE_HEADSET, "Buds").key)
        assertEquals("wired", audioOutputOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, "SM-S711B").key)
        assertEquals("usb:DAC", audioOutputOf(AudioDeviceInfo.TYPE_USB_HEADSET, "DAC").key)
        assertEquals(SPEAKER, audioOutputOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, "SM-S711B"))
    }
}
