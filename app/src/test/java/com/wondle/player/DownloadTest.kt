package com.wondle.player

import com.wondle.player.data.download.AudioDownloader
import com.wondle.player.data.download.DownloadQueue
import com.wondle.player.data.download.SavedSong
import com.wondle.player.data.download.describeFailure
import com.wondle.player.data.download.titleFromFileName
import com.wondle.player.data.download.titleFromOutput
import com.wondle.player.data.download.youTubeVideoId
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadTest {
    @Test fun `every kind of video link is understood`() {
        listOf(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://m.youtube.com/watch?app=desktop&v=dQw4w9WgXcQ&t=10s",
            "https://music.youtube.com/watch?v=dQw4w9WgXcQ&si=abc",
            "https://youtu.be/dQw4w9WgXcQ?si=abc",
            "youtu.be/dQw4w9WgXcQ",
            "https://youtube.com/shorts/dQw4w9WgXcQ",
            "https://www.youtube.com/live/dQw4w9WgXcQ?feature=share",
            "Listen to this! https://youtu.be/dQw4w9WgXcQ\nSent from my phone",
        ).forEach { assertEquals(it, "dQw4w9WgXcQ", youTubeVideoId(it)) }
    }

    @Test fun `anything else is refused`() {
        listOf(
            "", "--exec reboot", "https://example.com/watch?v=dQw4w9WgXcQ",
            "https://notyoutube.com/watch?v=dQw4w9WgXcQ", "https://youtu.be/tooshort",
            "https://youtu.be/dQw4w9WgXcQtoolong", "https://www.youtube.com/playlist?list=PL1234567890A",
        ).forEach { assertNull(it, youTubeVideoId(it)) }
    }

    @Test fun `titles come from file names and output`() {
        assertEquals("Song [Live]", titleFromFileName("Song [Live] [dQw4w9WgXcQ].m4a"))
        assertEquals("Jóga", titleFromOutput("[download] Destination: /data/x/Jóga [dQw4w9WgXcQ].m4a"))
        assertNull(titleFromOutput("[download]  12.0% of 3.00MiB at 1.00MiB/s ETA 00:03"))
    }

    @Test fun `errors are explained and warnings ignored`() {
        val warning = "WARNING: [youtube] Some formats are not available\n"
        assertEquals("This video isn't available.", describeFailure("${warning}ERROR: [youtube] x: Private video."))
        assertEquals("The download failed: Something odd", describeFailure("${warning}ERROR: Something odd"))
        assertEquals("The download failed.", describeFailure(null))
    }

    @Test fun `a failure doesn't stop the songs after it`() = runTest {
        val messages = mutableListOf<String>()
        val downloader = AudioDownloader { id, _ -> if (id == "bad") throw IOException("no") else SavedSong(id) }
        val queue = DownloadQueue(downloader, { "failed: ${it.message}" }, messages::add)
        assertTrue(queue.add("bad"))
        assertTrue(queue.add("good"))
        assertFalse(queue.add("good"))
        queue.runAll()
        assertEquals(listOf("failed: no", "Downloaded: good"), messages)
        assertTrue(queue.items.value.isEmpty())
    }

    @Test fun `cancelling the current song moves on to the next`() = runTest {
        val messages = mutableListOf<String>()
        val downloader = AudioDownloader { id, onProgress ->
            if (id == "slow") {
                onProgress("Slow song", 40)
                awaitCancellation()
            }
            SavedSong(id)
        }
        val queue = DownloadQueue(downloader, { "failed" }, messages::add)
        listOf("slow", "waiting", "last").forEach(queue::add)
        val work = launch { queue.runAll() }
        runCurrent()
        assertEquals("Slow song", queue.items.value.first().title)
        assertEquals(40, queue.items.value.first().percent)
        queue.cancel("waiting")
        queue.cancel("slow")
        work.join()
        assertEquals(listOf("Downloaded: last"), messages)
    }
}
