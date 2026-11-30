package app.pua.feature.gym

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GymMathTest {
    @Test fun epley() {
        assertEquals(100.0, GymMath.e1rm(100.0, 1), 1e-9)
        assertEquals(120.0, GymMath.e1rm(90.0, 10), 1e-9)
        assertEquals(0.0, GymMath.e1rm(100.0, 0), 1e-9)
    }

    @Test fun plates() {
        assertEquals(listOf(25.0, 10.0, 2.5), GymMath.plates(95.0))
        assertEquals(emptyList<Double>(), GymMath.plates(20.0))
        assertEquals(listOf(1.25), GymMath.plates(22.5))
        assertNull("can't load 21 kg", GymMath.plates(21.0))
        assertNull("lighter than bar", GymMath.plates(15.0))
    }

    @Test fun format() {
        assertEquals("80", GymMath.fmt(80.0))
        assertEquals("82.5", GymMath.fmt(82.5))
        assertEquals("1.25", GymMath.fmt(1.25))
    }
}
