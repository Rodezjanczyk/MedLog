package pl.medlog.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import pl.medlog.data.model.Category
import pl.medlog.data.model.Sites
import pl.medlog.data.seed.SeedProfiles
import pl.medlog.data.settings.MedlogSettings
import pl.medlog.ui.common.SectionCard
import pl.medlog.ui.setup.Disclaimer

/** Summary of "Mój sprzęt" with a button back into the setup. */
@Composable
fun EquipmentCard(s: MedlogSettings, onOpenSetup: () -> Unit) {
    SectionCard("Mój sprzęt") {
        Line("Pompa", s.pumpModel.ifBlank { "MiniMed 780G" })
        Line("Sensory", names(Category.CGM_SENSOR, s.sensorProfileIds))
        Line("Wkłucia", names(Category.INFUSION_SET, s.setProfileIds))
        Line(
            "Miejsca wkłucia",
            Sites.forCategory(Category.INFUSION_SET, s.setSites).joinToString(", ") { it.plLabel },
        )
        Line(
            "Miejsca sensora",
            Sites.forCategory(Category.CGM_SENSOR, s.sensorSites).joinToString(", ") { it.plLabel },
        )
        Line(
            "Opcje",
            listOfNotNull(
                if (s.sensorReminders) "przypomnienia dla sensora" else null,
                if (s.trackReservoirs) "zbiorniki" else null,
                if (s.setWarranty) "reklamacje wkłuć" else null,
            ).ifEmpty { listOf("—") }.joinToString(", "),
        )
        OutlinedButton(onClick = onOpenSetup, modifier = Modifier.fillMaxWidth()) { Text("Zmień sprzęt") }
    }
}

private fun names(category: Category, ids: Set<String>): String =
    SeedProfiles.of(category).filter { it.id in ids }.joinToString(", ") { it.model }.ifEmpty { "—" }

@Composable
private fun Line(label: String, value: String) {
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

/**
 * Phone makers put apps to sleep, which can delay or drop reminders. Shows the status and
 * what to switch for this brand, with a button to the app's system settings.
 */
@Composable
fun BatteryHelpRow() {
    val context = LocalContext.current
    var unrestricted by remember { mutableStateOf(isUnrestricted(context)) }
    LifecycleResumeEffect(Unit) {
        unrestricted = isUnrestricted(context)
        onPauseOrDispose { }
    }
    Column {
        Text(
            if (unrestricted) "Bateria: bez ograniczeń ✓" else "Bateria: telefon może usypiać MedLog",
            style = MaterialTheme.typography.titleSmall,
            color = if (unrestricted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
        if (!unrestricted) {
            Text(BatteryHelp.forBrand(Build.MANUFACTURER), style = MaterialTheme.typography.bodySmall)
        }
    }
    if (!unrestricted) {
        OutlinedButton(onClick = { openAppSettings(context) }, modifier = Modifier.fillMaxWidth()) {
            Text("Otwórz ustawienia aplikacji")
        }
    }
}

private fun isUnrestricted(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

private fun openAppSettings(context: Context) {
    try {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Disclaimer, privacy and version. */
@Composable
fun AboutCard() {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    SectionCard("O aplikacji") {
        Text(Disclaimer.TEXT, style = MaterialTheme.typography.bodySmall)
        Text(
            "Wersja $version · licencja MIT · kod: github.com/Rodezjanczyk/MedLog",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Brand-specific battery instructions. Pure — tested in BatteryHelpTest. */
object BatteryHelp {
    fun forBrand(manufacturer: String): String {
        val m = manufacturer.lowercase()
        return when {
            "samsung" in m ->
                "Samsung: Ustawienia → Aplikacje → MedLog → Bateria → „Bez ograniczeń”. " +
                    "Sprawdź też, czy MedLog nie jest na liście „Aplikacje uśpione” (Pielęgnacja urządzenia → Bateria)."
            m in setOf("xiaomi", "redmi", "poco") ->
                "Xiaomi: Ustawienia → Aplikacje → MedLog → Oszczędzanie baterii → „Brak ograniczeń” i włącz „Autostart”."
            m in setOf("huawei", "honor") ->
                "Huawei/Honor: Ustawienia → Bateria → Uruchamianie aplikacji → MedLog → zarządzaj ręcznie i włącz wszystkie przełączniki."
            m in setOf("oppo", "realme", "oneplus") ->
                "Oppo/Realme/OnePlus: Ustawienia → Aplikacje → MedLog → Bateria → „Zezwalaj na działanie w tle” i wyłącz optymalizację."
            m in setOf("vivo", "iqoo") ->
                "Vivo: Ustawienia → Bateria → Zużycie energii w tle → MedLog → zezwól."
            m in setOf("motorola", "google", "nokia", "hmd global", "sony") ->
                "Ustawienia → Aplikacje → MedLog → Bateria → „Bez ograniczeń”."
            else ->
                "Ustawienia → Aplikacje → MedLog → Bateria: wybierz „Bez ograniczeń” / „Nie optymalizuj”."
        }
    }
}
