package com.japt.pocket.v2.core.config

/**
 * 福州外语外贸学院（FUIST）各业务系统地址与配置唯一来源。
 *
 * 已基于内置浏览器实测探测（portal.fzfu.edu.cn/cas、cas.fzfu.edu.cn API、
 * jw.fzfu.edu.cn 正方全量 gnmkdm、netlib.fzfu.com 汇文 OPAC）写入真实端点。
 */
object SchoolConfig {

    // ── 基础品牌与地理信息 ──────────────────────────────────────────────────────
    const val APP_NAME = "福外口袋"
    const val SCHOOL_NAME = "福州外语外贸学院"
    const val SCHOOL_SHORT_NAME = "福外"
    const val SCHOOL_ADDRESS = "福建省福州市长乐区首占新区育环路28号"
    const val SCHOOL_ROOT_DOMAIN = "fzfu.edu.cn"
    val SCHOOL_ALLOWED_DOMAINS: Set<String> = setOf("fzfu.edu.cn", "fzfu.com")
    const val SCHOOL_CAMPUS_CODE_NAME = "福外码"
    const val DEFAULT_CAMPUS_CITY = "福州"
    const val DEFAULT_CAMPUS_BUS_CITY_ID = "047"
    const val CAMPUS_TRANSPORT_GUIDE_URL = "https://www.fzfu.edu.cn/bigdata/info/1052/5131.htm"
    const val MAP_SEARCH_CITY = "福州 长乐"
    const val DEFAULT_CAMPUS_LAT = 25.96
    const val DEFAULT_CAMPUS_LNG = 119.52

    // ── 0. 智慧门户（i福外 SPA，已实测） ────────────────────────────────────────
    const val PORTAL_HOST = "cas.fzfu.edu.cn"
    const val PORTAL_PORT = 443
    const val PORTAL_ORIGIN = "https://cas.fzfu.edu.cn"
    const val PORTAL_HOME = "$PORTAL_ORIGIN/personal-center"
    const val PORTAL_OFFICE_HALL_URL = "$PORTAL_ORIGIN/office-hall"
    const val PORTAL_SERVICE_CENTER_URL = "$PORTAL_ORIGIN/serviceCenter"
    const val PORTAL_APP_CENTER_URL = "$PORTAL_ORIGIN/application-center"
    const val PORTAL_SSO_PATH = ""
    const val PORTAL_SSO_URL = "$PORTAL_HOME"
    const val PORTAL_CARD_HASH = ""
    const val PORTAL_WEATHER_CITY = "长乐区"
    const val PORTAL_TIMETABLE_CARD_ID = ""
    const val PORTAL_APP_LABEL_FLOW = ""
    const val PORTAL_APP_LABEL_SYSTEM = ""

    // ── 1. 统一身份认证（已实测：https://portal.fzfu.edu.cn/cas/login） ─────────
    const val CAS_HOST = "portal.fzfu.edu.cn"
    const val CAS_BASE = "https://portal.fzfu.edu.cn/cas"
    const val CAS_LOGIN_URL = "$CAS_BASE/login"
    const val CAS_DEFAULT_SERVICE = PORTAL_HOME
    const val CAS_PORTAL_SERVICE = PORTAL_HOME
    val CAS_LOCATION_HINTS: List<String> = listOf(
        "/cas/login",
        "/authserver/login",
        "lyuapServer/login",
        CAS_HOST,
    )

    // ── 1.5 校外 WebVPN（公开核验域名） ─────────────────────────────────────────
    // 学校官网 www.fzfu.edu.cn 页脚 VPN 链接；匿名 HTTPS 验证根路径 302 至 /portal/，后者 200。
    // 仅作为官方外部浏览器入口；未验证登录后的正方教务路径，不用该地址转发凭据。
    const val WEBVPN_BASE = "https://vpn.fzfu.edu.cn/"

