package com.dmedit.core.nativebridge

import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonTreeReaderTest {

    private val sampleJson = Json.parseToJsonElement(
        """
        {
          "gems": 500000,
          "rebornCard": true,
          "intBoolFlag": 1,
          "floatNum": 42.9,
          "playerBag": { "slotCount": 70 },
          "mythicWeapons": [
            { "id": 0, "level": 3 },
            { "id": 27, "level": 3 }
          ],
          "key.with.dots": "ok",
          "key with spaces": 123
        }
        """.trimIndent()
    )

    @Test
    fun readsStandardAndNestedPaths() {
        assertEquals(500000L, JsonTreeReader.asLong(JsonTreeReader.read(sampleJson, "$.gems")))
        assertEquals(70L, JsonTreeReader.asLong(JsonTreeReader.read(sampleJson, "$.playerBag.slotCount")))
        assertEquals(27L, JsonTreeReader.asLong(JsonTreeReader.read(sampleJson, "$.mythicWeapons[1].id")))
        assertEquals(42L, JsonTreeReader.asLong(JsonTreeReader.read(sampleJson, "$.floatNum")))
    }

    @Test
    fun readsQuotedBracketKeysSafely() {
        assertEquals("ok", JsonTreeReader.read(sampleJson, "$[\"key.with.dots\"]")?.toString()?.trim('"'))
        assertEquals(123L, JsonTreeReader.asLong(JsonTreeReader.read(sampleJson, "$['key with spaces']")))
    }

    @Test
    fun handlesBoundaryAndMalformedPathsWithoutThrowing() {
        assertNull(JsonTreeReader.read(sampleJson, "$.nonexistent.deep"))
        assertNull(JsonTreeReader.read(sampleJson, "$.mythicWeapons[99].id"))
        assertNull(JsonTreeReader.read(sampleJson, "$.mythicWeapons[-1].id"))
        assertNull(JsonTreeReader.read(sampleJson, "$.mythicWeapons[notanumber]"))
        assertNull(JsonTreeReader.read(sampleJson, "$.unclosed[0"))
        assertTrue(JsonTreeReader.readObjectMap(sampleJson, "$.mythicWeapons").isEmpty())
        assertEquals(1, JsonTreeReader.readObjectMap(sampleJson, "$.playerBag").size)
    }

    @Test
    fun parsesBooleansAndHexBytes() {
        assertEquals(true, JsonTreeReader.asBoolean(JsonTreeReader.read(sampleJson, "$.rebornCard")))
        assertEquals(true, JsonTreeReader.asBoolean(JsonTreeReader.read(sampleJson, "$.intBoolFlag"), trueInt = 1))
        assertEquals(false, JsonTreeReader.asBoolean(JsonTreeReader.read(sampleJson, "$.intBoolFlag"), trueInt = 2))
        assertNull(JsonTreeReader.asBoolean(JsonTreeReader.read(sampleJson, "$.key.with.dots")))

        assertArrayEquals(
            byteArrayOf(0x00, 0x0F, 0x7F, 0x80.toByte(), 0xFF.toByte()),
            RustCoreEngine.hexToBytes("000f7f80ff")
        )
    }
}
