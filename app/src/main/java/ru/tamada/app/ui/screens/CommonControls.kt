package ru.tamada.app.ui.screens

import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.tamada.app.speech.Listening
import ru.tamada.app.ui.Dictation

@Composable
internal fun Panel(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

/** A panel that opens on a tap. Closed, it still says in [summary] what is chosen inside. */
@Composable
internal fun Section(
    title: String,
    summary: String? = null,
    initiallyOpen: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    var isOpen by rememberSaveable { mutableStateOf(initiallyOpen) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { isOpen = !isOpen }
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (summary != null) Hint(summary)
            }
            Icon(
                if (isOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (isOpen) "Свернуть" else "Развернуть"
            )
        }
        if (isOpen) {
            Column(
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content
            )
        }
    }
}

@Composable
internal fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
    )
}

@Composable
internal fun ToggleRow(title: String, subtitle: String? = null, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            if (subtitle != null) Hint(subtitle)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Buttons and chips in as many rows as they need. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Chips(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

/** All the options at once, the chosen ones lit. */
@Composable
internal fun <T> Choice(options: List<T>, label: (T) -> String, isSelected: (T) -> Boolean, onSelect: (T) -> Unit) {
    Chips {
        options.forEach { option ->
            FilterChip(selected = isSelected(option), onClick = { onSelect(option) }, label = { Text(label(option)) })
        }
    }
}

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
