package com.japt.pocket.v2.data

import com.japt.pocket.v2.data.xiaoyi.XiaoyiLauncherAdapter
import com.japt.pocket.v2.data.yixiaoyuan.YiXiaoyuanLauncherAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OfficialCampusAppLauncherTest {
    @Test
    fun xiaoyiWechatLaunchRestrictsIntentToWechatPackage() {
        val path = "src/main/java/com/japt/pocket/v2/data/xiaoyi/XiaoyiLauncherAdapter.kt"
        val source = listOf(File(path), File("app/$path")).first { it.isFile }.readText()
        assertTrue(Regex("""Intent\(Intent\.ACTION_VIEW, Uri\.parse\("weixin://"\)\)\s*\.setPackage\("com\.tencent\.mm"\)""").containsMatchIn(source))
    }

    @Test
    fun verifiedVendorPackageIdsHaveScopedManifestVisibility() {
        assertEquals("com.sys.washmashine", XiaoyiLauncherAdapter.OFFICIAL_PACKAGE)
        assertEquals("cn.com.yunma.school.app", YiXiaoyuanLauncherAdapter.OFFICIAL_PACKAGE)
        val manifest = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml"))
            .first { it.isFile }.readText()
        for (id in listOf(XiaoyiLauncherAdapter.OFFICIAL_PACKAGE, YiXiaoyuanLauncherAdapter.OFFICIAL_PACKAGE)) {
            assertTrue(manifest.contains("<package android:name=\"$id\""))
        }
        assertFalse(manifest.contains("android.permission.QUERY_ALL_PACKAGES"))
        assertFalse(manifest.contains("com.xiaofubao.student"))
        assertFalse(manifest.contains("com.zhengyuan.campus"))
        assertEquals("https://www.qtx2015.com/", XiaoyiLauncherAdapter.OFFICIAL_SITE)
        assertEquals("https://h5.xiaofubao.com/app", YiXiaoyuanLauncherAdapter.OFFICIAL_SITE)
    }
}
