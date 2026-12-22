package com.wondle.player

import android.Manifest
import android.content.Intent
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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wondle.player.data.db.Track
import com.wondle.player.playback.SleepSetting
import com.wondle.player.ui.countOf
import com.wondle.player.ui.download.DownloadDialog
import com.wondle.player.ui.eq.EqRoute
import com.wondle.player.ui.eq.EqViewModel
import com.wondle.player.ui.library.LibraryShell
import com.wondle.player.ui.player.SleepTimerDialog
import com.wondle.player.ui.library.LibraryViewModel
import com.wondle.player.ui.library.SongActions
import com.wondle.player.ui.permission.PermissionScreen
import com.wondle.player.ui.player.MiniPlayer
import com.wondle.player.ui.player.NowPlayingScreen
import com.wondle.player.ui.player.PlayerActions
import com.wondle.player.ui.player.PlayerUiState
import com.wondle.player.ui.player.PlayerViewModel
import com.wondle.player.ui.player.QueueScreen
import com.wondle.player.ui.settings.FoldersScreen
import com.wondle.player.ui.settings.FoldersViewModel
import com.wondle.player.ui.theme.PlayerTheme
import kotlinx.coroutines.flow.collectLatest

/** The app's one window. Everything inside it is Compose. */
class MainActivity : ComponentActivity() {
    private val app get() = application as PlayerApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContent {
            val trueBlack by app.settings.trueBlack.collectAsStateWithLifecycle(initialValue = false)
            PlayerTheme(trueBlack) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Root() }
            }
        }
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
            Library()
        } else {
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

    @Composable
    private fun Library() {
        val factory = remember {
            viewModelFactory {
                initializer { LibraryViewModel(app.library, app.settings, app.playlists) }
                initializer { FoldersViewModel(app.library, app.settings) }
                initializer { PlayerViewModel(app) }
                initializer { EqViewModel(app) }
            }
        }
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

        var showPlayer by rememberSaveable { mutableStateOf(false) }
        var showQueue by rememberSaveable { mutableStateOf(false) }
        var showEq by rememberSaveable { mutableStateOf(false) }
        var showTimer by rememberSaveable { mutableStateOf(false) }
        var showDownload by rememberSaveable { mutableStateOf(false) }
        // Downloads work without this permission, but then their progress notification is hidden.
        val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        val eq by app.eq.state.collectAsStateWithLifecycle()
        val output by app.outputs.current.collectAsStateWithLifecycle()
        val timer by app.sleepTimer.setting.collectAsStateWithLifecycle()
        // Removing the last song empties the player, so its screens close.
        LaunchedEffect(playing.current == null) {
            if (playing.current == null) {
                showPlayer = false
                showQueue = false
                showEq = false
            }
        }

        Box(Modifier.fillMaxSize()) {
            LibraryScreens(factory, player, playing, { showDownload = true }) { showPlayer = true }

            AnimatedVisibility(showPlayer, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                BackHandler { showPlayer = false }
                val actions = remember {
                    PlayerActions(
                        togglePlay = player::togglePlay,
                        next = player::next,
                        previous = player::previous,
                        seekTo = player::seekTo,
                        toggleShuffle = player::toggleShuffle,
                        cycleRepeat = player::cycleRepeat,
                        openQueue = { showQueue = true },
                        openEq = {
                            app.outputs.refresh()
                            showEq = true
                        },
                        openTimer = { showTimer = true },
                        close = { showPlayer = false },
                    )
                }
                NowPlayingScreen(playing, player::positionMs, actions, eq.enabled, timer != SleepSetting.Off)
            }
            AnimatedVisibility(
                showPlayer && showQueue,
                enter = slideInHorizontally { it },
                exit = slideOutHorizontally { it },
            ) {
                BackHandler { showQueue = false }
                QueueScreen(
                    playing, player::playAt, player::move, player::remove, player::clearUpcoming,
                ) { showQueue = false }
            }
            AnimatedVisibility(
                showPlayer && showEq,
                enter = slideInHorizontally { it },
                exit = slideOutHorizontally { it },
            ) {
                BackHandler { showEq = false }
                val eqViewModel: EqViewModel = viewModel(factory = factory)
                EqRoute(eqViewModel, app.eqEngine, output.label, playing.isPlaying) { showEq = false }
            }
            if (showTimer) {
                SleepTimerDialog(
                    timer, app.sleepTimer.remainingMs(), app.sleepTimer::startMinutes, app.sleepTimer::stopAfterSong,
                    app.sleepTimer::cancel, onDismiss = { showTimer = false },
                )
            }
            if (showDownload) {
                val downloads by app.downloads.items.collectAsStateWithLifecycle()
                DownloadDialog(
                    downloads,
                    onDownload = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        app.download(it)
                    },
                    onCancel = app.downloads::cancel,
                    onDismiss = { showDownload = false },
                )
            }
            SnackbarHost(
                snackbar,
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 120.dp),
            )
        }
    }

    @Composable
    private fun LibraryScreens(
        factory: ViewModelProvider.Factory,
        player: PlayerViewModel,
        playing: PlayerUiState,
        onDownload: () -> Unit,
        onOpenPlayer: () -> Unit,
    ) {
        val library: LibraryViewModel = viewModel(factory = factory)
        val miniPlayer = @Composable {
            MiniPlayer(playing, player::positionMs, onOpenPlayer, player::togglePlay, player::next)
        }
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
        LibraryShell(
            library, playing.current?.cover?.trackId, actions, app::requestRescan, app::showMessage, miniPlayer,
            onDownload = if (app.canDownload) onDownload else null,
        ) { onBack ->
            val folders: FoldersViewModel = viewModel(factory = factory)
            val state by folders.state.collectAsStateWithLifecycle()
            FoldersScreen(state, folders::toggle, folders::setTrueBlack, app::requestRescan, onBack, miniPlayer)
        }
    }
}
