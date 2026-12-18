package com.dmedit.core.shell

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext

@Singleton
class GameWriteGate private constructor(folderProvider: () -> File) {
    internal val folder by lazy(folderProvider)
    internal constructor(folder: File) : this({ folder })
    @Inject constructor(paths: AppStoragePaths) : this({ File(paths.getQuickRollbackDir(), "pending") })

    private val locks = ConcurrentHashMap<String, Mutex>()
    private class Lease(val pkg: String) : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<Lease>
    }

    internal fun record(pkg: String): File {
        require(pkg.matches(Regex("[a-zA-Z0-9_]+(?:\\.[a-zA-Z0-9_]+)*")))
        return File(folder, "$pkg.json")
    }

    internal suspend fun <T> exclusive(pkg: String, recovery: Boolean = false, work: suspend () -> T): T {
        val marker = record(pkg)
        if (coroutineContext[Lease]?.pkg == pkg) return work()
        val lock = locks.getOrPut(pkg) { Mutex() }
        check(lock.tryLock()) { bi("Đang ghi dữ liệu. Hãy chờ thao tác hiện tại.", "A save is already in progress.") }
        try {
            check(recovery || !marker.exists()) {
                bi("Còn phiên chờ phục hồi của $pkg. Mở Sửa nhanh để kiểm tra.",
                    "Recovery pending for $pkg. Open Quick Mod to review.")
            }
            return withContext(Lease(pkg)) { work() }
        } finally {
            lock.unlock()
        }
    }

    internal suspend fun <T> forPath(path: String, work: suspend () -> T): T {
        val pkg = Regex("^/data/(?:user/\\d+|data)/([^/]+)/").find(path)?.groupValues?.get(1)
        return if (pkg == null) work() else exclusive(pkg, work = work)
    }
}
