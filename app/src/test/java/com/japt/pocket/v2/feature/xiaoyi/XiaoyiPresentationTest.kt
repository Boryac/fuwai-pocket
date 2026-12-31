package com.japt.pocket.v2.feature.xiaoyi

import com.japt.pocket.v2.data.xiaoyi.XiaoyiDevice
import com.japt.pocket.v2.data.xiaoyi.XiaoyiPriceTable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class XiaoyiPresentationTest {
    @Test
    fun referencePriceNeverRoundsARealDecimal() {
        assertEquals("¥0.00", laundryPriceText(BigDecimal.ZERO))
        assertEquals("¥3.50", laundryPriceText(BigDecimal("3.5")))
        assertEquals("¥3.501", laundryPriceText(BigDecimal("3.5010")))
    }

    @Test
    fun noVendorFieldsMeansNoIllustrativeModes() {
        assertTrue(laundryPrograms(XiaoyiDevice("洗衣机"), null).isEmpty())
    }

    @Test
    fun vendorDurationAndExplicitZeroPriceStayDistinctFromMissingValues() {
        val rows = laundryPrograms(
            XiaoyiDevice(deviceName = "洗衣机", strongTime = 27),
            XiaoyiPriceTable(strong = null, standard = null, fast = BigDecimal.ZERO, drain = null, clean = null),
        )
        assertEquals(listOf(
            LaundryProgram("强力洗", 27, null),
            LaundryProgram("快洗", null, BigDecimal.ZERO),
        ), rows)
    }
}
