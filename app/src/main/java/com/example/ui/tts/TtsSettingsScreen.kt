package com.example.ui.tts

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.TtsPreferencesStore
import com.example.data.model.TtsChunkSizeMode
import com.example.data.model.TtsSupportedLanguages
import com.example.data.tts.ReaderTtsController
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TtsSettingsScreen(
    prefsStore: TtsPreferencesStore,
    ttsController: ReaderTtsController,
    onSelectEngine: (String?) -> Unit,
    onNavigateBack: () -> Unit,
) {
    val prefs by prefsStore.preferences.collectAsStateWithLifecycle()
    val engines by ttsController.availableEngines.collectAsStateWithLifecycle()
    val voices by ttsController.availableVoices.collectAsStateWithLifecycle()
    val isSpeaking by ttsController.isSpeaking.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var customPatternInput by remember { mutableStateOf("") }
    var voiceSearchQuery by remember { mutableStateOf("") }
    var showFullVoiceList by remember { mutableStateOf(false) }
    var testPhrase by remember {
        mutableStateOf("Hola, esta es una prueba de lectura de **wdreader** con el motor de voz activo.")
    }
    var showExportJsonDialog by remember { mutableStateOf(false) }
    var showImportJsonDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        ttsController.refreshEngines()
    }

    LaunchedEffect(prefs) {
        ttsController.applyPreferences(prefs)
    }

    val filteredVoices = remember(voices, prefs.languageCode, voiceSearchQuery, showFullVoiceList) {
        val activeLangPrefix = prefs.languageCode.lowercase(Locale.ROOT).substringBefore('-')
        val query = voiceSearchQuery.trim().lowercase(Locale.ROOT)
        voices.filter { voice ->
            val matchesLanguage = if (showFullVoiceList || activeLangPrefix.isBlank()) {
                true
            } else {
                val vLang = voice.languageCode.lowercase(Locale.ROOT)
                val vTag = voice.localeTag.lowercase(Locale.ROOT)
                val matchesCode = when (activeLangPrefix) {
                    "es" -> vLang == "es" || vLang == "spa" || vTag.startsWith("es")
                    else -> vLang == activeLangPrefix || vTag.startsWith(activeLangPrefix)
                }
                matchesCode && !voice.isOnline
            }
            val matchesQuery = query.isBlank() ||
                voice.label.lowercase(Locale.ROOT).contains(query) ||
                voice.name.lowercase(Locale.ROOT).contains(query) ||
                voice.localeTag.lowercase(Locale.ROOT).contains(query)
            matchesLanguage && matchesQuery
        }.take(if (showFullVoiceList) 120 else 60)
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Motores de Voz",
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("tts_settings_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Volver",
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // A. Selección de Motores de Síntesis del Sistema
            item {
                TtsSectionCard(title = "A. Motores de síntesis del sistema") {
                    Text(
                        text = "Elige el motor TTS nativo instalado en tu dispositivo. Al cambiarlo se reinicializa la voz y se recargan sus idiomas.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    EngineRadioCard(
                        title = "Motor de Voz del Sistema",
                        subtitle = "Usa el motor predeterminado configurado en Android",
                        selected = prefs.enginePackage.isNullOrBlank(),
                        onClick = {
                            onSelectEngine(null)
                            ttsController.setEngine(null)
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar("Motor del sistema seleccionado")
                            }
                        },
                        testTag = "tts_engine_system_default",
                    )

                    engines.forEach { engine ->
                        Spacer(modifier = Modifier.height(8.dp))
                        EngineRadioCard(
                            title = engine.label,
                            subtitle = engine.packageName,
                            selected = prefs.enginePackage == engine.packageName,
                            onClick = {
                                onSelectEngine(engine.packageName)
                                ttsController.setEngine(engine.packageName)
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar("Motor cambiado a ${engine.label}")
                                }
                            },
                            testTag = "tts_engine_${engine.packageName}",
                        )
                    }
                }
            }

            // B. Caracteres y Sintaxis a Excluir al Leer + Exportar / Importar JSON
            item {
                TtsSectionCard(title = "B. Caracteres y sintaxis a excluir al leer") {
                    Text(
                        text = "Omite símbolos Markdown o etiquetas tanto en lectura en vivo como al exportar audio.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TtsSupportedLanguages.quickExclusionChips.forEach { chipPattern ->
                            val active = chipPattern in prefs.excludedPatterns
                            FilterChip(
                                selected = active,
                                onClick = { prefsStore.toggleQuickPattern(chipPattern) },
                                label = { Text(chipPattern) },
                                modifier = Modifier.testTag("exclude_chip_$chipPattern"),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = customPatternInput,
                            onValueChange = { customPatternInput = it },
                            label = { Text("Patrón o símbolo personalizado") },
                            placeholder = { Text("Ej. [nota] o ||") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("custom_pattern_input"),
                        )
                        Button(
                            onClick = {
                                if (customPatternInput.isNotBlank()) {
                                    prefsStore.addExcludedPattern(customPatternInput)
                                    customPatternInput = ""
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(52.dp)
                                .testTag("add_custom_pattern_button"),
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Añadir patrón")
                        }
                    }

                    val customOnly = prefs.excludedPatterns.filter {
                        it !in TtsSupportedLanguages.quickExclusionChips
                    }
                    if (customOnly.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            customOnly.forEach { pattern ->
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                    ) {
                                        Text(
                                            text = pattern,
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                        IconButton(
                                            onClick = { prefsStore.removeExcludedPattern(pattern) },
                                            modifier = Modifier.size(32.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Eliminar patrón $pattern",
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = { showExportJsonDialog = true },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("tts_export_config_button"),
                        ) {
                            Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Exportar Config", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = { showImportJsonDialog = true },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("tts_import_config_button"),
                        ) {
                            Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Importar Config", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            // C. Tamaño de Fragmentos de Lectura
            item {
                TtsSectionCard(title = "C. Tamaño de fragmentos de lectura") {
                    Text(
                        text = "Divide párrafos largos por puntuación para mejorar la estabilidad y fluidez entre páginas.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TtsChunkSizeMode.entries.forEach { mode ->
                            EngineRadioCard(
                                title = mode.label,
                                subtitle = mode.rangeDescription,
                                selected = prefs.chunkSizeMode == mode,
                                onClick = { prefsStore.setChunkSizeMode(mode) },
                                testTag = "chunk_mode_${mode.name}",
                            )
                        }
                    }
                }
            }

            // D. Idioma de Síntesis
            item {
                TtsSectionCard(title = "D. Idioma de síntesis") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TtsSupportedLanguages.presets.forEach { lang ->
                            FilterChip(
                                selected = prefs.languageCode.equals(lang.code, ignoreCase = true),
                                onClick = { prefsStore.setLanguageCode(lang.code) },
                                label = { Text(lang.label) },
                                modifier = Modifier.testTag("lang_chip_${lang.code.ifEmpty { "auto" }}"),
                            )
                        }
                    }
                }
            }

            // E. Selector Inteligente de Voz
            item {
                TtsSectionCard(title = "E. Selector inteligente de voz") {
                    OutlinedTextField(
                        value = voiceSearchQuery,
                        onValueChange = { voiceSearchQuery = it },
                        label = { Text("Buscar voz por nombre o código") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (voiceSearchQuery.isNotEmpty()) {
                                IconButton(onClick = { voiceSearchQuery = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Limpiar búsqueda")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("voice_search_input"),
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showFullVoiceList = !showFullVoiceList }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = showFullVoiceList,
                            onCheckedChange = { showFullVoiceList = it },
                            modifier = Modifier.testTag("show_all_voices_checkbox"),
                        )
                        Text(
                            text = "Mostrar listado completo (todos los idiomas y voces [Online])",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }

                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(6.dp))

                    EngineRadioCard(
                        title = "Predeterminada",
                        subtitle = "Selecciona automáticamente la mejor voz disponible para el idioma",
                        selected = prefs.selectedVoiceName.isNullOrBlank(),
                        onClick = { prefsStore.setSelectedVoiceName(null) },
                        testTag = "voice_option_default",
                    )

                    if (filteredVoices.isEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No se encontraron voces locales para este filtro. Activa \"Mostrar listado completo\" para ver todas las disponibles.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Spacer(modifier = Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            filteredVoices.forEach { voice ->
                                EngineRadioCard(
                                    title = voice.label,
                                    subtitle = "${voice.localeTag} · ${voice.name}",
                                    selected = prefs.selectedVoiceName == voice.name,
                                    onClick = { prefsStore.setSelectedVoiceName(voice.name) },
                                    testTag = "voice_option_${voice.name}",
                                )
                            }
                        }
                    }
                }
            }

            // F. Velocidad de Lectura (Speech Rate)
            item {
                TtsSectionCard(title = "F. Velocidad de lectura (${"%.2f".format(prefs.speechRate)}x)") {
                    Slider(
                        value = prefs.speechRate,
                        onValueChange = { raw ->
                            val rounded = ((raw * 100f).roundToInt() / 100f).coerceIn(0.25f, 3.0f)
                            prefsStore.setSpeechRate(rounded)
                        },
                        valueRange = 0.25f..3.0f,
                        steps = 26,
                        modifier = Modifier.testTag("speech_rate_slider"),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { rate ->
                            val selected = kotlin.math.abs(prefs.speechRate - rate) < 0.04f
                            FilterChip(
                                selected = selected,
                                onClick = { prefsStore.setSpeechRate(rate) },
                                label = { Text("${rate}x") },
                            )
                        }
                    }
                }
            }

            // G. Tono de Voz (Pitch)
            item {
                TtsSectionCard(title = "G. Tono de voz (${"%.2f".format(prefs.pitch)}x)") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Slider(
                            value = prefs.pitch,
                            onValueChange = { raw ->
                                val rounded = ((raw * 100f).roundToInt() / 100f).coerceIn(0.5f, 2.0f)
                                prefsStore.setPitch(rounded)
                            },
                            valueRange = 0.5f..2.0f,
                            steps = 14,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pitch_slider"),
                        )
                        IconButton(
                            onClick = { prefsStore.setPitch(1.0f) },
                            modifier = Modifier.testTag("reset_pitch_button"),
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Restablecer tono a 1.0x")
                        }
                    }
                    val pitchPresets = listOf(
                        "Grave (0.75x)" to 0.75f,
                        "Normal (1.0x)" to 1.0f,
                        "Agudo (1.25x)" to 1.25f,
                        "Muy Agudo (1.5x)" to 1.5f,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        pitchPresets.forEach { (label, value) ->
                            val selected = kotlin.math.abs(prefs.pitch - value) < 0.04f
                            FilterChip(
                                selected = selected,
                                onClick = { prefsStore.setPitch(value) },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            }

            // H. Probador de Voz en Tiempo Real
            item {
                TtsSectionCard(title = "H. Probador de voz en tiempo real") {
                    OutlinedTextField(
                        value = testPhrase,
                        onValueChange = { testPhrase = it },
                        label = { Text("Frase de prueba") },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tts_test_phrase_input"),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            if (isSpeaking) {
                                ttsController.stop()
                            } else {
                                ttsController.speakTestPhrase(testPhrase)
                            }
                        },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("tts_test_voice_button"),
                    ) {
                        Icon(
                            imageVector = if (isSpeaking) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = null,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isSpeaking) "Detener Prueba" else "Probar Voz Ahora")
                    }
                }
            }

            // I. Reproducción continua entre Relatos
            item {
                TtsSectionCard(title = "I. Relatos: reproducción continua") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "Pasar al siguiente relato automáticamente",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = if (prefs.continuousRelatosPlayback) {
                                    "Al terminar un relato, leerá el siguiente sin detenerse hasta que pares"
                                } else {
                                    "Se pausará al finalizar el relato actual"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = prefs.continuousRelatosPlayback,
                            onCheckedChange = { prefsStore.setContinuousRelatosPlayback(it) },
                            modifier = Modifier.testTag("tts_continuous_relatos_switch"),
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }

    if (showExportJsonDialog) {
        val jsonText = remember { prefsStore.exportToJson() }
        AlertDialog(
            onDismissRequest = { showExportJsonDialog = false },
            title = { Text("Exportar configuración TTS") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Copia o comparte este JSON para respaldar o restaurar tus motores, voces y reglas de exclusión.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = jsonText,
                        onValueChange = {},
                        readOnly = true,
                        minLines = 5,
                        maxLines = 10,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp),
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/json"
                        putExtra(Intent.EXTRA_TEXT, jsonText)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Compartir config TTS"))
                }) {
                    Text("Compartir")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(jsonText))
                        showExportJsonDialog = false
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("Configuración copiada al portapapeles")
                        }
                    },
                    shape = RoundedCornerShape(50),
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copiar JSON")
                }
            },
        )
    }

    if (showImportJsonDialog) {
        var jsonInput by remember { mutableStateOf("") }
        var importError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showImportJsonDialog = false },
            title = { Text("Importar configuración TTS") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = jsonInput,
                        onValueChange = {
                            jsonInput = it
                            importError = null
                        },
                        label = { Text("Pega aquí el JSON exportado") },
                        minLines = 5,
                        maxLines = 10,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tts_import_json_input"),
                    )
                    if (importError != null) {
                        Text(
                            text = importError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportJsonDialog = false }) {
                    Text("Cancelar")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val res = prefsStore.importFromJson(jsonInput)
                        res.fold(
                            onSuccess = { imported ->
                                onSelectEngine(imported.enginePackage)
                                ttsController.applyPreferences(imported)
                                showImportJsonDialog = false
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar("Configuración TTS importada correctamente")
                                }
                            },
                            onFailure = {
                                importError = "JSON inválido: ${it.localizedMessage ?: "formato incorrecto"}"
                            },
                        )
                    },
                    shape = RoundedCornerShape(50),
                ) {
                    Text("Restaurar")
                }
            },
        )
    }
}

@Composable
private fun TtsSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun EngineRadioCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            },
        ),
        color = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(
                selected = selected,
                onClick = onClick,
            )
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
