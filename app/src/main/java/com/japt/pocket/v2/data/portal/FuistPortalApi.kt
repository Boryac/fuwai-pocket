package com.japt.pocket.v2.data.portal

import com.japt.pocket.v2.core.config.SchoolConfig
import com.japt.pocket.v2.core.json.AppJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 福州外语外贸学院 i福外个人中心（https://cas.fzfu.edu.cn）原生 JSON 数据模型与解析器。
 *
 * 所有端点路径均来自内置浏览器对已登录个人中心的只读实测：
 * - /api/basic/info
 * - /api/education/week
 * - /api/tsg/library/info
 * - /api/yikat/info
 * - /api/application/applicationListByRoleAndMc
 * - /api/service/all
 */
@Serializable
data class FuistBasicInfo(
    val name: String = "",
    val department: String = "",
    val roleName: String = "",
)

@Serializable
data class FuistPortalApp(
    val id: String = "",
    val name: String,
    val category: String = "",
    val department: String = "",
    val url: String,
)

@Serializable
data class FuistOnlineService(
    val id: String = "",
    val name: String,
    val category: String = "",
    val department: String = "",
    val url: String,
)

@Serializable
data class FuistPortalSummary(
    val currentWeek: Int? = null,
    val borrowedBookCount: Int? = null,
    val hasCampusCardRecord: Boolean = false,
)

object FuistPortalParser {
    private val json = AppJson.Lenient

    fun parseCurrentWeek(raw: String): Int? {
        val root = runCatching { json.parseToJsonElement(raw) }.getOrNull() ?: return null
        val obj = root as? JsonObject ?: return null
        val data = obj["data"]
        return when (data) {
            is JsonPrimitive -> data.intOrNull ?: data.contentOrNull?.toIntOrNull()
            is JsonObject -> firstInt(data, "week", "currentWeek", "zc", "dqzc")
            else -> firstInt(obj, "week", "currentWeek", "zc", "dqzc")
        }?.takeIf { it in 1..40 }
    }

    fun parseLibraryBorrowCount(raw: String): Int? {
        val root = runCatching { json.parseToJsonElement(raw) }.getOrNull() ?: return null
        val obj = root as? JsonObject ?: return null
        val data = obj["data"]
        return when (data) {
            is JsonPrimitive -> data.intOrNull ?: data.contentOrNull?.toIntOrNull()
            is JsonObject -> firstInt(data, "count", "borrowCount", "total", "num")
            else -> firstInt(obj, "count", "borrowCount", "total", "num")
        }?.takeIf { it >= 0 }
    }

    fun parseHasCampusCardInfo(raw: String): Boolean {
        val root = runCatching { json.parseToJsonElement(raw) }.getOrNull() ?: return false
        val obj = root as? JsonObject ?: return false
        return when (val data = obj["data"]) {
            is JsonArray -> data.isNotEmpty()
            is JsonObject -> data.isNotEmpty()
            else -> false
        }
    }

    fun parseBasicInfo(raw: String): FuistBasicInfo? {
        val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
        val data = (root["data"] as? JsonObject) ?: root
        val name = firstString(data, "nc", "xm", "name", "realName", "userName", "nickName").orEmpty()
        val dept = firstString(data, "dwmc", "deptName", "department", "bmmc").orEmpty()
        val role = firstString(data, "jsmc", "roleName", "sf", "userType").orEmpty()
        if (name.isBlank() && dept.isBlank() && role.isBlank()) return null
        return FuistBasicInfo(name = name, department = dept, roleName = role)
    }