    // ── 2. 一网通办 / 学工 / 离校 / 宿舍异动（已实测入口） ───────────────────────
    const val SWZX_HOST = ""
    const val PORTAL_BASE = ""
    const val BPM_UI_PATH = "/restfulBpm/"
    const val BPM_SSO_PATH = "/restfulBpm/shiro-cas"
    const val BPM_SSO_URL = ""
    const val BPM_LEAVE_PROCESS_ID = ""
    const val BPM_LEAVE_URL = ""
    const val BPM_LEAVE_HASH = ""

    const val YDXG_BASE = ""
    const val YDXG_SSO_URL = ""
    const val HOLIDAY_LEAVE_FALLBACK_LCID = ""

    const val ZYFWGL_BASE = ""
    const val ZYFWGL_SSO_URL = ""

    const val XG_PORTAL_URL = "https://xg.fzfu.edu.cn"
    const val LEAVE_SYSTEM_URL = "http://portal.fzfu.edu.cn/lxxt/lxgl/zzfw/index/slogin.html"
    const val DORM_CHANGE_URL = "http://portal.fzfu.edu.cn/xgxt/ydsqbase.do"
    const val SELF_PRINT_URL = "https://zzdy.fzfu.edu.cn/cas/managelogin.jsp"

    // ── 2.5 后勤综合服务（i福外未发现入口，默认关闭） ───────────────────────────
    const val BX_BASE = ""
    const val BX_SSO_URL = ""
    const val BX_IMG_PREFIX = ""

    // ── 3. 正方教务（已实测 HTTP + 全部 gnmkdm 与现有解析器 100% 吻合） ──────────
    // TLS 核验：https://jw.fzfu.edu.cn TLS 握手失败（服务端仅提供 HTTP），
    // 仅在 network_security_config.xml 对该单域名做最小化明文放行。
    const val ZF_ORIGIN = "http://jw.fzfu.edu.cn"
    const val ZF_SECURE_ORIGIN = "https://jw.fzfu.edu.cn"
    const val ZF_BASE = "$ZF_SECURE_ORIGIN/jwglxt"
    const val ZF_LOCAL_LOGIN_MARK = "login_slogin.html"
    const val ZF_LOGIN_URL = "$ZF_BASE/xtgl/$ZF_LOCAL_LOGIN_MARK"
    const val ZF_PUBLIC_KEY_PATH = "/xtgl/login_getPublicKey.html"
    const val ZF_PASSWORD_RETAKE_URL = "$ZF_BASE/pwdmgr/retake/index.zf"
    const val ZF_HOME_MARK = "index_initMenu.html"
    const val ZF_HOME_URL = "$ZF_BASE/xtgl/index_initMenu.html?jsdm=xs&echarts=1"

    const val ZF_SCHEDULE_URL = "$ZF_BASE/kbcx/xskbcx_cxXskbcxIndex.html?gnmkdm=N2151&layout=default"
    const val ZF_KB_PATH = "/kbcx/xskbcx_cxXsKb.html"
    const val ZF_KB_GNMKDM = "N2151"

    const val ZF_GRADE_URL = "$ZF_BASE/cjcx/cjcx_cxDgXscj.html?gnmkdm=N305005&layout=default"
    const val ZF_GRADE_PATH = "/cjcx/cjcx_cxDgXscj.html"
    const val ZF_GRADE_GNMKDM = "N305005"

    const val ZF_FREE_ROOM_URL = "$ZF_BASE/cdjy/cdjy_cxKxcdlb.html?gnmkdm=N2155&layout=default"
    const val ZF_FREE_ROOM_PATH = "/cdjy/cdjy_cxKxcdlb.html"
    const val ZF_FREE_ROOM_GNMKDM = "N2155"

    const val ZF_CLASSROOM_BOOKING_PATH = "/cdjy/cdjy_cxKxcdlb.html"
    const val ZF_CLASSROOM_BOOKING_GNMKDM = "N211205"
    const val ZF_CLASSROOM_BOOKING_URL = "$ZF_BASE$ZF_CLASSROOM_BOOKING_PATH?ymly=cdjysq&gnmkdm=$ZF_CLASSROOM_BOOKING_GNMKDM"
    const val ZF_CLASSROOM_BOOKING_SUBMIT_PATH = "/cdjy/cdjy_tjKxcd.html"

