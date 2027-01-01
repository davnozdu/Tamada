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

/**
 * The phone's own dictation dialog.
 * @return a function that opens it for a language ("ru-RU") with a hint for the speaker
 */
@Composable
internal fun rememberDictation(onText: (String) -> Unit): (languageTag: String, hint: String) -> Unit {
    val context = LocalContext.current
    val currentOnText by rememberUpdatedState(onText)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { currentOnText(it) }
    }
    return { languageTag, hint ->
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PROMPT, hint)
        }
        runCatching { launcher.launch(intent) }.onFailure {
            Toast.makeText(
                context,
                "На телефоне нет голосового ввода: установите приложение Google или другой сервис распознавания речи",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
