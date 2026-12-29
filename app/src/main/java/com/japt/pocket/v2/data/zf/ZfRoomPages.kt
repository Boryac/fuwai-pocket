package com.japt.pocket.v2.data.zf

import com.japt.pocket.v2.core.error.AppError
import com.japt.pocket.v2.core.json.AppJson
import kotlinx.serialization.json.*

internal suspend fun collectRoomPages(fetch: suspend (Int) -> String): String {
    fun incomplete(): Nothing = throw AppError.Parse("空教室分页不完整，请缩小查询范围后重试")
    fun JsonObject.number(key: String) = (get(key) as? JsonPrimitive)?.intOrNull
    fun decode(raw: String) = AppJson.Lenient.parseToJsonElement(raw) as? JsonObject
    val raw = fetch(1)
    val first = decode(raw) ?: return raw
    val pages = first.number("totalPage") ?: return raw
    if (pages <= 1) return raw
    val total = first.number("totalResult") ?: incomplete()
    if (pages > 20 || total !in 1..6000) incomplete()
    val rows = linkedSetOf<JsonElement>()
    for (page in 1..pages) {
        val obj = if (page == 1) first else decode(fetch(page)) ?: incomplete()
        if (obj.number("totalPage") != pages || obj.number("totalResult") != total ||
            ("currentPage" in obj && obj.number("currentPage") != page)
        ) incomplete()
        val items = obj["items"] as? JsonArray ?: incomplete()
        if (items.isEmpty() || items.any { it !is JsonObject || !rows.add(it) } || rows.size > total) incomplete()
    }
    if (rows.size != total) incomplete()
    return JsonObject(first + mapOf("items" to JsonArray(rows.toList()), "totalPage" to JsonPrimitive(1))).toString()
}
