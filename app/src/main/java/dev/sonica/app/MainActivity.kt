package dev.sonica.app

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.sonica.app.core.data.PlaybackPreferences
import dev.sonica.app.feature.auth.AuthScreen
import dev.sonica.app.feature.auth.AuthViewModel
import dev.sonica.app.feature.home.HomeScreen
import dev.sonica.app.feature.home.HomeViewModel
import dev.sonica.app.feature.library.AlbumDetailScreen
import dev.sonica.app.feature.library.ArtistDetailScreen
import dev.sonica.app.feature.library.LibraryScreen
import dev.sonica.app.feature.library.LibraryViewModel
import dev.sonica.app.feature.player.MiniPlayerBar
import dev.sonica.app.feature.player.NowPlayingScreen
import dev.sonica.app.feature.player.NowPlayingViewModel
import dev.sonica.app.feature.settings.SettingsScreen
import dev.sonica.app.feature.sonic.SonicLabScreen
import dev.sonica.app.feature.sonic.SonicLabViewModel
import dev.sonica.app.ui.theme.SonicaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        val container = (application as SonicaApplication).container

        setContent {
            val prefs by container.sessionStore.playbackPreferencesFlow
                .collectAsStateWithLifecycle(initialValue = PlaybackPreferences())
            SonicaTheme(appTheme = prefs.appTheme) {
                SonicaRoot(container = container)
            }
        }
    }
}

private enum class MainTab(val label: String) {
    HOME("Home"),
    LIBRARY("Library"),
    SONIC("Sonic Lab"),
    SETTINGS("Settings")
}

@Composable
private fun SonicaRoot(container: AppContainer) {
    var authenticated by remember { mutableStateOf(false) }

    val authViewModel: AuthViewModel = viewModel(factory = simpleFactory { AuthViewModel(container) })

    if (!authenticated) {
        AuthScreen(
            viewModel = authViewModel,
            onAuthenticated = { authenticated = true }
        )
        return
    }

    val homeViewModel: HomeViewModel = viewModel(factory = simpleFactory { HomeViewModel(container) })
    val libraryViewModel: LibraryViewModel = viewModel(factory = simpleFactory { LibraryViewModel(container) })
    val sonicLabViewModel: SonicLabViewModel = viewModel(factory = simpleFactory { SonicLabViewModel(container) })
    val nowPlayingViewModel: NowPlayingViewModel = viewModel(factory = simpleFactory { NowPlayingViewModel(container) })

    val playbackState by nowPlayingViewModel.playbackState.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(MainTab.HOME) }
    var showingAlbumDetail by remember { mutableStateOf(false) }
    var showingArtistDetail by remember { mutableStateOf(false) }
    var showingNowPlaying by remember { mutableStateOf(false) }

    if (showingNowPlaying && playbackState.currentTrack != null) {
        NowPlayingScreen(
            viewModel = nowPlayingViewModel,
            onDismiss = { showingNowPlaying = false }
        )
        return
    }

    Scaffold(
        bottomBar = {
            Column {
                if (playbackState.currentTrack != null) {
                    MiniPlayerBar(
                        playback = playbackState,
                        onOpenNowPlaying = { showingNowPlaying = true },
                        onTogglePlayPause = nowPlayingViewModel::togglePlayPause,
                        onSkipNext = nowPlayingViewModel::skipNext
                    )
                }
                NavigationBar {
                    val items = listOf(
                        MainTab.HOME to Icons.Rounded.Home,
                        MainTab.LIBRARY to Icons.Rounded.LibraryMusic,
                        MainTab.SONIC to Icons.Rounded.AutoAwesome,
                        MainTab.SETTINGS to Icons.Rounded.Settings
                    )
                    items.forEach { (tab, icon) ->
                        NavigationBarItem(
                            selected = currentTab == tab && !showingAlbumDetail && !showingArtistDetail,
                            onClick = {
                                showingAlbumDetail = false
                                showingArtistDetail = false
                                currentTab = tab
                            },
                            icon = { Icon(icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (showingAlbumDetail) {
                AlbumDetailScreen(
                    viewModel = libraryViewModel,
                    onBack = { showingAlbumDetail = false },
                    onSimilarAlbumClick = { album ->
                        libraryViewModel.loadAlbumDetail(album)
                    }
                )
            } else if (showingArtistDetail) {
                ArtistDetailScreen(
                    viewModel = libraryViewModel,
                    onBack = { showingArtistDetail = false },
                    onAlbumClick = { album ->
                        libraryViewModel.loadAlbumDetail(album)
                        showingAlbumDetail = true
                    },
                    onSimilarArtistClick = { artist ->
                        libraryViewModel.loadArtistDetail(artist)
                    }
                )
            } else {
                when (currentTab) {
                    MainTab.HOME -> HomeScreen(
                        viewModel = homeViewModel,
                        onAlbumClick = { album ->
                            libraryViewModel.loadAlbumDetail(album)
                            showingAlbumDetail = true
                        }
                    )

                    MainTab.LIBRARY -> LibraryScreen(
                        viewModel = libraryViewModel,
                        onAlbumClick = { album ->
                            libraryViewModel.loadAlbumDetail(album)
                            showingAlbumDetail = true
                        },
                        onArtistClick = { artist ->
                            libraryViewModel.loadArtistDetail(artist)
                            showingArtistDetail = true
                        }
                    )

                    MainTab.SONIC -> SonicLabScreen(
                        viewModel = sonicLabViewModel,
                        currentTrack = playbackState.currentTrack
                    )

                    MainTab.SETTINGS -> SettingsScreen(
                        container = container,
                        onSignedOut = {
                            authenticated = false
                            authViewModel.signOut()
                        }
                    )
                }
            }
        }
    }
}

@Suppress("UNCHECKED_CAST")
private fun <T : ViewModel> simpleFactory(creator: () -> T): ViewModelProvider.Factory {
    return object : ViewModelProvider.Factory {
        override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = creator() as VM
    }
}
