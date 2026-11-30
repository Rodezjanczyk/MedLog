package pl.medlog.data.seed

import pl.medlog.data.model.Category
import pl.medlog.data.model.ProductProfile

/**
 * Built-in catalog for MiniMed 780G users. Each user picks their own products in the
 * "Mój sprzęt" setup ([pl.medlog.data.settings.MedlogSettings]); only those are offered.
 *
 * Wear times are from the manufacturers' public product pages (SPEC §15). An empty REF means
 * "not confirmed from a real box yet" — matching then falls back to the product name.
 * Old placements carry their own model/REF, so the log never depends on these ids.
 */
object SeedProfiles {
    val defaults: List<ProductProfile> = listOf(
        // --- CGM sensors ---
        ProductProfile("guardian4", Category.CGM_SENSOR, "Medtronic", "Guardian 4 Sensor", "MMT-7040", 7 * 24, 12, builtIn = true),
        ProductProfile("simplera", Category.CGM_SENSOR, "Medtronic", "Simplera Sync", "", 6 * 24, 12, builtIn = true),
        ProductProfile("instinct", Category.CGM_SENSOR, "Abbott / MiniMed", "Instinct", "", 15 * 24, 12, builtIn = true),
        // --- Infusion sets ---
        ProductProfile("quickset", Category.INFUSION_SET, "Medtronic", "MiniMed Quick-set", "MMT-386/387/396/397", 72, 12, builtIn = true),
        ProductProfile("silhouette", Category.INFUSION_SET, "Medtronic", "MiniMed Silhouette", "", 72, 12, builtIn = true),
        ProductProfile("suret", Category.INFUSION_SET, "Medtronic", "MiniMed Sure-T", "", 72, 12, builtIn = true),
        ProductProfile("mioadvance", Category.INFUSION_SET, "Medtronic", "MiniMed Mio Advance", "", 72, 12, builtIn = true),
        ProductProfile("extendedset", Category.INFUSION_SET, "Medtronic", "MiniMed Extended", "", 7 * 24, 12, builtIn = true),
        // --- Reservoirs (optional, see MedlogSettings.trackReservoirs) ---
        ProductProfile("res332", Category.RESERVOIR, "Medtronic", "Zbiornik MiniMed 3,0 ml", "MMT-332A", 72, 0, builtIn = true),
        ProductProfile("res342", Category.RESERVOIR, "Medtronic", "Zbiornik Extended 3,0 ml", "MMT-342", 7 * 24, 0, builtIn = true),
    )

    val byId: Map<String, ProductProfile> = defaults.associateBy { it.id }

    fun of(category: Category): List<ProductProfile> = defaults.filter { it.category == category }

    /** Reservoir that goes with a set: Extended set → Extended reservoir, anything else → standard. */
    fun reservoirFor(setProfileId: String?): String = if (setProfileId == "extendedset") "res342" else "res332"
}
