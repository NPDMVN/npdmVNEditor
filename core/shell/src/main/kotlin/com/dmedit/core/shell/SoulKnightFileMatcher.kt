package com.dmedit.core.shell

import com.dmedit.core.model.FileRule
import com.dmedit.core.model.FileStat
import com.dmedit.core.model.GameProfile
import kotlinx.serialization.json.*

/** Rust match_file_rule uses an ordered, case-insensitive search. Specific rules precede catch-alls. */
class SoulKnightFileMatcher(profile: GameProfile) {
    private val rules = profile.fileRules.map { Regex(it.match, RegexOption.IGNORE_CASE) to it }
    fun match(name: String): FileRule? = rules.firstOrNull { it.first.containsMatchIn(name) }?.second
}

internal fun parseHelperListing(output: String): List<Pair<String, FileStat>> =
    Json.parseToJsonElement(output).jsonArray.map { entry ->
        val obj = entry.jsonObject
        obj.getValue("name").jsonPrimitive.content to FileStat(
            modeOctal = obj.getValue("modeOctal").jsonPrimitive.content,
            uid = obj.getValue("uid").jsonPrimitive.int,
            gid = obj.getValue("gid").jsonPrimitive.int,
            sizeBytes = obj.getValue("sizeBytes").jsonPrimitive.long,
            isDirectory = obj.getValue("isDirectory").jsonPrimitive.boolean,
            isSymlink = obj.getValue("isSymlink").jsonPrimitive.boolean
        )
    }

internal fun parseStatRow(row: String): Pair<String, FileStat> {
    val fields = row.split('|', limit = 6)
    require(fields.size == 6)
    return fields[5].substringAfterLast('/') to FileStat(
        modeOctal = fields[0], uid = fields[1].toInt(), gid = fields[2].toInt(),
        sizeBytes = fields[3].toLong(), isDirectory = fields[4].contains("directory", true),
        isSymlink = fields[4].contains("symbolic link", true)
    )
}
