package com.japt.pocket.v2.data.xiaoyi

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.japt.pocket.v2.domain.xiaoyi.XiaoyiLaunchResult
import com.japt.pocket.v2.domain.xiaoyi.XiaoyiLauncher

/**
 * 小依洗衣平台唤起适配器：优先尝试已安装的官方 App，未安装时引导拉起微信进入「小依洗衣」小程序。
 * 不收集或代理任何支付凭据。
 */
class XiaoyiLauncherAdapter(
    private val context: Context,
) : XiaoyiLauncher {

    override fun launchOfficialEntry(): XiaoyiLaunchResult {
        for (pkg in OFFICIAL_PACKAGES) {
            val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: continue
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }.onSuccess {
                return XiaoyiLaunchResult.OpenedApp
            }
        }
        val weChat = launchWeChat()
        if (weChat !is XiaoyiLaunchResult.Unavailable) return weChat
        val web = Intent(Intent.ACTION_VIEW, Uri.parse(OFFICIAL_SITE))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(web) }.onSuccess {
            return XiaoyiLaunchResult.OpenedOfficialSite
        }
        return XiaoyiLaunchResult.Unavailable("无法打开小依洗衣，请在浏览器访问官方入口 $OFFICIAL_SITE")
    }

    override fun launchWeChat(): XiaoyiLaunchResult {
        val weixin = Intent(Intent.ACTION_VIEW, Uri.parse("weixin://"))
            .setPackage("com.tencent.mm")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(weixin) }.onSuccess {
            return XiaoyiLaunchResult.OpenedWeChat
        }
        return XiaoyiLaunchResult.Unavailable("未检测到小依洗衣 App 或微信，请先安装后再试")
    }

    companion object {
        internal const val OFFICIAL_PACKAGE = "com.sys.washmashine"
        internal const val OFFICIAL_SITE = "https://www.qtx2015.com/"
        private val OFFICIAL_PACKAGES = listOf(OFFICIAL_PACKAGE)
    }
}
