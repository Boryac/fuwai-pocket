package com.japt.pocket.v2.data.hall

import com.japt.pocket.v2.core.config.SchoolConfig

internal object ServiceHallAccessPolicy {
    // Legacy hall routes require their original configured backend. FUIST does
    // not configure these endpoints. The school's official SPA owns its workflow/auth.
    fun nativeConfigured(
        flowLabel: String = SchoolConfig.PORTAL_APP_LABEL_FLOW,
        systemLabel: String = SchoolConfig.PORTAL_APP_LABEL_SYSTEM,
        holidayBase: String = SchoolConfig.YDXG_BASE,
    ): Boolean = flowLabel.isNotBlank() && systemLabel.isNotBlank() && holidayBase.isNotBlank()

    data class OfficialPage(val title: String, val description: String, val url: String)
    val officialPages = listOf(
        OfficialPage("办事大厅", "校内办事与流程", SchoolConfig.PORTAL_OFFICE_HALL_URL),
        OfficialPage("服务中心", "服务查询", SchoolConfig.PORTAL_SERVICE_CENTER_URL),
        OfficialPage("业务直通车", "校内业务系统", SchoolConfig.PORTAL_APP_CENTER_URL),
    )
}
