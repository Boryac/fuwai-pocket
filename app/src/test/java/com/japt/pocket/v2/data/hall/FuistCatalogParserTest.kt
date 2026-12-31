package com.japt.pocket.v2.data.hall

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class FuistCatalogParserTest {
    @Test fun applicationGroupsUseOfficialNamesWithoutRetainingUrls() {
        val parsed = FuistCatalogParser.applicationCatalog(Json.parseToJsonElement("""[{"typeName":"Teaching","items":[{"mc":"Example app","ywxturl":"https://example.invalid/unsafe"}]}]"""))!!
        assertEquals(FuistCatalogStatus.LOADED, parsed.status)
        assertEquals(1, parsed.count)
        assertEquals(FuistCatalogEntry("Example app", "Teaching"), parsed.entries.single())
        assertFalse(parsed.toString().contains("example.invalid"))
        assertNull(FuistCatalogParser.applicationCatalog(Json.parseToJsonElement("""[{"typeName":"Teaching","items":[{"ywxturl":"https://example.invalid"}]}]""")))
    }
    @Test fun servicesRequireExplicitNamesAndCapPreviewNotCount() {
        val data = Json.parseToJsonElement("""[{"fwid":"f1","fwmc":"Example 1","blmsmc":"Online"},{"fwid":"f2","fwmc":"Example 2"}]""")
        val result = FuistCatalogParser.serviceCatalog(data, 1)!!
        assertEquals(2, result.count)
        assertEquals(1, result.entries.size)
        assertEquals(0, FuistCatalogParser.serviceCatalog(Json.parseToJsonElement("[]"))?.count)
        assertNull(FuistCatalogParser.serviceCatalog(Json.parseToJsonElement("""[{"fwid":"f1"}]""")))
    }
    @Test fun onlyUniqueRoleTargetIntersectionMayBeQueried() {
        fun targets(raw: String) = Json.parseToJsonElement(raw)
        val role = targets("""[{"fwdxid":"mock-a"},{"fwdxid":"mock-b"}]""")
        assertEquals("mock-b", FuistCatalogParser.uniqueRoleTarget(role, targets("""[{"fwdxid":"mock-b"},{"fwdxid":"mock-c"}]""")))
        assertNull(FuistCatalogParser.uniqueRoleTarget(role, role))
        assertNull(FuistCatalogParser.uniqueRoleTarget(role, targets("[]")))
        assertNull(FuistCatalogParser.uniqueRoleTarget(targets("""[{"fwdxid":true}]"""), targets("""[{"fwdxid":true}]""")))
    }
}
