package com.example.geolens.data.ai

import android.content.Context
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.StringReader

object CatalogJson {
    private val gson = GsonBuilder().setStrictness(Strictness.STRICT).create()

    fun read(context: Context, path: String): JsonElement {
        require(path.split('/').none { it.isEmpty() || it == "." || it == ".." })
        val text = context.assets.open(path).use { input ->
            val bytes = input.readNBytes(1_048_577)
            require(bytes.size <= 1_048_576)
            bytes.toString(Charsets.UTF_8)
        }
        return JsonReader(StringReader(text)).use {
            it.strictness = Strictness.STRICT
            val root = gson.fromJson<JsonElement>(it, JsonElement::class.java)
            require(it.peek() == JsonToken.END_DOCUMENT)
            root
        }
    }
}

fun JsonObject.text(key: String): String = get(key).takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }!!.asString
fun JsonObject.textOrNull(key: String): String? {
    val value = get(key) ?: throw IllegalArgumentException("Missing $key")
    return if (value.isJsonNull) null else text(key)
}
fun JsonObject.boolean(key: String): Boolean = get(key).takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }!!.asBoolean
fun JsonObject.number(key: String): Double = get(key).takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }!!.asDouble
fun JsonObject.integer(key: String): Int = number(key).let { require(it == it.toInt().toDouble()); it.toInt() }
fun JsonObject.objects(key: String): List<JsonObject> = array(key).map { it.asJsonObject }
fun JsonObject.array(key: String): JsonArray = get(key).takeIf { it.isJsonArray }!!.asJsonArray
fun JsonObject.strings(key: String): List<String> = array(key).map { item ->
    item.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }!!.asString
}
