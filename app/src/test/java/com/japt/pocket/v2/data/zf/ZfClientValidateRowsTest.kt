package com.japt.pocket.v2.data.zf

import com.japt.pocket.v2.core.error.AppError
import com.japt.pocket.v2.core.network.AppUserAgent
import com.japt.pocket.v2.data.auth.AuthSessionController
import io.mockk.mockk
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ZfClientValidateRowsTest {
    @org.junit.Test
    fun malformedDiagnosticShapeNeverIncludesRawScalarOrDynamicKey() {
        val secret = "SYNTHETIC_PRIVATE_TOKEN"
        val scalar = zfResponseDiagnosticShape(kotlinx.serialization.json.JsonPrimitive(secret))
        org.junit.Assert.assertTrue(scalar.contains("string(len="))
        org.junit.Assert.assertFalse(scalar.contains(secret))
        val obj = zfResponseDiagnosticShape(kotlinx.serialization.json.Json.parseToJsonElement(
            """{"StudentPrivateName":"$secret","status":"UNVERIFIED_PRIVATE_VALUE"}""",
        ))
        org.junit.Assert.assertTrue(obj.contains("status:string"))
        org.junit.Assert.assertTrue(obj.contains("redacted:string"))
        org.junit.Assert.assertFalse(obj.contains("StudentPrivateName"))
        org.junit.Assert.assertFalse(obj.contains(secret))
        org.junit.Assert.assertFalse(obj.contains("UNVERIFIED_PRIVATE_VALUE"))
    }

    @Test
    fun examIndexUsesGenericSecureUrlAndRequiresExplicitSelection() = kotlinx.coroutines.runBlocking {
        val auth = mockk<AuthSessionController>(relaxed = true)
        io.mockk.every { auth.authorizedZfCookies() } returns null
        io.mockk.every { auth.zfSessionVersion } returns kotlinx.coroutines.flow.MutableStateFlow(1L)
        val requested = mutableListOf<String>()
        val html = """<select name="xnm"><option value="2026" selected>2026</option></select><select id="xqm"><option value="12" selected="selected">2</option></select>"""
        val client = ZfClient(
            http = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                requested.add(request.url.toString())
                org.junit.Assert.assertEquals("GET", request.method)
                okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200).message("OK")
                    .body(okhttp3.ResponseBody.create(null, html)).build()
            }.build(),
            authSession = auth,
            uaHolder = mockk<AppUserAgent>(relaxed = true),
        )
        assertEquals("2026" to "12", client.fetchExamActiveTerm())
        assertEquals(listOf(
            com.japt.pocket.v2.core.config.SchoolConfig.ZF_HOME_URL,
            "https://jw.fzfu.edu.cn/jwglxt/kwgl/kscx_cxXsksxxIndex.html?gnmkdm=N358105&layout=default",
        ), requested)
    }

    @Test
    fun examIndexMissingAmbiguousOrMisnamedSelectionsNeverInferTerm() {
        val year = """<select name="xnm"><option selected value="2026">2026</option></select>"""
        val term = """<select id="xqm"><option value="12" selected>2</option></select>"""
        assertEquals("2026" to "12", ZfExamParser.parseSelectedExamTerm(year + term))
        listOf(
            year,
            year + term.replace(" selected", ""),
            year.replace("xnm", "xnm_other") + term,
            year + term.replace(" selected", " data-selected='true'"),
            year + term.replace("</select>", "<option value='3' selected>1</option></select>"),
            "<!--$year$term-->",
            "<script>$year$term</script>",
            year + term + term,
        ).forEach { org.junit.Assert.assertNull(ZfExamParser.parseSelectedExamTerm(it)) }
    }

    @Test
    fun transientAndPermissionErrorsDoNotInvalidateSessions() {
        val client = newClient()
        for (code in listOf(302, 403, 429, 500, 502, 503, 910)) {
            assertFalse(client.isSessionReject(code, ""))
        }
        assertFalse(client.isSessionReject(200, """<form name="query"><input name="xnm"></form>"""))
        assertTrue(client.isSessionReject(200, """<form><input name="yhm"><input name="mm"></form>"""))
    }

    @Test
    fun failedQueryKeepsCookiesAndDoesNotReplayPasswords() {
        for (code in listOf(403, 500, 503)) {
            val auth = mockk<AuthSessionController>(relaxed = true)
            io.mockk.every { auth.authorizedZfCookies() } returns null
            io.mockk.every { auth.zfSessionVersion } returns kotlinx.coroutines.flow.MutableStateFlow(1L)
            val methods = mutableListOf<String>()
            val http = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                methods.add(request.method)
                val probe = request.method == "GET"
                okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(if (probe) 200 else code).message("test")
                    .body(okhttp3.ResponseBody.create(null, if (probe) "<html>教务</html>" else "")).build()
            }.build()
            val client = ZfClient(http, auth, mockk<AppUserAgent>(relaxed = true))
            val error = assertThrows(AppError.Server::class.java) {
                kotlinx.coroutines.runBlocking { client.fetchKb("2026", "3") }
            }
            assertEquals(code, error.code)
            assertEquals(listOf("GET", "POST"), methods)
            io.mockk.coVerify(exactly = 0) { auth.trySilentReloginZf() }
            io.mockk.verify(exactly = 0) { auth.markZfSessionLost(any()) }
        }
    }

    @Test
    fun staleProbeCannotClearNewSessionOrQueryAnotherAccount() {
        val auth = mockk<AuthSessionController>(relaxed = true)
        val version = kotlinx.coroutines.flow.MutableStateFlow(1L)
        io.mockk.every { auth.authorizedZfCookies() } returns null
        io.mockk.every { auth.zfSessionVersion } returns version
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            assertEquals("GET", chain.request().method)
            version.value = 2L
            okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(401).message("test").body(okhttp3.ResponseBody.create(null, "")).build()
        }.build()
        val client = ZfClient(http, auth, mockk<AppUserAgent>(relaxed = true))
        assertThrows(AppError.Business::class.java) {
            kotlinx.coroutines.runBlocking { client.fetchKb("2026", "3") }
        }
        io.mockk.coVerify(exactly = 0) { auth.trySilentReloginZf() }
        io.mockk.verify(exactly = 0) { auth.markZfSessionLost(any()) }
    }

    private fun newClient(): ZfClient = ZfClient(
        http = OkHttpClient(),
        authSession = mockk(relaxed = true),
        uaHolder = mockk(relaxed = true),
    )

    @Test
    fun `accepts paginated totalResult zero without items array`() {
        val client = newClient()
        val raw = """{"currentPage":1,"currentResult":0,"entityOrField":false,"limit":100,"pageSize":100,"showCount":100,"sorts":[],"totalCount":0,"totalPage":0,"totalResult":0}"""
        assertEquals(raw, client.validateRowsJson(raw, "成绩"))
        val checked = ZfGradeParser.parseChecked(raw)
        assertTrue(checked is ZfRowsResult.Data)
        assertTrue((checked as ZfRowsResult.Data).value.isEmpty())
    }

    @Test
    fun `accepts items null when totalPage and currentResult are zero`() {
        val client = newClient()
        val raw = """{"currentPage":1,"currentResult":0,"items":null,"totalPage":0}"""
        assertEquals(raw, client.validateRowsJson(raw, "成绩"))
        assertTrue(ZfGradeParser.parseChecked(raw) is ZfRowsResult.Data)
    }

    @Test
    fun `accepts custom wrapper key containing real grade rows`() {
        val client = newClient()
        val raw = """{"cjData":[{"kcmc":"高等数学","bfzcj":"92","jd":"4.2","xf":"4.0"}]}"""
        assertEquals(raw, client.validateRowsJson(raw, "成绩"))
        val grades = ZfGradeParser.parse(raw)
        assertEquals(1, grades.size)
        assertEquals("高等数学", grades[0].name)
    }

    @Test
    fun `surfaces business error message instead of missing rows container`() {
        val client = newClient()
        val raw = """{"flag":"false","msg":"请先完成教学评价后再查询成绩"}"""
        val err = assertThrows(AppError.Business::class.java) {
            client.validateRowsJson(raw, "成绩")
        }
        assertTrue(err.message.orEmpty().contains("教学评价"))
    }

    @Test
    fun `still rejects unrelated empty array envelope AS-01`() {
        val client = newClient()
        val fakeEmpty = """{"foo":[],"msg":"未知错误"}"""
        assertThrows(AppError.Parse::class.java) {
            client.validateRowsJson(fakeEmpty, "成绩")
        }
    }

    @Test
    fun `surfaces primitive permission denied string as friendly business error`() {
        val client = newClient()
        val raw = "\"没有访问权限!\""
        val err = assertThrows(AppError.Business::class.java) {
            client.validateRowsJson(raw, "成绩")
        }
        assertTrue(err.message.orEmpty().contains("未开放成绩查询权限"))
        assertTrue(err.message.orEmpty().contains("没有访问权限"))
        val parsed = ZfGradeParser.parseChecked(raw)
        assertTrue(parsed is ZfRowsResult.Failure)
        assertEquals("没有访问权限!", (parsed as ZfRowsResult.Failure).message)
    }

    @Test
    fun `surfaces primitive business message string instead of missing rows container`() {
        val client = newClient()
        val raw = "\"请先完成本学期教学评价\""
        val err = assertThrows(AppError.Business::class.java) {
            client.validateRowsJson(raw, "成绩")
        }
        assertEquals("请先完成本学期教学评价", err.message)
    }

    @Test
    fun `isSessionReject detects JSON session timeout envelopes for silent relogin`() {
        val client = newClient()
        assertTrue(client.isSessionReject(200, """{"msg":"会话超时，请重新登录"}"""))
        assertTrue(client.isSessionReject(200, """{"code":"401","message":"未登录"}"""))
        assertFalse(client.isSessionReject(200, """{"items":[{"kcmc":"未登录安全导论","bfzcj":"90"}]}"""))
    }
}
