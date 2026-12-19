package com.xingbaogu.core.database

import androidx.room.TypeConverter
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class Converters {
    @TypeConverter
    fun fromLongList(value: List<Long>?): String = Json.encodeToString(value.orEmpty())

    @TypeConverter
    fun toLongList(value: String?): List<Long> {
        if (value.isNullOrBlank()) return emptyList()
        val array = Json.parseToJsonElement(value) as? JsonArray
            ?: throw SerializationException("Expected a JSON array of tag IDs")
        return array.map { item ->
            (item as? JsonPrimitive)?.takeUnless { it.isString }?.content
                ?.takeIf(JSON_INTEGER::matches)?.toLongOrNull()
                ?: throw SerializationException("Expected an integer tag ID")
        }
    }

    @TypeConverter
    fun fromPaymentParts(value: Map<Long, Double>?): String = buildJsonObject {
        value.orEmpty().forEach { (id, amount) -> put(id.toString(), amount) }
    }.toString()

    @TypeConverter
    fun toPaymentParts(value: String?): Map<Long, Double> {
        if (value.isNullOrBlank()) return emptyMap()
        val obj = Json.parseToJsonElement(value) as? JsonObject
            ?: throw SerializationException("Expected a JSON object for payment parts")
        return obj.entries.associate { (key, value) ->
            val id = key.toLongOrNull()?.takeIf { it.toString() == key }
                ?: throw SerializationException("Invalid payment account")
            val part = (value as? JsonPrimitive)?.takeUnless { it.isString }?.content
                ?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
                ?: throw SerializationException("Invalid payment amount")
            id to part
        }
    }

    private companion object {
        val JSON_INTEGER = Regex("-?(0|[1-9][0-9]*)")
    }
}
