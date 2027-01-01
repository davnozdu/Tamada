package ru.tamada.app.ui.screens

import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.tamada.app.speech.Listening
import ru.tamada.app.ui.Dictation

/** A delete icon that asks first: there is no undo behind it. */
@Composable
internal fun DeleteButton(question: String, explanation: String, onConfirmed: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    IconButton(onClick = { asking = true }) {
        Icon(Icons.Default.Delete, contentDescription = "Удалить")
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(question) },
            text = { Text(explanation) },
            confirmButton = {
                Button(onClick = {
                    asking = false
                    onConfirmed()
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { asking = false }) { Text("Отмена") } }
        )
    }
}

/** Starts Tamada's own recognizer; false when the phone has no model for the language. */
typealias OnDeviceListener = (languageTag: String, hint: String, manner: Listening, onText: (String) -> Unit) -> Boolean

/** Shows what Tamada's own recognizer hears; it finishes by itself after a pause. */
@Composable
internal fun DictationDialog(dictation: Dictation, onFinish: () -> Unit, onCancel: () -> Unit) {
    var secondsLeft by remember { mutableStateOf(dictation.seconds) }
    LaunchedEffect(Unit) {
        while ((secondsLeft ?: 0) > 0) {
            delay(1_000)
            secondsLeft = secondsLeft?.minus(1)
        }
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(if (secondsLeft == null) "🎙 Слушаю…" else "🎙 Слушаю… $secondsLeft с") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                dictation.progress?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
                Text(dictation.heard.ifEmpty { dictation.hint })
            }
        },
        confirmButton = { Button(onClick = onFinish) { Text("Готово") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Отмена") } }
    )
}

/**
 * Dictation by Tamada's own recognizer or, without a model for the language, by the phone's dialog.
 * @return a function that opens it for a language ("ru-RU") with a hint for the speaker
 */
@Composable
internal fun rememberDictation(
    onDevice: OnDeviceListener,
    manner: (languageTag: String) -> Listening = { Listening() },
    onText: (String) -> Unit
): (languageTag: String, hint: String) -> Unit {
    val context = LocalContext.current
    val currentOnText by rememberUpdatedState(onText)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { currentOnText(it) }
    }
    return fun(languageTag: String, hint: String) {
        if (onDevice(languageTag, hint, manner(languageTag)) { currentOnText(it) }) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PROMPT, hint)
        }
        runCatching { launcher.launch(intent) }.onFailure {
            Toast.makeText(
                context,
                "На телефоне нет голосового ввода: скачайте распознавание речи в ⚙️ Настройках Тамады или установите приложение Google",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
