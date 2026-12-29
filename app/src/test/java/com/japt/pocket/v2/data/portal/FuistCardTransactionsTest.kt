package com.japt.pocket.v2.data.portal

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class FuistCardTransactionsTest {
    @Test fun dates() {
        assertEquals("2026-12-03", FuistCardTransactions.params(LocalDate.parse("2027-01-01"))["kssj"])
    }

    @Test fun amount() {
        val data = Json.parseToJsonElement("""{"items":[{"xfdd":"食堂","xfsj":"12:00","xfe":"-3.50"}]}""")
        assertEquals("-3.50", FuistCardTransactions.parse(data).single().amount)
    }

    @Test fun empty() {
        assertTrue(FuistCardTransactions.parse(Json.parseToJsonElement("""{"items":[],"totalCount":0}""")).isEmpty())
    }

    @Test(expected = IllegalArgumentException::class) fun incomplete() {
        FuistCardTransactions.parse(Json.parseToJsonElement("""{"items":[],"totalCount":1}"""))
    }
}
