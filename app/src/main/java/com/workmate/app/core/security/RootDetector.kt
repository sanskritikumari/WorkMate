package com.workmate.app.core.security

import android.os.Build
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Best-effort check for rooted phones. A rooted phone can read the app's private files, so the app
 * shows a warning (it doesn't block: root detection can always be bypassed, and blocking would lock
 * out legitimate developers). Inputs are injectable so the logic is unit-tested.
 */
@Singleton
class RootDetector(
    private val fileExists: (String) -> Boolean,
    private val buildTags: String?
) {
    @Inject constructor() : this({ File(it).exists() }, Build.TAGS)

    fun findings(): List<String> = buildList {
        if (buildTags?.contains("test-keys") == true) add("Firmware signed with test keys")
        SU_PATHS.firstOrNull(fileExists)?.let { add("su binary found at $it") }
        ROOT_APPS.firstOrNull(fileExists)?.let { add("Root management app found at $it") }
    }

    fun isProbablyRooted() = findings().isNotEmpty()

    companion object {
        val SU_PATHS = listOf(
            "/system/bin/su", "/system/xbin/su", "/sbin/su", "/system/sd/xbin/su", "/system/bin/failsafe/su",
            "/data/local/su", "/data/local/xbin/su", "/data/local/bin/su", "/su/bin/su", "/debug_ramdisk/su"
        )
        val ROOT_APPS = listOf("/system/app/Superuser.apk", "/data/adb/magisk", "/sbin/.magisk", "/data/adb/ksu")
    }
}
