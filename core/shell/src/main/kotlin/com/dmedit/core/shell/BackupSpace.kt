package com.dmedit.core.shell

import java.io.File

/** Allow for ZIP headers, the manifest and block rounding even for uncompressible saves. */
fun backupSpaceRequired(bytes: Long, count: Int): Long {
    require(bytes >= 0 && count >= 0)
    return Math.addExact(Math.addExact(bytes, bytes / 50), 1024L * 1024 + 4096L * count)
}

fun File.requireBackupSpace(bytes: Long, count: Int, available: Long = usableSpace) {
    val required = backupSpaceRequired(bytes, count)
    val need = (required - 1) / 1048576 + 1
    val free = available / 1048576
    check(available >= required) {
        bi("Không đủ dung lượng sao lưu. Cần khoảng $need MB, còn $free MB.",
           "Insufficient backup space. About $need MB required, $free MB available.")
    }
}
