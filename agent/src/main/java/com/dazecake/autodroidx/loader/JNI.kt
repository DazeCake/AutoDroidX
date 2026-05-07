package com.dazecake.autodroidx.loader

import android.annotation.SuppressLint
import android.os.Build
import com.dazecake.autodroidx.utils.Log
import java.nio.ByteBuffer

class JNI {

    external fun bootstrap(): String
    external fun scriptCreateLuaRuntime(
        scriptId: String,
        entryPath: String,
    ): Long
    external fun scriptLoadRuntime(handle: Long): String?
    external fun scriptInstallFacade(
        handle: Long,
        snapshotJson: String,
    ): String?
    external fun scriptStartRuntime(handle: Long): String?
    external fun scriptCancelRuntime(handle: Long): Boolean
    external fun scriptDisposeRuntime(handle: Long): Boolean
    external fun evdevDescribeTouchDevice(): String?
    external fun evdevTap(
        x: Int,
        y: Int,
        displayWidth: Int,
        displayHeight: Int,
    ): String?
    external fun uinputPrepare(
        width: Int,
        height: Int,
    ): Boolean
    external fun uinputTap(
        x: Int,
        y: Int,
        width: Int,
        height: Int,
    ): Boolean

    external fun samplePixelRgbaDirect(
        buffer: ByteBuffer,
        rowStride: Int,
        pixelStride: Int,
        x: Int,
        y: Int,
    ): Int

    external fun findColorRgbaDirect(
        buffer: ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        targetRed: Int,
        targetGreen: Int,
        targetBlue: Int,
        tolerance: Int,
        stepX: Int,
        stepY: Int,
    ): LongArray?

    fun isLoaded(): Boolean = loaded

    @SuppressLint("UnsafeDynamicallyLoadedCode")
    companion object {
        @Volatile
        private var loaded: Boolean = false

        init {
            // dirty hack
            // app_process is not able to load libraries from the apk because it can't set the LD_LIBRARY_PATH
            // try to get lib absolute path from CLASSPATH and load it absolute
            // and useLegacyPackaging should be set to false in the build.gradle.kts
            val libPath = (System.getenv("CLASSPATH")?.plus("!/lib/")
                ?: "/data/local/tmp/autodroidx-agent.jar!/lib/".also {
                    Log.i("CLASSPATH not found, using default path")
                }) + Build.SUPPORTED_ABIS[0] +
                    "/libScriptLoader.so"

            try {
                System.load(libPath)
                loaded = true
            } catch (e: Throwable) {
                Log.e("Failed to load library:\n\t" + e.message)
                loaded = false
            }
        }
    }
}
