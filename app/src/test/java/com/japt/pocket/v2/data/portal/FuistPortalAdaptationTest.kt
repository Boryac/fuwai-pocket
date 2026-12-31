package com.japt.pocket.v2.data.portal

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class FuistPortalAdaptationTest {
    @Test fun officialEnvelopeAcceptsExplicitSuccessScalarOnly() {
        val ok = parsePortalEnvelope(Json, """{"error_code":0,"data":19}""")
        assertTrue(ok.success)
        assertEquals("19", ok.data.toString())
        assertFalse(parsePortalEnvelope(Json, """{"error_code":0}""").success)
        assertFalse(parsePortalEnvelope(Json, """{"error_code":0,"data":null}""").success)
        assertFalse(parsePortalEnvelope(Json, """{"data":19}""").success)
        assertEquals(PortalClient.RELOGIN_CODE, parsePortalEnvelope(Json, """{"error_code":-4,"data":19}""").statusCode)
    }

    @Test fun diagnosticsNeverPrintScalarContentOrUnsafeKey() {
        val shape = portalResponseShape(Json.parseToJsonElement("""{"data":[{"name":"PRIVATE","202400000001":"SECRET","count":4}]}"""))
        assertTrue(shape.contains("data:array(1)"))
        assertTrue(shape.contains("name:string"))
        assertFalse(shape.contains("PRIVATE"))
        assertFalse(shape.contains("SECRET"))
        assertFalse(shape.contains("202400000001"))
    }

    @Test fun diagnosticsRedactAlphabeticDynamicKeysAndRetainKnownLibrarySchema() {
        val shape = portalResponseShape(Json.parseToJsonElement("""{"data":[{"borrowBooksNumber":7,"historyBooksNumber":12,"StudentPrivateName":"PRIVATEVALUE","StudentToken":"PRIVATESECRET","name":"MOCKNAME"}]}"""))
        assertTrue(shape.contains("borrowBooksNumber:primitive"))
        assertTrue(shape.contains("historyBooksNumber:primitive"))
        assertTrue(shape.contains("redacted:string"))
        assertFalse(shape.contains("StudentPrivateName"))
        assertFalse(shape.contains("StudentToken"))
        assertFalse(shape.contains("PRIVATEVALUE"))
        assertFalse(shape.contains("PRIVATESECRET"))
        assertFalse(shape.contains("MOCKNAME"))
    }

    @Test fun weekDoesNotInventClassCount() {
        fun week(raw: String) = PortalOverviewParser.fuistAcademicWeek(Json.parseToJsonElement(raw))
        val actual = week("""[{"lb":"4","weekNum":"19"}]""")
        assertEquals(19, actual?.week)
        assertNull(actual?.classCount)
        assertNull(actual?.totalWeeks)
        assertNull(week("""[{"lb":"6","weekNum":19}]"""))
        assertNull(week("""[{"lb":"4","weekNum":99}]"""))
        assertNull(week("""[{"lb":"4","week":19}]"""))
        assertNull(week("""[{"weekNum":19}]"""))
        assertNull(week("""[{"lb":"4","weekNum":19},{"lb":"4","weekNum":20}]"""))
        assertNull(week("19"))
    }

    @Test fun libraryCountRequiresRecognizableData() {
        assertEquals(0, PortalOverviewParser.fuistLibraryCount(Json.parseToJsonElement("""{"count":0}""")))
        assertEquals(4, PortalOverviewParser.fuistLibraryCount(Json.parseToJsonElement("""{"borrowCount":4}""")))
        assertNull(PortalOverviewParser.fuistLibraryCount(Json.parseToJsonElement("{}")))
        assertNull(PortalOverviewParser.fuistLibraryCount(Json.parseToJsonElement("""{"count":0,"borrowCount":4}""")))
        assertNull(PortalOverviewParser.fuistLibraryCount(Json.parseToJsonElement("""{"count":-1}""")))
    }

    @Test fun officialProfileUsesNicknameAndLoginIdentifierFields() {
        val data = Json.parseToJsonElement("""{"nc":"Sample nickname","yhm":"mock-account","jsmc":"Student","bmmc":"Example department"}""")
        val profile = PortalOverviewParser.profile(data)
        assertEquals("Sample nickname", profile?.displayName)
        assertEquals("mock-account", profile?.userId)
        val basic = FuistPortalParser.parseBasicInfo("""{"error_code":0,"data":$data}""")
        assertEquals("Sample nickname", basic?.name)
        assertEquals("Example department", basic?.department)
    }
}
