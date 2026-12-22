package com.example.ui.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.model.SharedIncomingPayload
import com.example.data.model.TtsActiveSessionState
import com.example.di.AppContainer
import com.example.ui.audiobook.AudiobookPlayerScreen
import com.example.ui.diary.ReadingDiaryScreen
import com.example.ui.library.LibraryScreen
import com.example.ui.library.LibraryViewModel
import com.example.ui.reader.ReaderScreen
import com.example.ui.reader.ReaderViewModel
import com.example.ui.timeline.TimelineScreen
import com.example.ui.tts.TtsSettingsScreen
import kotlinx.coroutines.launch

@Composable
fun WdReaderNavGraph(
    appContainer: AppContainer,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    sharedIncomingPayload: SharedIncomingPayload? = null,
    onConsumeSharedIncoming: () -> Unit = {},
    openActiveTtsTrigger: Long = 0L,
    onConsumeOpenActiveTts: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()

    val navigateToTtsSession: (TtsActiveSessionState) -> Unit = { session ->
        if (session.isActive && session.fileName.isNotBlank()) {
            val currentEntry = navController.currentBackStackEntry
            val currentRoute = currentEntry?.destination?.route.orEmpty()
            val alreadyInThisReader = currentRoute.startsWith(ReaderRoute::class.qualifiedName.orEmpty()) &&
                runCatching { currentEntry?.toRoute<ReaderRoute>() }.getOrNull()?.let { cur ->
                    cur.fileName == session.fileName && cur.isRelato == session.isRelato
                } == true
            if (!alreadyInThisReader) {
                navController.navigate(
                    ReaderRoute(
                        fileName = session.fileName,
                        remoteHref = session.remoteHref,
                        isSaved = session.isSaved,
                        isRelato = session.isRelato,
                    ),
                ) {
                    launchSingleTop = true
                }
            }
        }
    }

    LaunchedEffect(sharedIncomingPayload?.id) {
        if (sharedIncomingPayload != null && navController.currentBackStackEntry?.destination?.route != LibraryRoute::class.qualifiedName) {
            navController.popBackStack(LibraryRoute, inclusive = false)
        }
    }

    LaunchedEffect(openActiveTtsTrigger) {
        if (openActiveTtsTrigger > 0L) {
            onConsumeOpenActiveTts()
            navigateToTtsSession(appContainer.ttsReaderSessionManager.sessionState.value)
        }
    }

    NavHost(
        navController = navController,
        startDestination = LibraryRoute,
        modifier = modifier.fillMaxSize(),
    ) {
        composable<LibraryRoute> {
            val libraryViewModel: LibraryViewModel = viewModel(
                factory = LibraryViewModel.factory(appContainer),
            )
            LibraryScreen(
                viewModel = libraryViewModel,
                onOpenBook = { book ->
                    navController.navigate(
                        ReaderRoute(
                            fileName = book.fileName,
                            remoteHref = book.remoteHref,
                            isSaved = book.isSaved,
                            isRelato = false,
                        ),
                    )
                },
                onOpenRelato = { relato ->
                    navController.navigate(
                        ReaderRoute(
                            fileName = relato.fileName,
                            remoteHref = relato.remoteHref,
                            isSaved = false,
                            isRelato = true,
                        ),
                    )
                },
                onOpenActiveTtsReader = navigateToTtsSession,
                onOpenTtsSettings = {
                    navController.navigate(TtsSettingsRoute)
                },
                onOpenAudiobook = { group ->
                    navController.navigate(AudiobookPlayerRoute(group.key))
                },
                onOpenReadingDiary = {
                    navController.navigate(ReadingDiaryRoute)
                },
                sharedIncomingPayload = sharedIncomingPayload,
                onConsumeSharedIncoming = onConsumeSharedIncoming,
            )
        }

        composable<ReaderRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<ReaderRoute>()
            val readerViewModel: ReaderViewModel = viewModel(
                key = "${route.fileName}_${route.isRelato}",
                factory = ReaderViewModel.factory(
                    fileName = route.fileName,
                    remoteHref = route.remoteHref,
                    isSaved = route.isSaved,
                    container = appContainer,
                    isRelato = route.isRelato,
                ),
            )

            val savedHandle = backStackEntry.savedStateHandle
            val jumpPending by savedHandle.getStateFlow("timeline_jump_pending", false)
                .collectAsStateWithLifecycle()
            LaunchedEffect(jumpPending) {
                if (jumpPending) {
                    val loc = savedHandle.get<String>("timeline_jump_loc")
                    val page = savedHandle.get<Int>("timeline_jump_page") ?: 0
                    savedHandle["timeline_jump_pending"] = false
                    savedHandle.remove<String>("timeline_jump_loc")
                    savedHandle.remove<Int>("timeline_jump_page")
                    readerViewModel.jumpToTimelineTarget(loc, page)
                }
            }

            ReaderScreen(
                viewModel = readerViewModel,
                onNavigateBack = { navController.popBackStack() },
                onOpenTtsSettings = {
                    navController.navigate(TtsSettingsRoute)
                },
                onOpenTimeline = { bookFileName, initialTab ->
                    navController.navigate(
                        TimelineRoute(
                            bookFileName = bookFileName,
                            initialTab = initialTab,
                        ),
                    )
                },
            )
        }

        composable<TtsSettingsRoute> {
            TtsSettingsScreen(
                prefsStore = appContainer.ttsPreferencesStore,
                ttsController = appContainer.ttsController,
                onSelectEngine = { pkg ->
                    scope.launch {
                        appContainer.settingsRepository.setTtsEnginePackage(pkg)
                    }
                },
                onNavigateBack = { navController.popBackStack() },
            )
        }

        composable<AudiobookPlayerRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<AudiobookPlayerRoute>()
            AudiobookPlayerScreen(
                audiobookKey = route.audiobookKey,
                libraryRepository = appContainer.libraryRepository,
                playbackManager = appContainer.audiobookPlaybackManager,
                onNavigateBack = { navController.popBackStack() },
            )
        }

        composable<TimelineRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<TimelineRoute>()
            TimelineScreen(
                bookFileName = route.bookFileName,
                initialTab = route.initialTab,
                libraryRepository = appContainer.libraryRepository,
                settingsRepository = appContainer.settingsRepository,
                onJumpToPosition = { target ->
                    navController.previousBackStackEntry?.savedStateHandle?.let { handle ->
                        handle["timeline_jump_loc"] = target.loc
                        handle["timeline_jump_page"] = target.page
                        handle["timeline_jump_pending"] = true
                    }
                    navController.popBackStack()
                },
                onNavigateBack = { navController.popBackStack() },
            )
        }

        composable<ReadingDiaryRoute> {
            ReadingDiaryScreen(
                libraryRepository = appContainer.libraryRepository,
                onNavigateBack = { navController.popBackStack() },
            )
        }
    }
}
