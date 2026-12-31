package com.japt.pocket.v2.data.hall

import com.japt.pocket.v2.core.config.SchoolConfig
import com.japt.pocket.v2.data.auth.AuthSessionController
import com.japt.pocket.v2.data.portal.PortalClient
import com.japt.pocket.v2.data.portal.parseFuistPortalRole
import com.japt.pocket.v2.data.portal.parseFuistRoleMenuRoutes
import com.japt.pocket.v2.domain.auth.AuthKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.*
import javax.inject.Inject
import javax.inject.Singleton

/** Catalog entries contain display text only, never executable links or workflow identifiers. */
data class FuistCatalogEntry(val title: String, val subtitle: String = "")
enum class FuistCatalogStatus { LOADED, NOT_ENABLED, UNVERIFIED }
data class FuistCatalogSection(
    val status: FuistCatalogStatus = FuistCatalogStatus.UNVERIFIED,
    val count: Int? = null,
    val entries: List<FuistCatalogEntry> = emptyList(),
)
data class FuistCatalogReport(
    val applications: FuistCatalogSection = FuistCatalogSection(),
    val services: FuistCatalogSection = FuistCatalogSection(),
)

internal object FuistCatalogParser {
    private const val MAX_ROWS = 2000
    private const val PREVIEW_ROWS = 80
    private fun JsonObject.display(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        ?.trim()?.takeIf { it.isNotBlank() && it.length <= 256 && it.none { ch -> ch.isISOControl() } }
    fun applicationCatalog(data: JsonElement?): FuistCatalogSection? {
        val groups = data as? JsonArray ?: return null
        if (groups.size > MAX_ROWS) return null
        val preview = mutableListOf<FuistCatalogEntry>()
        var total = 0
        for (group in groups) {
            val obj = group as? JsonObject ?: return null
            val category = obj.display("typeName") ?: return null
            val rows = obj["items"] as? JsonArray ?: return null
            if (rows.size > MAX_ROWS - total) return null
            for (row in rows) {
                val title = (row as? JsonObject)?.display("mc") ?: return null
                if (preview.size < PREVIEW_ROWS) preview += FuistCatalogEntry(title, category)
                total++
            }
        }
        return FuistCatalogSection(FuistCatalogStatus.LOADED, total, preview)
    }
    fun serviceCatalog(data: JsonElement?, previewLimit: Int = PREVIEW_ROWS): FuistCatalogSection? {
        val rows = data as? JsonArray ?: return null
        if (rows.size > MAX_ROWS) return null
        val preview = mutableListOf<FuistCatalogEntry>()
        for (row in rows) {
            val obj = row as? JsonObject ?: return null
            val title = obj.display("fwmc") ?: return null
            if (preview.size < previewLimit.coerceIn(1, PREVIEW_ROWS)) preview += FuistCatalogEntry(title, obj.display("blmsmc").orEmpty())
        }
        return FuistCatalogSection(FuistCatalogStatus.LOADED, rows.size, preview)
    }
    private fun targetIds(data: JsonElement?): Set<String>? {
        val rows = data as? JsonArray ?: return null
        if (rows.size > 500) return null
        return rows.map { row ->
            ((row as? JsonObject)?.get("fwdxid") as? JsonPrimitive)?.takeIf { it.isString || it.longOrNull != null }?.contentOrNull
                ?.takeIf { it.isNotBlank() && it.length <= 128 && it.none { ch -> ch.isWhitespace() || ch.isISOControl() } }
                ?: return null
        }.toSet()
    }
    fun uniqueRoleTarget(roleTargets: JsonElement?, availableTargets: JsonElement?): String? {
        val role = targetIds(roleTargets) ?: return null
        val available = targetIds(availableTargets) ?: return null
        return (role intersect available).singleOrNull()
    }
}

/** No account identifier is retained or logged. Both version and owner changes invalidate a role. */
internal data class FuistCatalogScope(val epoch: Long, val sessionVersion: Long)
internal fun currentFuistCatalogScope(auth: AuthSessionController): FuistCatalogScope? {
    val epoch = auth.currentCasAccountEpoch()
    val version = auth.casSessionVersion.value
    // Existing coherent snapshot checks live vs published CAS identity under auth locks.
    val info = auth.verifiedZfWidgetAccountInfo() ?: return null
    if (!info.casConnected || info.casAccountHint.isNullOrBlank() || !auth.isConnected(AuthKind.CAS)) return null
    if (epoch != auth.currentCasAccountEpoch() || version != auth.casSessionVersion.value) return null
    return FuistCatalogScope(epoch, version)
}

/** Verified same-origin official catalog reads; called only from the explicit sync action. */
@Singleton
class FuistCatalogRepository @Inject constructor(
    private val portal: PortalClient,
    private val auth: AuthSessionController,
) {
    suspend fun checkCatalog(): FuistCatalogReport {
        val scope = currentFuistCatalogScope(auth) ?: return FuistCatalogReport()
        return checkCatalog(scope)
    }

    internal suspend fun checkCatalog(scope: FuistCatalogScope): FuistCatalogReport {
        if (SchoolConfig.PORTAL_HOST != "cas.fzfu.edu.cn") return FuistCatalogReport()
        fun checkScope() { if (scope != currentFuistCatalogScope(auth)) throw CancellationException("CAS 账号或认证会话已变化") }
        checkScope()
        suspend fun read(path: String, params: Map<String, String> = emptyMap()): JsonElement? {
            checkScope()
            val result = try { portal.get(path, params) } catch (ce: CancellationException) { throw ce } catch (_: Exception) { null }
            checkScope()
            return result?.takeIf { it.success && it.httpCode == 200 }?.data
        }
        val roleMenu = withTimeoutOrNull(27_000L) {
            val role = parseFuistPortalRole(read("/api/basic/info")) ?: return@withTimeoutOrNull null
            val routes = parseFuistRoleMenuRoutes(read("/api/commonInfo/menuByRole", mapOf("mbid" to role.userType, "jsdm" to role.jsdm))) ?: return@withTimeoutOrNull null
            role to routes
        } ?: return FuistCatalogReport()
        val (role, routes) = roleMenu
        val appEnabled = "/application-center" in routes
        val serviceCenter = routes.any { it == "/serviceCenter" || it == "/service-center" }
        val officeHall = "/office-hall" in routes
        val app = if (!appEnabled) FuistCatalogSection(FuistCatalogStatus.NOT_ENABLED)
        else withTimeoutOrNull(13_000L) {
            FuistCatalogParser.applicationCatalog(read("/api/application/applicationListByRoleAndMc", mapOf(
                "mc" to "", "mcen" to "", "jsdm" to role.jsdm, "xsly" to "1",
            )))
        } ?: FuistCatalogSection()
        val services = if (!serviceCenter && !officeHall) FuistCatalogSection(FuistCatalogStatus.NOT_ENABLED)
        else withTimeoutOrNull(39_000L) {
            val rt = read("/api/service/getFwjsdx", mapOf("jsdm" to role.jsdm)) ?: return@withTimeoutOrNull null
            val targets = read("/api/service/target", mapOf("jsdm" to role.jsdm)) ?: return@withTimeoutOrNull null
            val target = FuistCatalogParser.uniqueRoleTarget(rt, targets) ?: return@withTimeoutOrNull null
            val params = if (serviceCenter) mapOf(
                "fwdxid" to target, "slbmid" to "", "fwlbid" to "", "keyword" to "", "keyworden" to "",
                "fwlx" to "1", "sfjksc" to "0", "sfjkzx" to "0", "jsdm" to role.jsdm,
            ) else mapOf("fwdxid" to target, "fwlbid" to "", "jsdm" to role.jsdm)
            FuistCatalogParser.serviceCatalog(read("/api/service/all", params), if (serviceCenter) 80 else 8)
        } ?: FuistCatalogSection()
        checkScope()
        return FuistCatalogReport(app, services)
    }
}
