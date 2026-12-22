package com.example.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.audio.AudioExportCoordinator
import com.example.data.audio.AudiobookPlaybackManager
import com.example.data.local.DataStoreSettingsRepository
import com.example.data.local.SettingsRepository
import com.example.data.local.TtsPreferencesStore
import com.example.data.local.WdReaderDatabase
import com.example.data.reader.CoverExtractor
import com.example.data.remote.LibreTranslateClient
import com.example.data.remote.WebDavClient
import com.example.data.repository.LibraryRepository
import com.example.data.repository.OfflineFirstLibraryRepository
import com.example.data.tts.ReaderTtsController
import com.example.data.tts.TtsPlaybackCoordinator
import com.example.data.tts.TtsReaderSessionManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

private val Context.wdReaderDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "wdreader_prefs"
)

interface DispatcherProvider {
    val io: CoroutineDispatcher
    val default: CoroutineDispatcher
    val main: CoroutineDispatcher
}

class DefaultDispatcherProvider : DispatcherProvider {
    override val io: CoroutineDispatcher = Dispatchers.IO
    override val default: CoroutineDispatcher = Dispatchers.Default
    override val main: CoroutineDispatcher = Dispatchers.Main
}

interface AppContainer {
    val appContext: Context
    val dispatchers: DispatcherProvider
    val dataStore: DataStore<Preferences>
    val okHttpClient: OkHttpClient
    val database: WdReaderDatabase
    val settingsRepository: SettingsRepository
    val ttsPreferencesStore: TtsPreferencesStore
    val webDavClient: WebDavClient
    val libreTranslateClient: LibreTranslateClient
    val coverExtractor: CoverExtractor
    val libraryRepository: LibraryRepository
    val ttsController: ReaderTtsController
    val ttsPlaybackCoordinator: TtsPlaybackCoordinator
    val ttsReaderSessionManager: TtsReaderSessionManager
    val audioExportCoordinator: AudioExportCoordinator
    val audiobookPlaybackManager: AudiobookPlaybackManager
}

class DefaultAppContainer(context: Context) : AppContainer {
    override val appContext: Context = context.applicationContext
    override val dispatchers: DispatcherProvider = DefaultDispatcherProvider()
    override val dataStore: DataStore<Preferences> by lazy {
        appContext.wdReaderDataStore
    }
    override val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
    override val database: WdReaderDatabase by lazy {
        WdReaderDatabase.build(appContext)
    }
    override val settingsRepository: SettingsRepository by lazy {
        DataStoreSettingsRepository(dataStore)
    }
    override val ttsPreferencesStore: TtsPreferencesStore by lazy {
        TtsPreferencesStore(appContext)
    }
    override val webDavClient: WebDavClient by lazy {
        WebDavClient(okHttpClient)
    }
    override val libreTranslateClient: LibreTranslateClient by lazy {
        LibreTranslateClient(okHttpClient)
    }
    override val coverExtractor: CoverExtractor by lazy {
        CoverExtractor()
    }
    override val libraryRepository: LibraryRepository by lazy {
        OfflineFirstLibraryRepository(
            context = appContext,
            bookDao = database.bookDao(),
            settingsRepository = settingsRepository,
            webDavClient = webDavClient,
            libreTranslateClient = libreTranslateClient,
            coverExtractor = coverExtractor,
            dispatchers = dispatchers,
        )
    }
    override val ttsController: ReaderTtsController by lazy {
        ReaderTtsController(appContext, ttsPreferencesStore)
    }
    override val ttsPlaybackCoordinator: TtsPlaybackCoordinator by lazy {
        TtsPlaybackCoordinator(appContext)
    }
    override val ttsReaderSessionManager: TtsReaderSessionManager by lazy {
        TtsReaderSessionManager(
            context = appContext,
            libraryRepository = libraryRepository,
            settingsRepository = settingsRepository,
            ttsPreferencesStore = ttsPreferencesStore,
            ttsController = ttsController,
            ttsPlaybackCoordinator = ttsPlaybackCoordinator,
            dispatchers = dispatchers,
        )
    }
    override val audioExportCoordinator: AudioExportCoordinator by lazy {
        AudioExportCoordinator(appContext)
    }
    override val audiobookPlaybackManager: AudiobookPlaybackManager by lazy {
        AudiobookPlaybackManager(
            context = appContext,
            database = database,
            libraryRepository = libraryRepository,
            ttsPlaybackCoordinator = ttsPlaybackCoordinator,
        )
    }
}
