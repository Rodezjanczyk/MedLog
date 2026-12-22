package pl.medlog.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import android.content.Context
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.medlog.data.core.EditDiff
import pl.medlog.data.model.Category
import pl.medlog.data.model.DislodgeTime
import pl.medlog.data.model.EventType
import pl.medlog.data.model.PhotoKind
import pl.medlog.data.model.Placement
import pl.medlog.data.model.TimelineEntry
import pl.medlog.data.settings.MedlogSettings
import pl.medlog.report.WarrantyClaim
import pl.medlog.report.WarrantyPdf
import pl.medlog.report.WarrantyReport
import pl.medlog.scan.PhotoStore
import pl.medlog.ui.common.DateTimeField
import pl.medlog.ui.common.LabeledValue
import pl.medlog.ui.common.PhotoRow
import pl.medlog.ui.common.SectionCard
import pl.medlog.ui.common.SensorFellOffDialog
import pl.medlog.ui.common.rememberNow
import pl.medlog.ui.rememberContainer
import pl.medlog.ui.format.countdownLabel
import pl.medlog.ui.format.formatDateTime
import pl.medlog.ui.format.plLabel
import pl.medlog.ui.format.wearLabel
import pl.medlog.ui.medlogViewModel
import java.time.Instant

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlacementDetailScreen(
    placementId: String,
    onEdit: (String) -> Unit,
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
    var pendingKind by rememberSaveable { mutableStateOf(PhotoKind.OTHER.key) }
    val scope = rememberCoroutineScope()
    val pickPhoto = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val kind = PhotoKind.fromKey(pendingKind)
        scope.launch {
            savePickedPhoto(context, uri, photoStore)?.let { vm.addPhotos(listOf(it), kind) }
        }
    }
    val warrantyPdf = remember { WarrantyPdf(context.applicationContext, photoStore) }
    var exporting by remember { mutableStateOf(false) }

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
            if (p.category != Category.RESERVOIR) LabeledValue("Miejsce", p.site.plLabel)
            LabeledValue("Założono", p.appliedAt.formatDateTime())
            p.removedAt?.let { LabeledValue("Zdjęto", it.formatDateTime()) }
            LabeledValue("Czas noszenia", wearLabel(p.wearTime(now), p.wearHours))
            LabeledValue("REF", p.refNumber)
            LabeledValue("LOT", p.lot)
            LabeledValue("SN", p.serialNumber)
            LabeledValue("Ważność", p.expiryDate)
            p.note?.let { LabeledValue("Notatka", it) }
            p.barcodeRaw?.let { LabeledValue("Kod kreskowy", it) }
            OutlinedButton(onClick = { onEdit(p.id) }, modifier = Modifier.fillMaxWidth()) { Text("Popraw dane") }
        }

        SectionCard("Zdjęcia") {
            if (p.photoHashes.isEmpty()) {
                Text("Brak zdjęć.", style = MaterialTheme.typography.bodySmall)
            } else {
                PhotoRow(p.photoHashes, photoStore)
            }
            Text("Dodaj zdjęcie:", style = MaterialTheme.typography.bodySmall)
            PhotoKindButtons { kind ->
                pendingKind = kind.key
                pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        }

        SectionCard("Działania") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (p.isActive) {
                    OutlinedButton(onClick = { dialog = DetailDialog.RemoveScheduled }) { Text("Zdjęto planowo") }
                    OutlinedButton(onClick = { dialog = DetailDialog.Failure }) { Text("Zgłoś awarię") }
                    OutlinedButton(onClick = { dialog = DetailDialog.Dislodged }) { Text("Wypadło") }
                    OutlinedButton(onClick = { dialog = DetailDialog.Reaction }) { Text("Odczyn") }
                } else if (p.category == Category.CGM_SENSOR && p.outcome == pl.medlog.data.model.Outcome.SCHEDULED) {
                    // Closed by "Wymień na nowe" but it actually failed: still allow the warranty path.
                    OutlinedButton(onClick = { dialog = DetailDialog.Failure }) { Text("Zgłoś awarię") }
                    OutlinedButton(onClick = { dialog = DetailDialog.Dislodged }) { Text("Wypadło") }
                }
                OutlinedButton(onClick = { dialog = DetailDialog.Note }) { Text("Dodaj notatkę") }
            }
            // Warranty report: always for sensors; for sets/reservoirs only if turned on in "Mój sprzęt".
            if (p.category == Category.CGM_SENSOR || settings.setWarranty) {
            Button(
                onClick = {
                    exporting = true
                    scope.launch {
                        runCatching {
                            val photos = vm.reportPhotos()
                            val claim = WarrantyClaim.build(p, timeline, settings, photos, Instant.now())
                            withContext(Dispatchers.IO) { warrantyPdf.export(claim) }
                        }.onSuccess {
                            warrantyPdf.share(it, "Reklamacja: ${p.model}" + (p.lot?.let { lot -> ", LOT $lot" } ?: ""))
                        }.onFailure {
                            Toast.makeText(context, "Nie udało się utworzyć PDF: ${it.message}", Toast.LENGTH_LONG).show()
                        }
                        exporting = false
                    }
                },
                enabled = !exporting,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (exporting) "Tworzę PDF…" else "Log reklamacyjny — PDF ze zdjęciami") }
            OutlinedButton(
                onClick = {
                    val text = WarrantyReport.buildText(p, timeline, settings)
                    WarrantyReport.share(context, text, "Reklamacja: ${p.model}")
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Log jako tekst (do wklejenia w e-mail)") }
            }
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
        DetailDialog.Dislodged -> if (p.category == Category.CGM_SENSOR) SensorFellOffDialog(
            appliedAt = p.appliedAt,
            onDismiss = { dialog = null },
            onConfirm = { at, note -> vm.reportDislodged(at, note); dialog = null },
            // Already closed as a planned change: start from that time, the user corrects it.
            initial = p.removedAt?.let { DislodgeTime.Exact(it) } ?: DislodgeTime.MinutesAgo(0),
        ) else WhenNoteDialog(
            title = "Wypadło / odkleiło się",
            confirm = "Zapisz",
            onDismiss = { dialog = null },
            onConfirm = { at, note -> vm.reportDislodged(at, note); dialog = null },
            initialAt = p.removedAt ?: Instant.now(),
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
            onConfirm = { at, symptom, deviceMsg, note, photos ->
                vm.reportFailure(at, symptom, deviceMsg, note, photos); dialog = null
            },
            initialAt = p.removedAt ?: Instant.now(),
        )
        null -> Unit
    }
}

