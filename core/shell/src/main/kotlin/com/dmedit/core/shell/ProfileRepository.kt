package com.dmedit.core.shell

import android.content.Context
import com.dmedit.core.model.GameProfile
import com.dmedit.core.model.ItemCatalog
import com.dmedit.core.model.VisualSchema
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class PresetOverrideInfo(
    val hasOverride: Boolean = false,
    val presetGroupsCount: Int = 0,
    val totalEntriesCount: Int = 0,
    val updatedAtEpochMs: Long = 0L,
    val filePath: String = ""
)

data class LoadedProfileBundle(
    val profile: GameProfile,
    val sourceDir: String
)

@Singleton
class ProfileRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val _presetRevision = MutableStateFlow(0L)
    val presetRevision: StateFlow<Long> = _presetRevision.asStateFlow()
    private val soulKnight by lazy {
        val dir = "profiles/soul_knight"
        val raw = context.assets.open("$dir/profile.json").bufferedReader().use { it.readText() }
        LoadedProfileBundle(json.decodeFromString(GameProfile.serializer(), raw), dir)
    }

    suspend fun getSoulKnightBundle() = withContext(Dispatchers.IO) { soulKnight }

    private val schemas = RevisionCache<VisualSchema>()
    private val catalogs = RevisionCache<ItemCatalog>()
    private val packs = RevisionCache<Map<String, JsonElement>>()

    suspend fun loadVisualSchema(bundle: LoadedProfileBundle, relativePath: String): VisualSchema? =
        withContext(Dispatchers.IO) {
            val lang = AppLocaleHolder.current
            schemas.get("$lang/$relativePath", presetRevision.value) {
                runCatching {
                    val raw = json.parseToJsonElement(readRelativeText(bundle, relativePath))
                    json.decodeFromJsonElement(VisualSchema.serializer(), if (lang == AppLanguage.EN)
                        englishSchema(raw) else raw)
                }.getOrNull()
            }
        }

    suspend fun loadItemCatalog(bundle: LoadedProfileBundle, relativePath: String): ItemCatalog? =
        withContext(Dispatchers.IO) {
            catalogs.get(relativePath, presetRevision.value) {
                runCatching { json.decodeFromString(ItemCatalog.serializer(), readRelativeText(bundle, relativePath)) }.getOrNull()
            }
        }

    suspend fun loadPresetPack(bundle: LoadedProfileBundle, relativePath: String): Map<String, JsonElement> =
        withContext(Dispatchers.IO) {
            packs.get(relativePath, presetRevision.value) {
                val base = runCatching {
                    json.parseToJsonElement(readRelativeText(bundle, relativePath)) as JsonObject
                }.getOrNull() ?: return@get null
                val file = presetOverrideFile(bundle.profile.id)
                val extra = if (file.isFile) runCatching {
                    json.parseToJsonElement(file.readText()) as JsonObject
                }.getOrNull() else null
                if (extra == null) base else mergePresetMaps(base, extra)
            }.orEmpty()
        }

    fun presetOverrideFile(profileId: String): File {
        val safeId = profileId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val dir = File(context.filesDir, "preset_overrides").apply { mkdirs() }
        return File(dir, "${safeId}_preset_override.json")
    }

    suspend fun getPresetOverrideInfo(profileId: String): PresetOverrideInfo = withContext(Dispatchers.IO) {
        val f = presetOverrideFile(profileId)
        if (!f.exists()) return@withContext PresetOverrideInfo(hasOverride = false, filePath = f.absolutePath)
        val map = runCatching {
            (json.parseToJsonElement(f.readText(Charsets.UTF_8)) as? JsonObject)?.toMap()
        }.getOrNull().orEmpty()
        val totalEntries = map.values.sumOf { el ->
            when (el) {
                is JsonObject -> el.size
                is JsonArray -> el.size
                else -> 1
            }
        }
        PresetOverrideInfo(
            hasOverride = map.isNotEmpty(),
            presetGroupsCount = map.size,
            totalEntriesCount = totalEntries,
            updatedAtEpochMs = f.lastModified(),
            filePath = f.absolutePath
        )
    }

    suspend fun importPresetOverrideJson(profileId: String, rawJson: String): Result<PresetOverrideInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val parsed = json.parseToJsonElement(rawJson) as? JsonObject
                    ?: error("Tệp Preset JSON phải có cấu trúc JSON object gốc { ... }")
                require(parsed.isNotEmpty()) { "Tệp Preset JSON rỗng" }
                val existing = runCatching {
                    val f = presetOverrideFile(profileId)
                    if (f.exists()) (json.parseToJsonElement(f.readText(Charsets.UTF_8)) as? JsonObject)?.toMap() else null
                }.getOrNull().orEmpty()
                val merged = mergePresetMaps(existing, parsed.toMap())
                val f = presetOverrideFile(profileId)
                f.writeText(JsonObject(merged).toString(), Charsets.UTF_8)
                _presetRevision.value += 1L
                getPresetOverrideInfo(profileId)
            }
        }

    suspend fun savePresetOverrideMap(
        profileId: String,
        newEntries: Map<String, JsonElement>
    ): Result<PresetOverrideInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val existing = runCatching {
                val f = presetOverrideFile(profileId)
                if (f.exists()) (json.parseToJsonElement(f.readText(Charsets.UTF_8)) as? JsonObject)?.toMap() else null
            }.getOrNull().orEmpty()
            val merged = mergePresetMaps(existing, newEntries)
            val f = presetOverrideFile(profileId)
            f.writeText(JsonObject(merged).toString(), Charsets.UTF_8)
            _presetRevision.value += 1L
            getPresetOverrideInfo(profileId)
        }
    }

    suspend fun clearPresetOverride(profileId: String): Boolean = withContext(Dispatchers.IO) {
        val f = presetOverrideFile(profileId)
        val deleted = if (f.exists()) f.delete() else false
        if (deleted) _presetRevision.value += 1L
        deleted
    }

    companion object {
        private val ARRAY_OBJECT_ID_KEYS = listOf("id", "chipName", "buildingName")

        internal fun mergePresetMaps(
            base: Map<String, JsonElement>,
            extra: Map<String, JsonElement>
        ): Map<String, JsonElement> {
            val out = LinkedHashMap<String, JsonElement>(base)
            for ((key, extraVal) in extra) {
                val curVal = out[key]
                out[key] = when {
                    curVal is JsonObject && extraVal is JsonObject -> {
                        val mergedObj = LinkedHashMap<String, JsonElement>(curVal)
                        for ((k2, v2) in extraVal) {
                            if (!mergedObj.containsKey(k2)) mergedObj[k2] = v2
                        }
                        JsonObject(mergedObj)
                    }
                    curVal is JsonArray && extraVal is JsonArray -> {
                        val mergedList = curVal.toMutableList()
                        val idKey = detectArrayObjectKey(curVal, extraVal)
                        if (idKey != null) {
                            val seenIds = mergedList.mapNotNull { (it as? JsonObject)?.get(idKey) }.toMutableSet()
                            for (item in extraVal) {
                                val itemId = (item as? JsonObject)?.get(idKey)
                                if (itemId != null) {
                                    if (seenIds.add(itemId)) mergedList += item
                                } else if (item !in mergedList) {
                                    mergedList += item
                                }
                            }
                        } else {
                            for (item in extraVal) {
                                if (item !in mergedList) mergedList += item
                            }
                        }
                        JsonArray(mergedList)
                    }
                    else -> extraVal
                }
            }
            return out
        }

        private fun detectArrayObjectKey(first: JsonArray, second: JsonArray): String? {
            val sampleObj = (first.firstOrNull() as? JsonObject) ?: (second.firstOrNull() as? JsonObject) ?: return null
            return ARRAY_OBJECT_ID_KEYS.firstOrNull { it in sampleObj }
        }
    }

    private fun readRelativeText(bundle: LoadedProfileBundle, relativePath: String): String =
        context.assets.open("${bundle.sourceDir}/${relativePath.trimStart('/')}").bufferedReader().use { it.readText() }
}

/** Keep just the latest successful load per path, even after many preset updates. */
internal class RevisionCache<T : Any> {
    private val entries = mutableMapOf<String, Pair<Long, T>>()

    @Synchronized
    fun get(path: String, revision: Long, load: () -> T?): T? {
        val cached = entries[path]
        if (cached?.first == revision) return cached.second
        return load()?.also { if (cached == null || revision >= cached.first) entries[path] = revision to it }
    }
}

/** Resolve display strings only. The saved JSON paths and preset IDs stay language independent. */
internal fun englishSchema(node: JsonElement): JsonElement = when (node) {
    is JsonArray -> JsonArray(node.map(::englishSchema))
    is JsonObject -> JsonObject(node.mapValues { (key, value) ->
        if (key in schemaLabels) (node[key + "En"] as? JsonPrimitive) ?: value else englishSchema(value)
    })
    else -> node
}

private val schemaLabels = setOf("title", "description", "label", "buttonLabel", "presetButtonLabel", "itemPrefix")
