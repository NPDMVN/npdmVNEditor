package com.dmedit.feature.editor

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dmedit.core.model.CatalogItem
import com.dmedit.core.model.InventoryValueType
import com.dmedit.core.model.ItemCatalog
import com.dmedit.core.model.SchemaField
import com.dmedit.core.model.SchemaSection
import com.dmedit.core.model.VisualSchema
import com.dmedit.core.nativebridge.JsonTreeReader
import com.dmedit.core.shell.AppLanguage
import com.dmedit.core.shell.AppLocaleHolder
import com.dmedit.core.shell.bi
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

@Composable
fun VisualFormEditorPane(
    jsonRoot: JsonElement?,
    schema: VisualSchema?,
    catalog: ItemCatalog?,
    isModernFormat: Boolean,
    availablePresetKeys: Set<String>,
    onNumber: (String, String?, JsonElement) -> Unit,
    onPatchField: (jsonPath: String, newValue: JsonElement) -> Unit,
    onPatchMapEntry: (mapPath: String, key: String, newValue: JsonElement) -> Unit,
    onBatchMap: (mapPath: String, newValue: JsonElement) -> Unit,
    onBatchNestedPairs: (mapPath: String, groupKey: String?, valueField: String, newValue: JsonElement) -> Unit,
    onApplyPresetMerge: (
        targetPath: String,
        presetKey: String,
        legacyPresetKey: String?,
        dedupeKey: String?,
        overwriteExisting: Boolean,
        label: String
    ) -> Unit,
    modifier: Modifier = Modifier
) {
    val lang by AppLocaleHolder.language.collectAsStateWithLifecycle()

    if (jsonRoot == null) {
        Column(
            modifier = modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = bi(
                    "Nội dung hiện tại chưa phải JSON hợp lệ — hãy kiểm tra lỗi cú pháp ở chế độ Raw.",
                    "Current content is not valid JSON — check syntax errors in Raw mode.",
                    lang
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
        }
        return
    }

    val firstMatchingSection = remember(schema?.id) {
        schema?.sections?.firstOrNull { sec ->
            sec.fields.any { f ->
                f is SchemaField.PresetAction || JsonTreeReader.read(jsonRoot, f.jsonPath) != null
            }
        } ?: schema?.sections?.firstOrNull()
    }

    var selectedSectionId by androidx.compose.runtime.saveable.rememberSaveable(schema?.id, firstMatchingSection?.id) {
        mutableStateOf(firstMatchingSection?.id ?: "__auto_all__")
    }

    Column(modifier = modifier.fillMaxSize().padding(12.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (schema != null) {
                items(schema.sections, key = { it.id }) { section ->
                    FilterChip(
                        selected = section.id == selectedSectionId,
                        onClick = { selectedSectionId = section.id },
                        label = { Text(section.title) }
                    )
                }
            }
            item {
                FilterChip(
                    selected = selectedSectionId == "__auto_all__",
                    onClick = { selectedSectionId = "__auto_all__" },
                    label = { Text(bi("Tất cả trường (Auto)", "All Fields (Auto)", lang)) }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (selectedSectionId == "__auto_all__" || schema == null) {
            AutoGeneratedJsonForm(
                jsonRoot = jsonRoot,
                catalog = catalog,
                lang = lang,
                onNumber = onNumber,
                onPatchField = onPatchField,
                onPatchMapEntry = onPatchMapEntry,
                onBatchMap = onBatchMap,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val activeSection = schema.sections.firstOrNull { it.id == selectedSectionId } ?: schema.sections.first()
            SchemaSectionFieldsList(
                jsonRoot = jsonRoot,
                activeSection = activeSection,
                catalog = catalog,
                lang = lang,
                isModernFormat = isModernFormat,
                availablePresetKeys = availablePresetKeys,
                onNumber = onNumber,
                onPatchField = onPatchField,
                onPatchMapEntry = onPatchMapEntry,
                onBatchMap = onBatchMap,
                onBatchNestedPairs = onBatchNestedPairs,
                onApplyPresetMerge = onApplyPresetMerge
            )
        }
    }
}

private fun CatalogItem.localizedName(lang: AppLanguage): String =
    if (lang == AppLanguage.EN) nameEn else nameVi

@Composable
private fun SchemaSectionFieldsList(
    jsonRoot: JsonElement,
    activeSection: SchemaSection,
    catalog: ItemCatalog?,
    lang: AppLanguage,
    isModernFormat: Boolean,
    availablePresetKeys: Set<String>,
    onNumber: (String, String?, JsonElement) -> Unit,
    onPatchField: (String, JsonElement) -> Unit,
    onPatchMapEntry: (String, String, JsonElement) -> Unit,
    onBatchMap: (String, JsonElement) -> Unit,
    onBatchNestedPairs: (String, String?, String, JsonElement) -> Unit,
    onApplyPresetMerge: (String, String, String?, String?, Boolean, String) -> Unit
) {
    val sections = mutableListOf<LazyListScope.() -> Unit>()
    for (field in activeSection.fields) {
        sections += androidx.compose.runtime.key(activeSection.id, field.id) {
            when (field) {
                is SchemaField.InventoryGrid -> InventoryGridCard(
                    field = field,
                    entries = JsonTreeReader.readObjectMap(jsonRoot, field.jsonPath).let {
                        if (field.jsonPath == "$.materials") it.withoutFishChips() else it
                    },
                    catalog = catalog,
                    lang = lang,
                    isModernFormat = isModernFormat,
                    hasPreset = field.presetKey != null && field.presetKey in availablePresetKeys,
                    onNumber = onNumber,
                    onUpdateEntry = { k, v -> onPatchMapEntry(field.jsonPath, k, v) },
                    onBatchSet = { batchJson -> onBatchMap(field.jsonPath, batchJson) },
                    onApplyPreset = {
                        val pk = field.presetKey ?: return@InventoryGridCard
                        val overwrite = field.valueType == InventoryValueType.AUTO_ENUM_UNLOCK ||
                            field.valueType == InventoryValueType.STRING_UNLOCK ||
                            field.valueType == InventoryValueType.BOOL_UNLOCK ||
                            pk == "room_objects_max"
                        onApplyPresetMerge(
                            field.jsonPath,
                            pk,
                            field.legacyPresetKey,
                            null,
                            overwrite,
                            field.presetButtonLabel
                        )
                    }
                )
                is SchemaField.NestedPairList -> NestedPairListCard(
                    field = field,
                    groupsMap = JsonTreeReader.readObjectMap(jsonRoot, field.jsonPath),
                    catalog = catalog,
                    lang = lang,
                    onToggleSingle = { groupKey, index, unlocked ->
                        val escapedGroup = if (groupKey.contains('.') || groupKey.contains(' ')) {
                            "[\"$groupKey\"]"
                        } else {
                            ".$groupKey"
                        }
                        val fullPath = "${field.jsonPath}$escapedGroup[$index].${field.valueField}"
                        val newVal = if (field.isIntUnlock) {
                            JsonPrimitive(if (unlocked) field.unlockedIntValue else field.lockedIntValue)
                        } else {
                            JsonPrimitive(unlocked)
                        }
                        onPatchField(fullPath, newVal)
                    },
                    onUnlockGroup = { groupKey ->
                        val newVal = if (field.isIntUnlock) JsonPrimitive(field.unlockedIntValue) else JsonPrimitive(true)
                        onBatchNestedPairs(field.jsonPath, groupKey, field.valueField, newVal)
                    },
                    onUnlockAll = {
                        val newVal = if (field.isIntUnlock) JsonPrimitive(field.unlockedIntValue) else JsonPrimitive(true)
                        onBatchNestedPairs(field.jsonPath, null, field.valueField, newVal)
                    }
                )
                else -> {
                    val row: LazyListScope.() -> Unit = {
                        item(key = field.id, contentType = field::class) {
                            when (field) {
                                is SchemaField.NumberStepper -> NumberStepperCard(
                                    field = field,
                                    existsInDoc = JsonTreeReader.read(jsonRoot, field.jsonPath) != null,
                                    current = JsonTreeReader.asLong(JsonTreeReader.read(jsonRoot, field.jsonPath)) ?: 0L,
                                    lang = lang,
                                    onNumber = { v -> onNumber(field.jsonPath, null, JsonPrimitive(v)) },
                                    onValueChange = { v -> onPatchField(field.jsonPath, JsonPrimitive(v)) }
                                )
                                is SchemaField.BooleanSwitch -> BooleanSwitchCard(
                                    field = field,
                                    checked = JsonTreeReader.asBoolean(
                                        JsonTreeReader.read(jsonRoot, field.jsonPath),
                                        field.trueIntValue
                                    ) ?: false,
                                    onCheckedChange = { checked ->
                                        val value = if (field.trueIntValue != null && field.falseIntValue != null) {
                                            JsonPrimitive(if (checked) field.trueIntValue!! else field.falseIntValue!!)
                                        } else {
                                            JsonPrimitive(checked)
                                        }
                                        onPatchField(field.jsonPath, value)
                                    }
                                )
                                is SchemaField.StringInput -> StringInputCard(
                                    field = field,
                                    value = (JsonTreeReader.read(jsonRoot, field.jsonPath) as? JsonPrimitive)?.content.orEmpty(),
                                    onValueChange = { onPatchField(field.jsonPath, JsonPrimitive(it)) }
                                )
                                is SchemaField.EnumSelect -> EnumSelectCard(
                                    field = field,
                                    currentRaw = (JsonTreeReader.read(jsonRoot, field.jsonPath) as? JsonPrimitive)?.content.orEmpty(),
                                    lang = lang,
                                    onSelect = { opt ->
                                        val prim = if (opt.isNumeric) {
                                            opt.value.toLongOrNull()?.let { JsonPrimitive(it) } ?: JsonPrimitive(opt.value)
                                        } else {
                                            JsonPrimitive(opt.value)
                                        }
                                        onPatchField(field.jsonPath, prim)
                                    }
                                )
                                is SchemaField.PresetAction -> PresetActionCard(
                                    field = field,
                                    currentNode = JsonTreeReader.read(jsonRoot, field.jsonPath),
                                    enabled = field.presetKey in availablePresetKeys,
                                    lang = lang,
                                    onApply = {
                                        onApplyPresetMerge(
                                            field.jsonPath,
                                            field.presetKey,
                                            field.legacyPresetKey,
                                            field.dedupeKey,
                                            field.overwriteExisting,
                                            field.buttonLabel
                                        )
                                    }
                                )
                                else -> Unit
                            }
                        }
                    }
                    row
                }
            }
        }
    }
    androidx.compose.runtime.key(activeSection.id) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
            sections.forEach { rows -> rows() }
        }
    }
}

@Composable
private fun debouncedSearch(text: String): String {
    var filter by remember { mutableStateOf(text) }
    androidx.compose.runtime.LaunchedEffect(text) {
        if (text.isNotEmpty()) kotlinx.coroutines.delay(150)
        filter = text.trim()
    }
    return filter
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NestedPairListCard(
    field: SchemaField.NestedPairList,
    groupsMap: Map<String, JsonElement>,
    catalog: ItemCatalog?,
    lang: AppLanguage,
    onToggleSingle: (groupKey: String, index: Int, unlocked: Boolean) -> Unit,
    onUnlockGroup: (groupKey: String) -> Unit,
    onUnlockAll: () -> Unit
): LazyListScope.() -> Unit {
    var input by remember { mutableStateOf("") }
    val query = debouncedSearch(input)
    var expandedGroups by remember { mutableStateOf(setOf<String>()) }

    val parsedGroups = remember(groupsMap, field) {
        groupsMap.mapNotNull { (heroKey, el) ->
            val arr = el as? JsonArray ?: return@mapNotNull null
            val items = arr.mapIndexedNotNull { idx, itemEl ->
                val obj = itemEl as? JsonObject ?: return@mapIndexedNotNull null
                val keyText = (obj[field.keyField] as? JsonPrimitive)?.content
                    ?: (obj["Name"] as? JsonPrimitive)?.content
                    ?: idx.toString()
                val rawVal = obj[field.valueField] as? JsonPrimitive
                val isUnlocked = if (field.isIntUnlock) {
                    rawVal?.longOrNull == field.unlockedIntValue.toLong()
                } else {
                    rawVal?.booleanOrNull == true
                }
                Triple(idx, keyText, isUnlocked to (rawVal?.content ?: ""))
            }
            heroKey to items
        }
    }

    val totalCount = parsedGroups.sumOf { it.second.size }
    val unlockedCount = parsedGroups.sumOf { (_, items) -> items.count { it.third.first } }

    val filteredGroups = remember(parsedGroups, query, catalog) {
        parsedGroups.filter { (heroKey, _) ->
            val cat = catalog?.items?.get(heroKey)
            query.isBlank() ||
                heroKey.contains(query, ignoreCase = true) ||
                (cat?.nameVi?.contains(query, ignoreCase = true) == true) ||
                (cat?.nameEn?.contains(query, ignoreCase = true) == true)
        }
    }

    return {
        item(key = field.id, contentType = "pair-header") {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = bi(
                                    "${field.label} (${parsedGroups.size} tướng • Đã mở $unlockedCount/$totalCount)",
                                    "${field.label} (${parsedGroups.size} heroes • Unlocked $unlockedCount/$totalCount)",
                                    lang
                                ),
                                style = MaterialTheme.typography.titleSmall
                            )
                            if (field.description.isNotBlank()) {
                                Text(
                                    text = field.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Button(
                            onClick = onUnlockAll,
                            enabled = totalCount > 0 && unlockedCount < totalCount
                        ) {
                            Icon(Icons.Default.LockOpen, contentDescription = null)
                            Text(bi(" Mở khóa tất cả", " Unlock All", lang))
                        }
                    }

                    if (totalCount == 0) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = bi(
                                "Không tìm thấy trường '${field.jsonPath}' trong tệp save hiện tại.",
                                "Field '${field.jsonPath}' not found in current save file.",
                                lang
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        return@Column
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        singleLine = true,
                        placeholder = { Text(bi("Tìm tướng (Knight, Rogue, Paladin, Hiệp sĩ...)...", "Search hero (Knight, Rogue, Paladin...)...", lang)) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
        filteredGroups.forEach { (heroKey, pairs) ->
            val heroUnlocked = pairs.count { it.third.first }
            val catItem = catalog?.items?.get(heroKey)
            val isExpanded = heroKey in expandedGroups || query.isNotBlank()
            item(key = "${field.id}:group:$heroKey", contentType = "hero") {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(catItem?.localizedName(lang) ?: heroKey, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "$heroKey • ${bi("Đã mở", "Unlocked", lang)} $heroUnlocked/${pairs.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (heroUnlocked == pairs.size) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    if (heroUnlocked < pairs.size) {
                        AssistChip(
                            onClick = { onUnlockGroup(heroKey) },
                            label = { Text(bi("Mở hết", "Unlock", lang)) }
                        )
                    }
                    OutlinedButton(onClick = {
                        expandedGroups = if (heroKey in expandedGroups) {
                            expandedGroups - heroKey
                        } else {
                            expandedGroups + heroKey
                        }
                    }) {
                        Text(if (isExpanded) bi("Thu gọn", "Collapse", lang) else bi("Chi tiết", "Details", lang))
                    }
                }

            }
            if (isExpanded) {
                items(pairs, key = { "${field.id}:pair:$heroKey:${it.first}" }, contentType = { "pair" }) { (idx, keyName, statusPair) ->
                    val (unlocked, rawStr) = statusPair
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                    ) {
                        Text(
                            text = "${field.itemPrefix}$keyName (Value: $rawStr)",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = unlocked,
                            onCheckedChange = { checked -> onToggleSingle(heroKey, idx, checked) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NumberStepperCard(
    field: SchemaField.NumberStepper,
    existsInDoc: Boolean,
    current: Long,
    lang: AppLanguage,
    onNumber: (Long) -> Unit,
    onValueChange: (Long) -> Unit
) {
    var text by remember(current) { mutableStateOf(current.toString()) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = field.label + if (!existsInDoc) bi(" (chưa có trong file — sửa sẽ tạo mới)", " (not yet in file — edit creates it)", lang) else "",
                style = MaterialTheme.typography.titleSmall
            )
            if (field.description.isNotBlank()) {
                Text(
                    field.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onValueChange((current - field.step).coerceIn(field.min, field.max)) }) {
                    Icon(Icons.Default.Remove, contentDescription = bi("Giảm", "Decrease", lang))
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { raw ->
                        val cleaned = raw.filter { it.isDigit() || (it == '-' && field.min < 0L) }
                        val parsed = cleaned.toLongOrNull()
                        if (parsed != null) {
                            val clamped = parsed.coerceIn(field.min, field.max)
                            text = if (parsed != clamped) clamped.toString() else cleaned
                            onNumber(clamped)
                        } else {
                            text = cleaned
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { onValueChange((current + field.step).coerceIn(field.min, field.max)) }) {
                    Icon(Icons.Default.Add, contentDescription = bi("Tăng", "Increase", lang))
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                field.quickAddPresets.forEach { preset ->
                    AssistChip(
                        onClick = { onValueChange((current + preset).coerceIn(field.min, field.max)) },
                        label = { Text("+$preset") }
                    )
                }
                AssistChip(
                    onClick = { onValueChange(field.safeMax) },
                    label = { Text(bi("Max an toàn (${field.safeMax})", "Safe Max (${field.safeMax})", lang)) }
                )
            }
        }
    }
}

@Composable
private fun BooleanSwitchCard(
    field: SchemaField.BooleanSwitch,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(field.label, style = MaterialTheme.typography.titleSmall)
                if (field.description.isNotBlank()) {
                    Text(
                        field.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
private fun StringInputCard(
    field: SchemaField.StringInput,
    value: String,
    onValueChange: (String) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(field.label, style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                readOnly = field.readOnly,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun EnumSelectCard(
    field: SchemaField.EnumSelect,
    currentRaw: String,
    lang: AppLanguage,
    onSelect: (com.dmedit.core.model.EnumOption) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = field.options.firstOrNull { it.value == currentRaw }?.label ?: currentRaw

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(field.label, style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text(selectedLabel.ifBlank { bi("Chọn giá trị...", "Select value...", lang) })
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                field.options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text("${option.label} (${option.value})") },
                        onClick = {
                            expanded = false
                            onSelect(option)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PresetActionCard(
    field: SchemaField.PresetAction,
    currentNode: JsonElement?,
    enabled: Boolean,
    lang: AppLanguage,
    onApply: () -> Unit
) {
    val countText = when (currentNode) {
        is JsonObject -> bi("Hiện có: ${currentNode.size} mục", "Current: ${currentNode.size} items", lang)
        is JsonArray -> bi("Hiện có: ${currentNode.size} mục", "Current: ${currentNode.size} items", lang)
        null -> bi("Hiện chưa có trong tệp (nạp sẽ tạo tự động)", "Not in file yet (will be created automatically)", lang)
        else -> bi("Đã có dữ liệu", "Present", lang)
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(field.label, style = MaterialTheme.typography.titleSmall)
            Text(
                text = countText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            if (field.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = field.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(onClick = onApply, enabled = enabled) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null)
                Text(" ${field.buttonLabel}")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InventoryGridCard(
    field: SchemaField.InventoryGrid,
    entries: Map<String, JsonElement>,
    catalog: ItemCatalog?,
    lang: AppLanguage,
    isModernFormat: Boolean,
    hasPreset: Boolean,
    onNumber: (String, String?, JsonElement) -> Unit,
    onUpdateEntry: (String, JsonElement) -> Unit,
    onBatchSet: (JsonElement) -> Unit,
    onApplyPreset: () -> Unit
): LazyListScope.() -> Unit {
    var input by remember { mutableStateOf("") }
    val query = debouncedSearch(input)

    // Robot is both a hero and a pet. Keep the actual save key unchanged.
    fun catalogItem(key: String) = catalog?.items?.get(
        if (field.jsonPath == "$.petUnlock" && key == "Robot") "pet:Robot" else key
    )
    val usesIntEnum = remember(entries, isModernFormat) {
        val sample = entries.values.firstOrNull() as? JsonPrimitive
        if (sample != null) {
            !sample.isString && sample.longOrNull != null
        } else {
            isModernFormat
        }
    }

    val filtered = remember(entries, query, catalog, field.jsonPath) {
        entries.entries.filter { (key, _) ->
            val cat = catalogItem(key)
            query.isBlank() ||
                key.contains(query, ignoreCase = true) ||
                (cat?.nameVi?.contains(query, ignoreCase = true) == true) ||
                (cat?.nameEn?.contains(query, ignoreCase = true) == true)
        }
    }

    return {
        item(key = field.id, contentType = "inventory-header") {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("${field.label} (${entries.size} ${bi("mục", "items", lang)})", style = MaterialTheme.typography.titleSmall)

                    if (hasPreset) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Button(onClick = onApplyPreset) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null)
                            Text(" ${field.presetButtonLabel}")
                        }
                    }

                    if (entries.isEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = bi(
                                "Không có mục nào tại '${field.jsonPath}' trong tệp save hiện tại.",
                                "No entries at '${field.jsonPath}' in current save file.",
                                lang
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        return@Column
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        singleLine = true,
                        placeholder = { Text(bi("Tìm theo tên hoặc mã...", "Search by name or key...", lang)) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        when (field.valueType) {
                            InventoryValueType.BOOL_UNLOCK -> {
                                Button(onClick = { onBatchSet(JsonPrimitive(true)) }) {
                                    Icon(Icons.Default.LockOpen, contentDescription = null)
                                    Text(bi(" Mở khóa tất cả", " Unlock All", lang))
                                }
                            }
                            InventoryValueType.STRING_UNLOCK -> {
                                Button(onClick = { onBatchSet(JsonPrimitive(field.unlockedStringValue)) }) {
                                    Icon(Icons.Default.LockOpen, contentDescription = null)
                                    Text(bi(" Mở khóa tất cả (${field.unlockedStringValue})", " Unlock All (${field.unlockedStringValue})", lang))
                                }
                            }
                            InventoryValueType.AUTO_ENUM_UNLOCK -> {
                                Button(onClick = {
                                    val target = if (usesIntEnum) JsonPrimitive(2) else JsonPrimitive(field.unlockedStringValue)
                                    onBatchSet(target)
                                }) {
                                    Icon(Icons.Default.LockOpen, contentDescription = null)
                                    Text(
                                        if (usesIntEnum) {
                                            bi(" Mở khóa tất cả (2)", " Unlock All (2)", lang)
                                        } else {
                                            bi(" Mở khóa tất cả (${field.unlockedStringValue})", " Unlock All (${field.unlockedStringValue})", lang)
                                        }
                                    )
                                }
                            }
                            else -> {
                                field.batchSetPresets.forEach { preset ->
                                    AssistChip(
                                        onClick = { onBatchSet(JsonPrimitive(preset)) },
                                        label = { Text(bi("Đặt tất cả = $preset", "Set All = $preset", lang)) }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider()
                }
            }
        }
        items(filtered, key = { "${field.id}:entry:${it.key}" }, contentType = { field.valueType }) { (key, value) ->
            val catItem = catalogItem(key)
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(catItem?.localizedName(lang) ?: key, style = MaterialTheme.typography.bodyMedium)
                    if (catItem != null) {
                        Text(
                            text = "$key • ${catItem.category}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                when (field.valueType) {
                    InventoryValueType.BOOL_UNLOCK -> {
                        val unlocked = JsonTreeReader.asBoolean(value) ?: false
                        Switch(
                            checked = unlocked,
                            onCheckedChange = { onUpdateEntry(key, JsonPrimitive(it)) }
                        )
                    }
                    InventoryValueType.STRING_UNLOCK -> {
                        val curStr = (value as? JsonPrimitive)?.content.orEmpty()
                        val unlocked = curStr == field.unlockedStringValue
                        Switch(
                            checked = unlocked,
                            onCheckedChange = { checked ->
                                onUpdateEntry(
                                    key,
                                    JsonPrimitive(if (checked) field.unlockedStringValue else field.lockedStringValue)
                                )
                            }
                        )
                    }
                    InventoryValueType.AUTO_ENUM_UNLOCK -> {
                        val prim = value as? JsonPrimitive
                        val unlocked = if (prim != null && !prim.isString && prim.longOrNull != null) {
                            prim.longOrNull == 2L
                        } else {
                            prim?.content == field.unlockedStringValue
                        }
                        Switch(
                            checked = unlocked,
                            onCheckedChange = { checked ->
                                val newVal = if (usesIntEnum) {
                                    JsonPrimitive(if (checked) 2 else 1)
                                } else {
                                    JsonPrimitive(if (checked) field.unlockedStringValue else field.lockedStringValue)
                                }
                                onUpdateEntry(key, newVal)
                            }
                        )
                    }
                    else -> {
                        val num = JsonTreeReader.asLong(value) ?: 0L
                        var itemText by remember(num) { mutableStateOf(num.toString()) }
                        val numFieldW = if (LocalConfiguration.current.screenWidthDp < 400) 104.dp else 120.dp
                        var focused by remember { mutableStateOf(false) }
                        val colors = MaterialTheme.colorScheme
                        BasicTextField(
                            value = itemText,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                            cursorBrush = SolidColor(colors.primary),
                            decorationBox = { inner ->
                                Box(Modifier.fillMaxSize().padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                                    inner()
                                }
                            },
                            onValueChange = { raw ->
                                val cleaned = raw.filter { it.isDigit() || (it == '-' && field.min < 0L) }
                                val parsed = cleaned.toLongOrNull()
                                if (parsed != null) {
                                    val clamped = parsed.coerceIn(field.min, field.max)
                                    itemText = if (parsed != clamped) clamped.toString() else cleaned
                                    onNumber(field.jsonPath, key, JsonPrimitive(clamped))
                                } else {
                                    itemText = cleaned
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(numFieldW).height(52.dp)
                                .onFocusChanged { focused = it.isFocused }
                                .border(if (focused) 2.dp else 1.dp,
                                    if (focused) colors.primary else colors.outline, MaterialTheme.shapes.small)
                        )
                    }
                }
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun AutoGeneratedJsonForm(
    jsonRoot: JsonElement,
    catalog: ItemCatalog?,
    lang: AppLanguage,
    onNumber: (String, String?, JsonElement) -> Unit,
    onPatchField: (String, JsonElement) -> Unit,
    onPatchMapEntry: (String, String, JsonElement) -> Unit,
    onBatchMap: (String, JsonElement) -> Unit,
    modifier: Modifier = Modifier
) {
    val obj = jsonRoot as? JsonObject
    var input by remember { mutableStateOf("") }
    val filter = debouncedSearch(input)
    var expandedObjectKeys by remember { mutableStateOf(setOf<String>()) }

    if (obj == null) {
        Column(modifier = modifier.fillMaxSize().padding(16.dp)) {
            Text(
                bi(
                    "JSON gốc là mảng/giá trị đơn — hãy chỉnh sửa ở chế độ Raw.",
                    "Root JSON is an array/primitive — edit in Raw mode.",
                    lang
                )
            )
        }
        return
    }

    val primitiveEntries = remember(obj, filter) {
        obj.entries.filter { (k, v) ->
            v is JsonPrimitive && (filter.isBlank() || k.contains(filter, ignoreCase = true))
        }
    }

    val nestedObjectEntries = remember(obj, filter) {
        obj.entries.filter { (k, v) ->
            v is JsonObject && (
                filter.isBlank() ||
                    k.contains(filter, ignoreCase = true) ||
                    v.keys.any { childKey -> childKey.contains(filter, ignoreCase = true) }
                )
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = bi(
                    "Tự động phân tích JSON: ${primitiveEntries.size} trường đơn • ${nestedObjectEntries.size} nhóm lồng nhau.",
                    "Auto JSON inspector: ${primitiveEntries.size} primitive fields • ${nestedObjectEntries.size} nested objects.",
                    lang
                ),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(10.dp)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            singleLine = true,
            placeholder = { Text(bi("Tìm khóa bất kỳ trong file...", "Search any key in file...", lang)) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
            items(primitiveEntries, key = { "prim_${it.key}" }, contentType = { "primitive" }) { (key, element) ->
                val prim = element as JsonPrimitive
                val path = if (key.contains('.') || key.contains(' ')) "$[\"$key\"]" else "$.$key"
                val catItem = catalog?.items?.get(key)

                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(catItem?.localizedName(lang) ?: key, style = MaterialTheme.typography.bodyMedium)
                            if (catItem != null) {
                                Text(key, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        val boolVal = prim.booleanOrNull
                        val longVal = prim.longOrNull
                        when {
                            !prim.isString && boolVal != null -> {
                                Switch(
                                    checked = boolVal,
                                    onCheckedChange = { onPatchField(path, JsonPrimitive(it)) }
                                )
                            }
                            !prim.isString && longVal != null -> {
                                var numText by remember(longVal) { mutableStateOf(longVal.toString()) }
                                val numW = if (LocalConfiguration.current.screenWidthDp < 420) 118.dp else 150.dp
                                OutlinedTextField(
                                    value = numText,
                                    onValueChange = { raw ->
                                        numText = raw
                                        raw.toLongOrNull()?.let { onNumber(path, null, JsonPrimitive(it)) }
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.width(numW)
                                )
                            }
                            else -> {
                                var strText by remember(prim.content) { mutableStateOf(prim.content) }
                                val strW = if (LocalConfiguration.current.screenWidthDp < 420) 136.dp else 180.dp
                                OutlinedTextField(
                                    value = strText,
                                    onValueChange = {
                                        strText = it
                                        onPatchField(path, JsonPrimitive(it))
                                    },
                                    singleLine = true,
                                    modifier = Modifier.width(strW)
                                )
                            }
                        }
                    }
                }
            }

            nestedObjectEntries.forEach { (groupKey, groupEl) ->
                val childObj = groupEl as JsonObject
                val groupPath = if (groupKey.contains('.') || groupKey.contains(' ')) "$[\"$groupKey\"]" else "$.$groupKey"
                val isExpanded = groupKey in expandedObjectKeys || filter.isNotBlank()

                val matchingChildren = if (!isExpanded) emptyList() else childObj.entries.filter { (ck, cv) ->
                    cv is JsonPrimitive && (filter.isBlank() || ck.contains(filter, true) || groupKey.contains(filter, true))
                }
                item(key = "obj_$groupKey", contentType = "object") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "$groupKey (${childObj.size} ${bi("mục", "items", lang)})",
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(onClick = {
                                    expandedObjectKeys = if (groupKey in expandedObjectKeys) {
                                        expandedObjectKeys - groupKey
                                    } else {
                                        expandedObjectKeys + groupKey
                                    }
                                }) {
                                    Text(if (isExpanded) bi("Thu gọn", "Collapse", lang) else bi("Mở rộng", "Expand", lang))
                                }
                            }

                            if (isExpanded) {
                                Spacer(modifier = Modifier.height(6.dp))
                                if (matchingChildren.isNotEmpty() && matchingChildren.all { (it.value as JsonPrimitive).longOrNull != null }) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        AssistChip(onClick = { onBatchMap(groupPath, JsonPrimitive(999)) }, label = { Text(bi("Tất cả = 999", "All = 999", lang)) })
                                        AssistChip(onClick = { onBatchMap(groupPath, JsonPrimitive(9999)) }, label = { Text(bi("Tất cả = 9999", "All = 9999", lang)) })
                                    }
                                } else if (matchingChildren.isNotEmpty() && matchingChildren.all { (it.value as JsonPrimitive).booleanOrNull != null }) {
                                    AssistChip(onClick = { onBatchMap(groupPath, JsonPrimitive(true)) }, label = { Text(bi("Bật tất cả", "Enable All", lang)) })
                                }
                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            }
                        }
                    }
                }
                items(matchingChildren, key = { "child:${groupKey.length}:$groupKey:${it.key}" }, contentType = { "child" }) { (childKey, childVal) ->
                    val prim = childVal as JsonPrimitive
                    val catItem = catalog?.items?.get(childKey)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(catItem?.localizedName(lang) ?: childKey, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        val b = prim.booleanOrNull
                        val n = prim.longOrNull
                        when {
                            !prim.isString && b != null -> Switch(
                                checked = b,
                                onCheckedChange = { onPatchMapEntry(groupPath, childKey, JsonPrimitive(it)) }
                            )
                            !prim.isString && n != null -> {
                                var t by remember(n) { mutableStateOf(n.toString()) }
                                OutlinedTextField(
                                    value = t,
                                    onValueChange = { raw ->
                                        t = raw
                                        raw.toLongOrNull()?.let { onNumber(groupPath, childKey, JsonPrimitive(it)) }
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.width(120.dp)
                                )
                            }
                            else -> {
                                var t by remember(prim.content) { mutableStateOf(prim.content) }
                                OutlinedTextField(
                                    value = t,
                                    onValueChange = {
                                        t = it
                                        onPatchMapEntry(groupPath, childKey, JsonPrimitive(it))
                                    },
                                    singleLine = true,
                                    modifier = Modifier.width(150.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
