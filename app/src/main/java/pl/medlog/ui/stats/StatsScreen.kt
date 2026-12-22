package pl.medlog.ui.stats

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.medlog.data.model.StatsPeriod
import pl.medlog.data.model.WearStats
import pl.medlog.ui.common.EmptyState
import pl.medlog.ui.common.LabeledValue
import pl.medlog.ui.common.SectionCard
import pl.medlog.ui.format.countWithShare
import pl.medlog.ui.format.humanCoarse
import pl.medlog.ui.format.siteStatsLabel
import pl.medlog.ui.medlogViewModel

@Composable
fun StatsScreen(modifier: Modifier = Modifier) {
    val vm: StatsViewModel = medlogViewModel()
    val period by vm.period.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()

    Column(modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatsPeriod.entries.forEach { p ->
                FilterChip(
                    selected = period == p,
                    onClick = { vm.setPeriod(p) },
                    label = { Text(p.plLabel, maxLines = 1, softWrap = false) },
                )
            }
        }

        val shown = stats ?: return@Column
        if (shown.isEmpty()) {
            EmptyState(
                if (period == StatsPeriod.ALL) {
                    "Statystyki pojawią się, gdy zapiszesz zdjęcie pierwszego wkłucia lub sensora."
                } else {
                    "W tym okresie nie ma zdjętych wkłuć ani sensorów."
                },
            )
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(shown, key = { "${it.category}/${it.model.lowercase()}" }) { ProductStatsCard(it) }
                item {
                    Text(
                        "Liczą się tylko wkłucia i sensory już zdjęte, według zapisanych godzin. " +
                            "Problemy to wypadnięcia i awarie.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProductStatsCard(s: WearStats) {
    SectionCard(title = s.model) {
        Column {
            Text(
                "${s.category.plLabel} · średni czas noszenia",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(s.average?.humanCoarse() ?: "—", style = MaterialTheme.typography.headlineSmall)
            Text(
                "plan wymiany: co ${s.plannedWear.humanCoarse()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (s.fewEntries) {
            Text(
                "Na razie mało wpisów, średnia może się jeszcze zmienić.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LabeledValue("Najkrócej", s.shortest?.humanCoarse())
        LabeledValue("Najdłużej", s.longest?.humanCoarse())

        HorizontalDivider()
        LabeledValue("Razem zdjętych", s.count.toString())
        LabeledValue("Planowo", countWithShare(s.removedAsPlanned, s.count))
        LabeledValue("Wypadło", countWithShare(s.fellOff, s.count))
        LabeledValue("Awaria", countWithShare(s.failed, s.count))
        s.averageToProblem?.let { LabeledValue("Średnio do problemu", it.humanCoarse()) }
        if (s.withReaction > 0) LabeledValue("Z odczynem skóry", countWithShare(s.withReaction, s.count))

        HorizontalDivider()
        Text("Miejsca", style = MaterialTheme.typography.titleSmall)
        s.sites.forEach { LabeledValue(it.site.plLabel, siteStatsLabel(it)) }
    }
}
