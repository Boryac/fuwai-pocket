package com.japt.pocket.v2.domain.yixiaoyuan

/**
 * 易校园（校付宝 / 正元智慧）纯领域模型。
 *
 * 福州外语外贸学院校园卡与部分宿舍/后勤服务通过「福州外语外贸学院服务号 -> 校园服务」
 * 跳转至易校园微信 H5（需微信 OAuth 授权）或易校园官方 App。
 */
data class YiXiaoyuanService(
    val id: String,
    val title: String,
    val summary: String,
)

sealed interface YiXiaoyuanLaunchResult {
    data object OpenedApp : YiXiaoyuanLaunchResult
    data object OpenedWeChat : YiXiaoyuanLaunchResult
    data object OpenedOfficialSite : YiXiaoyuanLaunchResult
    data class Unavailable(val message: String) : YiXiaoyuanLaunchResult
}

interface YiXiaoyuanLauncher {
    fun launchOfficialApp(): YiXiaoyuanLaunchResult
    fun launchWeChat(): YiXiaoyuanLaunchResult
}
