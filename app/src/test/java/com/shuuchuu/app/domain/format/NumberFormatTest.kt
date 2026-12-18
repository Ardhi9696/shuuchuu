package com.shuuchuu.app.domain.format

import org.junit.Assert.assertEquals
import org.junit.Test

class NumberFormatTest {

    @Test
    fun `ribuan dipisah titik gaya Indonesia`() {
        assertEquals("0", formatThousands(0L))
        assertEquals("280", formatThousands(280L))
        assertEquals("1.500", formatThousands(1_500L))
        assertEquals("650.000", formatThousands(650_000L))
        assertEquals("1.234.567", formatThousands(1_234_567L))
        assertEquals("-1.500", formatThousands(-1_500L))
        assertEquals("1.500", formatThousands(1_500))
    }
}
