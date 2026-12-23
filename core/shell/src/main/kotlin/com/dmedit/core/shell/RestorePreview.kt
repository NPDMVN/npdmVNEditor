package com.dmedit.core.shell

import java.io.File

/** Keep exactly the inspected inputs and final writes (including any synchronized XML). */
class RestorePreview internal constructor(internal val draft: SaveDraft, selected: Set<String>) {
    val uid = draft.scan.selectedUid
    val packageName = draft.scan.packageName
    val version = draft.scan.installedGameVersion?.versionName.orEmpty()
    private val changes = draft.files
    val created = changes.filter { it.before == null }.map { File(it.path).name }
    val overwritten = changes.filter { it.before != null }.map { File(it.path).name }
    val unchanged = (selected - changes.map { it.path }.toSet()).map { File(it).name }
    val count = changes.size
}
