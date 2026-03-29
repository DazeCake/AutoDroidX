package com.dazecake.autodroidx.runtime.vision

import com.dazecake.autodroidx.runtime.root.RootRuntime
import com.dazecake.autodroidx.runtime.shell.ShellCommandExecutor
import com.dazecake.autodroidx.utils.Log

class RootAtomicVisionRuntime(
    private val shell: ShellCommandExecutor,
    private val rootRuntime: RootRuntime,
    private val agentJarPath: String = "/data/local/tmp/autodroidx-agent.jar",
    private val bridgeEntryClass: String = "com.dazecake.autodroidx.runtime.vision.RootVideoStreamBridge",
) : AtomicVisionRuntime {
    private val bridgeClient: RootVideoStreamBridgeClient = RootVideoStreamBridgeClient()

    @Volatile
    private var bridgeProcess: Process? = null

    override fun isAvailable(): Boolean =
        rootRuntime.state().enabled && ensureBridgeReady()

    override fun samplePixel(x: Int, y: Int): AtomicPixelSampleResult? {
        if (!ensureBridgeReady()) {
            return null
        }
        val startedAtMs = android.os.SystemClock.elapsedRealtime()
        val result = runCatching { bridgeClient.samplePixel(x, y) }.getOrElse { error ->
            Log.w("atomic sample_pixel failed x=$x y=$y error=${error.message}")
            return null
        }
        val durationMs = (android.os.SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L)
        Log.i("atomic sample_pixel x=${result.x} y=${result.y} seq=${result.sequence} color=${result.color.toHex()} durationMs=$durationMs")
        return AtomicPixelSampleResult(
            providerName = RootVideoBridgeDefaults.PROVIDER_NAME,
            frameSourceType = result.frameSourceType,
            format = result.format,
            bytes = result.bytes,
            sequence = result.sequence,
            x = result.x,
            y = result.y,
            color = result.color,
        )
    }

    override fun findColor(
        target: RgbColor,
        tolerance: Int,
        x: Int?,
        y: Int?,
        x2: Int?,
        y2: Int?,
    ): AtomicColorMatchResult? {
        if (!ensureBridgeReady()) {
            return null
        }
        val startedAtMs = android.os.SystemClock.elapsedRealtime()
        val result = runCatching { bridgeClient.findColor(target, tolerance, x, y, x2, y2) }.getOrElse { error ->
            Log.w("atomic find_color failed target=${target.toHex()} tolerance=$tolerance error=${error.message}")
            return null
        }
        val durationMs = (android.os.SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L)
        Log.i(
            "atomic find_color target=${target.toHex()} matched=${result.matched} seq=${result.sequence} point=${result.x},${result.y} durationMs=$durationMs"
        )
        return AtomicColorMatchResult(
            providerName = RootVideoBridgeDefaults.PROVIDER_NAME,
            frameSourceType = result.frameSourceType,
            format = result.format,
            bytes = result.bytes,
            sequence = result.sequence,
            frameAcquireWaitMs = result.frameAcquireWaitMs,
            frameAnalysisMs = result.frameAnalysisMs,
            target = target,
            tolerance = tolerance,
            matched = result.matched,
            x = result.x,
            y = result.y,
            color = result.color,
        )
    }

    override fun waitPixel(
        target: RgbColor,
        tolerance: Int,
        x: Int,
        y: Int,
        timeoutMs: Long,
        pollMs: Long,
    ): AtomicWaitPixelResult? {
        if (!ensureBridgeReady()) {
            return null
        }
        val startedAtMs = android.os.SystemClock.elapsedRealtime()
        val result = runCatching { bridgeClient.waitPixel(target, tolerance, x, y, timeoutMs, pollMs) }.getOrElse { error ->
            Log.w("atomic wait_pixel failed target=${target.toHex()} x=$x y=$y timeoutMs=$timeoutMs error=${error.message}")
            return null
        }
        val durationMs = (android.os.SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L)
        Log.i(
            "atomic wait_pixel target=${target.toHex()} matched=${result.matched} seq=${result.sequence} point=${result.x},${result.y} " +
                "durationMs=$durationMs matchedFrameElapsedMs=${result.matchedFrameElapsedMs} " +
                "roiLastFrameIntervalMs=${result.roiLastFrameIntervalMs} roiAverageFrameIntervalMs=${result.roiAverageFrameIntervalMs}"
        )
        return AtomicWaitPixelResult(
            providerName = RootVideoBridgeDefaults.PROVIDER_NAME,
            frameSourceType = result.frameSourceType,
            format = result.format,
            bytes = result.bytes,
            sequence = result.sequence,
            frameAcquireWaitMs = result.frameAcquireWaitMs,
            frameAnalysisMs = result.frameAnalysisMs,
            matchedFrameElapsedMs = result.matchedFrameElapsedMs,
            roiLastFrameIntervalMs = result.roiLastFrameIntervalMs,
            roiAverageFrameIntervalMs = result.roiAverageFrameIntervalMs,
            matched = result.matched,
            x = result.x,
            y = result.y,
            color = result.color,
        )
    }

    override fun stateSnapshot(): RootVideoBridgeStateSnapshot? =
        if (ensureBridgeReady()) bridgeClient.stateSnapshot() else null

    private fun ensureBridgeReady(): Boolean {
        if (!rootRuntime.state().enabled) {
            return false
        }
        if (isCompatibleBridgeReady()) {
            return true
        }
        cleanupBridge()
        val process = ProcessBuilder(
            "/system/bin/sh",
            "-c",
            "su -c ${shell.quote("CLASSPATH=$agentJarPath app_process / $bridgeEntryClass ${RootVideoBridgeDefaults.PORT}")}",
        )
            .redirectErrorStream(true)
            .start()
        bridgeProcess = process
        repeat(20) {
            if (isCompatibleBridgeReady()) {
                return true
            }
            Thread.sleep(100)
        }
        return false
    }

    private fun isCompatibleBridgeReady(): Boolean =
        runCatching { bridgeClient.ping() }.getOrDefault(false) &&
            runCatching { bridgeClient.stateSnapshot() }.getOrNull()?.bridgeProtocol == RootVideoBridgeDefaults.BRIDGE_PROTOCOL_VERSION

    private fun cleanupBridge() {
        runCatching { bridgeClient.shutdown() }
        runCatching { shell.run("su -c ${shell.quote("rm -f ${RootVideoBridgeDefaults.LOG_PATH}")}") }
        runCatching {
            shell.run(
                "su -c ${
                    shell.quote(
                        "for pid in \$(ps -A -o PID,ARGS | grep '[R]ootVideoStreamBridge' | awk '{print \$1}'); do kill -9 \$pid; done"
                    )
                }"
            )
        }
        bridgeProcess?.destroy()
        bridgeProcess = null
        repeat(10) {
            if (!runCatching { bridgeClient.ping() }.getOrDefault(false)) {
                return
            }
            Thread.sleep(100)
        }
    }
}
