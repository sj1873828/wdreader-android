package com.example

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AppSettings
import com.example.data.model.SharedIncomingPayload
import com.example.data.model.SharedStreamItem
import com.example.ui.navigation.WdReaderNavGraph
import com.example.ui.theme.WdReaderTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class MainActivity : ComponentActivity() {

    private val sharedIncomingFlow = MutableStateFlow<SharedIncomingPayload?>(null)
    private val openActiveTtsFlow = MutableStateFlow(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        val appContainer = (application as WdReaderApplication).appContainer
        // Garantizar que el gestor global de TTS escuche comandos desde el arranque
        appContainer.ttsReaderSessionManager

        setContent {
            val settings by appContainer.settingsRepository.settingsFlow
                .collectAsStateWithLifecycle(initialValue = AppSettings())
            val sharedPayload by sharedIncomingFlow.asStateFlow().collectAsStateWithLifecycle()
            val openActiveTtsTrigger by openActiveTtsFlow.asStateFlow().collectAsStateWithLifecycle()

            WdReaderTheme(themeMode = settings.themeMode) {
                WdReaderNavGraph(
                    appContainer = appContainer,
                    sharedIncomingPayload = sharedPayload,
                    onConsumeSharedIncoming = { sharedIncomingFlow.value = null },
                    openActiveTtsTrigger = openActiveTtsTrigger,
                    onConsumeOpenActiveTts = { openActiveTtsFlow.value = 0L },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_OPEN_ACTIVE_TTS, false)) {
            intent.removeExtra(EXTRA_OPEN_ACTIVE_TTS)
            openActiveTtsFlow.value = System.currentTimeMillis()
        }

        if (intent.getBooleanExtra(EXTRA_HANDLED_SHARE, false)) {
            return
        }

        val action = intent.action
        if (action != Intent.ACTION_SEND &&
            action != Intent.ACTION_SEND_MULTIPLE &&
            action != Intent.ACTION_VIEW
        ) {
            return
        }

        val streamItems = extractSharedStreamItems(intent)
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
        if (streamItems.isNotEmpty()) {
            intent.putExtra(EXTRA_HANDLED_SHARE, true)
            sharedIncomingFlow.value = SharedIncomingPayload(
                id = System.currentTimeMillis(),
                subject = subject,
                streamItems = streamItems,
                mimeTypeHint = intent.type,
            )
            return
        }

        if (action == Intent.ACTION_SEND || action == Intent.ACTION_SEND_MULTIPLE) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                ?: intent.clipData?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    ?.coerceToText(this)
                    ?.toString()
            if (!sharedText.isNullOrBlank()) {
                intent.putExtra(EXTRA_HANDLED_SHARE, true)
                sharedIncomingFlow.value = SharedIncomingPayload(
                    id = System.currentTimeMillis(),
                    text = sharedText,
                    subject = subject,
                    mimeTypeHint = intent.type,
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun extractSharedStreamItems(intent: Intent): List<SharedStreamItem> {
        val collected = LinkedHashMap<String, SharedStreamItem>()

        fun addUri(uri: Uri?, fallbackMime: String? = null) {
            if (uri == null) return
            val scheme = uri.scheme?.lowercase()
            if (scheme != "content" && scheme != "file") return
            val key = uri.toString()
            if (collected.containsKey(key)) return
            val resolvedMime = runCatching { contentResolver.getType(uri) }.getOrNull()
                ?: fallbackMime
                ?: intent.type
            collected[key] = SharedStreamItem(
                uriString = key,
                mimeType = resolvedMime,
            )
        }

        if (intent.action == Intent.ACTION_SEND) {
            val singleUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            addUri(singleUri, intent.type)
        }

        if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
            val multiUris = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
            }
            multiUris?.forEach { uri -> addUri(uri, intent.type) }
        }

        val clip = intent.clipData
        if (clip != null) {
            val clipMime = clip.description?.takeIf { it.mimeTypeCount > 0 }?.getMimeType(0)
            for (i in 0 until clip.itemCount) {
                addUri(clip.getItemAt(i).uri, clipMime ?: intent.type)
            }
        }

        if (intent.action == Intent.ACTION_VIEW || collected.isEmpty()) {
            addUri(intent.data, intent.type)
        }

        return collected.values.toList()
    }

    companion object {
        const val EXTRA_OPEN_ACTIVE_TTS = "extra_open_active_tts"
        private const val EXTRA_HANDLED_SHARE = "extra_handled_share_payload"
    }
}
