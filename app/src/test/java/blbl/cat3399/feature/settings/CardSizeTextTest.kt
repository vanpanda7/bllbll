package blbl.cat3399.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class CardSizeTextTest {
    @Test
    fun standardAndLargeLabelsReflectIndependentCardCounts() {
        assertEquals("大卡  ·  每行 3 张", SettingsText.gridSpanText(3))
        assertEquals("标准  ·  每行 4 张", SettingsText.gridSpanText(4))
        assertEquals("大卡  ·  每行 5 张", SettingsText.gridSpanText(5, poster = true))
        assertEquals("标准  ·  每行 6 张", SettingsText.gridSpanText(6, poster = true))
        assertEquals("每行 6 张", SettingsText.gridSpanText(6))
    }
}