    const val ZF_CALENDAR_PATH = "/pkgl/xlglMobile_cxXlIndexForxs.html"
    const val ZF_CALENDAR_GNMKDM = "Y210501"
    const val ZF_CALENDAR_URL = "$ZF_BASE$ZF_CALENDAR_PATH?gnmkdm=$ZF_CALENDAR_GNMKDM&layout=default"

    const val ZF_PROFILE_PATH = "/xsxxxggl/xsgrxxwh_cxXsgrxx.html"
    const val ZF_PROFILE_GNMKDM = "N100801"
    const val ZF_PROFILE_URL = "$ZF_BASE$ZF_PROFILE_PATH?gnmkdm=$ZF_PROFILE_GNMKDM&layout=default"

    const val ZF_ENROLLED_PATH = "/xkcx/xkmdcx_cxXkmdcxIndex.html"
    const val ZF_ENROLLED_GNMKDM = "N255010"
    const val ZF_ENROLLED_URL = "$ZF_BASE$ZF_ENROLLED_PATH?gnmkdm=$ZF_ENROLLED_GNMKDM&layout=default"

    // 福外已实测开放自主选课（N253512）
    const val ZF_COURSE_SELECT_PATH = "/xsxk/zzxkyzb_cxZzxkYzbIndex.html"
    const val ZF_COURSE_SELECT_GNMKDM = "N253512"
    const val ZF_COURSE_SELECT_URL = "$ZF_BASE$ZF_COURSE_SELECT_PATH?gnmkdm=$ZF_COURSE_SELECT_GNMKDM&layout=default"

    const val ZF_WARNING_PATH = "/xjyj/xjyj_cxXjyjjdlb.html"
    const val ZF_WARNING_GNMKDM = "N105505"
    const val ZF_WARNING_URL = "$ZF_BASE/xjyj/xjyj_cxXjyjIndex.html?gnmkdm=$ZF_WARNING_GNMKDM&layout=default"

    const val ZF_EVAL_PATH = "/xspjgl/xspj_cxXspjIndex.html"
    const val ZF_EVAL_GNMKDM = "N401605"
    const val ZF_EVAL_URL = "$ZF_BASE$ZF_EVAL_PATH?doType=details&gnmkdm=$ZF_EVAL_GNMKDM&layout=default"

    // 福外已实测开放考试查询（N358105）
    const val ZF_EXAM_URL = "$ZF_BASE/kwgl/kscx_cxXsksxxIndex.html?gnmkdm=N358105&layout=default"
    const val ZF_EXAM_PATH = "/kwgl/kscx_cxXsksxxIndex.html"
    const val ZF_EXAM_GNMKDM = "N358105"

    // ── 4. 图书馆 OPAC（已实测：汇文 Libsys 系统） ─────────────────────────────
    const val LIBRARY_BASE = "https://netlib.fzfu.com"
    const val LIBRARY_SPACE_PATH = "/opac/search.php"
    const val LIBRARY_SSO_PATH = "/opac/search.php"
    const val LIBRARY_URL = "$LIBRARY_BASE$LIBRARY_SPACE_PATH"
    const val LIBRARY_SSO_URL = LIBRARY_URL

