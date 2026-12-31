package io.github.iamthebarrow.nibtexa.core.sync.github

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.io.IOException

internal const val USER_AGENT = "NibTeXa"

internal fun HttpAnswer.element(): JsonElement? = runCatching { Json.parseToJsonElement(body) }.getOrNull()
internal fun HttpAnswer.json(): JsonObject? = element() as? JsonObject

internal fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
internal fun JsonObject.number(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
internal fun JsonObject.flag(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
internal fun JsonObject.child(key: String): JsonObject? = this[key] as? JsonObject
internal fun JsonObject.objects(key: String): List<JsonObject> = (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

/** Runs a request; no answer at all counts as being offline. */
internal inline fun Http.reaching(block: Http.() -> HttpAnswer): HttpAnswer = try {
    block()
} catch (e: IOException) {
    throw GitHubException(GitHubError.Offline, e)
}
