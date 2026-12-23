package com.wondle.player.ui.edition

import androidx.compose.runtime.Composable
import com.wondle.player.data.db.Track
import com.wondle.player.playback.QueueItem
import com.wondle.player.ui.library.LibraryKeys
import com.wondle.player.ui.library.SongActions
import com.wondle.player.ui.pixel.Area
import com.wondle.player.ui.pixel.CoverColors
import com.wondle.player.ui.pixel.DeviceColors
import com.wondle.player.ui.player.KeepState
import com.wondle.player.ui.youtube.OnlineActions

/**
 * What another version of the app can change. This one changes nothing. A version of your own is a
 * folder outside this project, as the README describes.
 */
open class Edition {
    /** Whether the case is dark right now. [setting] is what the user chose. */
    @Composable
    open fun isDark(setting: Boolean): Boolean = setting

    /** @param cover null until something plays. */
    open fun colors(cover: CoverColors?, dark: Boolean): DeviceColors = cover?.device(dark) ?: DeviceColors.default(dark)

    /** Printed on the frame of the player's screen. */
    open val playerLabel: String = "PLAYER"

    open fun trackLabel(number: Int, count: Int): String = "TRACK $number/$count"

    /** How many big pixels to keep free below the player's keys, on phones that are tall enough. */
    open val playerEnd: Int = 0

    /** What to show there. */
    @Composable
    open fun PlayerEnd(at: Area) = Unit

    /** Whether [PlayerKey] replaces the last key of the player. */
    open val hasPlayerKey: Boolean = false

    /** @param keep null for songs that are on the phone anyway. */
    @Composable
    open fun PlayerKey(at: Area, song: QueueItem, keep: KeepState?, onKeep: () -> Unit) = Unit

    /** Whether the library has a [Page], which is opened from above the playlists. */
    open val hasPage: Boolean = false

    @Composable
    open fun PageEntry(onOpen: () -> Unit) = Unit

    /** @param saved songs from YouTube that are on the phone, by video ID. */
    @Composable
    open fun Page(
        keys: LibraryKeys, saved: Map<String, Track>, downloading: Set<String>, songs: SongActions, online: OnlineActions,
        onBack: () -> Unit,
    ) = Unit

    /** Drawn over the whole app, for example while it opens. */
    @Composable
    open fun Over() = Unit
}
