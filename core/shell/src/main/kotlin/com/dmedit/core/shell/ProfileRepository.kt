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
    val filePath: String = "",
    val canUndoPrevious: Boolean = false
)

data class PresetImportPreview(
    val validGroups: Int,
    val addedEntries: Int,
    val duplicateEntries: Int,
    val skippedEntries: Int,
    val warnings: List<String>,
    val sanitizedPayload: JsonObject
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

    fun previousPresetOverrideFile(profileId: String): File {
        val safeId = profileId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val dir = File(context.filesDir, "preset_overrides").apply { mkdirs() }
        return File(dir, "${safeId}_preset_override.prev.json")
    }

    suspend fun getPresetOverrideInfo(profileId: String): PresetOverrideInfo = withContext(Dispatchers.IO) {
        val f = presetOverrideFile(profileId)
        val hasPrev = previousPresetOverrideFile(profileId).isFile
        if (!f.exists()) return@withContext PresetOverrideInfo(
            hasOverride = false,
            filePath = f.absolutePath,
            canUndoPrevious = hasPrev
        )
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
            filePath = f.absolutePath,
            canUndoPrevious = hasPrev
        )
    }

    suspend fun previewPresetOverrideJson(
        profileId: String,
        rawJson: String,
        lang: AppLanguage = AppLocaleHolder.current
    ): Result<PresetImportPreview> = withContext(Dispatchers.IO) {
        runCatching {
            val bundle = getSoulKnightBundle()
            val base = runCatching {
                json.parseToJsonElement(
                    readRelativeText(bundle, SoulKnightQuickPatchEngine.SOUL_KNIGHT_PRESET_PATH)
                ) as JsonObject
            }.getOrNull().orEmpty()
            val existing = runCatching {
                val f = presetOverrideFile(profileId)
                if (f.exists()) (json.parseToJsonElement(f.readText(Charsets.UTF_8)) as? JsonObject)?.toMap() else null
            }.getOrNull().orEmpty()
            validateAndPreviewPresetImport(base, existing, rawJson, lang).getOrThrow()
        }
    }

    suspend fun applyPresetImportPreview(
        profileId: String,
        preview: PresetImportPreview
    ): Result<PresetOverrideInfo> = savePresetOverrideMap(profileId, preview.sanitizedPayload.toMap())

    suspend fun importPresetOverrideJson(profileId: String, rawJson: String): Result<PresetOverrideInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val preview = previewPresetOverrideJson(profileId, rawJson).getOrThrow()
                savePresetOverrideMap(profileId, preview.sanitizedPayload.toMap()).getOrThrow()
            }
        }

    suspend fun savePresetOverrideMap(
        profileId: String,
        newEntries: Map<String, JsonElement>
    ): Result<PresetOverrideInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val f = presetOverrideFile(profileId)
            val prevFile = previousPresetOverrideFile(profileId)
            val existing = runCatching {
                if (f.exists()) (json.parseToJsonElement(f.readText(Charsets.UTF_8)) as? JsonObject)?.toMap() else null
            }.getOrNull().orEmpty()
            if (f.isFile) {
                f.copyTo(prevFile, overwrite = true)
            } else {
                prevFile.writeText("{}", Charsets.UTF_8)
            }
            val merged = mergePresetMaps(existing, newEntries)
            f.writeText(JsonObject(merged).toString(), Charsets.UTF_8)
            _presetRevision.value += 1L
            getPresetOverrideInfo(profileId)
        }
    }

    suspend fun undoLastPresetOverride(profileId: String): Result<PresetOverrideInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val f = presetOverrideFile(profileId)
            val prevFile = previousPresetOverrideFile(profileId)
            check(prevFile.isFile) {
                bi("Không có bản preset trước đó để quay lại.", "No previous preset snapshot to restore.")
            }
            val prevText = prevFile.readText(Charsets.UTF_8).trim()
            val prevObj = json.parseToJsonElement(prevText) as? JsonObject
                ?: error(bi("Bản preset trước đó bị hỏng.", "Previous preset snapshot is corrupted."))
            if (prevObj.isEmpty()) {
                f.delete()
            } else {
                f.writeText(prevObj.toString(), Charsets.UTF_8)
            }
            prevFile.delete()
            _presetRevision.value += 1L
            getPresetOverrideInfo(profileId)
        }
    }

    suspend fun clearPresetOverride(profileId: String): Boolean = withContext(Dispatchers.IO) {
        val f = presetOverrideFile(profileId)
        val prevFile = previousPresetOverrideFile(profileId)
        if (f.isFile) {
            f.copyTo(prevFile, overwrite = true)
        }
        val deleted = if (f.exists()) f.delete() else false
        if (deleted) _presetRevision.value += 1L
        deleted
    }

    companion object {
        private val ARRAY_OBJECT_ID_KEYS = listOf("id", "chipName", "buildingName")
        private val INT_MAP_GROUPS = setOf(
            "materials_all", "seeds_all", "blueprints_modern", "token_tickets_all",
            "special_tickets_all", "forge_weapons_all", "monsrise_monsters_all",
            "monsrise_emblems_all", "room_objects_max", "mode_unlock_event_counts",
            "mode_unlock_enter_times", "mode_unlock_finish_times", "mode_unlock_highest_level"
        )
        private val INT_ARRAY_GROUPS = setOf(
            "hand_styles_all", "kill_effects_all", "escape_heroes_all", "monsrise_unlocked_contents_all"
        )
        private val STRING_ARRAY_GROUPS = setOf(
            "item_unlock_all", "mode_unlock_recorded_events",
            "escape_scenes_all", "escape_beacons_all", "escape_heroes_legacy",
            "escape_npcs_all", "escape_craft_blueprints_all"
        )

        internal fun validateAndPreviewPresetImport(
            base: Map<String, JsonElement>,
            currentOverride: Map<String, JsonElement>,
            rawJson: String,
            lang: AppLanguage = AppLocaleHolder.current
        ): Result<PresetImportPreview> = runCatching {
            val parser = Json { ignoreUnknownKeys = true; isLenient = true }
            val parsed = parser.parseToJsonElement(rawJson) as? JsonObject
                ?: error(bi("Tệp Preset JSON phải có cấu trúc đối tượng gốc { ... }.", "Preset JSON must have a root JSON object { ... }.", lang))
            require(parsed.isNotEmpty()) { bi("Tệp Preset JSON rỗng.", "Preset JSON is empty.", lang) }

            val combined = mergePresetMaps(base, currentOverride)
            val sanitized = LinkedHashMap<String, JsonElement>()
            val warnings = mutableListOf<String>()
            var addedEntries = 0
            var duplicateEntries = 0
            var skippedEntries = 0

            for ((groupKey, incoming) in parsed) {
                val baseVal = base[groupKey]
                if (baseVal != null) {
                    val sameKind = (baseVal is JsonObject && incoming is JsonObject) ||
                        (baseVal is JsonArray && incoming is JsonArray) ||
                        (baseVal is JsonPrimitive && incoming is JsonPrimitive)
                    require(sameKind) {
                        bi(
                            "Nhóm '$groupKey' sai kiểu dữ liệu so với bộ chuẩn.",
                            "Group '$groupKey' has an incompatible JSON type.",
                            lang
                        )
                    }
                } else {
                    warnings += bi(
                        "Nhóm mở rộng mới '$groupKey' không nằm trong 34 nhóm chuẩn (vẫn giữ nguyên).",
                        "Unknown group '$groupKey' is outside the 34 standard groups (kept as-is).",
                        lang
                    )
                }

                when (incoming) {
                    is JsonObject -> {
                        val existingObj = combined[groupKey] as? JsonObject
                        val cleanObj = LinkedHashMap<String, JsonElement>()
                        for ((k, v) in incoming) {
                            if (groupKey == "materials_all" &&
                                (k.equals(FISH_CHIPS_ITEM, ignoreCase = true) || SoulKnightAdvancedTools.isForbiddenServerMaterial(k))
                            ) {
                                skippedEntries++
                                warnings += bi(
                                    "Đã bỏ qua khóa nhạy cảm/bị chặn trong materials_all: $k",
                                    "Skipped restricted/server-blocked key in materials_all: $k",
                                    lang
                                )
                                continue
                            }
                            if (groupKey in INT_MAP_GROUPS) {
                                val num = (v as? JsonPrimitive)?.content?.toLongOrNull()
                                require(num != null && num >= 0L) {
                                    bi(
                                        "Giá trị tại $groupKey.$k phải là số nguyên không âm.",
                                        "Value at $groupKey.$k must be a non-negative integer.",
                                        lang
                                    )
                                }
                            } else if (groupKey == "weapon_evolutions_all") {
                                require(v is JsonObject) {
                                    bi(
                                        "Mục $groupKey.$k phải là đối tượng JSON.",
                                        "Entry $groupKey.$k must be a JSON object.",
                                        lang
                                    )
                                }
                            }
                            cleanObj[k] = v
                            if (existingObj?.containsKey(k) == true) duplicateEntries++ else addedEntries++
                        }
                        if (cleanObj.isNotEmpty()) sanitized[groupKey] = JsonObject(cleanObj)
                    }
                    is JsonArray -> {
                        val existingArr = combined[groupKey] as? JsonArray
                        val idKey = detectArrayObjectKey(existingArr ?: JsonArray(emptyList()), incoming)
                        val existingIds = if (idKey != null && existingArr != null) {
                            existingArr.mapNotNull { (it as? JsonObject)?.get(idKey) }.toSet()
                        } else emptySet()
                        val cleanArr = mutableListOf<JsonElement>()
                        for (el in incoming) {
                            when {
                                groupKey in INT_ARRAY_GROUPS -> require((el as? JsonPrimitive)?.content?.toIntOrNull() != null) {
                                    bi("Phần tử trong $groupKey phải là số nguyên.", "Entries in $groupKey must be integers.", lang)
                                }
                                groupKey in STRING_ARRAY_GROUPS -> require(el is JsonPrimitive && el.isString) {
                                    bi("Phần tử trong $groupKey phải là chuỗi văn bản.", "Entries in $groupKey must be strings.", lang)
                                }
                                groupKey == "mythic_weapons_all" -> {
                                    val o = el as? JsonObject
                                    val id = (o?.get("id") as? JsonPrimitive)?.content?.toIntOrNull()
                                    val lvl = (o?.get("level") as? JsonPrimitive)?.content?.toIntOrNull()
                                    require(id != null && id >= 0 && lvl != null && lvl in 1..3) {
                                        bi("Mục trong mythic_weapons_all phải có id ≥ 0 và level 1..3.", "Entries in mythic_weapons_all need id ≥ 0 and level 1..3.", lang)
                                    }
                                }
                            }
                            cleanArr += el
                            val isDup = if (idKey != null) {
                                (el as? JsonObject)?.get(idKey)?.let { it in existingIds } == true
                            } else {
                                existingArr?.contains(el) == true
                            }
                            if (isDup) duplicateEntries++ else addedEntries++
                        }
                        if (cleanArr.isNotEmpty()) sanitized[groupKey] = JsonArray(cleanArr)
                    }
                    else -> {
                        sanitized[groupKey] = incoming
                        if (combined.containsKey(groupKey)) duplicateEntries++ else addedEntries++
                    }
                }
            }

            require(sanitized.isNotEmpty()) {
                bi("Không có nhóm hợp lệ nào để gộp sau khi lọc.", "No valid preset groups remained after filtering.", lang)
            }

            PresetImportPreview(
                validGroups = sanitized.size,
                addedEntries = addedEntries,
                duplicateEntries = duplicateEntries,
                skippedEntries = skippedEntries,
                warnings = warnings,
                sanitizedPayload = JsonObject(sanitized)
            )
        }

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
