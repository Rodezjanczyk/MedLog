package pl.medlog.ui.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.medlog.data.model.BodySite
import pl.medlog.data.model.Category
import pl.medlog.data.model.PlacementEdit
import pl.medlog.data.model.ProductProfile
import pl.medlog.ui.common.CheckRow
import pl.medlog.ui.common.DateTimeField
import pl.medlog.ui.common.DropdownField
import pl.medlog.ui.common.SectionCard
import pl.medlog.ui.common.StepperField
import pl.medlog.ui.common.rememberNow
import pl.medlog.ui.medlogViewModel

/** Corrects a saved entry. The original events stay in the log; only the changed fields are added. */
@Composable
fun EditPlacementScreen(
    placementId: String,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val vm: EditPlacementViewModel = medlogViewModel(placementId)
    val state by vm.state.collectAsStateWithLifecycle()
    val now by rememberNow(everyMillis = 1_000)
    val s = state ?: return
    val d = s.draft
    val problem = s.problem(now)

    Column(
        modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SectionCard("Kiedy i gdzie") {
            if (s.original.category == Category.INFUSION_SET || s.original.category == Category.CGM_SENSOR) {
                DropdownField(
                    label = "Miejsce na ciele",
                    value = d.site,
                    options = s.sites,
                    optionLabel = BodySite::plLabel,
                    onSelect = { v -> vm.edit { it.copy(site = v) } },
                )
            }
            DateTimeField("Założono", d.appliedAt, { v -> vm.edit { it.copy(appliedAt = v) } })
            d.removedAt?.let { removed ->
                DateTimeField("Zdjęto", removed, { v -> vm.edit { it.copy(removedAt = v) } })
            }
            if (s.showLinked) {
                CheckRow(
                    label = "Popraw też wpisy zapisane razem z tym",
                    checked = s.moveLinked,
                    onChange = vm::setMoveLinked,
                    supporting = linkedText(s.linked),
                )
            }
            problem?.takeIf { it != PlacementEdit.Problem.BAD_EXPIRY }?.let { ProblemText(it.plLabel) }
        }

        SectionCard("Produkt") {
            DropdownField(
                label = "Produkt",
                value = d.product,
                options = s.products,
                optionLabel = ProductProfile::displayName,
                onSelect = vm::pickProduct,
            )
            StepperField(
                label = "Czas noszenia (dni)",
                valueText = "${d.wearHours / 24}",
                onDec = { vm.edit { it.copy(wearHours = (it.wearHours / 24 - 1).coerceAtLeast(1) * 24) } },
                onInc = { vm.edit { it.copy(wearHours = (it.wearHours / 24 + 1).coerceAtMost(30) * 24) } },
            )
        }

        SectionCard("Z opakowania") {
            OutlinedTextField(
                value = d.lot,
                onValueChange = { v -> vm.edit { it.copy(lot = v) } },
                label = { Text("LOT") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = d.serialNumber,
                onValueChange = { v -> vm.edit { it.copy(serialNumber = v) } },
                label = { Text("Numer seryjny (SN)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = d.expiryDate,
                onValueChange = { v -> vm.edit { it.copy(expiryDate = v) } },
                label = { Text("Data ważności (RRRR-MM-DD)") },
                singleLine = true,
                isError = problem == PlacementEdit.Problem.BAD_EXPIRY,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            if (problem == PlacementEdit.Problem.BAD_EXPIRY) ProblemText(problem.plLabel)
        }

        SectionCard("Notatka") {
            OutlinedTextField(
                value = d.note,
                onValueChange = { v -> vm.edit { it.copy(note = v) } },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
            )
        }

        if (s.failed) ProblemText("Nie udało się zapisać — spróbuj ponownie.")
        Button(
            onClick = { vm.save(onSaved) },
            enabled = !s.saving && problem == null && s.changes(now).isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (s.saving) "Zapisywanie…" else "Zapisz poprawki") }
    }
}

@Composable
private fun ProblemText(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)

private fun linkedText(l: PlacementEdit.Linked): String = buildList {
    l.endedThen.forEach {
        add(if (it.category == Category.RESERVOIR) "koniec poprzedniego zbiornika" else "koniec poprzedniego (${it.site.plLabel})")
    }
    if (l.appliedThen.isNotEmpty()) add("założenie zbiornika")
}.joinToString(", ")