    // ── 5. 校园卡渠道（已确认：福州外语外贸学院服务号 -> 校付宝 / 易校园） ───────
    const val CAMPUS_CARD_PLATFORM_NAME = "校付宝（福州外语外贸学院服务号）"
    const val XIAOFUBAO_WEBAPP_URL = "https://webapp.xiaofubao.com/"
    // 以下 17wanxiao 常量仅为保留既有编译兼容，福外不使用完美校园；
    // WANXIAO_SCHOOL_CODE 为空时 CampusCodeRepository 全部入口立即返回/抛 NotConfigured。
    const val WANXIAO_ELEC_URL =
        "https://xqh5.17wanxiao.com/smartWaterAndElectricityService/SWAEServlet"
    const val WANXIAO_SCHOOL_CODE = ""
    const val WANXIAO_SCHOOL_NAME = SCHOOL_NAME
    const val WANXIAO_ECARD_HUB_LIGHT_URL = "https://hub.17wanxiao.com/bsacs/light.action"
    const val WANXIAO_ECARD_HUB_REDIRECT_URL = "https://hub.17wanxiao.com/bsacs/redirect.action"
    const val WANXIAO_ECARD_BOOTCALLBACK_URL = "https://ecardh5.17wanxiao.com/ecardh5/bootcallback"
    const val WANXIAO_VCARD_PAY_RESULT_WS_URL = "wss://vcmessage.17wanxiao.com/websocket/payresult"

    // ── 6. 官网通知公告与校园直达服务（已实测） ──────────────────────────────────
    const val NOTICE_SITE = "https://www.fzfu.edu.cn"
    const val OFFICIAL_SEARCH_URL = ""
    const val OFFICIAL_SEARCH_OWNER = ""
    const val OFFICIAL_SEARCH_SHOW_ID = ""
    const val CHAOXING_URL = "https://fzfu.fanya.chaoxing.com/portal"
    // 注意：jyb.fzfu.edu.cn 未加入 network_security_config.xml 明文放行名单，默认仅允许 HTTPS。
    const val EMPLOYMENT_URL = "https://jyb.fzfu.edu.cn/"
    const val IT_CENTER_URL = ""
    const val PRINCIPAL_MAIL_URL = ""
    const val JWC_DOWNLOADS_URL = ""

    // ── 7. 软件更新内置发布源（待填入福外口袋独立发布仓库） ──────────────────────
    const val UPDATE_GITHUB_REPO = ""
    const val UPDATE_GITHUB_MIRROR_PREFIX = "https://gh-proxy.com/"
    const val UPDATE_CLOUD_DRIVE_NAME = ""
    const val UPDATE_CLOUD_DRIVE_URL = ""
    const val UPDATE_CLOUD_DRIVE_CODE = ""

    // ── 8. /grill-me 已确认模块启用开关 ─────────────────────────────────────────
    const val ENABLE_QZXY = false
    const val ENABLE_ELECTRICITY = false
    const val ENABLE_CHARGING = false
    const val ENABLE_XIAOYI = true
    const val ENABLE_QIEKJ = true
    const val ENABLE_CAMPUS_CARD = true

    val portalConfigured: Boolean get() = PORTAL_ORIGIN.isNotBlank()
    /** Current verified iFUIST overview API, distinct from unsupported legacy portal SSO. */
    val fuistPortalOverviewConfigured: Boolean get() =
        PORTAL_HOST == "cas.fzfu.edu.cn" &&
            PORTAL_ORIGIN == "https://cas.fzfu.edu.cn" && PORTAL_HOME.isNotBlank()
    val bpmConfigured: Boolean get() = BPM_LEAVE_PROCESS_ID.isNotBlank() && PORTAL_BASE.isNotBlank()
    val swzxConfigured: Boolean get() = SWZX_HOST.isNotBlank() && PORTAL_BASE.isNotBlank()
    val logisticsConfigured: Boolean get() = BX_BASE.isNotBlank()
    val zfConfigured: Boolean get() = ZF_BASE.isNotBlank()
    val libraryConfigured: Boolean get() = LIBRARY_URL.isNotBlank()
    val noticeConfigured: Boolean get() = NOTICE_SITE.isNotBlank()
    val wanxiaoElecConfigured: Boolean get() = ENABLE_ELECTRICITY && WANXIAO_SCHOOL_CODE.isNotBlank()
    val chatEnabled: Boolean = false
    val servicesConfigured: Boolean get() = portalConfigured || swzxConfigured || logisticsConfigured
}
