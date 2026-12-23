package com.wondle.player

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wondle.player.data.db.Track
import com.wondle.player.playback.SleepSetting
import com.wondle.player.ui.add.AddScreen
import com.wondle.player.ui.countOf
import com.wondle.player.ui.edition.edition
import com.wondle.player.ui.eq.EqRoute
import com.wondle.player.ui.eq.EqViewModel
import com.wondle.player.ui.library.LibraryShell
import com.wondle.player.ui.library.LibraryViewModel
import com.wondle.player.ui.library.SongActions
import com.wondle.player.ui.permission.PermissionScreen
import com.wondle.player.ui.pixel.BigCover
import com.wondle.player.ui.pixel.DeviceHost
import com.wondle.player.ui.pixel.LocalCovers
import com.wondle.player.ui.pixel.rememberBigCover
import com.wondle.player.ui.player.KeepState
import com.wondle.player.ui.player.PlayerActions
import com.wondle.player.ui.player.PlayerScreen
import com.wondle.player.ui.player.PlayerViewModel
import com.wondle.player.ui.player.QueueScreen
import com.wondle.player.ui.settings.FoldersScreen
import com.wondle.player.ui.settings.FoldersViewModel
import com.wondle.player.ui.theme.PlayerTheme
import com.wondle.player.ui.youtube.OnlineActions
import com.wondle.player.ui.youtube.YouTubeViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

private enum class Screen { Library, Player, Queue, Eq, Add, Settings }

/** The app's one window. Everything inside it is Compose. */
class MainActivity : ComponentActivity() {
    private val app get() = application as PlayerApp

