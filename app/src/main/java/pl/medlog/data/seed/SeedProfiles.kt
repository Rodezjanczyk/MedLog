package pl.medlog.data.seed

import pl.medlog.data.model.Category
import pl.medlog.data.model.ProductProfile

/**
 * Built-in defaults for the owner's setup: MiniMed 780G with Quick-set infusion sets and
 * Guardian 4 sensors. Other products (Guardian 3, Mio, Mio Advance) were removed on purpose
 * (owner decision, 2026-11-26). Old placements carry their own model/REF, so nothing in the
 * log depends on these ids still being here.
 */
object SeedProfiles {
    val defaults: List<ProductProfile> = listOf(
        ProductProfile(
            id = "guardian4",
            category = Category.CGM_SENSOR,
            manufacturer = "Medtronic",
            model = "Guardian 4 Sensor",
            refNumber = "MMT-7040",
            wearHours = 7 * 24,
            warnBeforeHours = 12,
            builtIn = true,
        ),
        ProductProfile(
            id = "quickset",
            category = Category.INFUSION_SET,
            manufacturer = "Medtronic",
            model = "MiniMed Quick-set",
            refNumber = "MMT-386/387/396/397",
            wearHours = 72,
            warnBeforeHours = 12,
            builtIn = true,
        ),
    )

    val byId: Map<String, ProductProfile> = defaults.associateBy { it.id }
}
