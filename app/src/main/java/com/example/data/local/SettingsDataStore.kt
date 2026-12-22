package com.example.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.data.model.AppSettings
import com.example.data.model.AudioExportFormat
import com.example.data.model.LibreTranslateConfig
import com.example.data.model.ReaderPreferences
import com.example.data.model.ReaderTextAlign
import com.example.data.model.WebClipOptions
import com.example.data.model.WebDavConfig
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.ReaderFontOption
import com.example.ui.theme.ReaderPaperTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.MessageDigest

interface SettingsRepository {
    val settingsFlow: Flow<AppSettings>
    val vaultUnlockedFlow: StateFlow<Boolean>
    suspend fun getSettings(): AppSettings
    suspend fun setThemeMode(mode: AppThemeMode)
    suspend fun setPostersVisible(visible: Boolean)
    suspend fun setTtsEnginePackage(packageName: String?)
    suspend fun setDefaultAudioFormat(format: AudioExportFormat)
    suspend fun setCustomAudioDirUri(uri: String?)
    suspend fun setAutoSyncAudioWebDav(enabled: Boolean)
    suspend fun setVaultPassword(password: String?)
    suspend fun verifyAndUnlockVault(password: String): Boolean
    fun lockVault()
    suspend fun updateWebDavConfig(config: WebDavConfig)
    suspend fun updateLibreTranslateConfig(config: LibreTranslateConfig)
    suspend fun updateReaderPreferences(transform: (ReaderPreferences) -> ReaderPreferences)
    suspend fun updateWebClipOptions(options: WebClipOptions)
}

