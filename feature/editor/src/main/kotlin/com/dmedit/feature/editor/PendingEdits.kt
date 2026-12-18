package com.dmedit.feature.editor

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Main-thread queue. Flush before review, mode changes and save, including edits still within the delay. */
internal class PendingEdits(private val scope: CoroutineScope) {
    private val actions = linkedMapOf<String, () -> Unit>()
    private val jobs = mutableMapOf<String, Job>()
    fun schedule(key: String, millis: Long, action: () -> Unit) {
        jobs.remove(key)?.cancel()
        actions[key] = action
        jobs[key] = scope.launch {
            delay(millis)
            jobs.remove(key)
            actions.remove(key)?.invoke()
        }
    }

    fun flush() {
        val pending = actions.values.toList()
        clear()
        pending.forEach { it() }
    }

    fun clear() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        actions.clear()
    }
}
