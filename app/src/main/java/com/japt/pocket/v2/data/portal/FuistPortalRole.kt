package com.japt.pocket.v2.data.portal

import kotlinx.serialization.json.*

/** Values are kept transiently for same-origin role-scoped GET only; never render/log them. */
internal class FuistPortalRole(val jsdm: String, val userType: String)
internal fun parseFuistPortalRole(data: JsonElement?): FuistPortalRole? {
    val obj = data as? JsonObject ?: return null
    fun explicit(name: String): String? = (obj[name] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        ?.takeIf { it.isNotBlank() && it.length <= 128 && it.none { ch -> ch.isWhitespace() || ch.isISOControl() } }
    return FuistPortalRole(explicit("jsdm") ?: return null, explicit("userType") ?: return null)
}

internal fun parseFuistRoleMenuRoutes(data: JsonElement?): List<String>? {
    val rows = (data as? JsonObject)?.get("main") as? JsonArray ?: return null
    if (rows.size > 500) return null
    return rows.map { item ->
        ((item as? JsonObject)?.get("cdfgdz") as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            ?.takeIf { it.length <= 1024 } ?: return null
    }
}
