package com.japt.pocket.v2.core.diagnostics

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Schema-only diagnostics: no payload values or names of dynamic object keys are exported. */
internal fun redactedJsonShape(value: JsonElement, knownKeys: Set<String>): String {
    fun shape(node: JsonElement, depth: Int): String = when (node) {
        is JsonObject -> if (depth >= 4) "object(${node.size})" else node.entries.take(16).joinToString(
            prefix = "object(${node.size}){", postfix = "}", separator = ",",
        ) { (key, child) -> "${key.takeIf { it in knownKeys } ?: "redacted"}:${shape(child, depth + 1)}" }
        is JsonArray -> if (depth >= 4 || node.isEmpty()) "array(${node.size})"
            else "array(${node.size})[${shape(node.first(), depth + 1)}]"
        is JsonNull -> "null"
        is JsonPrimitive -> if (node.isString) "string(len=${node.content.length})" else "primitive"
    }
    return shape(value, 0).take(800)
}
