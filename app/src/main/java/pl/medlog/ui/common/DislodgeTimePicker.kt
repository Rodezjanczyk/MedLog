package pl.medlog.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import pl.medlog.data.model.DislodgeTime
import pl.medlog.ui.format.formatDateTime
import java.time.Instant

/**
 * "When did it fall off": quick buttons, minutes ago, exact date and time. All three edit [value].
 * With [replacedAt] set (replacement form) the first button means "when the new one was applied".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DislodgeTimePicker(
    value: DislodgeTime,
    onChange: (DislodgeTime) -> Unit,
    appliedAt: Instant,
    now: Instant,
    replacedAt: Instant? = null,
) {
    val resolved = value.resolve(now, appliedAt, replacedAt)

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (replacedAt != null) {
                FilterChip(
                    selected = value == DislodgeTime.WithReplacement,
                    onClick = { onChange(DislodgeTime.WithReplacement) },
                    label = { Text("Przy założeniu nowego") },
                )
            }
            DislodgeTime.quickMinutes.filter { replacedAt == null || it > 0 }.forEach { minutes ->
                val option = DislodgeTime.MinutesAgo(minutes)
                FilterChip(
                    selected = value == option,
                    onClick = { onChange(option) },
                    label = { Text(DislodgeTime.quickLabel(minutes)) },
                )
            }
        }
        OutlinedTextField(
            value = (value as? DislodgeTime.MinutesAgo)?.minutes?.toString().orEmpty(),
            onValueChange = { onChange(DislodgeTime.parseMinutes(it)) },
            label = { Text("Ile minut temu") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        DateTimeField("Kiedy", resolved.at ?: now, { onChange(DislodgeTime.Exact(it)) })
        resolved.at?.let { Text("Wypadł: ${it.formatDateTime()}", style = MaterialTheme.typography.titleMedium) }
        resolved.problem?.let {
            Text(it.plLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
    }
}

/** The one "sensor fell off" dialog, used on Today and on the details screen. */
@Composable
fun SensorFellOffDialog(
    appliedAt: Instant,
    onDismiss: () -> Unit,
    onConfirm: (Instant, String?) -> Unit,
    initial: DislodgeTime = DislodgeTime.MinutesAgo(0),
) {
    var time by remember { mutableStateOf(initial) }
    var note by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    val now by rememberNow(everyMillis = 1_000)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Wypadł sensor") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DislodgeTimePicker(time, { time = it }, appliedAt, now)
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Notatka (opcjonalnie)") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saved && time.resolve(now, appliedAt).problem == null,
                onClick = {
                    // "X minutes ago" counts from this tap, not from opening the dialog.
                    val result = time.resolve(Instant.now(), appliedAt)
                    val at = result.at
                    if (!saved && at != null && result.problem == null) {
                        saved = true // a double tap must not log the event twice
                        onConfirm(at, note.ifBlank { null })
                    }
                },
            ) { Text("Zapisz") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}
