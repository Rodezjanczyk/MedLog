package pl.medlog.ui.settings

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.material3.Button
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.medlog.reminders.Notifications
import pl.medlog.ui.common.NotificationsOffBanner
import pl.medlog.ui.common.SectionCard
import pl.medlog.ui.medlogViewModel

@Composable
fun SettingsScreen(onOpenSetup: () -> Unit, modifier: Modifier = Modifier) {
    val vm: SettingsViewModel = medlogViewModel()
    val s by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        EquipmentCard(s, onOpenSetup)

        SectionCard("Dane do reklamacji") {
            var editing by rememberSaveable { mutableStateOf(false) }
            var name by rememberSaveable { mutableStateOf("") }
            var model by rememberSaveable { mutableStateOf("") }
            var serial by rememberSaveable { mutableStateOf("") }
            if (editing) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Imię i nazwisko") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = model, onValueChange = { model = it },
                    label = { Text("Model pompy") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = serial, onValueChange = { serial = it },
                    label = { Text("Numer seryjny pompy") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { editing = false }, modifier = Modifier.weight(1f)) { Text("Anuluj") }
                    Button(
                        onClick = { vm.saveClaimData(name, model, serial); editing = false },
                        modifier = Modifier.weight(1f),
                    ) { Text("Zapisz") }
                }
            } else {
                ClaimRow("Imię i nazwisko", s.patientName)
                ClaimRow("Model pompy", s.pumpModel)
                ClaimRow("Numer seryjny pompy", s.pumpSerial)
                val empty = s.patientName.isBlank() && s.pumpSerial.isBlank()
                OutlinedButton(
                    onClick = {
                        name = s.patientName; model = s.pumpModel; serial = s.pumpSerial
                        editing = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (empty) "Wpisz dane" else "Edytuj") }
            }
        }

        SectionCard("Przypomnienia") {
            NotificationsOffBanner()
            HourStepper("Godziny ciszy — od", s.quietStartHour, vm::setQuietStart)
            HourStepper("Godziny ciszy — do", s.quietEndHour, vm::setQuietEnd)
            Text(
                "Powiadomienia z okresu ciszy przesuwają się na godzinę zakończenia. " +
                    "Po terminie wymiany przypominam co 24 h, aż zapiszesz wymianę.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val alarmMgr = context.getSystemService(AlarmManager::class.java)
            // Re-read on resume: the user grants it in system settings and comes back.
            var exactDenied by remember { mutableStateOf(false) }
            androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
                exactDenied = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmMgr.canScheduleExactAlarms()
                onPauseOrDispose { }
            }
            if (exactDenied) {
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                                    .setData(android.net.Uri.parse("package:${context.packageName}")),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Zezwól na dokładne alarmy") }
            }
            OutlinedButton(
                onClick = { Notifications.show(context, 1, "Test powiadomienia", "Tak wygląda przypomnienie o wymianie.") },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Wyślij testowe powiadomienie") }
            BatteryHelpRow()
        }

        BackupSection()

        AboutCard()
    }
}

@Composable
private fun ClaimRow(label: String, value: String) {
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value.ifBlank { "—" }, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun HourStepper(label: String, value: Int, onChange: (Int) -> Unit) =
    pl.medlog.ui.common.StepperField(
        label = label,
        valueText = "%02d:00".format(value),
        onDec = { onChange((value - 1 + 24) % 24) },
        onInc = { onChange((value + 1) % 24) },
    )
