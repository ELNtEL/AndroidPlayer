package com.wondle.player

import com.wondle.player.data.FolderRules
import com.wondle.player.data.FolderState
import com.wondle.player.data.SongSort
import com.wondle.player.data.SortField
import com.wondle.player.data.buildFolderTree
import com.wondle.player.data.scan.cleanTag
import com.wondle.player.data.scan.diffLibrary
import com.wondle.player.data.scan.isSupportedAudio
import com.wondle.player.data.scan.splitTrackNumber
import com.wondle.player.data.scan.titleOrFileName
import com.wondle.player.data.sectionLabel
import com.wondle.player.data.sortSongs
import com.wondle.player.ui.formatDuration
import com.wondle.player.ui.library.visibleTracks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryLogicTest {
    private val music = "/storage/emulated/0/Music"

    @Test fun `missing tags fall back cleanly`() {
        assertNull(cleanTag("<unknown>"))
        assertNull(cleanTag("  "))
        assertNull(cleanTag(null))
        assertEquals("Björk", cleanTag(" Björk "))
        assertEquals("01 - Intro.live", titleOrFileName(null, "/a/01 - Intro.live.mp3"))
        assertEquals(".mp3", titleOrFileName("", "/a/.mp3"))
    }

    @Test fun `track numbers unpack`() {
        assertEquals(2 to 5, splitTrackNumber(2005))
        assertEquals(0 to 7, splitTrackNumber(7))
        assertEquals(0 to 0, splitTrackNumber(-1))
    }

    @Test fun `only the requested formats are accepted`() {
        listOf("a.mp3", "a.M4A", "a.aac", "a.flac", "a.ogg", "a.opus", "a.wav")
            .forEach { assertTrue(it, isSupportedAudio("/x.y/$it")) }
        listOf("a.wma", "a", "a.mid").forEach { assertFalse(it, isSupportedAudio("/x.mp3/$it")) }
    }

    @Test fun `diff finds added, changed and removed only`() {
        val old = listOf(track(1), track(2), track(3))
        val diff = diffLibrary(old, listOf(track(1), track(2, title = "Retagged"), track(4)))
        assertEquals(listOf(2L, 4L), diff.upserts.map { it.id })
        assertEquals(listOf(3L), diff.removedIds)
        assertTrue(diffLibrary(old, old).isEmpty)
    }

    @Test fun `folder rules inherit and deeper rules win`() {
        val rules = FolderRules().withFolder(music, false).withFolder("$music/Jazz", true)
        assertFalse(rules.isIncluded("$music/Rock"))
        assertTrue(rules.isIncluded("$music/Jazz/Miles"))
        assertTrue("a similar name is not a subfolder", rules.isIncluded("${music}2"))
        // Toggling the parent resets its subtree.
        assertEquals(FolderRules(), rules.withFolder(music, true))
    }

    @Test fun `folder tree counts, nests and shows mixed state`() {
        val folders = listOf("$music/Jazz", "$music/Jazz", "$music/Rock", "/storage/1A2B-3C4D/Songs")
        val tree = buildFolderTree(folders, FolderRules().withFolder("$music/Rock", false))
        val byName = tree.associateBy { it.name }
        assertEquals(FolderState.Mixed, byName.getValue("Internal storage").state)
        assertEquals(FolderState.Excluded, byName.getValue("Rock").state)
        assertEquals(2, byName.getValue("Jazz").trackCount)
        assertEquals(3, byName.getValue("Internal storage").trackCount)
        assertEquals(2, byName.getValue("Jazz").depth)
        assertEquals(0, byName.getValue("SD card (1A2B-3C4D)").depth)
        val names = tree.map { it.name }
        assertEquals(names.indexOf("Internal storage") + 1, names.indexOf("Music"))
    }

    @Test fun `titles sort by language, both directions`() {
        val songs = listOf("Zebra", "écho", "Fox", "apple").mapIndexed { i, t -> track(i.toLong(), title = t) }
        val sorted = sortSongs(songs, SongSort(SortField.Title)).map { it.title }
        assertEquals(listOf("apple", "écho", "Fox", "Zebra"), sorted)
        assertEquals(sorted.reversed(), sortSongs(songs, SongSort(SortField.Title, true)).map { it.title })
    }

    @Test fun `missing artist is last in both directions and albums keep track order`() {
        val songs = listOf(track(1, artist = null), track(2, trackNumber = 2), track(3, trackNumber = 1))
        for (descending in listOf(false, true)) {
            assertEquals(listOf(3L, 2L, 1L), sortSongs(songs, SongSort(SortField.Artist, descending)).map { it.id })
        }
    }

    @Test fun `labels and durations`() {
        assertEquals("É", sectionLabel(track(1, title = "écho"), SortField.Title))
        assertEquals("#", sectionLabel(track(1, title = "99"), SortField.Title))
        assertEquals("?", sectionLabel(track(1, artist = null), SortField.Artist))
        assertEquals("3:05", formatDuration(185_999))
        assertEquals("1:00:01", formatDuration(3_601_000))
    }

    @Test fun `ten thousand songs filter and sort quickly`() {
        val songs = List(10_000) { track(it.toLong(), title = "Title ${it * 7919 % 10_000}", folder = "$music/${it % 400}") }
        val rules = FolderRules().withFolder("$music/7", false)
        val start = System.nanoTime()
        val result = sortSongs(visibleTracks(songs, rules), SongSort())
        val ms = (System.nanoTime() - start) / 1_000_000
        println("filter+sort 10k: $ms ms")
        assertEquals(9_975, result.size)
        assertTrue("took $ms ms", ms < 2_000)
    }
}
