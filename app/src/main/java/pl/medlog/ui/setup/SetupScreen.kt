package pl.medlog.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.medlog.data.model.Category
import pl.medlog.data.model.Sites
import pl.medlog.data.seed.SeedProfiles
import pl.medlog.ui.common.CheckRow
import pl.medlog.ui.common.SectionCard
import pl.medlog.ui.common.SwitchRow
import pl.medlog.ui.medlogViewModel
import pl.medlog.ui.setup.SetupViewModel.Step

/** Shown on first run and from Settings → "Mój sprzęt". */
@Composable
fun SetupScreen(firstRun: Boolean, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val vm: SetupViewModel = medlogViewModel(firstRun.toString())
    val st by vm.state.collectAsStateWithLifecycle()
    if (!st.loaded) return
    val d = st.draft

    Column(modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val stepNo = if (st.firstRun) st.step.ordinal + 1 else st.step.ordinal
            val steps = if (st.firstRun) 4 else 3
            Text(
                "Krok $stepNo z $steps",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when (st.step) {
                Step.WELCOME -> {
                    Heading("Witaj w MedLog")
                    Text(
                        "Dziennik wymian sprzętu do pompy MiniMed 780G: wkłucia, sensory i (opcjonalnie) zbiorniki. " +
                            "Przypomina o wymianie wkłucia i pomaga zebrać dane do reklamacji.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    SectionCard("Ważne") {
                        Text(Disclaimer.TEXT, style = MaterialTheme.typography.bodyMedium)
                    }
                    CheckRow(
                        label = "Rozumiem i korzystam na własną odpowiedzialność",
                        checked = st.accepted,
                        onChange = vm::accept,
                    )
                }
                Step.SENSORS -> {
                    Heading("Jakich sensorów używasz?")
                    SectionCard {
                        SeedProfiles.of(Category.CGM_SENSOR).forEach { p ->
                            CheckRow(
                                label = p.model,
                                supporting = "nosi się ${wear(p.wearHours)}",
                                checked = p.id in d.sensorProfileIds,
                                onChange = { vm.toggleSensor(p.id) },
                            )
                        }
                    }
                    SectionCard {
                        SwitchRow(
                            label = "Przypominaj o wymianie sensora",
                            supporting = "Zwykle niepotrzebne — o końcu sensora informuje pompa.",
                            checked = d.sensorReminders,
                            onChange = vm::setSensorReminders,
                        )
                    }
                    if (d.sensorProfileIds.isEmpty()) Hint("Zaznacz co najmniej jeden sensor.")
                }
                Step.SETS -> {
                    Heading("Jakich wkłuć używasz?")
                    SectionCard {
                        SeedProfiles.of(Category.INFUSION_SET).forEach { p ->
                            CheckRow(
                                label = p.model,
                                supporting = "nosi się ${wear(p.wearHours)}",
                                checked = p.id in d.setProfileIds,
                                onChange = { vm.toggleSet(p.id) },
                            )
                        }
                    }
                    SectionCard {
                        SwitchRow(
                            label = "Zapisuj też zbiorniki",
                            supporting = "Przy wymianie wkłucia zaznaczysz „wymieniłem też zbiornik” (LOT do reklamacji).",
                            checked = d.trackReservoirs,
                            onChange = vm::setTrackReservoirs,
                        )
                        SwitchRow(
                            label = "Raport reklamacyjny także dla wkłuć",
                            supporting = "Dla sensorów raport jest zawsze dostępny.",
                            checked = d.setWarranty,
                            onChange = vm::setSetWarranty,
                        )
                    }
                    if (d.setProfileIds.isEmpty()) Hint("Zaznacz co najmniej jedno wkłucie.")
                }
                Step.SITES -> {
                    Heading("Gdzie je zakładasz?")
                    Text(
                        "Aplikacja pokaże tylko te miejsca i podpowie kolejne, żeby je zmieniać.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    SectionCard("Wkłucie") {
                        Sites.setOrder.forEach { s ->
                            CheckRow(s.plLabel, s in d.setSites, { vm.toggleSetSite(s) })
                        }
                    }
                    SectionCard("Sensor") {
                        Sites.sensorOrder.forEach { s ->
                            CheckRow(s.plLabel, s in d.sensorSites, { vm.toggleSensorSite(s) })
                        }
                    }
                    if (d.setSites.isEmpty() || d.sensorSites.isEmpty()) {
                        Hint("Zaznacz co najmniej jedno miejsce dla wkłucia i dla sensora.")
                    }
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!st.isFirst) {
                OutlinedButton(onClick = vm::back, modifier = Modifier.weight(1f)) { Text("Wstecz") }
            }
            Button(
                onClick = { if (st.isLast) vm.finish(onDone) else vm.next() },
                enabled = st.canContinue,
                modifier = Modifier.weight(1f),
            ) { Text(if (st.isLast) "Gotowe" else "Dalej") }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
}

private fun wear(hours: Int): String {
    val days = hours / 24
    return if (days == 1) "1 dzień" else "$days dni"
}

/** One text for the first-run screen and Settings → "O aplikacji". */
object Disclaimer {
    const val TEXT =
        "• MedLog to dziennik, a nie wyrób medyczny. Nie liczy dawek i nie podpowiada leczenia.\n" +
            "• Nie zastępuje pompy, jej alarmów ani zaleceń lekarza. Zawsze stosuj się do instrukcji producenta.\n" +
            "• Przypomnienia mogą nie przyjść (np. gdy telefon usypia aplikacje) — nie polegaj tylko na nich.\n" +
            "• Aplikacja jest darmowa i niezależna — niezwiązana z Medtronic, MiniMed ani Abbott. " +
            "Nazwy produktów służą tylko do ich rozpoznania.\n" +
            "• Twoje dane zostają na tym telefonie: aplikacja nie ma dostępu do internetu, nie ma kont ani serwera.\n" +
            "• Korzystasz na własną odpowiedzialność, bez żadnej gwarancji."
}
