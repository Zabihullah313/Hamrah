package ir.hamrah.core.session

import org.junit.Assert.assertEquals
import org.junit.Test

class SessionTest {
    @Test fun rolesMatchApi() {
        assertEquals(listOf("CUSTOMER","DRIVER","RESTAURANT","COURIER"), Role.entries.map { it.name })
    }
}
