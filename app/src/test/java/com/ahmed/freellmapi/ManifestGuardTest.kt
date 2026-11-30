package com.ahmed.freellmapi

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Regression guard for the Mersal launch-crash class (checklist §ز):
 * a foreground service without a declared foregroundServiceType kills the
 * whole process at startup on Android 14+ / targetSdk 34+. Unit tests cannot
 * execute menu/service inflation, so this static check reads the manifest
 * file itself and pins the declaration + permission + 3-arg call.
 */
class ManifestGuardTest {

    private fun manifestText(): String {
        val candidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml"),
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("AndroidManifest.xml not found from ${File(".").absolutePath}")
        return file.readText()
    }

    @Test
    fun serviceDeclaresDataSyncForegroundType() {
        val text = manifestText()
        assertTrue(
            "NodeServerService must declare android:foregroundServiceType=\"dataSync\"",
            text.contains("android:foregroundServiceType=\"dataSync\"")
        )
        assertTrue(
            "Manifest must declare FOREGROUND_SERVICE_DATA_SYNC",
            text.contains("android.permission.FOREGROUND_SERVICE_DATA_SYNC")
        )
    }

    @Test
    fun serviceUsesThreeArgStartForeground() {
        val candidates = listOf(
            File("src/main/java/com/ahmed/freellmapi/NodeServerService.kt"),
            File("app/src/main/java/com/ahmed/freellmapi/NodeServerService.kt"),
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("NodeServerService.kt not found")
        val text = file.readText()
        assertTrue(
            "Service must pass FOREGROUND_SERVICE_TYPE_DATA_SYNC to startForeground on API 29+",
            text.contains("FOREGROUND_SERVICE_TYPE_DATA_SYNC")
        )
    }
}
