package io.github.dansparker.coasthint.osmand

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class OsmAndPermissionsTest {

    @Test
    fun `callback ids from OsmAnd are classified`() {
        assertEquals(Registration.OK, classifyRegistration(0))
        assertEquals(Registration.OK, classifyRegistration(17))
        // App not enabled in OsmAnd or "navigation" group not granted
        assertEquals(Registration.NOT_AUTHORIZED, classifyRegistration(-1))
        // UNKNOWN_API_ERROR and CANNOT_ACCESS_API_ERROR used to count as success
        assertEquals(Registration.FAILED, classifyRegistration(-2))
        assertEquals(Registration.FAILED, classifyRegistration(-5))
    }
}
