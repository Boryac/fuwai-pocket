package com.japt.pocket.v2.data.portal

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class FuistCardEmptyTest {
    private fun parse(raw: String) =
        PortalOverviewParser.fuistCardReading(Json.parseToJsonElement(raw))

    @Test fun authenticatedEmptyArrayIsSuccessfulUnknownNotZero() {
        val empty = requireNotNull(parse("[]"))
        assertTrue(empty.noRecord)
        assertNull(empty.balance)
        assertNull(PortalOverviewParser.mergeCardBalance(99.0, PortalSource.Ready(empty)))
    }

    @Test fun numericZeroIsStillRealZero() {
        val zero = requireNotNull(parse("[{\"balance\":0}]"))
        assertFalse(zero.noRecord)
        assertEquals(0.0, zero.balance!!, 0.0)
        assertEquals(0.0, PortalOverviewParser.mergeCardBalance(99.0, PortalSource.Ready(zero))!!, 0.0)
    }

    @Test fun malformedOrMissingPayloadDoesNotBecomeSuccessfulEmpty() {
        for (raw in listOf("null", "{}", "[{}]", "[{\"balance\":\"oops\"}]", "42")) {
            assertNull("Expected error for $raw", parse(raw))
        }
        assertNull(PortalOverviewParser.fuistCardReading(null))
        assertEquals(42.0, PortalOverviewParser.mergeCardBalance(42.0, PortalSource.Failed("bad response"))!!, 0.0)
    }
}
