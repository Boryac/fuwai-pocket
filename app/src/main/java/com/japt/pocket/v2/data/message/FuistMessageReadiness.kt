package com.japt.pocket.v2.data.message

import com.japt.pocket.v2.data.portal.parseFuistRoleMenuRoutes
import kotlinx.serialization.json.JsonElement

data class FuistMessageReadiness(
    val messageMenuEnabled: Boolean = false,
    val todoMenuEnabled: Boolean = false,
    val verified: Boolean = false,
    val message: String = "",
)

internal fun parseFuistMessageMenu(data: JsonElement?): FuistMessageReadiness? {
    val routes = parseFuistRoleMenuRoutes(data) ?: return null
    return FuistMessageReadiness(
        messageMenuEnabled = routes.any { it == "/my-message" || it == "/my-message/station/unread" },
        todoMenuEnabled = routes.any { it == "/transaction-center" || it == "/transaction-center/commit/todo" },
        verified = true,
        message = "已核对当前角色的官方菜单；仅确认入口，尚未验证原生内容接口",
    )
}