private enum class DetailDialog { RemoveScheduled, Failure, Dislodged, Reaction, Note }

private val PhotoKind.buttonLabel: String
    get() = when (this) {
        PhotoKind.BOX -> "Pudełko"
        PhotoKind.ERROR_SCREEN -> "Ekran błędu"
        PhotoKind.SITE -> "Miejsce wkłucia"
        PhotoKind.OTHER -> "Inne"
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhotoKindButtons(onPick: (PhotoKind) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PhotoKind.entries.forEach { kind ->
            OutlinedButton(onClick = { onPick(kind) }) { Text("+ ${kind.buttonLabel}") }
        }
    }
}

/** Copies a picked image into the content-addressed store (downscaled); returns its hash. */
private suspend fun savePickedPhoto(context: Context, uri: Uri?, photoStore: PhotoStore): String? {
    if (uri == null) return null
    return withContext(Dispatchers.IO) {
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            bytes?.let { photoStore.save(it) }
        }.getOrNull()
    }
}

@Composable
private fun TimelineRow(entry: TimelineEntry) {
    val label = when (entry.type) {
        EventType.PLACEMENT_APPLIED -> "Założono"
        EventType.PLACEMENT_REMOVED -> "Zdjęto planowo"
        EventType.PLACEMENT_FAILED -> "Awaria"
        EventType.PLACEMENT_DISLODGED -> "Wypadło"
        EventType.PLACEMENT_SITE_REACTION -> "Odczyn"
        EventType.PLACEMENT_NOTE -> "Notatka"
        EventType.PLACEMENT_EDITED -> "Poprawiono dane"
        EventType.PLACEMENT_PHOTO_ADDED -> "Zdjęcie"
        EventType.PROFILE_UPSERTED -> "Profil"
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text("${entry.at.formatDateTime()} — $label", style = MaterialTheme.typography.bodyMedium)
        val notes = when (entry.type) {
            EventType.PLACEMENT_PHOTO_ADDED -> listOf(PhotoKind.fromKey(entry.note).plLabel)
            EventType.PLACEMENT_EDITED -> EditDiff.decode(entry.note).map { it.plLabel() }
            else -> listOfNotNull(entry.note)
        }
        (listOfNotNull(entry.symptom, entry.deviceMessage) + notes).forEach {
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
    initialAt: Instant = Instant.now(),
) {
    var at by remember { mutableStateOf(initialAt) }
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
    onConfirm: (Instant, String?, String?, String?, List<Pair<String, PhotoKind>>) -> Unit,
    initialAt: Instant = Instant.now(),
) {
    var at by remember { mutableStateOf(initialAt) }
    var symptom by remember { mutableStateOf("") }
    var deviceMsg by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val context = LocalContext.current
    val photoStore = rememberContainer().photoStore
    var photos by remember { mutableStateOf(listOf<Pair<String, PhotoKind>>()) }
    var pendingKind by rememberSaveable { mutableStateOf(PhotoKind.ERROR_SCREEN.key) }
    val scope = rememberCoroutineScope()
    val pickPhoto = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val kind = PhotoKind.fromKey(pendingKind)
        scope.launch {
            savePickedPhoto(context, uri, photoStore)?.let { hash ->
                if (photos.none { it.first == hash }) photos = photos + (hash to kind)
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Zgłoś awarię") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DateTimeField("Kiedy", at, { at = it })
                OutlinedTextField(symptom, { symptom = it }, label = { Text("Objaw") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(deviceMsg, { deviceMsg = it }, label = { Text("Komunikat urządzenia") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it }, label = { Text("Uwagi") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                Text(
                    if (photos.isEmpty()) "Zdjęcia (np. ekran błędu pompy, miejsce wkłucia):"
                    else "Zdjęcia: " + photos.joinToString { it.second.buttonLabel.lowercase() },
                    style = MaterialTheme.typography.bodySmall,
                )
                PhotoRow(photos.map { it.first }, photoStore)
                PhotoKindButtons { kind ->
                    pendingKind = kind.key
                    pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onConfirm(at, symptom.ifBlank { null }, deviceMsg.ifBlank { null }, note.ifBlank { null }, photos)
            }) { Text("Zapisz awarię") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}
