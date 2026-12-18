package com.dmedit.core.shell

import com.dmedit.core.model.GameProfile
import com.dmedit.core.model.SaveFileEntry
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class SoulKnightPackagesTest {
    private val global = "com.ChillyRoom.DungeonShooter"
    private val vn = "$global.vn"
    private val kt = "com.chillyroom.dungeonshooter.kt"

    @Test fun manifestAndProfileCoverEachEditionAndUseItsOwnXml() {
        val main = File(checkNotNull(System.getProperty("appMainDir")))
        val profile = Json { ignoreUnknownKeys = true }.decodeFromString(GameProfile.serializer(),
            main.resolve("assets/profiles/soul_knight/profile.json").readText())
        val manifest = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(main.resolve("AndroidManifest.xml"))
        val nodes = manifest.getElementsByTagName("package")
        val visible = (0 until nodes.length).map { nodes.item(it).attributes.getNamedItem("android:name").nodeValue }
        assertEquals(listOf(global, vn, kt), profile.packages)
        assertTrue(visible.containsAll(profile.packages))
        for (pkg in profile.packages) {
            assertEquals("shared_prefs/$pkg.v2.playerprefs.xml", profile.paths.resolveSharedPrefs(pkg))
        }
    }

    @Test fun selectionOnlyUsesInstalledEditionsAndSurvivesChanges() {
        assertNull(selectGamePackage(emptyList(), vn))
        assertEquals(vn, selectGamePackage(listOf(vn), global))
        assertEquals(global, selectGamePackage(listOf(global), vn))
        assertEquals(global, selectGamePackage(listOf(global, vn), null))
        assertEquals(vn, selectGamePackage(listOf(global, vn, kt), vn))
        assertEquals(kt, selectGamePackage(listOf(global, vn, kt), kt))
    }

    @Test fun vietnamCloudIdAndLocalShardResolveToOneAccount() {
        val xml = """<map>
            <string name="cloudSaveId">VNM_123456789</string>
            <string name="_movedLocalDataIds_">VNM_123456789,</string>
            <int name="OpenRijTest_123456789" value="1"/>
            <int name="123456789_gems" value="7"/>
        </map>"""
        val nodes = SoulKnightFormatSyncer.parsePrefsNodes(xml.toByteArray())
        val active = SoulKnightFormatSyncer.detectActiveAccountHint(nodes)
        assertEquals("123456789", active)
        val observed = SoulKnightFormatSyncer.collectObservedUids(nodes)
        assertEquals(listOf("123456789"), observed)
        val files = listOf("item_data_123456789_.data.new", "item_data.data")
        val selection = SoulKnightQuickPatchEngine.resolveUidSelection(active, observed, files.toSet(), files, null)
        assertEquals(observed, selection.availableUids)
        assertEquals(active, selection.chosenUid)
    }

    @Test fun useUnityPrefsOnlyAndRejectAmbiguousAlternatives() {
        fun entry(name: String) = SaveFileEntry(name, "/prefs/$name", name)
        val primary = entry("$vn.v2.playerprefs.xml")
        val legacy = entry("$vn.playerprefs.xml")
        val sdk = entry("sdk_cache.xml")
        assertEquals(primary.fullPath, playerPrefsPath(primary.fullPath, listOf(sdk, legacy, primary)))
        assertEquals(legacy.fullPath, playerPrefsPath(primary.fullPath, listOf(sdk, legacy)))
        assertNull(playerPrefsPath(primary.fullPath, listOf(sdk)))
        assertNull(playerPrefsPath(primary.fullPath, listOf(legacy, entry("playerprefs.xml"))))
    }

    @Test fun identicalUidAndFileNamesDoNotShareHistoryOrCache() {
        val session = QuickRollbackSession("rb_test", 1, vn, "123456", "test", emptyList())
        val other = QuickModScanResult(hasRoot = true, packageName = global, selectedUid = "123456")
        assertNull(listOf(session).latestFor(other))
        val names = listOf("game.data")
        val stamps = listOf(FileStamp("game.data", 1L, "2", "3", "4"))
        val snapshot = TargetSnapshot("/data/user/0/$vn/files", names, stamps,
            AccountSnapshot(PrefsAccountSummary(null, null, emptyList(), false), null))
        assertFalse(snapshot.unchanged("/data/user/0/$global/files", names, stamps))
    }
}
