package com.japt.pocket.v2.data.fuist

import com.japt.pocket.v2.core.config.SchoolConfig
import com.japt.pocket.v2.data.auth.FuistCasClient
import com.japt.pocket.v2.data.library.LibsysOpacParser
import com.japt.pocket.v2.data.portal.FuistPortalParser
import com.japt.pocket.v2.data.xiaoyi.XiaoyiHttpClient
import com.japt.pocket.v2.domain.schedule.ScheduleDefaults
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FuistAdaptersTest {
    @Test
    fun portalGroupsContainTeachingApplications() {
        val apps = FuistPortalParser.parseAppList(
            """{"data":[{"items":[{"mc":"教务系统","ywxturl":"http://jw.fzfu.edu.cn/jwglxt/xtgl/index_initMenu.html"}]}]}"""
        )
        assertEquals("教务系统", apps.single().name)
        assertEquals("http://jw.fzfu.edu.cn/jwglxt/xtgl/index_initMenu.html", apps.single().url)
    }


    @Test
    fun onlyAcceptTicketsForExactPortalCallback() {
        val service = SchoolConfig.PORTAL_HOME
        assertEquals("ST-test", FuistCasClient.serviceTicket("$service?ticket=ST-test", service))
        for (url in listOf(service, "$service?ticket=", "$service?ticket=ST-a&ticket=ST-b",
            "$service/other?ticket=ST-a", "https://example.org/?ticket=ST-a",
            service.replace("https:", "http:") + "?ticket=ST-a")) {
            assertEquals(null, FuistCasClient.serviceTicket(url, service))
        }
    }

    @Test
    fun smsErrorAfterEmptyPasswordErrorIsVisible() {
        assertEquals("验证码错误", FuistCasClient.extractErrorMessage(
            """<p id="errormsg"> </p><p id="smsErrorMsg">验证码错误</p>"""
        ))
    }

    @Test
    fun portalBalanceAcceptsZeroAndRejectsUnknown() {
        val parser = com.japt.pocket.v2.data.portal.PortalOverviewParser
        assertEquals(0.0, parser.cardBalance(Json.parseToJsonElement("""{"ye":0}""")))
        assertEquals(null, parser.cardBalance(Json.parseToJsonElement("""{"unknown":1}""")))
    }


    @Test
    fun schoolConfigPointsToVerifiedFuistEndpointsAndFeatureFlags() {
        assertEquals("福外口袋", SchoolConfig.APP_NAME)
        assertEquals("https://portal.fzfu.edu.cn/cas/login", SchoolConfig.CAS_LOGIN_URL)
        assertEquals("https://cas.fzfu.edu.cn/personal-center", SchoolConfig.PORTAL_HOME)
        assertEquals("https://jw.fzfu.edu.cn/jwglxt", SchoolConfig.ZF_BASE)
        assertEquals("N358105", SchoolConfig.ZF_EXAM_GNMKDM)
        assertEquals("N253512", SchoolConfig.ZF_COURSE_SELECT_GNMKDM)
        assertEquals("https://netlib.fzfu.com/opac/search.php", SchoolConfig.LIBRARY_URL)
        assertEquals("https://webapp.xiaofubao.com/", SchoolConfig.XIAOFUBAO_WEBAPP_URL)
        assertFalse(SchoolConfig.ENABLE_QZXY)
        assertFalse(SchoolConfig.ENABLE_ELECTRICITY)
        assertFalse(SchoolConfig.ENABLE_CHARGING)
        assertTrue(SchoolConfig.ENABLE_XIAOYI)
        assertTrue(SchoolConfig.ENABLE_QIEKJ)
        assertTrue(SchoolConfig.ENABLE_CAMPUS_CARD)
        assertFalse(SchoolConfig.PORTAL_ORIGIN.contains("japt.com.cn"))
        assertFalse(SchoolConfig.ZF_ORIGIN.contains("japt.com.cn"))
        assertFalse(SchoolConfig.CAS_BASE.contains("japt.com.cn"))
    }

    @Test
    fun fuistBellScheduleMatchesVerified11Periods() {
        val slots = ScheduleDefaults.DEFAULT_SLOTS
        assertEquals(11, slots.size)
        assertEquals("08:25", slots.first().start)
        assertEquals("09:10", slots.first().end)
        assertEquals("13:55", slots[4].start)
        assertEquals("17:20", slots[7].end)
        assertEquals("18:30", slots[8].start)
        assertEquals("20:55", slots.last().end)
    }

    @Test
    fun fuistCasClientParsesPublicKeyExecutionAndEncryptsRsa() {
        val pub = FuistCasClient.parsePublicKey("""{"modulus":"00c3","exponent":"03"}""")
        assertNotNull(pub)
        assertEquals("00c3", pub!!.modulusHex)
        assertEquals("03", pub.exponentHex)

        val exec = FuistCasClient.extractExecution(
            """<input type="hidden" name="execution" value="e1s1_token_abc" />""",
        )
        assertEquals("e1s1_token_abc", exec)

        val cipher = FuistCasClient.encryptZhengfangRsa("A", pub)
        assertEquals(4, cipher.length)
        assertTrue(cipher.all { it in '0'..'9' || it in 'a'..'f' })

        assertTrue(FuistCasClient.parseSmsSendResponse("success") is com.japt.pocket.v2.data.auth.FuistSmsResult.Sent)
        val smsClient = FuistCasClient(okhttp3.OkHttpClient())
        assertEquals(
            "https://portal.fzfu.edu.cn/cas/v2/services/sedsms?mobile=13800000000&randCode=tac_id_123",
            smsClient.buildSmsSendUrl("13800000000", "tac_id_123"),
        )
        assertTrue(FuistCasClient.parseSmsSendResponse("valid") is com.japt.pocket.v2.data.auth.FuistSmsResult.Sent)
        assertTrue(
            FuistCasClient.parseSmsSendResponse("codeEmpty") is com.japt.pocket.v2.data.auth.FuistSmsResult.SliderRequired,
        )
        assertTrue(
            FuistCasClient.parseSmsSendResponse("mobileError") is com.japt.pocket.v2.data.auth.FuistSmsResult.Failure,
        )
        assertEquals(
            "用户名或密码错误",
            FuistCasClient.extractErrorMessage("""<span id="errormsg">用户名或密码错误</span>"""),
        )
    }

    @Test
    fun homeQuickActionsNeverReintroduceDisabledModules() {
        val legacy = listOf(
            com.japt.pocket.v2.feature.home.HomeQuickAction.ELECTRICITY,
            com.japt.pocket.v2.feature.home.HomeQuickAction.GRADES,
            com.japt.pocket.v2.feature.home.HomeQuickAction.QZXY_WATER,
            com.japt.pocket.v2.feature.home.HomeQuickAction.CAMPUS_CODE,
            com.japt.pocket.v2.feature.home.HomeQuickAction.XIAOYI,
        )
        val normalized = com.japt.pocket.v2.feature.home.HomeQuickActions.normalize(legacy)
        assertEquals(com.japt.pocket.v2.feature.home.HomeQuickActions.SLOT_COUNT, normalized.size)
        assertEquals(com.japt.pocket.v2.feature.home.HomeQuickAction.GRADES, normalized[0])
        assertEquals(com.japt.pocket.v2.feature.home.HomeQuickAction.XIAOYI, normalized[1])
        assertFalse(com.japt.pocket.v2.feature.home.HomeQuickAction.ELECTRICITY in normalized)
        assertFalse(com.japt.pocket.v2.feature.home.HomeQuickAction.QZXY_WATER in normalized)
        assertFalse(com.japt.pocket.v2.feature.home.HomeQuickAction.CAMPUS_CODE in normalized)

        val encoded = com.japt.pocket.v2.feature.home.HomeQuickActions.encode(legacy)
        assertFalse(encoded.contains("electricity"))
        assertFalse(encoded.contains("qzxy_water"))

        val decoded = com.japt.pocket.v2.feature.home.HomeQuickActions.decode("electricity,grades,qzxy_water,xiaoyi,campus_code")
        assertFalse(com.japt.pocket.v2.feature.home.HomeQuickAction.ELECTRICITY in decoded)
        assertEquals(com.japt.pocket.v2.feature.home.HomeQuickAction.GRADES, decoded[0])

        val replaced = com.japt.pocket.v2.feature.home.HomeQuickActions.replace(
            normalized,
            0,
            com.japt.pocket.v2.feature.home.HomeQuickAction.ELECTRICITY,
        )
        assertFalse(com.japt.pocket.v2.feature.home.HomeQuickAction.ELECTRICITY in replaced)
    }

    @Test
    fun xiaoyiHttpClientParsesOfficialEnvelopesAndLogin() {
        val env = Json.parseToJsonElement(
            """{"success":1,"msg":"ok","rsObj":{"phone":"13800000000","token":"tok_xyz","nickname":"小依用户"}}""",
        ).jsonObject
        val rs = XiaoyiHttpClient.unwrapElement(env)!!.jsonObject
        val login = XiaoyiHttpClient.parseLoginResult("13800000000", rs, "")
        assertEquals("tok_xyz", login.token)
        assertEquals("小依用户", login.nickname)
        assertEquals("e10adc3949ba59abbe56e057f20f883e", XiaoyiHttpClient.md5Hex("123456"))
    }

    @Test
    fun fuistPortalParserHandlesRealEndpointShapes() {
        assertEquals(12, FuistPortalParser.parseCurrentWeek("""{"code":200,"data":12}"""))
        assertEquals(5, FuistPortalParser.parseCurrentWeek("""{"data":{"week":"5"}}"""))
        assertEquals(3, FuistPortalParser.parseLibraryBorrowCount("""{"data":{"count":3}}"""))
        assertFalse(FuistPortalParser.parseHasCampusCardInfo("""{"code":200,"data":[]}"""))
        assertTrue(FuistPortalParser.parseHasCampusCardInfo("""{"code":200,"data":[{"cardNo":"1001"}]}"""))

        val info = FuistPortalParser.parseBasicInfo("""{"data":{"xm":"林同学","dwmc":"大数据学院","jsmc":"本科生"}}""")
        assertNotNull(info)
        assertEquals("林同学", info!!.name)
        assertEquals("大数据学院", info.department)

        val apps = FuistPortalParser.parseAppList(
            """{"data":[{"id":"1","yymc":"教学管理服务平台","yylbmc":"教育教学","sldw":"教务处","yylj":"http://jw.fzfu.edu.cn/jwglxt/xtgl/index_initMenu.html"}]}""",
        )
        assertEquals(1, apps.size)
        assertEquals("教学管理服务平台", apps[0].name)

        val services = FuistPortalParser.parseServiceList(
            """{"data":[{"id":"s1","fwmc":"考试查询","flmc":"教学服务","sldw":"教务处","fwlj":"http://jw.fzfu.edu.cn/jwglxt/kwgl/kscx_cxXsksxxIndex.html?gnmkdm=N358105&layout=default"}]}""",
        )
        assertEquals(1, services.size)
        assertEquals("考试查询", services[0].name)
    }

    @Test
    fun libsysOpacParserBuildsSearchUrlAndParsesBookList() {
        val url = LibsysOpacParser.buildSearchUrl("算法导论", page = 2)
        assertTrue(url.startsWith("https://netlib.fzfu.com/opac/openlink.php?"))
        assertTrue(url.contains("page=2"))
        assertTrue(url.contains("strSearchType=title"))

        val html = """
            <ol id="search_book_list">
              <li class="book_list_info">
                <h3><span>1.中文图书</span><a href="item.php?marc_no=0001234567">算法导论</a></h3>
                <p><span>馆藏复本：5 <br/> 可借复本：2 </span>Thomas H. Cormen 著</p>
                <a href="item.php?marc_no=0001234567">TP301.6/12</a>
              </li>
            </ol>
        """.trimIndent()
        val books = LibsysOpacParser.parseSearchResults(html)
        assertEquals(1, books.size)
        assertEquals("0001234567", books[0].marcNo)
        assertEquals("算法导论", books[0].title)
        assertEquals("https://netlib.fzfu.com/opac/item.php?marc_no=0001234567", books[0].detailUrl)
        assertEquals(5, books[0].totalCount)
        assertEquals(2, books[0].availableCount)
    }
}
