package ru.tamada.app.ui.screens

import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import ru.tamada.app.speech.OnDeviceSpeech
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

/** Starts Tamada's own recognizer; false when its model is not on the phone. */
typealias OnDeviceListener = (languageTag: String, hint: String, long: Boolean, onText: (String) -> Unit) -> Boolean

/** What Tamada's own recognizer is doing; it finishes by itself after a pause. */
@Composable
internal fun DictationDialog(dictation: Dictation, onFinish: () -> Unit, onCancel: () -> Unit) {
    val listening = dictation.phase == OnDeviceSpeech.Phase.LISTENING
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(if (listening) "🎙 Слушаю…" else "✍️ Распознаю…") },
        text = { Text(dictation.hint) },
        confirmButton = { if (listening) Button(onClick = onFinish) { Text("Готово") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Отмена") } }
    )
}

/**
 * Dictation by Tamada's own recognizer or, without its model, by the phone's dialog.
 * @param long a story with pauses for thought instead of a short answer
 * @return a function that opens it for a language ("ru-RU") with a hint for the speaker
 */
@Composable
internal fun rememberDictation(
    onDevice: OnDeviceListener,
    long: Boolean = false,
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
        if (onDevice(languageTag, hint, long) { currentOnText(it) }) return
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