    fun parseAppList(raw: String): List<FuistPortalApp> {
        val items = extractArray(raw).flatMap { group ->
            ((group as? JsonObject)?.get("items") as? JsonArray)?.toList() ?: listOf(group)
        }
        return items.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val name = firstString(o, "mc", "yymc", "name", "appName", "title")?.trim().orEmpty()
            val url = firstString(o, "ywxturl", "yylj", "url", "appUrl", "mobileUrl", "pcUrl", "href")?.trim().orEmpty()
            if (name.isBlank() || url.isBlank()) return@mapNotNull null
            FuistPortalApp(
                id = firstString(o, "id", "yyid", "appId").orEmpty(),
                name = name,
                category = firstString(o, "yylbmc", "typeName", "category", "lxmc").orEmpty(),
                department = firstString(o, "sldw", "deptName", "department", "bmmc").orEmpty(),
                url = url,
            )
        }
    }

    fun parseServiceList(raw: String): List<FuistOnlineService> {
        val items = extractArray(raw)
        return items.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val name = firstString(o, "fwmc", "name", "serviceName", "title")?.trim().orEmpty()
            val url = firstString(o, "fwlj", "url", "serviceUrl", "pcUrl", "mobileUrl", "href")?.trim().orEmpty()
            if (name.isBlank() || url.isBlank()) return@mapNotNull null
            FuistOnlineService(
                id = firstString(o, "id", "fwid", "serviceId").orEmpty(),
                name = name,
                category = firstString(o, "flmc", "categoryName", "category").orEmpty(),
                department = firstString(o, "sldw", "deptName", "department", "bmmc").orEmpty(),
                url = url,
            )
        }
    }

    private fun extractArray(raw: String): List<JsonElement> {
        val root = runCatching { json.parseToJsonElement(raw) }.getOrNull() ?: return emptyList()
        if (root is JsonArray) return root
        val obj = root as? JsonObject ?: return emptyList()
        val data = obj["data"]
        return when (data) {
            is JsonArray -> data
            is JsonObject -> (data["rows"] as? JsonArray) ?: (data["list"] as? JsonArray) ?: emptyList()
            else -> (obj["rows"] as? JsonArray) ?: (obj["list"] as? JsonArray) ?: emptyList()
        }
    }

    private fun firstString(obj: JsonObject, vararg keys: String): String? {
        for (k in keys) {
            val v = (obj[k] as? JsonPrimitive)?.contentOrNull?.trim()
            if (!v.isNullOrBlank()) return v
        }
        return null
    }

    private fun firstInt(obj: JsonObject, vararg keys: String): Int? {
        for (k in keys) {
            val p = obj[k] as? JsonPrimitive ?: continue
            val v = p.intOrNull ?: p.contentOrNull?.toIntOrNull()
            if (v != null) return v
        }
        return null
    }
}

/**
 * i福外个人中心（cas.fzfu.edu.cn）轻量原生 API 客户端。
 */
@Singleton
class FuistPortalApi @Inject constructor() {

    fun buildUrl(path: String): String =
        "${SchoolConfig.PORTAL_ORIGIN.trimEnd('/')}/${path.trimStart('/')}"

    fun fetchSummary(client: OkHttpClient): FuistPortalSummary {
        val week = getText(client, PATH_WEEK)?.let(FuistPortalParser::parseCurrentWeek)
        val books = getText(client, PATH_LIBRARY_INFO)?.let(FuistPortalParser::parseLibraryBorrowCount)
        val hasCard = getText(client, PATH_CARD_INFO)?.let(FuistPortalParser::parseHasCampusCardInfo) ?: false
        return FuistPortalSummary(
            currentWeek = week,
            borrowedBookCount = books,
            hasCampusCardRecord = hasCard,
        )
    }

    fun fetchApps(client: OkHttpClient): List<FuistPortalApp> =
        getText(client, PATH_APPS)?.let(FuistPortalParser::parseAppList).orEmpty()

    fun fetchServices(client: OkHttpClient): List<FuistOnlineService> =
        getText(client, PATH_SERVICES)?.let(FuistPortalParser::parseServiceList).orEmpty()

    private fun getText(client: OkHttpClient, path: String): String? {
        val req = Request.Builder()
            .url(buildUrl(path))
            .header("Accept", "application/json, text/plain, */*")
            .get()
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull()
    }

    companion object {
        const val PATH_BASIC_INFO = "/api/basic/info"
        const val PATH_WEEK = "/api/education/week"
        const val PATH_LIBRARY_INFO = "/api/tsg/library/info"
        const val PATH_LIBRARY_DETAILS = "/api/tsg/library/details"
        const val PATH_CARD_CONSUMER = "/api/yikat/consumerList"
        const val PATH_CARD_INFO = "/api/yikat/info"
        const val PATH_APPS = "/api/application/applicationListByRoleAndMc"
        const val PATH_SERVICES = "/api/service/all"
    }
}
