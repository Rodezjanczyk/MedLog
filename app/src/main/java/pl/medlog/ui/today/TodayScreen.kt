package pl.medlog.ui.today

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.medlog.data.model.Category
import pl.medlog.data.model.Placement
import pl.medlog.data.model.Outcome
import pl.medlog.data.model.WearGap
import pl.medlog.ui.common.EmptyState
import pl.medlog.ui.common.NotificationsOffBanner
import pl.medlog.ui.common.SensorTakenOffDialog
import pl.medlog.ui.common.SetTakenOffDialog
import pl.medlog.ui.common.rememberNow
import pl.medlog.ui.format.countdownLabel
import pl.medlog.ui.format.formatDateTime
import pl.medlog.ui.format.gapLabel
import pl.medlog.ui.medlogViewModel
import java.time.Duration
import java.time.Instant

@Composable
fun TodayScreen(
    onAdd: (Category) -> Unit,
    onOpenPlacement: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val vm: TodayViewModel = medlogViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val now by rememberNow()
    var closing by remember { mutableStateOf<Placement?>(null) }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        NotificationsOffBanner()
        ActiveSlot(
            heading = "Wkłucie",
            placement = state.infusionSet,
            now = now,
            onAdd = { onAdd(Category.INFUSION_SET) },
            onOpen = onOpenPlacement,
            gap = state.setGap,
            offLabel = "Zdjęto wkłucie",
            onOff = { closing = state.infusionSet },
        )
        state.otherActive.firstOrNull { it.category == Category.RESERVOIR }?.let { res ->
            Text(
                "Zbiornik: ${res.model.removePrefix("Zbiornik ")}, założono ${res.appliedAt.formatDateTime()}" +
                    (res.lot?.let { " · LOT $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable { onOpenPlacement(res.id) },
            )
        }
        ActiveSlot(
            heading = "Sensor",
            placement = state.sensor,
            now = now,
            onAdd = { onAdd(Category.CGM_SENSOR) },
            onOpen = onOpenPlacement,
            gap = state.sensorGap,
            offLabel = "Zdjęto sensor",
            onOff = { closing = state.sensor },
        )

        if (state.loaded && state.infusionSet == null && state.sensor == null && state.setGap == null && state.sensorGap == null) {
            EmptyState("Nic nie jest aktualnie założone.\nDodaj wkłucie lub sensor przyciskiem powyżej.")
        }
    }

    closing?.let { p ->
        if (p.category == Category.CGM_SENSOR) {
            SensorTakenOffDialog(
                appliedAt = p.appliedAt,
                onDismiss = { closing = null },
                onConfirm = { at, note, fellOut ->
                    vm.takenOff(p.id, at, note, fellOut)
                    closing = null
                },
            )
        } else {
            SetTakenOffDialog(
                appliedAt = p.appliedAt,
                onDismiss = { closing = null },
                onConfirm = { at, note, fellOut ->
                    vm.takenOff(p.id, at, note, fellOut)
                    closing = null
                },
            )
        }
    }
}

@Composable
private fun ActiveSlot(
    heading: String,
    placement: Placement?,
    now: Instant,
    onAdd: () -> Unit,
    onOpen: (String) -> Unit,
    gap: WearGap? = null,
    offLabel: String? = null,
    onOff: (() -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(heading, style = MaterialTheme.typography.titleMedium)
        if (placement == null) {
            gap?.let { GapCard(it, now, onOpen) }
            OutlinedButton(onClick = onAdd, modifier = Modifier.fillMaxWidth()) {
                Text("Dodaj $heading".lowercase().replaceFirstChar { it.uppercase() })
            }
        } else {
            PlacementCard(placement, now, onOpen)
            androidx.compose.material3.Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) {
                Text("Wymień na nowe")
            }
            if (onOff != null && offLabel != null) {
                OutlinedButton(onClick = onOff, modifier = Modifier.fillMaxWidth()) { Text(offLabel) }
            }
        }
    }
}

@Composable
private fun GapCard(gap: WearGap, now: Instant, onOpen: (String) -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen(gap.last.id) },
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                gapLabel(gap.category, gap.since, now),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                when {
                    gap.category == Category.CGM_SENSOR -> when (gap.last.outcome) {
                        Outcome.DISLODGED -> "Poprzedni wypadł"
                        Outcome.FAILED -> "Poprzedni: awaria"
                        else -> "Poprzedni zdjęty"
                    }
                    gap.last.outcome == Outcome.DISLODGED -> "Poprzednie wypadło"
                    gap.last.outcome == Outcome.FAILED -> "Poprzednie: awaria"
                    else -> "Poprzednie zdjęto"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PlacementCard(placement: Placement, now: Instant, onOpen: (String) -> Unit) {
    val remaining = placement.timeLeft(now)
    val overdue = remaining.isNegative
    val total = Duration.ofHours(placement.wearHours.toLong()).toMillis().toFloat()
    val elapsed = Duration.between(placement.appliedAt, now).toMillis().toFloat()
    val progress = (elapsed / total).coerceIn(0f, 1f)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen(placement.id) },
        colors = if (overdue) {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
        } else {
            CardDefaults.cardColors()
        },
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                placement.model.ifBlank { placement.category.plLabel },
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                placement.site.plLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                countdownLabel(remaining),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
            )
            androidx.compose.foundation.layout.FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "Założono ${placement.appliedAt.formatDateTime()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (placement.lot != null) {
                    Text(
                        "LOT ${placement.lot}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
