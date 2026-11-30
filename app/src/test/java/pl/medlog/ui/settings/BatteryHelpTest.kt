package pl.medlog.ui.settings

import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryHelpTest {
    @Test fun brands() {
        assertTrue(BatteryHelp.forBrand("samsung").startsWith("Samsung"))
        assertTrue(BatteryHelp.forBrand("Xiaomi").startsWith("Xiaomi"))
        assertTrue(BatteryHelp.forBrand("HUAWEI").startsWith("Huawei"))
        assertTrue(BatteryHelp.forBrand("OnePlus").startsWith("Oppo"))
        assertTrue(BatteryHelp.forBrand("SomeBrand").contains("Bez ograniczeń"))
    }
}
