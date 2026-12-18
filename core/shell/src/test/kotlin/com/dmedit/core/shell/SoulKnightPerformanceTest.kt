package com.dmedit.core.shell

import com.dmedit.core.model.FileRule
import com.dmedit.core.model.GameProfile
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class SoulKnightPerformanceTest {
    @Test fun respectsCaseInsensitiveRulePriorityAndAllSaveFormats() {
        val item = FileRule("^item_data(_.*)?\\.data\\.(new|rij)$", "modern")
        val legacy = FileRule("^item_data(_.*)?\\.data$", "legacy")
        val generic = FileRule(".*\\.data\\.(rij|new)$", "other")
        val matcher = SoulKnightFileMatcher(GameProfile(id = "sk", displayName = "SK",
            fileRules = listOf(item, legacy, generic)))
        assertSame(item, matcher.match("ITEM_data_123_.data.NEW"))
        assertSame(item, matcher.match("item_data.data.rij"))
        assertSame(legacy, matcher.match("item_data_123_.data"))
        assertSame(generic, matcher.match("setting.data.rij"))
        assertNull(matcher.match("item_data.data.new.tmp"))
    }

    @Test fun helperAndFallbackAgreeEvenWithSpecialCharacters() {
        val fromHelper = parseHelperListing("""[{"name":"save | one","modeOctal":"660","uid":1055,"gid":1060,"sizeBytes":5000000000,"isDirectory":false,"isSymlink":false}]""")
        assertEquals(fromHelper.single(), parseStatRow("660|1055|1060|5000000000|regular file|./save | one"))
        assertTrue(parseStatRow("775|0|0|1|directory|./folder").second.isDirectory)
        assertTrue(parseStatRow("777|0|0|1|symbolic link|./link").second.isSymlink)
        assertTrue(parseHelperListing("[]").isEmpty())
        assertTrue(runCatching { parseHelperListing("[{}]") }.isFailure)
    }

    @Test fun cachesByRevisionAndNeverCachesFailures() {
        val cache = RevisionCache<String>()
        var reads = 0
        fun read(path: String, rev: Long) = cache.get(path, rev) { (++reads).toString() }
        assertNull(cache.get("p", 0) { null })
        assertEquals("1", read("p", 0))
        assertEquals("1", read("p", 0))
        assertEquals("2", read("other", 0))
        assertEquals("3", read("p", 1))
        assertEquals("4", read("p", 0))
        assertEquals("3", read("p", 1))
    }

    @Test fun snapshotInvalidatedBySameSizeReplacementOrNewOrdering() {
        val stamp = FileStamp("/a/shared_prefs/playerprefs.xml", 123, "42", "01.1", "01.2")
        val names = listOf("item_data_111_.data", "item_data_222_.data")
        val target = TargetSnapshot("/a/files", names, listOf(stamp),
            AccountSnapshot(PrefsAccountSummary(null, null, emptyList(), false), null))
        assertTrue(target.unchanged(target.dir, names, listOf(stamp)))
        assertFalse(target.unchanged(target.dir, names, listOf(stamp.copy(inode = "43"))))
        assertFalse(target.unchanged(target.dir, names, listOf(stamp.copy(modified = "01.2"))))
        assertFalse(target.unchanged(target.dir, names.reversed(), listOf(stamp)))
        assertFalse(target.unchanged(target.dir, names, null))
        assertFalse(target.unchanged("/b/files", names, listOf(stamp)))
    }

    @Test fun manualSelectionSurvivesResumeUntilTheActiveAccountChanges() {
        val files = listOf("game.data", "season_data.data", "item_data_111_.data.new", "item_data_222_.data.rij")
        repeat(20) { i ->
            val old = if (i % 2 == 0) "111" else "222"
            val next = if (old == "111") "222" else "111"
            fun resolve(active: String, pin: String?) = SoulKnightQuickPatchEngine.resolveUidSelection(
                active, listOf(old, next), files.toSet(), files, pin, old)
            assertEquals(next, resolve(old, next).chosenUid)
            assertEquals(next, resolve(next, old).chosenUid)
            assertEquals(next, resolve(next, null).chosenUid)
            assertFalse("" in resolve(next, "").availableUids)
        }
    }

    @Test fun patchKeepsOrderAndUnknownKeysAndLeavesOriginalUntouched() {
        val source = """{"z":7,"pets":{"a":false},"hero":{"knight":[{"Key":0,"Value":0},{"Meta":1}]},"a":1}"""
        val patch = ShardPatch(source)
        patch.setAll("$.pets", JsonPrimitive(true))
        patch.setPairs("$.hero", JsonPrimitive(1))
        patch.set("$.a", JsonPrimitive(5))
        patch.set("$.stats.weapons.count", JsonPrimitive(8))
        assertEquals(source, patch.original.toString())
        assertEquals("""{"z":7,"pets":{"a":true},"hero":{"knight":[{"Key":0,"Value":1},{"Meta":1}]},"a":5,"stats":{"weapons":{"count":8}}}""",
            patch.result().toString())
        assertTrue(runCatching { patch.setAll("$.missing", JsonPrimitive(true)) }.isFailure)
    }

    @Test fun presetMergesRespectExistingValuesAndDedupeIds() {
        val patch = ShardPatch("""{"items":[{"id":1,"n":2}],"values":[1,2],"o":{"n":8}}""")
        val preset = Json.parseToJsonElement("""[{"id":1,"n":7},{"id":3}]""")
        patch.merge("$.items", preset, false, "id")
        assertEquals("""[{"id":1,"n":2},{"id":3}]""", patch.result()["items"].toString())
        patch.merge("$.items", preset, true, "id")
        patch.merge("$.values", Json.parseToJsonElement("[1,2,3,3]"), false)
        patch.merge("$.o", Json.parseToJsonElement("""{"n":1,"new":3}"""), false)
        assertEquals(preset, patch.result()["items"])
        assertEquals("[1,2,3]", patch.result()["values"].toString())
        assertEquals("""{"n":8,"new":3}""", patch.result()["o"].toString())
    }

    @Test fun independentDraftsJoinInOrderAndRejectDuplicateTargets() = runTest {
        val scan = QuickModScanResult()
        fun newDraft() = SaveDraft(scan) { byteArrayOf(0) }
        val joined = newDraft()
        repeat(8) { i ->
            val part = newDraft()
            part.putJson("/data/$i", byteArrayOf(1), JsonObject(emptyMap()), buildJsonObject { put("x", i) })
            joined.append(part)
            assertTrue(runCatching { joined.append(part) }.isFailure)
        }
        assertEquals((0..7).map { it.toString() }, joined.previewFiles().map { it.name })
        assertEquals(8, joined.inputs.size)
        assertTrue(joined.previewFiles().all { it.changes.single().field == "$.x" })
    }
}
