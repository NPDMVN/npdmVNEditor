package com.dmedit.core.shell

import kotlinx.serialization.json.*
import java.io.File

data class ValueChange(val field: String, val before: String?, val after: String?)
data class FilePreview(val name: String, val created: Boolean, val changes: List<ValueChange>)

class QuickPreview internal constructor(
    internal val draft: SaveDraft,
    internal val plan: QuickModPlan,
    val skipped: List<String>
) {
    val uid = draft.scan.selectedUid
    val packageName = draft.scan.packageName
    val backup = plan.autoCreateSkdbBackup
    val modern = draft.scan.preferModernFormat
    val files = draft.previewFiles()
    val fishChipsTarget = plan.fishChipsTarget.takeIf { draft.scan.targets.itemFile != null }

    init {
        check(!plan.hasMissingCurrency) { bi("Thiếu số tiền.", "Missing currency amount.") }
        val guard = QuickSelectionGuard(plan, uid, draft.heroOrder, fishChipsTarget)
        for (file in files) for (change in file.changes) {
            val correctFile = change.field != FISH_CHIPS_PATH ||
                file.name == draft.scan.targets.itemFile?.let { File(it).name }
            check(correctFile && guard.permits(change, file.created)) {
                bi("Đã chặn thay đổi ngoài lựa chọn ở ${file.name} · ${change.field}",
                    "Blocked an unselected change in ${file.name} · ${change.field}")
            }
        }
    }
}

internal fun sameBytes(left: ByteArray?, right: ByteArray?): Boolean =
    if (left == null) right == null else right != null && left.contentEquals(right)

internal data class PlannedFile(val path: String, val before: ByteArray?, val after: ByteArray?)

/** Immutable inputs and one final output per path. A second XML patch reads the first patch. */
internal class SaveDraft(
    val scan: QuickModScanResult,
    private val readDisk: suspend (String) -> ByteArray?
) {
    val inputs = linkedMapOf<String, ByteArray?>()
    private val outputs = linkedMapOf<String, ByteArray?>()
    private val details = mutableMapOf<String, List<ValueChange>>()
    var heroOrder: List<String> = emptyList()
        private set
    val files get() = outputs.mapNotNull { (path, after) ->
        val before = inputs.getValue(path)
        if (sameBytes(before, after)) null else PlannedFile(path, before, after)
    }

    suspend fun original(path: String): ByteArray? {
        if (path !in inputs) inputs[path] = readDisk(path)
        return inputs[path]
    }

    suspend fun read(path: String): ByteArray = checkNotNull(
        if (path in outputs) outputs[path] else original(path)
    ) { bi("Thiếu tệp ${File(path).name}.", "Missing file ${File(path).name}.") }

    suspend fun put(path: String, bytes: ByteArray?, created: Boolean? = null) {
        val before = original(path)
        check(created == null || created == (before == null)) { staleSaveMessage() }
        outputs[path] = bytes
    }

    suspend fun putJson(path: String, bytes: ByteArray, oldText: String?, newText: String) {
        val before = oldText?.let { Json.parseToJsonElement(it) }
        val after = Json.parseToJsonElement(newText)
        putJson(path, bytes, before, after)
    }

    suspend fun putJson(path: String, bytes: ByteArray, before: JsonElement?, after: JsonElement) {
        if (path == scan.targets.gameFile) {
            heroOrder = ((after as? JsonObject)?.get("heroUnlock") as? JsonObject)?.keys.orEmpty().toList()
        }
        if (before == after) return
        put(path, bytes, before == null)
        details[path] = jsonChanges(before, after)
    }

    /** Join isolated shard drafts in plan order, rejecting overlapping targets. */
    fun append(part: SaveDraft) {
        check(part.scan == scan && part.inputs.keys.none { it in inputs }) { staleSaveMessage() }
        inputs.putAll(part.inputs)
        outputs.putAll(part.outputs)
        details.putAll(part.details)
        if (part.heroOrder.isNotEmpty()) heroOrder = part.heroOrder
    }

    fun previewFiles() = files.map { file ->
        val values = details[file.path] ?: if (file.path == scan.targets.prefsFile) {
            val old = prefsValues(checkNotNull(file.before))
            val new = prefsValues(checkNotNull(file.after))
            (old.keys + new.keys).mapNotNull { key ->
                if (old[key] == new[key]) null else ValueChange(key, old[key]?.second, new[key]?.second)
            }
        } else emptyList()
        FilePreview(File(file.path).name, file.before == null, values)
    }
}

internal fun staleSaveMessage() = bi(
    "Tài khoản hoặc dữ liệu đã thay đổi. Hãy quét lại rồi xem trước.",
    "The account or data changed. Rescan and review the changes again."
)

internal fun prefsValues(bytes: ByteArray) = SoulKnightFormatSyncer.parsePrefsNodes(bytes).mapValues { (_, node) ->
    node.tagName to SoulKnightFormatSyncer.nodeValue(node)
}

internal fun jsonChanges(before: JsonElement?, after: JsonElement?): List<ValueChange> {
    val rows = mutableListOf<ValueChange>()
    fun visit(path: String, a: JsonElement?, b: JsonElement?) {
        if (a == b) return
        when {
            (a is JsonObject || b is JsonObject) && (a == null || a is JsonObject) && (b == null || b is JsonObject) -> {
                val x = (a as? JsonObject).orEmpty()
                val y = (b as? JsonObject).orEmpty()
                (x.keys + y.keys).forEach { key -> visit("$path.$key", x[key], y[key]) }
                if (x.isEmpty() && y.isEmpty()) rows += ValueChange(path, a?.toString(), b?.toString())
            }
            (a is JsonArray || b is JsonArray) && (a == null || a is JsonArray) && (b == null || b is JsonArray) -> {
                val x = (a as? JsonArray).orEmpty()
                val y = (b as? JsonArray).orEmpty()
                for (index in 0 until maxOf(x.size, y.size))
                    visit("$path[$index]", x.getOrNull(index), y.getOrNull(index))
                if (x.isEmpty() && y.isEmpty()) rows += ValueChange(path, a?.toString(), b?.toString())
            }
            else -> rows += ValueChange(path, a?.toString(), b?.toString())
        }
    }
    visit("$", before, after)
    return rows
}
