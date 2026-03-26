package com.dazecake.autodroidx.server.adb

import java.io.File
import java.util.Properties

object AdbLocator {
    fun resolve(): String {
        val properties = Properties()
        val localProperties = File("local.properties")
        if (localProperties.exists()) {
            localProperties.inputStream().use(properties::load)
        }

        val adbName = if (System.getProperty("os.name").startsWith("Windows")) {
            "adb.exe"
        } else {
            "adb"
        }

        val sdkDir = properties.getProperty("sdk.dir")
            ?: System.getenv("ANDROID_SDK_ROOT")
            ?: System.getenv("ANDROID_HOME")
            ?: return adbName

        val adb = File(sdkDir, "platform-tools/$adbName")
        return if (adb.exists()) adb.absolutePath else adbName
    }
}
