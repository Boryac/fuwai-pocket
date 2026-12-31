package com.japt.pocket.v2.data.yixiaoyuan

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.japt.pocket.v2.domain.yixiaoyuan.YiXiaoyuanLaunchResult
import com.japt.pocket.v2.domain.yixiaoyuan.YiXiaoyuanLauncher

/**
 * 易校园（校付宝）平台唤起适配器：优先拉起已安装的「易校园」官方 App，
 * 未安装时拉起微信引导进入「福州外语外贸学院服务号 -> 校园服务」。
 * 不代理支付，不绕过微信 OAuth 授权。
 */
class YiXiaoyuanLauncherAdapter(
    private val context: Context,
) : YiXiaoyuanLauncher {

    override fun launchOfficialApp(): YiXiaoyuanLaunchResult {
        for (pkg in OFFICIAL_PACKAGES) {
            val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: continue
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }.onSuccess {
                return YiXiaoyuanLaunchResult.OpenedApp
            }
        }
        val weChat = launchWeChat()
        if (weChat !is YiXiaoyuanLaunchResult.Unavailable) return weChat
        val web = Intent(Intent.ACTION_VIEW, Uri.parse(OFFICIAL_SITE))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(web) }.onSuccess {
            return YiXiaoyuanLaunchResult.OpenedOfficialSite
        }
        return YiXiaoyuanLaunchResult.Unavailable("无法打开易校园，请在浏览器访问官方入口 $OFFICIAL_SITE")
    }

    override fun launchWeChat(): YiXiaoyuanLaunchResult {
        val weixin = Intent(Intent.ACTION_VIEW, Uri.parse("weixin://"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(weixin) }.onSuccess {
            return YiXiaoyuanLaunchResult.OpenedWeChat
        }
        return YiXiaoyuanLaunchResult.Unavailable("未检测到易校园 App 或微信，请先安装后再试")
    }

    companion object {
        internal const val OFFICIAL_PACKAGE = "cn.com.yunma.school.app"
        internal const val OFFICIAL_SITE = "https://h5.xiaofubao.com/app"
        private val OFFICIAL_PACKAGES = listOf(OFFICIAL_PACKAGE)
    }
}
