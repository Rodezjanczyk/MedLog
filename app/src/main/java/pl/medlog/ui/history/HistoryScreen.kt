package pl.medlog.ui.history

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.medlog.data.model.Outcome
import pl.medlog.data.model.Placement
import pl.medlog.ui.common.EmptyState
import pl.medlog.ui.common.rememberNow
import pl.medlog.ui.format.formatDate
import pl.medlog.ui.format.humanCoarse
import pl.medlog.ui.medlogViewModel

@Composable
fun HistoryScreen(
    onOpenPlacement: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val vm: HistoryViewModel = medlogViewModel()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val now by rememberNow(60_000)

    Column(modifier.fillMaxSize()) {
        // Scrolls sideways instead of squeezing the last chip (large system font sizes).
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HistoryFilter.entries.forEach { f ->
                FilterChip(
                    selected = filter == f,
                    onClick = { vm.setFilter(f) },
                    label = { Text(f.plLabel, maxLines = 1, softWrap = false) },
                )
            }
        }

        if (items.isEmpty()) {
            EmptyState("Brak wpisów w tym widoku.")
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items, key = { it.id }) { p ->
                    HistoryRow(p, now, onOpenPlacement)
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(p: Placement, now: java.time.Instant, onOpen: (String) -> Unit) {
    Card(
        Modifier
            .fillMaxWidth()
            .clickable { onOpen(p.id) },
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    p.model.ifBlank { p.category.plLabel },
                    style = MaterialTheme.typography.titleMedium,
                )
                StatusChip(p, now)
            }
            Text(
                if (p.category == pl.medlog.data.model.Category.RESERVOIR) p.category.plLabel else "${p.category.plLabel} · ${p.site.plLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Założono ${p.appliedAt.formatDate()}" +
                    (p.removedAt?.let { " · zdjęto ${it.formatDate()}" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatusChip(p: Placement, now: java.time.Instant) {
    val text = when {
        p.isActive && p.isOverdue(now) -> "Zaległe"
        p.isActive -> "Aktywne"
        p.outcome == Outcome.FAILED -> "Awaria"
        p.outcome == Outcome.DISLODGED -> "Wypadło"
        p.outcome == Outcome.REACTION -> "Odczyn"
        else -> "Zdjęte"
    }
    AssistChip(onClick = {}, label = { Text(text) }, enabled = false)
}
