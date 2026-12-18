package com.dmedit.core.shell

import kotlinx.serialization.json.*

/** One parse and one ordered root per file. Only edited subtrees are copied. */
internal class ShardPatch(source: String) {
    val original = Json.parseToJsonElement(source).jsonObject
    private val root = LinkedHashMap(original)
    fun result() = JsonObject(root)

    private fun update(path: String, edit: (JsonElement?) -> JsonElement) {
        require(path.startsWith("$."))
        val keys = path.substring(2).split('.')
        fun write(map: MutableMap<String, JsonElement>, depth: Int) {
            val key = keys[depth]
            val old = map[key]
            map[key] = if (depth == keys.lastIndex) edit(old) else {
                val child = LinkedHashMap((old as? JsonObject).orEmpty())
                write(child, depth + 1)
                JsonObject(child)
            }
        }
        write(root, 0)
    }

    fun set(path: String, value: JsonElement) = update(path) { value }

    fun setAll(path: String, value: JsonElement) = update(path) { old ->
        JsonObject(requireNotNull(old as? JsonObject) { path }.mapValues { value })
    }

    fun setPairs(path: String, value: JsonElement) = update(path) { old ->
        JsonObject(requireNotNull(old as? JsonObject) { path }.mapValues { (_, group) ->
            if (group !is JsonArray) group else JsonArray(group.map { item ->
                if (item is JsonObject && "Value" in item) JsonObject(item + ("Value" to value)) else item
            })
        })
    }

    fun merge(path: String, preset: JsonElement, overwriteExisting: Boolean, dedupeKey: String? = null) =
        update(path) { old ->
            when (preset) {
                is JsonObject -> {
                    val values = LinkedHashMap((old as? JsonObject).orEmpty())
                    preset.forEach { (key, value) ->
                        if (overwriteExisting || key !in values) values[key] = value
                    }
                    JsonObject(values)
                }
                is JsonArray -> {
                    val values = (old as? JsonArray).orEmpty().toMutableList()
                    val positions = mutableMapOf<JsonElement, Int>()
                    val seen = mutableSetOf<JsonElement>()
                    fun key(item: JsonElement) = dedupeKey?.let { (item as? JsonObject)?.get(it) }
                    values.forEachIndexed { i, item ->
                        val id = key(item)
                        if (id == null) seen.add(item) else positions.putIfAbsent(id, i)
                    }
                    preset.forEach { item ->
                        val id = key(item)
                        if (id == null) {
                            if (seen.add(item)) values.add(item)
                        } else {
                            val index = positions.putIfAbsent(id, values.size)
                            if (index == null) values.add(item)
                            else if (overwriteExisting) values[index] = item
                        }
                    }
                    JsonArray(values)
                }
                else -> if (overwriteExisting || old == null || old == JsonNull) preset else old
            }
        }
}
