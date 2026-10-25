package pl.medlog.data.seed

import pl.medlog.data.model.Category
import pl.medlog.data.model.ProductProfile

/**
 * Built-in defaults for a Medtronic MiniMed 780G + Guardian 4 setup.
 * REF numbers are a starting point — editable in the app; a first scan of a box
 * links its barcode (GTIN) to the right profile from then on (stage 2).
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
            id = "guardian3",
            category = Category.CGM_SENSOR,
            manufacturer = "Medtronic",
            model = "Guardian Sensor (3)",
            refNumber = "MMT-7020",
            wearHours = 7 * 24,
            warnBeforeHours = 12,
            builtIn = true,
        ),
        ProductProfile(
            id = "quickset",
            category = Category.INFUSION_SET,
            manufacturer = "Medtronic",
            model = "Quick-set",
            refNumber = "MMT-386/387/396/397",
            wearHours = 72,
            warnBeforeHours = 12,
            builtIn = true,
        ),
        ProductProfile(
            id = "mio-advance",
            category = Category.INFUSION_SET,
            manufacturer = "Medtronic",
            model = "Mio Advance",
            refNumber = "MMT-243/244/245/246",
            wearHours = 72,
            warnBeforeHours = 12,
            builtIn = true,
        ),
        ProductProfile(
            id = "mio",
            category = Category.INFUSION_SET,
            manufacturer = "Medtronic",
            model = "Mio",
            refNumber = "MMT-941/942/943/944/945/965/975",
            wearHours = 72,
            warnBeforeHours = 12,
            builtIn = true,
        ),
    )

    val byId: Map<String, ProductProfile> = defaults.associateBy { it.id }
}
