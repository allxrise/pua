package app.pua.feature.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyFormatTest {
    @Test fun parse() {
        assertEquals(1250L, MoneyFormat.parse("12,50", "TRY"))
        assertEquals(1250L, MoneyFormat.parse("12.5", "USD"))
        assertEquals(120000L, MoneyFormat.parse("1200", "TRY"))
        assertEquals(500L, MoneyFormat.parse("500", "JPY"))
        assertNull(MoneyFormat.parse("abc", "TRY"))
        assertNull(MoneyFormat.parse("-5", "TRY"))
    }
}