    private val factory by lazy {
        viewModelFactory {
            initializer { LibraryViewModel(app.library, app.settings, app.playlists) }
            initializer { FoldersViewModel(app.library, app.settings) }
            initializer { PlayerViewModel(app) }
            initializer { EqViewModel(app) }
            initializer { YouTubeViewModel(app.library.tracks, { app.ytDlp.prepare() }, { app.ytDlp.search(it) }, { app.streams.get(it) }) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CompositionLocalProvider(LocalCovers provides app.covers) {
                Root()
                edition.Over()
            }
        }
    }

    /** Colors everything inside it like the [cover], or teal when nothing has played yet. */
    @Composable
    private fun Device(cover: BigCover?, content: @Composable () -> Unit) {
        val setting by app.settings.darkCase.collectAsStateWithLifecycle(initialValue = false)
        val darkCase = edition.isDark(setting)
        LaunchedEffect(darkCase) {
            // The clock and battery are drawn on the case, so they must stand out against it.
            val bars = if (darkCase) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            enableEdgeToEdge(bars, bars)
        }
        val colors = remember(cover, darkCase) { edition.colors(cover?.colors, darkCase) }
        PlayerTheme(colors) { DeviceHost(colors, content) }
    }

    @Composable
    private fun Root() {
        var granted by remember { mutableStateOf(hasAudioPermission()) }
        var blocked by rememberSaveable { mutableStateOf(false) }

        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
            granted = allowed
            // After a refusal, "no rationale" means Android won't ask again.
            blocked = !allowed && !shouldShowRequestPermissionRationale(audioPermission)
            if (allowed) app.requestRescan()
        }
        // Runs each time the app comes to the front, including on return from system settings.
        LifecycleResumeEffect(Unit) {
            granted = hasAudioPermission()
            if (granted) app.requestRescan()
            onPauseOrDispose { }
        }

        if (granted) {
            Screens()
        } else {
            Device(null) {
                PermissionScreen(
                    blocked = blocked,
                    onRequest = { launcher.launch(audioPermission) },
                    onOpenSettings = {
                        startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
                        )
                    },
                )
            }
        }
    }

    @Composable
    private fun Screens() {
        val player: PlayerViewModel = viewModel(factory = factory)
        val playing by player.state.collectAsStateWithLifecycle()
        LifecycleStartEffect(Unit) {
            player.connect()
            onStopOrDispose { player.disconnect() }
        }
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(Unit) {
            app.messages.collectLatest { snackbar.showSnackbar(it) }
        }

        // The library is always at the bottom. Going to a screen that is already open returns to it.
        var stack by rememberSaveable { mutableStateOf(arrayListOf(Screen.Library)) }
        fun open(screen: Screen) {
            stack = ArrayList(stack.takeWhile { it != screen } + screen)
        }
        fun back() {
            if (stack.size > 1) stack = ArrayList(stack.dropLast(1))
        }
        // Without a song, the player has nothing to show.
        val needsSong = setOf(Screen.Player, Screen.Queue)
        val screen = stack.last().takeUnless { it in needsSong && playing.current == null } ?: Screen.Library

        val current = playing.current
        val cover = rememberBigCover(current?.cover, current?.let { it.album ?: it.title }.orEmpty())
        val holder = rememberSaveableStateHolder()
        Device(cover) {
            Box(Modifier.fillMaxSize()) {
                BackHandler(screen != Screen.Library) { back() }
                // Only the screen you see exists. The others keep their scroll position for later.
                holder.SaveableStateProvider(screen) {
                    when (screen) {
                        Screen.Library -> Library(player, ::open)
                        Screen.Player -> Player(player, cover, ::open)
                        Screen.Queue -> QueueScreen(
                            playing, player::positionMs, player::playAt, player::move, player::remove, player::clearUpcoming,
                            player::toggleShuffle, ::back,
                        )
                        Screen.Eq -> {
                            val output by app.outputs.current.collectAsStateWithLifecycle()
                            EqRoute(viewModel(factory = factory), app.eqEngine, output.label, playing.isPlaying, ::back)
                        }
                        Screen.Add -> Add(::back)
                        Screen.Settings -> {
                            val folders: FoldersViewModel = viewModel(factory = factory)
                            val state by folders.state.collectAsStateWithLifecycle()
                            FoldersScreen(state, folders::toggle, folders::setDarkCase, app::requestRescan, ::back)
                        }
                    }
                }
                SnackbarHost(
                    snackbar,
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 130.dp),
                )
            }
        }
    }

    @Composable
    private fun Player(player: PlayerViewModel, cover: BigCover?, open: (Screen) -> Unit) {
        val playing by player.state.collectAsStateWithLifecycle()
        val eq by app.eq.state.collectAsStateWithLifecycle()
        val timer by app.sleepTimer.setting.collectAsStateWithLifecycle()
        val left by produceState<String?>(null, timer) {
            while (true) {
                value = when (timer) {
                    SleepSetting.Off -> null
                    SleepSetting.EndOfSong -> "END OF SONG"
                    is SleepSetting.At -> "${((app.sleepTimer.remainingMs() ?: 0) + 59_999) / 60_000} MIN"
                }
                delay(5_000)
            }
        }
        val downloads by app.downloads.items.collectAsStateWithLifecycle()
        val youTube: YouTubeViewModel = viewModel(factory = factory)
        val saved by youTube.saved.collectAsStateWithLifecycle()
        val keep = rememberKeep()
        val keepState = playing.current?.videoId?.takeIf { app.canDownload }?.let { id ->
            val download = downloads.find { it.videoId == id }
            when {
                download != null -> KeepState.Saving(download.percent)
                id in saved -> KeepState.Kept
                else -> KeepState.NotKept
            }
        }
        val actions = remember(keep) {
            PlayerActions(
                togglePlay = player::togglePlay,
                next = player::next,
                previous = player::previous,
                seekTo = player::seekTo,
                toggleShuffle = player::toggleShuffle,
                cycleRepeat = player::cycleRepeat,
                setTone = app.eq::setTone,
                openQueue = { open(Screen.Queue) },
                openEq = {
                    app.outputs.refresh()
                    open(Screen.Eq)
                },
                openSettings = { open(Screen.Settings) },
                setTimer = app.sleepTimer::startMinutes,
                stopAfterSong = app.sleepTimer::stopAfterSong,
                cancelTimer = app.sleepTimer::cancel,
                keep = {
                    player.state.value.current?.let { song -> song.videoId?.let { keep(it, song.title) } }
                },
                close = { open(Screen.Library) },
            )
        }
        PlayerScreen(playing, player::positionMs, cover, actions, eq.enabled, eq.tone, left, keepState)
    }

    @Composable
    private fun Library(player: PlayerViewModel, open: (Screen) -> Unit) {
        val library: LibraryViewModel = viewModel(factory = factory)
        val playing by player.state.collectAsStateWithLifecycle()
        val actions = remember {
            fun describe(tracks: List<Track>) = tracks.singleOrNull()?.title ?: countOf(tracks.size, "song")
            SongActions(
                play = player::play,
                shuffle = player::shuffleAll,
                playNext = {
                    player.playNext(it)
                    app.showMessage("Playing next: ${describe(it)}")
                },
                addToQueue = {
                    player.addToQueue(it)
                    app.showMessage("Added to queue: ${describe(it)}")
                },
            )
        }
        val downloads by app.downloads.items.collectAsStateWithLifecycle()
        val keep = rememberKeep()
        val youTube: YouTubeViewModel = viewModel(factory = factory)
        val online = remember(keep) {
            OnlineActions(
                play = {
                    youTube.onPlay(it.videoId)
                    player.playOnline(it)
                },
                playAll = { songs, saved, index ->
                    youTube.onPlay(songs[index].videoId)
                    player.play(songs, saved, index)
                },
                playNext = {
                    player.playOnlineNext(it)
                    app.showMessage("Playing next: ${it.title}")
                },
                addToQueue = {
                    player.addOnlineToQueue(it)
                    app.showMessage("Added to queue: ${it.title}")
                },
                keep = if (!app.canDownload) null else ({
                    app.showMessage(if (keep(it.videoId, it.title)) "Saving: ${it.title}" else "Already on its way")
                }),
                openDownloads = if (app.canDownload) ({ open(Screen.Add) }) else null,
            )
        }
        LibraryShell(
            library, playing, player::positionMs, actions, app::requestRescan, app::showMessage,
            onOpenSettings = { open(Screen.Settings) },
            onOpenPlayer = { open(Screen.Player) },
            onTogglePlay = player::togglePlay,
            youTubeViewModel = youTube,
            onlineActions = online,
            downloading = remember(downloads) { downloads.mapTo(HashSet()) { it.videoId } },
        )
    }

    /** Starts a download. False if it was already waiting. */
    @Composable
    private fun rememberKeep(): (videoId: String, title: String?) -> Boolean {
        // Downloads work without this permission, but then their progress notification is hidden.
        val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        return remember(askNotifications) {
            { videoId, title ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                app.download(videoId, title)
            }
        }
    }

    @Composable
    private fun Add(onBack: () -> Unit) {
        val keep = rememberKeep()
        val downloads by app.downloads.items.collectAsStateWithLifecycle()
        AddScreen(
            downloads,
            onDownload = { keep(it, null) },
            onCancel = app.downloads::cancel,
            onBack = onBack,
        )
    }
}
