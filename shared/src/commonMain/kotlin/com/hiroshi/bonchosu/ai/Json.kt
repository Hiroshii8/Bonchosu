package com.hiroshi.bonchosu.ai

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Forgiving reads: a model's answer may hold anything, so a missing or odd field gives the default, never a crash.

internal fun parseJson(text: String): JsonElement? = runCatching { Json.parseToJsonElement(text) }.getOrNull()

@OptIn(ExperimentalSerializationApi::class)
private val pretty = Json { prettyPrint = true; prettyPrintIndent = "  " }

internal fun JsonElement.pretty(): String = pretty.encodeToString(JsonElement.serializer(), this)

internal operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)

internal fun JsonElement?.items(): List<JsonElement> = (this as? JsonArray).orEmpty()

private fun JsonElement?.content(): String? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content

internal fun JsonElement?.text(default: String = ""): String = content() ?: default

internal fun JsonElement?.long(default: Long): Long =
    content()?.let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() } ?: default

internal fun JsonElement?.bool(default: Boolean = false): Boolean = content()?.toBooleanStrictOrNull() ?: default

/** Plain maps, lists, strings, numbers and booleans (how the schemas are written) as JSON. */
internal fun toJson(value: Any?): JsonElement = when (value) {
    null -> JsonNull
    is JsonElement -> value
    is String -> JsonPrimitive(value)
    is Number -> JsonPrimitive(value)
    is Boolean -> JsonPrimitive(value)
    is Map<*, *> -> JsonObject(value.entries.associate { (k, v) -> k as String to toJson(v) })
    is List<*> -> JsonArray(value.map(::toJson))
    else -> error("not a JSON value: $value")
}
