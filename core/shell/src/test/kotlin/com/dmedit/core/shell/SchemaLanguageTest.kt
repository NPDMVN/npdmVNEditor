package com.dmedit.core.shell

import org.junit.Assert.*
import org.junit.Test
import kotlinx.serialization.json.*

class SchemaLanguageTest {
    @Test fun translatesNestedLabelsWithoutChangingKeysOrMissingTranslations() {
        val vi = Json.parseToJsonElement("""[{"title":"V","titleEn":"E","jsonPath":"x","jsonPathEn":"y","label":"L"}]""")
        val en = englishSchema(vi).jsonArray.first().jsonObject
        assertEquals("E", en.getValue("title").jsonPrimitive.content)
        assertEquals("x", en.getValue("jsonPath").jsonPrimitive.content)
        assertEquals("L", en.getValue("label").jsonPrimitive.content)
        assertEquals("V", vi.jsonArray.first().jsonObject.getValue("title").jsonPrimitive.content)
    }
}
