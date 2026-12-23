package com.egoriku.opencodego.domain

import kotlin.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Parses the raw JSON body of the OpenCode Go status endpoint into domain models.
 *
 * The network call itself stays platform-native; clients only hand over the response body.
 */
class StatusParser {
    fun parse(json: String): ParseResult = try {
        ParseResult(snapshot = parseSnapshot(json), errorMessage = null)
    } catch (e: Exception) {
        ParseResult(snapshot = null, errorMessage = e.message ?: "Invalid response")
    }

    private fun parseSnapshot(json: String): StatusSnapshot {
        val root = Json.parseToJsonElement(json).jsonObject
        val access = root.requiredObject("access")
        val meters = access.requiredObject("meters")

        val windows = METER_KEYS.mapNotNull { (meterKey, windowId) ->
            val meter = meters[meterKey] as? JsonObject ?: return@mapNotNull null
            UsageWindow(
                id = windowId,
                limitMicroCents = meter.requiredMicroCents("limitMicroCents"),
                usedMicroCents = meter.requiredMicroCents("usedMicroCents"),
                resetsAtEpochMillis = parseIsoMillis(meter.requiredString("resetsAt")),
            )
        }

        if (windows.isEmpty()) {
            throw IllegalArgumentException("Response contains no usage meters")
        }

        return StatusSnapshot(
            product = root.optionalString("product") ?: "",
            cancelAtPeriodEnd = access.optionalBoolean("cancelAtPeriodEnd")
                ?: root.optionalBoolean("cancelAtPeriodEnd")
                ?: false,
            extraUsage = root.optionalBoolean("useBalance") ?: false,
            endsAtEpochMillis = access.optionalString("endsAt")?.let(::parseIsoMillis),
            windows = windows,
        )
    }

    private fun JsonObject.requiredObject(key: String): JsonObject =
        this[key] as? JsonObject ?: throw IllegalArgumentException("Missing object '$key'")

    private fun JsonObject.optionalString(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        return primitive.takeIf { it.isString }?.content
    }

    private fun JsonObject.requiredString(key: String): String =
        optionalString(key) ?: throw IllegalArgumentException("Missing string '$key'")

    private fun JsonObject.optionalBoolean(key: String): Boolean? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        return primitive.booleanOrNull
    }

    private fun JsonObject.requiredMicroCents(key: String): Long {
        val primitive = this[key] as? JsonPrimitive
            ?: throw IllegalArgumentException("Missing amount '$key'")
        return primitive.content.toLongOrNull()
            ?: throw IllegalArgumentException("Invalid amount '$key'")
    }

    private fun parseIsoMillis(value: String): Long = try {
        Instant.parse(value).toEpochMilliseconds()
    } catch (e: Exception) {
        throw IllegalArgumentException("Invalid timestamp '$value'", e)
    }

    private companion object {
        val METER_KEYS: List<Pair<String, String>> = listOf(
            WINDOW_ID_FIVE_HOUR to WINDOW_ID_FIVE_HOUR,
            WINDOW_ID_WEEK to WINDOW_ID_WEEK,
            WINDOW_ID_MONTH to WINDOW_ID_MONTH,
        )
    }
}
