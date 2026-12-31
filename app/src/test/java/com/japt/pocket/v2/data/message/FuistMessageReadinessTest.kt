package com.japt.pocket.v2.data.message

import com.japt.pocket.v2.data.portal.parseFuistPortalRole
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class FuistMessageReadinessTest {
    @Test fun roleMustBeExplicitAndNotGuessedFromDisplayFields() {
        assertNull(parseFuistPortalRole(Json.parseToJsonElement("""{"jsmc":"Student","userType":"mock"}""")))
        assertNull(parseFuistPortalRole(Json.parseToJsonElement("""{"jsdm":true,"userType":"mock"}""")))
        assertNotNull(parseFuistPortalRole(Json.parseToJsonElement("""{"jsdm":"mock-role","userType":"mock-template"}""")))
    }
    @Test fun menuUsesOnlyExactOfficialPaths() {
        val messages = parseFuistMessageMenu(Json.parseToJsonElement("""{"main":[{"cdfgdz":"/my-message"},{"cdfgdz":"https://example.invalid/transaction-center"}]}"""))!!
        assertTrue(messages.verified)
        assertTrue(messages.messageMenuEnabled)
        assertFalse(messages.todoMenuEnabled)
        assertTrue(parseFuistMessageMenu(Json.parseToJsonElement("""{"main":[{"cdfgdz":"/transaction-center"}]}"""))!!.todoMenuEnabled)
        assertNull(parseFuistMessageMenu(Json.parseToJsonElement("""{"main":[{"name":"My messages"}]}""")))
    }
}
