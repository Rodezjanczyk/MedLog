package pl.medlog.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.medlog.ui.common.SectionCard
import pl.medlog.ui.medlogViewModel
import java.util.Locale

private const val MIN_PASSWORD = 8

/** Settings → "Kopia zapasowa": export / import of the encrypted `.medlog` file. */
@Composable
fun BackupSection() {
    val vm: BackupViewModel = medlogViewModel()
    val ui by vm.ui.collectAsStateWithLifecycle()

    val createFile = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri -> vm.exportTargetChosen(uri) }
    // The .medlog extension has no MIME type, so any file can be picked; the format check rejects others.
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        vm.importSourceChosen(uri)
    }

    val pick = ui as? BackupViewModel.Ui.PickExportFile
    LaunchedEffect(pick) {
        pick?.let {
            createFile.launch(it.fileName)
            vm.exportPickerOpened()
        }
    }

    SectionCard("Kopia zapasowa") {
        Text(
            "Plik .medlog zaszyfrowany Twoim hasłem: wszystkie wpisy, zdjęcia, ustawienia i zapamiętane " +
                "kody pudełek. Służy do przeniesienia danych na inny telefon albo jako zabezpieczenie.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = vm::startExport, modifier = Modifier.fillMaxWidth()) { Text("Eksportuj kopię…") }
        OutlinedButton(onClick = { openFile.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
            Text("Importuj kopię…")
        }
        Text(
            "Import tylko dokłada brakujące wpisy i zdjęcia — niczego nie usuwa ani nie nadpisuje.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    when (val s = ui) {
        BackupViewModel.Ui.AskExportPassword -> ExportPasswordDialog(onDismiss = vm::dismiss, onConfirm = vm::exportPasswordChosen)
        is BackupViewModel.Ui.AskImportPassword -> ImportPasswordDialog(
            error = s.error,
            onDismiss = vm::dismiss,
            onConfirm = { vm.importPasswordEntered(s.source, it) },
        )
        is BackupViewModel.Ui.Working -> AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator()
                    Text(s.text)
                }
            },
        )
        is BackupViewModel.Ui.ExportDone -> InfoDialog(
            title = "Kopia zapisana",
            text = "Wpisy: ${s.summary.events}\nZdjęcia: ${s.summary.photos}\nRozmiar: ${megabytes(s.summary.bytes)}\n\n" +
                "Plik możesz przenieść np. przez Quick Share. Bez hasła nie da się go otworzyć.",
            onDismiss = vm::dismiss,
        )
        is BackupViewModel.Ui.Preview -> ImportPreviewDialog(s.prepared, onDismiss = vm::dismiss, onConfirm = vm::confirmImport)
        is BackupViewModel.Ui.ImportDone -> InfoDialog(
            title = "Import zakończony",
            text = buildString {
                appendLine("Dodane wpisy: ${s.summary.events}")
                appendLine("Dodane zdjęcia: ${s.summary.photos}")
                appendLine("Ustawienia: ${if (s.summary.settingsApplied) "przyjęte z kopii" else "bez zmian"}")
                append("Nowe kody pudełek: ${s.summary.gtinLinks}")
            },
            onDismiss = vm::dismiss,
        )
        is BackupViewModel.Ui.Failed -> InfoDialog(title = "Nie udało się", text = s.text, onDismiss = vm::dismiss)
        BackupViewModel.Ui.Idle, is BackupViewModel.Ui.PickExportFile -> Unit
    }
}

@Composable
private fun ExportPasswordDialog(onDismiss: () -> Unit, onConfirm: (CharArray) -> Unit) {
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    val tooShort = password.length < MIN_PASSWORD
    val mismatch = repeat.isNotEmpty() && repeat != password
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hasło do kopii") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PasswordField("Hasło (min. $MIN_PASSWORD znaków)", password, visible, { password = it }, { visible = !visible })
                PasswordField("Powtórz hasło", repeat, visible, { repeat = it }, null, error = if (mismatch) "Hasła się różnią" else null)
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                ) {
                    Text(
                        "Hasła nie da się odzyskać. Bez niego kopii nie otworzysz — zapisz je w menedżerze haseł.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !tooShort && repeat == password,
                onClick = { onConfirm(password.toCharArray()) },
            ) { Text("Wybierz miejsce i zapisz") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

@Composable
private fun ImportPasswordDialog(error: String?, onDismiss: () -> Unit, onConfirm: (CharArray) -> Unit) {
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hasło do kopii") },
        text = { PasswordField("Hasło", password, visible, { password = it }, { visible = !visible }, error = error) },
        confirmButton = {
            TextButton(enabled = password.isNotEmpty(), onClick = { onConfirm(password.toCharArray()) }) { Text("Odszyfruj") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

@Composable
private fun ImportPreviewDialog(
    p: pl.medlog.sync.backup.BackupManager.PreparedImport,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val c = p.read.contents
    val plan = p.plan
    val created = java.time.Instant.ofEpochMilli(c.createdAt).atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.forLanguageTag("pl-PL")))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Co się zmieni") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Kopia z $created", style = MaterialTheme.typography.bodySmall)
                Text("Wpisy: +${plan.newEvents.size} (w kopii ${c.events.size}, już są ${plan.knownEvents})")
                Text("Zdjęcia: +${plan.missingPhotos.size} (w kopii ${c.photoHashes.size})")
                Text(
                    "Ustawienia: " + when {
                        c.settings == null -> "brak w kopii"
                        plan.settingsToApply != null -> "kopia nowsza — zostaną przyjęte"
                        else -> "na urządzeniu nowsze — bez zmian"
                    },
                )
                Text("Kody pudełek: +${plan.gtinLinksToAdd.size}")
                Text(
                    "Import tylko dokłada — niczego nie usuwa ani nie nadpisuje. Ponowny import tego samego pliku nic nie zmieni.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(if (plan.isEmpty) "OK" else "Importuj ${plan.newEvents.size} wpisów i ${plan.missingPhotos.size} zdjęć")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

@Composable
private fun PasswordField(
    label: String,
    value: String,
    visible: Boolean,
    onChange: (String) -> Unit,
    onToggle: (() -> Unit)?,
    error: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = if (error != null) { { Text(error) } } else null,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = if (onToggle != null) {
            { TextButton(onClick = onToggle) { Text(if (visible) "Ukryj" else "Pokaż") } }
        } else null,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun InfoDialog(title: String, text: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}

private fun megabytes(bytes: Long) = String.format(Locale.forLanguageTag("pl-PL"), "%.1f MB", bytes / 1_048_576.0)