class DataStoreSettingsRepository(
    private val dataStore: DataStore<Preferences>,
) : SettingsRepository {

    private val _vaultUnlocked = MutableStateFlow(false)
    override val vaultUnlockedFlow: StateFlow<Boolean> = _vaultUnlocked.asStateFlow()

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val POSTERS_VISIBLE = booleanPreferencesKey("posters_visible")
        val TTS_ENGINE_PACKAGE = stringPreferencesKey("tts_engine_package")
        val DEFAULT_AUDIO_FORMAT = stringPreferencesKey("default_audio_format")
        val CUSTOM_AUDIO_DIR_URI = stringPreferencesKey("custom_audio_dir_uri")
        val AUTO_SYNC_AUDIO_WEBDAV = booleanPreferencesKey("auto_sync_audio_webdav")
        val VAULT_PASSWORD_HASH = stringPreferencesKey("vault_password_hash")
        val WEBDAV_URL = stringPreferencesKey("webdav_url")
        val WEBDAV_USER = stringPreferencesKey("webdav_user")
        val WEBDAV_PASS = stringPreferencesKey("webdav_pass")
        val WEBDAV_TRUST_SSL = booleanPreferencesKey("webdav_trust_ssl")

        val READER_PAPER_THEME = stringPreferencesKey("reader_paper_theme")
        val READER_FONT = stringPreferencesKey("reader_font")
        val READER_FONT_SIZE = intPreferencesKey("reader_font_size")
        val READER_TEXT_ALIGN = stringPreferencesKey("reader_text_align")
        val READER_BRIGHTNESS = floatPreferencesKey("reader_brightness")
        val READER_FOCUS_MODE = booleanPreferencesKey("reader_focus_mode")
        val READER_KEEP_SCREEN_ON = booleanPreferencesKey("reader_keep_screen_on")

        val CLIP_FRONT_MATTER = booleanPreferencesKey("clip_front_matter")
        val CLIP_CLIPPED_FROM = booleanPreferencesKey("clip_clipped_from")
        val CLIP_EXCERPT = booleanPreferencesKey("clip_excerpt")
        val CLIP_TITLE_HEADING = booleanPreferencesKey("clip_title_heading")

        val LT_URL = stringPreferencesKey("lt_url")
        val LT_API_KEY = stringPreferencesKey("lt_api_key")
        val LT_SOURCE = stringPreferencesKey("lt_source")
        val LT_TARGET = stringPreferencesKey("lt_target")
    }

    override val settingsFlow: Flow<AppSettings> = dataStore.data.map { prefs ->
        AppSettings(
            themeMode = AppThemeMode.fromId(prefs[Keys.THEME_MODE]),
            postersVisible = prefs[Keys.POSTERS_VISIBLE] ?: true,
            ttsEnginePackage = prefs[Keys.TTS_ENGINE_PACKAGE]?.takeIf { it.isNotBlank() },
            defaultAudioFormat = AudioExportFormat.fromExtension(prefs[Keys.DEFAULT_AUDIO_FORMAT]),
            customAudioDirUri = prefs[Keys.CUSTOM_AUDIO_DIR_URI]?.takeIf { it.isNotBlank() },
            autoSyncAudioWebDav = prefs[Keys.AUTO_SYNC_AUDIO_WEBDAV] ?: true,
            hasVaultPassword = !prefs[Keys.VAULT_PASSWORD_HASH].isNullOrBlank(),
            webDavConfig = WebDavConfig(
                serverUrl = prefs[Keys.WEBDAV_URL]?.takeIf { it.isNotBlank() }
                    ?: WebDavConfig.DEFAULT_WEBDAV_URL,
                username = prefs[Keys.WEBDAV_USER] ?: "",
                password = prefs[Keys.WEBDAV_PASS] ?: "",
                trustSelfSignedSsl = prefs[Keys.WEBDAV_TRUST_SSL] ?: false,
            ),
            libreTranslateConfig = LibreTranslateConfig(
                serverUrl = prefs[Keys.LT_URL]?.takeIf { it.isNotBlank() }
                    ?: LibreTranslateConfig.DEFAULT_URL,
                apiKey = prefs[Keys.LT_API_KEY] ?: "",
                sourceLanguage = prefs[Keys.LT_SOURCE]?.takeIf { it.isNotBlank() } ?: "auto",
                targetLanguage = prefs[Keys.LT_TARGET]?.takeIf { it.isNotBlank() } ?: "es",
            ),
            readerPreferences = ReaderPreferences(
                paperTheme = ReaderPaperTheme.entries.firstOrNull {
                    it.id == prefs[Keys.READER_PAPER_THEME]
                } ?: ReaderPaperTheme.PAPER_LIGHT,
                fontOption = ReaderFontOption.entries.firstOrNull {
                    it.id == prefs[Keys.READER_FONT]
                } ?: ReaderFontOption.SANS_REGULAR,
                fontSizePercent = prefs[Keys.READER_FONT_SIZE] ?: 100,
                textAlign = ReaderTextAlign.fromId(prefs[Keys.READER_TEXT_ALIGN]),
                brightness = prefs[Keys.READER_BRIGHTNESS] ?: 0.85f,
                focusMode = prefs[Keys.READER_FOCUS_MODE] ?: false,
                keepScreenOn = prefs[Keys.READER_KEEP_SCREEN_ON] ?: true,
            ),
            webClipOptions = WebClipOptions(
                includeFrontMatter = prefs[Keys.CLIP_FRONT_MATTER] ?: true,
                includeClippedFrom = prefs[Keys.CLIP_CLIPPED_FROM] ?: false,
                includeExcerpt = prefs[Keys.CLIP_EXCERPT] ?: false,
                includeTitleHeading = prefs[Keys.CLIP_TITLE_HEADING] ?: true,
            ),
        )
    }

    override suspend fun getSettings(): AppSettings = settingsFlow.first()

    override suspend fun setThemeMode(mode: AppThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.id }
    }

    override suspend fun setPostersVisible(visible: Boolean) {
        dataStore.edit { it[Keys.POSTERS_VISIBLE] = visible }
    }

    override suspend fun setTtsEnginePackage(packageName: String?) {
        dataStore.edit { prefs ->
            if (packageName.isNullOrBlank()) {
                prefs.remove(Keys.TTS_ENGINE_PACKAGE)
            } else {
                prefs[Keys.TTS_ENGINE_PACKAGE] = packageName
            }
        }
    }

    override suspend fun setDefaultAudioFormat(format: AudioExportFormat) {
        dataStore.edit { it[Keys.DEFAULT_AUDIO_FORMAT] = format.name }
    }

    override suspend fun setCustomAudioDirUri(uri: String?) {
        dataStore.edit { prefs ->
            if (uri.isNullOrBlank()) {
                prefs.remove(Keys.CUSTOM_AUDIO_DIR_URI)
            } else {
                prefs[Keys.CUSTOM_AUDIO_DIR_URI] = uri
            }
        }
    }

    override suspend fun setAutoSyncAudioWebDav(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_SYNC_AUDIO_WEBDAV] = enabled }
    }

    override suspend fun setVaultPassword(password: String?) {
        dataStore.edit { prefs ->
            val cleaned = password?.trim()
            if (cleaned.isNullOrEmpty()) {
                prefs.remove(Keys.VAULT_PASSWORD_HASH)
                _vaultUnlocked.value = false
            } else {
                prefs[Keys.VAULT_PASSWORD_HASH] = hashPassword(cleaned)
                _vaultUnlocked.value = true
            }
        }
    }

    override suspend fun verifyAndUnlockVault(password: String): Boolean {
        val storedHash = dataStore.data.first()[Keys.VAULT_PASSWORD_HASH]
        if (storedHash.isNullOrBlank()) {
            _vaultUnlocked.value = true
            return true
        }
        val matches = storedHash == hashPassword(password.trim())
        if (matches) {
            _vaultUnlocked.value = true
        }
        return matches
    }

    override fun lockVault() {
        _vaultUnlocked.value = false
    }

    override suspend fun updateWebDavConfig(config: WebDavConfig) {
        dataStore.edit { prefs ->
            prefs[Keys.WEBDAV_URL] = config.serverUrl.trim().let {
                if (it.endsWith('/')) it else "$it/"
            }
            prefs[Keys.WEBDAV_USER] = config.username.trim()
            prefs[Keys.WEBDAV_PASS] = config.password
            prefs[Keys.WEBDAV_TRUST_SSL] = config.trustSelfSignedSsl
        }
    }

    override suspend fun updateReaderPreferences(
        transform: (ReaderPreferences) -> ReaderPreferences,
    ) {
        dataStore.edit { prefs ->
            val current = ReaderPreferences(
                paperTheme = ReaderPaperTheme.entries.firstOrNull {
                    it.id == prefs[Keys.READER_PAPER_THEME]
                } ?: ReaderPaperTheme.PAPER_LIGHT,
                fontOption = ReaderFontOption.entries.firstOrNull {
                    it.id == prefs[Keys.READER_FONT]
                } ?: ReaderFontOption.SANS_REGULAR,
                fontSizePercent = prefs[Keys.READER_FONT_SIZE] ?: 100,
                textAlign = ReaderTextAlign.fromId(prefs[Keys.READER_TEXT_ALIGN]),
                brightness = prefs[Keys.READER_BRIGHTNESS] ?: 0.85f,
                focusMode = prefs[Keys.READER_FOCUS_MODE] ?: false,
                keepScreenOn = prefs[Keys.READER_KEEP_SCREEN_ON] ?: true,
            )
            val updated = transform(current)
            prefs[Keys.READER_PAPER_THEME] = updated.paperTheme.id
            prefs[Keys.READER_FONT] = updated.fontOption.id
            prefs[Keys.READER_FONT_SIZE] = updated.fontSizePercent.coerceIn(50, 200)
            prefs[Keys.READER_TEXT_ALIGN] = updated.textAlign.id
            prefs[Keys.READER_BRIGHTNESS] = updated.brightness.coerceIn(0.15f, 1f)
            prefs[Keys.READER_FOCUS_MODE] = updated.focusMode
            prefs[Keys.READER_KEEP_SCREEN_ON] = updated.keepScreenOn
        }
    }

    override suspend fun updateWebClipOptions(options: WebClipOptions) {
        dataStore.edit { prefs ->
            prefs[Keys.CLIP_FRONT_MATTER] = options.includeFrontMatter
            prefs[Keys.CLIP_CLIPPED_FROM] = options.includeClippedFrom
            prefs[Keys.CLIP_EXCERPT] = options.includeExcerpt
            prefs[Keys.CLIP_TITLE_HEADING] = options.includeTitleHeading
        }
    }

    override suspend fun updateLibreTranslateConfig(config: LibreTranslateConfig) {
        dataStore.edit { prefs ->
            prefs[Keys.LT_URL] = config.serverUrl.trim().let {
                if (it.endsWith('/')) it else "$it/"
            }
            prefs[Keys.LT_API_KEY] = config.apiKey.trim()
            prefs[Keys.LT_SOURCE] = config.sourceLanguage.trim().ifBlank { "auto" }
            prefs[Keys.LT_TARGET] = config.targetLanguage.trim().ifBlank { "es" }
        }
    }

    companion object {
        fun hashPassword(raw: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("wdreader_vault:$raw".toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
