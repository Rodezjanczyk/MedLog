package pl.medlog.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.medlog.data.model.EventType
import pl.medlog.data.model.Placement
import pl.medlog.data.model.TimelineEntry
import pl.medlog.data.settings.MedlogSettings
import pl.medlog.report.WarrantyReport
import pl.medlog.ui.common.DateTimeField
import pl.medlog.ui.common.LabeledValue
import pl.medlog.ui.common.PhotoRow
import pl.medlog.ui.common.SectionCard
import pl.medlog.ui.common.rememberNow
import pl.medlog.ui.rememberContainer
import pl.medlog.ui.format.countdownLabel
import pl.medlog.ui.format.formatDateTime
import pl.medlog.ui.format.wearLabel
import pl.medlog.ui.medlogViewModel
import java.time.Instant

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlacementDetailScreen(
    placementId: String,
    modifier: Modifier = Modifier,
) {
    val vm: PlacementDetailViewModel = medlogViewModel(placementId)
    val placement by vm.placement.collectAsStateWithLifecycle()
    val timeline by vm.timeline.collectAsStateWithLifecycle()
    val now by rememberNow()
    val context = LocalContext.current
    val settings by rememberContainer().settingsStore.settings
        .collectAsStateWithLifecycle(MedlogSettings())

    val p = placement ?: run {
        Text("Wpis nie istnieje.", Modifier.padding(16.dp))
        return
    }

    var dialog by remember { mutableStateOf<DetailDialog?>(null) }
    val photoStore = rememberContainer().photoStore
    val pickPhoto = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null) vm.addPhotos(listOf(photoStore.save(bytes)), kind = "attachment")
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SectionCard(p.model.ifBlank { p.category.plLabel }) {
            if (p.isActive) {
                Text(countdownLabel(p.timeLeft(now)), style = MaterialTheme.typography.titleMedium)
            } else {
                Text(
                    p.outcome?.plLabel ?: "Zdjęte",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            LabeledValue("Kategoria", p.category.plLabel)
            LabeledValue("Miejsce", p.site.plLabel)
            LabeledValue("Założono", p.appliedAt.formatDateTime())
            p.removedAt?.let { LabeledValue("Zdjęto", it.formatDateTime()) }
            LabeledValue("Czas noszenia", wearLabel(p.wearTime(now), p.wearHours))
            LabeledValue("REF", p.refNumber)
            LabeledValue("LOT", p.lot)
            LabeledValue("SN", p.serialNumber)
            LabeledValue("Ważność", p.expiryDate)
            p.note?.let { LabeledValue("Notatka", it) }
            p.barcodeRaw?.let { LabeledValue("Kod kreskowy", it) }
        }

        SectionCard("Zdjęcia") {
            if (p.photoHashes.isEmpty()) {
                Text("Brak zdjęć.", style = MaterialTheme.typography.bodySmall)
            } else {
                PhotoRow(p.photoHashes, photoStore)
            }
            OutlinedButton(
                onClick = {
                    pickPhoto.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Dodaj zdjęcie (np. ekran błędu)") }
        }

        SectionCard("Działania") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (p.isActive) {
                    OutlinedButton(onClick = { dialog = DetailDialog.RemoveScheduled }) { Text("Zdjęto planowo") }
                    OutlinedButton(onClick = { dialog = DetailDialog.Failure }) { Text("Zgłoś awarię") }
                    OutlinedButton(onClick = { dialog = DetailDialog.Dislodged }) { Text("Wypadło") }
                    OutlinedButton(onClick = { dialog = DetailDialog.Reaction }) { Text("Odczyn") }
                }
                OutlinedButton(onClick = { dialog = DetailDialog.Note }) { Text("Dodaj notatkę") }
            }
            Button(
                onClick = {
                    val text = WarrantyReport.buildText(p, timeline, settings)
                    WarrantyReport.share(context, text, "Reklamacja: ${p.model}")
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Generuj log reklamacyjny") }
        }

        SectionCard("Historia") {
            if (timeline.isEmpty()) {
                Text("Brak zdarzeń.")
            } else {
                timeline.sortedByDescending { it.at }.forEach { TimelineRow(it) }
            }
        }
    }

    when (dialog) {
        DetailDialog.RemoveScheduled -> WhenNoteDialog(
            title = "Zdjęto planowo",
            confirm = "Zapisz",
            onDismiss = { dialog = null },
            onConfirm = { at, note -> vm.removeScheduled(at, note); dialog = null },
        )
        DetailDialog.Dislodged -> WhenNoteDialog(
            title = "Wypadło / odkleiło się",
            confirm = "Zapisz",
            onDismiss = { dialog = null },
            onConfirm = { at, note -> vm.reportDislodged(at, note); dialog = null },
        )
        DetailDialog.Reaction -> WhenNoteDialog(
            title = "Odczyn w miejscu wkłucia",
            confirm = "Zapisz",
            extraLabel = "Nasilenie (np. zaczerwienienie, naciek)",
            onDismiss = { dialog = null },
            onConfirm = { at, note -> vm.reportSiteReaction(at, note, null); dialog = null },
        )
        DetailDialog.Note -> NoteOnlyDialog(
            onDismiss = { dialog = null },
            onConfirm = { text -> if (text.isNotBlank()) vm.addNote(text); dialog = null },
        )
        DetailDialog.Failure -> FailureDialog(
            onDismiss = { dialog = null },
            onConfirm = { at, symptom, deviceMsg, note ->
                vm.reportFailure(at, symptom, deviceMsg, note); dialog = null
            },
        )
        null -> Unit
    }
}

private enum class DetailDialog { RemoveScheduled, Failure, Dislodged, Reaction, Note }

@Composable
private fun TimelineRow(entry: TimelineEntry) {
    val label = when (entry.type) {
        EventType.PLACEMENT_APPLIED -> "Założono"
        EventType.PLACEMENT_REMOVED -> "Zdjęto planowo"
        EventType.PLACEMENT_FAILED -> "Awaria"
        EventType.PLACEMENT_DISLODGED -> "Wypadło"
        EventType.PLACEMENT_SITE_REACTION -> "Odczyn"
        EventType.PLACEMENT_NOTE -> "Notatka"
        EventType.PLACEMENT_EDITED -> "Zmiana danych"
        EventType.PLACEMENT_PHOTO_ADDED -> "Zdjęcie"
        EventType.PROFILE_UPSERTED -> "Profil"
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text("${entry.at.formatDateTime()} — $label", style = MaterialTheme.typography.bodyMedium)
        listOfNotNull(entry.symptom, entry.deviceMessage, entry.note).forEach {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun WhenNoteDialog(
    title: String,
    confirm: String,
    extraLabel: String? = null,
    onDismiss: () -> Unit,
    onConfirm: (Instant, String?) -> Unit,
) {
    var at by remember { mutableStateOf(Instant.now()) }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DateTimeField("Kiedy", at, { at = it })
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(extraLabel ?: "Notatka (opcjonalnie)") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(at, note.ifBlank { null }) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

@Composable
private fun NoteOnlyDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dodaj notatkę") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }) { Text("Zapisz") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

@Composable
private fun FailureDialog(
    onDismiss: () -> Unit,
    onConfirm: (Instant, String?, String?, String?) -> Unit,
) {
    var at by remember { mutableStateOf(Instant.now()) }
    var symptom by remember { mutableStateOf("") }
    var deviceMsg by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Zgłoś awarię") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DateTimeField("Kiedy", at, { at = it })
                OutlinedTextField(symptom, { symptom = it }, label = { Text("Objaw") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(deviceMsg, { deviceMsg = it }, label = { Text("Komunikat urządzenia") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it }, label = { Text("Uwagi") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onConfirm(at, symptom.ifBlank { null }, deviceMsg.ifBlank { null }, note.ifBlank { null })
            }) { Text("Zapisz awarię") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}
