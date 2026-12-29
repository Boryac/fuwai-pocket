package com.japt.pocket.v2.data.portal

import kotlinx.serialization.json.*
import java.time.LocalDate

data class CardTransaction(val place: String, val time: String, val amount: String)

internal object FuistCardTransactions {
    fun params(today: LocalDate) = mapOf(
        "currentPage" to "1", "pageSize" to "10", "jylx" to "",
        "kssj" to today.minusDays(29).toString(), "jssj" to today.toString(),
    )

    fun parse(data: JsonElement?): List<CardTransaction> {
        val page = data as? JsonObject ?: error("消费明细格式异常")
        val items = page["items"] as? JsonArray ?: error("缺少明细")
        val total = (page["totalCount"] as? JsonPrimitive)?.intOrNull
        require(items.size <= 10 && (total == null || total >= items.size))
        require(items.isNotEmpty() || total == 0)
        return items.map { item ->
            fun field(name: String) = (item.jsonObject[name] as? JsonPrimitive)
                ?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            val amount = requireNotNull(field("xfe"))
            require(amount.toBigDecimalOrNull() != null)
            CardTransaction(field("xfdd") ?: field("xflx") ?: "校园卡", requireNotNull(field("xfsj")), amount)
        }
    }
}
