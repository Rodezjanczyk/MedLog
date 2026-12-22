package pl.medlog.ui.format

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private val PL = Locale.forLanguageTag("pl-PL")
private val zone: ZoneId get() = ZoneId.systemDefault()

private val dateFmt = DateTimeFormatter.ofPattern("d MMM yyyy", PL)
private val dateTimeFmt = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", PL)
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", PL)
private val isoDate = DateTimeFormatter.ISO_LOCAL_DATE

fun Instant.formatDate(): String = atZone(zone).format(dateFmt)
fun Instant.formatDateTime(): String = atZone(zone).format(dateTimeFmt)
fun Instant.formatTime(): String = atZone(zone).format(timeFmt)
fun Instant.toIsoDate(): String = atZone(zone).toLocalDate().format(isoDate)

/** "2 dni 5 godz", "za 14 godz", "3 godz temu" — coarse, human, Polish. */
fun Duration.humanCoarse(): String {
    val totalMin = abs(toMinutes())
    val days = totalMin / (60 * 24)
    val hours = (totalMin % (60 * 24)) / 60
    val mins = totalMin % 60
    return when {
        days > 0 && hours > 0 -> "${days} ${plDni(days)} ${hours} godz"
        days > 0 -> "${days} ${plDni(days)}"
        hours > 0 && mins > 0 && hours < 6 -> "${hours} godz ${mins} min"
        hours > 0 -> "${hours} godz"
        else -> "${mins} min"
    }
}

fun countdownLabel(remaining: Duration): String =
    if (remaining.isNegative) "po terminie o ${remaining.humanCoarse()}"
    else "zmień za ${remaining.humanCoarse()}"

fun wearLabel(worn: Duration, planned: Int): String =
    "noszone ${worn.humanCoarse()} z ${planned / 24} dni"

/** "Bez sensora od 14:05 (2 godz 10 min)"; with the date when it did not start today. */
fun sensorGapLabel(since: Instant, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
    gapLabel(pl.medlog.data.model.Category.CGM_SENSOR, since, now, zone)

/** "Bez wkłucia od 14:05 (2 godz 10 min)" / "Bez sensora od …". */
fun gapLabel(
    category: pl.medlog.data.model.Category,
    since: Instant,
    now: Instant,
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    val what = if (category == pl.medlog.data.model.Category.INFUSION_SET) "wkłucia" else "sensora"
    val start = since.atZone(zone)
    val from = start.format(if (start.toLocalDate() == now.atZone(zone).toLocalDate()) timeFmt else dateTimeFmt)
    val length = Duration.between(since, now).coerceAtLeast(Duration.ZERO)
    return "Bez $what od $from (${length.humanCoarse()})"
}

private fun plDni(n: Long): String {
    val mod10 = n % 10
    val mod100 = n % 100
    return when {
        n == 1L -> "dzień"
        mod10 in 2..4 && mod100 !in 12..14 -> "dni"
        else -> "dni"
    }
}

/** "2 (14%)"; a plain "0" when there are none. */
fun countWithShare(n: Int, total: Int): String =
    if (n == 0 || total == 0) "$n" else "$n (${Math.round(100.0 * n / total)}%)"

/** "5 razy, średnio 2 dni 20 godz, problemy: 1" — problems = fell off or failed. */
fun siteStatsLabel(s: pl.medlog.data.model.WearStats.SiteStats): String = listOfNotNull(
    if (s.count == 1) "1 raz" else "${s.count} razy",
    s.average?.let { "średnio ${it.humanCoarse()}" },
    s.problems.takeIf { it > 0 }?.let { "problemy: $it" },
).joinToString(", ")
