package blbl.cat3399.core.api

import blbl.cat3399.core.util.pgcAccessBadgeColorOf
import blbl.cat3399.core.util.pgcAccessBadgeTextOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PgcIndexBadgeTest {
    @Test
    fun paidStatusOverridesPromotionsBeforeSortingAndBinding() {
        for ((status, label) in listOf(
            8 to "会员特价", // 精灵旅社4
            8 to "独家", // 温暖的抱抱
            8 to "大会员",
            12 to "霹雳套餐",
            12 to null,
        )) {
            val badge = PgcIndexApi.resolveBadge(status, label, label)
            assertEquals("付费", badge)
            assertEquals("付费", pgcAccessBadgeTextOf(null, badge))
            assertEquals(0xFFFF7A00.toInt(), pgcAccessBadgeColorOf(null, badge))
        }
    }

    @Test
    fun eitherBadgeCanRevealASeparateCharge() {
        assertEquals("付费", PgcIndexApi.resolveBadge(0, "大会员", "付费"))
        assertEquals("付费", PgcIndexApi.resolveBadge(0, "付费", "大会员"))
        assertEquals("付费", PgcIndexApi.resolveBadge(0, " 会员特价 ", null))
        assertEquals("付费", PgcIndexApi.resolveBadge(0, "独家", "大会员特价"))
        assertEquals("付费", PgcIndexApi.resolveBadge(0, null, "霹雳套餐"))
    }

    @Test
    fun ordinaryVipFreeAndExclusiveLabelsStayIntact() {
        assertEquals("大会员", PgcIndexApi.resolveBadge(13, "大会员", "大会员"))
        assertEquals("独家", PgcIndexApi.resolveBadge(13, "独家", "大会员"))
        assertEquals("限时免费", PgcIndexApi.resolveBadge(13, "限时免费", ""))
        assertEquals("出品", PgcIndexApi.resolveBadge(2, "null", " 出品 "))
        assertNull(PgcIndexApi.resolveBadge(2, " ", ""))
        assertNull(PgcIndexApi.resolveBadge(0, null, null))
    }
}
