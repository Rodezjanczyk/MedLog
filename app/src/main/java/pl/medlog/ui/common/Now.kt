package pl.medlog.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import java.time.Instant

/** A clock that ticks every [everyMillis] so countdowns stay live without a ViewModel. */
@Composable
fun rememberNow(everyMillis: Long = 30_000): State<Instant> {
    val now = remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(everyMillis) {
        while (true) {
            now.value = Instant.now()
            delay(everyMillis)
        }
    }
    return now
}
