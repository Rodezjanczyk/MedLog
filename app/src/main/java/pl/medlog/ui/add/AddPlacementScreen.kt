package pl.medlog.ui.add

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.medlog.data.model.BodySite
import pl.medlog.data.model.ProductProfile
import pl.medlog.ui.common.DateTimeField
import pl.medlog.ui.common.DislodgeTimePicker
import pl.medlog.ui.common.DropdownField
import pl.medlog.ui.common.SectionCard
import pl.medlog.ui.common.rememberNow
import pl.medlog.ui.medlogViewModel
import pl.medlog.ui.rememberContainer

@Composable
fun AddPlacementScreen(
    categoryArg: String,
    onSaved: () -> Unit,
    onScan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val vm: AddPlacementViewModel = medlogViewModel(categoryArg)
    val form by vm.form.collectAsStateWithLifecycle()
    val opts by vm.options.collectAsStateWithLifecycle()
    val container = rememberContainer()
    val scan by container.scanInbox.collectAsStateWithLifecycle()

    LaunchedEffect(scan) {
        scan?.let {
            vm.applyScan(it)
            container.scanInbox.value = null
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (!opts.loaded) return@Column
        if (opts.profiles.isEmpty()) {
            Text("Brak profili dla tej kategorii.")
            return@Column
        }

        val previous by vm.previous.collectAsStateWithLifecycle()
        val fellOff by vm.previousFellOff.collectAsStateWithLifecycle()
        val fellOffTime by vm.fellOffTime.collectAsStateWithLifecycle()
        val now by rememberNow(everyMillis = 1_000)
        val fellOffOk = !fellOff ||
            previous?.let { fellOffTime.resolve(now, it.appliedAt, form.appliedAt).problem == null } ?: true
        previous?.let { old ->
            val isSensor = old.category == pl.medlog.data.model.Category.CGM_SENSOR
            if (isSensor || old.category == pl.medlog.data.model.Category.INFUSION_SET) {
                androidx.compose.foundation.layout.Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.Checkbox(checked = fellOff, onCheckedChange = vm::setPreviousFellOff)
                    Text(
                        if (isSensor) "Poprzedni sensor wypadł (do reklamacji)" else "Poprzednie zdjęto wcześniej",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Text(
                if (fellOff && isSensor) "Wymiana: obecny (${old.site.plLabel}) zapisze się jako „wypadło”. Raport reklamacyjny zrobisz w Historii."
                else if (fellOff) "Wymiana: obecne (${old.site.plLabel}) zapisze się jako zdjęte o podanej godzinie."
                else "Wymiana: obecne (${old.site.plLabel}) zapisze się jako zdjęte planowo.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (fellOff) {
                SectionCard(if (isSensor) "Kiedy wypadł" else "Kiedy zdjęto") {
                    DislodgeTimePicker(
                        fellOffTime, vm::setFellOffTime, old.appliedAt, now, replacedAt = form.appliedAt,
                        summaryLabel = if (isSensor) "Wypadł" else "Zdjęto",
                    )
                }
            }
        }

        androidx.compose.material3.OutlinedButton(
            onClick = onScan,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Skanuj etykietę") }

        form.scanNote?.let { note ->
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        SectionCard("Produkt") {
            DropdownField(
                label = "Produkt",
                value = form.profile ?: opts.profiles.first(),
                options = opts.profiles,
                optionLabel = ProductProfile::displayName,
                onSelect = vm::pickProfile,
            )
            form.profile?.let { p ->
                Text(
                    listOfNotNull(p.manufacturer, p.refNumber.takeIf { it.isNotBlank() }?.let { "REF $it" }, "nosić ${p.wearHours / 24} dni").joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SectionCard("Założenie") {
            DropdownField(
                label = "Miejsce na ciele",
                value = form.site,
                options = opts.sites,
                optionLabel = BodySite::plLabel,
                onSelect = vm::pickSite,
            )
            DateTimeField(
                label = "Data",
                value = form.appliedAt,
                onChange = vm::setAppliedAt,
            )
        }

        SectionCard("Z opakowania (opcjonalnie)") {
            OutlinedTextField(
                value = form.lot,
                onValueChange = vm::setLot,
                label = { Text("LOT") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = form.serialNumber,
                onValueChange = vm::setSerial,
                label = { Text("Numer seryjny (SN)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = form.expiryDate,
                onValueChange = vm::setExpiry,
                label = { Text("Data ważności (RRRR-MM-DD)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (opts.trackReservoirs) {
            SectionCard("Zbiornik") {
                androidx.compose.foundation.layout.Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.Checkbox(checked = form.withReservoir, onCheckedChange = vm::setWithReservoir)
                    Text("Wymieniłem też zbiornik", style = MaterialTheme.typography.bodyMedium)
                }
                if (form.withReservoir) {
                    val res = pl.medlog.data.seed.SeedProfiles.byId[pl.medlog.data.seed.SeedProfiles.reservoirFor(form.profile?.id)]
                    res?.let {
                        Text(
                            "${it.model} · REF ${it.refNumber}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedTextField(
                        value = form.reservoirLot,
                        onValueChange = vm::setReservoirLot,
                        label = { Text("LOT zbiornika (opcjonalnie)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        val reminds = opts.reminds
        SectionCard(if (reminds) "Przypomnienie" else "Czas noszenia") {
            StepperRow(
                label = "Czas noszenia (dni)",
                value = form.wearHours / 24,
                onDec = { vm.setWearHours((form.wearHours / 24 - 1).coerceAtLeast(1) * 24) },
                onInc = { vm.setWearHours((form.wearHours / 24 + 1) * 24) },
            )
            if (reminds) {
                StepperRow(
                    label = "Ostrzeżenie przed (godz)",
                    value = form.warnBeforeHours,
                    onDec = { vm.setWarnBefore(form.warnBeforeHours - 1) },
                    onInc = { vm.setWarnBefore(form.warnBeforeHours + 1) },
                )
            } else {
                Text(
                    "Bez powiadomień — o końcu sensora powie pompa. Włączysz je w Ustawieniach → Mój sprzęt.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SectionCard("Notatka (opcjonalnie)") {
            OutlinedTextField(
                value = form.note,
                onValueChange = vm::setNote,
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
            )
        }

        Button(
            onClick = { vm.save(onSaved) },
            enabled = form.canSave && fellOffOk,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (form.saving) "Zapisywanie…" else "Zapisz")
        }
    }
}

@Composable
private fun StepperRow(label: String, value: Int, onDec: () -> Unit, onInc: () -> Unit) =
    pl.medlog.ui.common.StepperField(label = label, valueText = "$value", onDec = onDec, onInc = onInc)
