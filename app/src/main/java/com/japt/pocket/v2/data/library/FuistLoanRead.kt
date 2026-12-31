package com.japt.pocket.v2.data.library

import com.japt.pocket.v2.data.portal.PortalClient
import com.japt.pocket.v2.data.portal.parseFuistLoanSummaryCount
import java.security.MessageDigest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal fun libraryCacheOwner(account: String?): String {
    val normalized = account?.trim().orEmpty()
    if (normalized.isBlank()) return ""
    return MessageDigest.getInstance("SHA-256")
        .digest("fuist-library:$normalized".toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}

internal fun resolveFuistLoans(
    detail: PortalClient.Envelope?,
    info: PortalClient.Envelope?,
    previous: LibLoansSnapshot?,
    owner: String,
    epoch: Long,
): LibLoansSnapshot? {
    if (owner.isBlank()) return null
    val direct = detail?.takeIf { it.success && it.httpCode == 200 }?.data?.let(LibParser::parsePortalLoans)
    if (direct != null) return LibLoansSnapshot(direct, epoch, owner, direct.size, true)
    val count = info?.takeIf { it.success && it.httpCode == 200 }?.data?.let(::parseFuistLoanSummaryCount) ?: return null
    if (count == 0) return LibLoansSnapshot(emptyList(), epoch, owner, 0, true)
    val oldRows = previous?.takeIf { it.belongsTo(owner, epoch) }?.loans.orEmpty()
    return LibLoansSnapshot(oldRows, epoch, owner, count, false)
}

internal suspend fun readFuistLoanDetails(
    fetch: suspend (Map<String, String>) -> PortalClient.Envelope?,
): List<LibLoan>? {
    val pageSize = 10
    val loans = mutableListOf<LibLoan>()
    val pages = mutableSetOf<JsonArray>()
    var expected: Int? = null
    for (page in 1..20) {
        // i福外将逾期、即将到期、正常在借分别标为 1、2、3，4 为已归还。
        val data = fetch(mapOf("currentPage" to "$page", "pageSize" to "$pageSize", "flag" to "123"))
            ?.takeIf { it.success && it.httpCode == 200 }?.data ?: return null
        if (data !is JsonObject || ("items" !in data && "totalCount" !in data)) {
            return if (page == 1) LibParser.parsePortalLoans(data) else null
        }
        val total = (data["totalCount"] as? JsonPrimitive)?.content?.toIntOrNull() ?: return null
        if (total !in 0..200 || (expected != null && expected != total)) return null
        expected = total
        val items = data["items"] as? JsonArray ?: return null
        if (items.size != minOf(pageSize, total - loans.size) || !pages.add(items)) return null
        if (items.any { row ->
                row !is JsonObject || ("status" in row &&
                    (row["status"] as? JsonPrimitive)?.content !in setOf("1", "2", "3"))
            }) return null
        val parsed = LibParser.parseJsonLoans(items.toString())
        if (parsed.size != items.size) return null
        loans.addAll(parsed)
        if (loans.size == total) return loans
    }
    return null
}
