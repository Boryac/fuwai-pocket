package com.japt.pocket.v2.domain.xiaoyi

/**
 * 小依洗衣（福州恰同学信息科技有限公司）纯领域模型。
 *
 * 当前阶段提供官方 App / 微信小程序安全唤起与常用洗涤模式指引；
 * 预留设备查询与订单状态模型，待后续抓包确认后无缝接入原生接口。
 */
data class XiaoyiWashProgram(
    val id: String,
    val title: String,
    val durationMinutes: Int,
    val summary: String,
)

sealed interface XiaoyiLaunchResult {
    data object OpenedApp : XiaoyiLaunchResult
    data object OpenedWeChat : XiaoyiLaunchResult
    data object OpenedOfficialSite : XiaoyiLaunchResult
    data class Unavailable(val message: String) : XiaoyiLaunchResult
}

interface XiaoyiLauncher {
    fun launchOfficialEntry(): XiaoyiLaunchResult
    fun launchWeChat(): XiaoyiLaunchResult
}
