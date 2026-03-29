package com.dazecake.autodroidx.runner.benchmark

import com.dazecake.autodroidx.api.operation.OperationApi
import com.dazecake.autodroidx.api.operation.request.InputTapRequest
import com.dazecake.autodroidx.api.operation.request.InputKeyeventRequest
import com.dazecake.autodroidx.api.operation.request.LaunchAppRequest
import com.dazecake.autodroidx.api.system.SystemApi
import com.dazecake.autodroidx.api.vision.VisionApi
import com.dazecake.autodroidx.api.vision.request.StreamStartRequest
import com.dazecake.autodroidx.runner.benchmark.request.BenchmarkColorReactionRequest
import com.dazecake.autodroidx.runner.benchmark.response.BenchmarkColorReactionResponse
import com.dazecake.autodroidx.runner.benchmark.response.BenchmarkColorReactionRoundResult
import com.dazecake.autodroidx.runtime.benchmark.InternalBenchmarkReactionSnapshot
import com.dazecake.autodroidx.runtime.benchmark.InternalBenchmarkReactionStore
import com.dazecake.autodroidx.runtime.vision.AtomicVisionRuntime
import com.dazecake.autodroidx.runtime.vision.AndroidBitmapFrameAnalysisRuntime
import com.dazecake.autodroidx.runtime.vision.FrameAnalysisRuntime
import com.dazecake.autodroidx.runtime.vision.RgbColor
import com.dazecake.autodroidx.runtime.vision.VisionFrameCoordinator
import com.dazecake.autodroidx.runtime.vision.parseHexColor
import com.dazecake.autodroidx.utils.Log

internal class BenchmarkColorReactionRunner(
    private val applicationId: String,
    private val systemApi: SystemApi,
    private val operationApi: OperationApi,
    private val visionApi: VisionApi,
    private val frameCoordinator: VisionFrameCoordinator,
    private val defaultAtomicVisionRuntime: AtomicVisionRuntime? = null,
    private val rootAtomicVisionRuntime: AtomicVisionRuntime? = null,
    private val surfaceMirrorAtomicVisionRuntime: AtomicVisionRuntime? = null,
    private val frameAnalysisRuntime: FrameAnalysisRuntime = AndroidBitmapFrameAnalysisRuntime(),
    private val monotonicNowMs: () -> Long = { android.os.SystemClock.elapsedRealtime() },
) {
    fun run(request: BenchmarkColorReactionRequest): BenchmarkColorReactionResponse {
        val startedAtMs = monotonicNowMs()
        val roundResults = mutableListOf<BenchmarkColorReactionRoundResult>()
        val packageName = applicationId
        val targetColor = parseHexColor(request.targetHex)
        val observationMode = BenchmarkObservationMode.from(request.observationMode)
        val selectedAtomicRuntime = atomicRuntimeFor(observationMode)
        val runToken = InternalBenchmarkReactionStore.prepareRun(
            applicationId = applicationId,
            rounds = request.rounds,
            targetHex = request.targetHex.uppercase(),
        )

        ensureScreenAwakeForBenchmark()
        operationApi.launchApp(
            LaunchAppRequest(
                packageName = packageName,
                activityName = BENCHMARK_ACTIVITY_NAME,
            )
        )
        waitForForegroundPackage(packageName, 5_000L)
        val activitySnapshot = waitForBenchmarkActivityReady(
            runToken = runToken,
            timeoutMs = 5_000L,
        )
        val reactionPoint = FixedDetectionPoint(
            blockIndex = 1,
            x = activitySnapshot.blockCenterX,
            y = activitySnapshot.blockCenterY,
        )
        waitForReactionIdleAtFixedPoint(
            point = reactionPoint,
            timeoutMs = 5_000L,
            observationMode = observationMode,
        )

        val useAtomicPixelPolling = when (observationMode) {
            BenchmarkObservationMode.AUTO -> selectedAtomicRuntime?.isAvailable() == true
            BenchmarkObservationMode.ATOMIC -> {
                check(selectedAtomicRuntime?.isAvailable() == true) {
                    "Atomic observation mode requested, but atomic vision provider is unavailable."
                }
                true
            }
            BenchmarkObservationMode.SURFACE_MIRROR_ATOMIC -> {
                check(selectedAtomicRuntime?.isAvailable() == true) {
                    "Surface mirror atomic observation mode requested, but atomic vision provider is unavailable."
                }
                true
            }
            BenchmarkObservationMode.NATIVE_SNAPSHOT -> false
        }
        val useRoiSnapshotPolling = when (observationMode) {
            BenchmarkObservationMode.AUTO -> !useAtomicPixelPolling && frameCoordinator.hasSnapshotSource()
            BenchmarkObservationMode.ATOMIC -> false
            BenchmarkObservationMode.SURFACE_MIRROR_ATOMIC -> false
            BenchmarkObservationMode.NATIVE_SNAPSHOT -> {
                check(frameCoordinator.hasSnapshotSource()) {
                    "Native snapshot observation mode requested, but snapshot source is unavailable."
                }
                true
            }
        }
        Log.i(
            "benchmark_color_reaction start rounds=${request.rounds} target=${targetColor.toHex()} tolerance=${request.tolerance} mode=${observationMode.wireValue} roi=$useRoiSnapshotPolling atomic=$useAtomicPixelPolling point=${reactionPoint.x},${reactionPoint.y} runToken=$runToken"
        )
        val useStreamPolling = !useRoiSnapshotPolling && !useAtomicPixelPolling
        if (useStreamPolling) {
            visionApi.streamStart(StreamStartRequest(intervalMs = request.streamIntervalMs))
        }
        var finalStreamStatus = visionApi.streamStatus()
        try {
            if (useStreamPolling) {
                waitForCapturedFrames(3, 5_000L)
            }

            repeat(request.rounds) { roundIndex ->
                val expectedCompletedRounds = roundIndex + 1
                waitForReactionCycleReady(
                    runToken = runToken,
                    expectedCycleId = expectedCompletedRounds,
                    timeoutMs = 6_000L,
                )
                Log.i("benchmark_color_reaction round=${roundIndex + 1} phase=wait_target")
                val colorMatch = if (useAtomicPixelPolling) {
                    waitForTargetWithAtomicPixelPolling(
                        target = targetColor,
                        tolerance = request.tolerance,
                        point = reactionPoint,
                        timeoutMs = request.timeoutPerRoundMs,
                        atomicRuntime = selectedAtomicRuntime ?: error("Atomic runtime unavailable"),
                    )
                } else if (useRoiSnapshotPolling) {
                    waitForTargetWithSnapshotRoiPolling(
                        target = targetColor,
                        tolerance = request.tolerance,
                        point = reactionPoint,
                        timeoutMs = request.timeoutPerRoundMs,
                    )
                } else {
                    waitForTargetOnStreamFrame(
                        minimumSequenceExclusive = frameCoordinator.latestStreamAnalysisFrameOrNull()?.sequence ?: 0L,
                        target = targetColor,
                        tolerance = request.tolerance,
                        points = listOf(reactionPoint),
                        timeoutMs = request.timeoutPerRoundMs,
                        frameIntervalEstimateMs = request.streamIntervalMs.toLong(),
                    )
                }
                val detectedAtMs = monotonicNowMs()
                Log.i(
                    "benchmark_color_reaction round=${roundIndex + 1} phase=target_detected seq_latency=${colorMatch.streamObservationLatencyMs} frameSource=${colorMatch.frameSourceType} hex=${colorMatch.hex}"
                )

                val tapResponse = operationApi.inputTap(
                    InputTapRequest(
                        x = colorMatch.point.x,
                        y = colorMatch.point.y,
                    )
                )
                val clickDispatchedAtMs = monotonicNowMs()
                Log.i(
                    "benchmark_color_reaction round=${roundIndex + 1} phase=tap_dispatched provider=${tapResponse.provider} latencyMs=${clickDispatchedAtMs - detectedAtMs}"
                )
                val appSnapshot = waitForReactionRoundCompletion(
                    runToken = runToken,
                    expectedCycleId = expectedCompletedRounds,
                    timeoutMs = 4_000L,
                )
                waitForTargetGone(
                    target = targetColor,
                    tolerance = request.tolerance,
                    point = reactionPoint,
                    timeoutMs = 2_000L,
                    observationMode = observationMode,
                )
                val targetVisibleAtMs = appSnapshot.lastCompletedVisibleAtMs
                val clickCompletedAtMs = appSnapshot.lastCompletedClickedAtMs
                check(targetVisibleAtMs >= 0L) {
                    "Invalid target visible timestamp for round $expectedCompletedRounds: $appSnapshot"
                }
                check(clickCompletedAtMs >= 0L) {
                    "Invalid target clicked timestamp for round $expectedCompletedRounds: $appSnapshot"
                }
                val endToEndLatencyMs = (clickCompletedAtMs - targetVisibleAtMs).coerceAtLeast(0L)
                val findColorLatencyMs = (detectedAtMs - targetVisibleAtMs).coerceAtLeast(0L)
                val postTargetFrameWaitMs = colorMatch.matchedFrameElapsedMs
                    ?.takeIf { it >= targetVisibleAtMs }
                    ?.let { (it - targetVisibleAtMs).coerceAtLeast(0L) }
                val frameAnalysisMs = colorMatch.matchedFrameElapsedMs
                    ?.let { matchedFrameElapsedMs ->
                        (detectedAtMs - matchedFrameElapsedMs).coerceAtLeast(0L)
                    }
                    ?.coerceAtMost(findColorLatencyMs)
                    ?: colorMatch.frameAnalysisMs.coerceAtLeast(0L).coerceAtMost(findColorLatencyMs)
                val frameAcquireWaitMs = postTargetFrameWaitMs
                    ?.coerceAtMost(findColorLatencyMs)
                    ?: colorMatch.frameAcquireWaitMs
                        .takeIf { it >= 0L }
                        ?.coerceAtMost(findColorLatencyMs.coerceAtLeast(0L))
                    ?: colorMatch.frameIntervalEstimateMs
                        ?.takeIf { it >= 0L }
                        ?.let { minOf(it, (findColorLatencyMs - frameAnalysisMs).coerceAtLeast(0L)) }
                    ?: (findColorLatencyMs - frameAnalysisMs).coerceAtLeast(0L)
                val clickDispatchLatencyMs = (clickDispatchedAtMs - detectedAtMs).coerceAtLeast(0L)
                val clickCompletionLatencyMs = (clickCompletedAtMs - clickDispatchedAtMs).coerceAtLeast(0L)
                val agentObservationLatencyMs = findColorLatencyMs
                val agentActionLatencyMs = (findColorLatencyMs + clickDispatchLatencyMs).coerceAtLeast(0L)
                Log.i(
                    "benchmark_color_reaction round=${roundIndex + 1} phase=metrics " +
                        "targetVisibleAtMs=$targetVisibleAtMs detectedAtMs=$detectedAtMs matchedFrameElapsedMs=${colorMatch.matchedFrameElapsedMs} " +
                        "findColorLatencyMs=$findColorLatencyMs frameAcquireWaitMs=$frameAcquireWaitMs frameAnalysisMs=$frameAnalysisMs " +
                        "roiLastFrameIntervalMs=${colorMatch.roiLastFrameIntervalMs} roiAverageFrameIntervalMs=${colorMatch.roiAverageFrameIntervalMs} " +
                        "frameSource=${colorMatch.frameSourceType}"
                )

                roundResults += BenchmarkColorReactionRoundResult(
                    roundIndex = expectedCompletedRounds,
                    targetVisibleAtMs = targetVisibleAtMs,
                    detectedAtMs = detectedAtMs,
                    clickDispatchedAtMs = clickDispatchedAtMs,
                    clickCompletedAtMs = clickCompletedAtMs,
                    agentObservationLatencyMs = agentObservationLatencyMs,
                    agentActionLatencyMs = agentActionLatencyMs,
                    endToEndLatencyMs = endToEndLatencyMs,
                    findColorLatencyMs = findColorLatencyMs,
                    frameAcquireWaitMs = frameAcquireWaitMs,
                    frameAnalysisMs = frameAnalysisMs,
                    roiLastFrameIntervalMs = colorMatch.roiLastFrameIntervalMs ?: -1L,
                    roiAverageFrameIntervalMs = colorMatch.roiAverageFrameIntervalMs ?: -1L,
                    clickDispatchLatencyMs = clickDispatchLatencyMs,
                    clickCompletionLatencyMs = clickCompletionLatencyMs,
                    targetVisibleUiFps = appSnapshot.lastCompletedVisibleUiFps,
                    clickCompletedUiFps = appSnapshot.lastCompletedClickedUiFps,
                    matchedX = colorMatch.point.x,
                    matchedY = colorMatch.point.y,
                    matchedHex = colorMatch.hex,
                    frameSourceType = colorMatch.frameSourceType,
                    clickProvider = tapResponse.provider,
                )
                Log.i(
                    "benchmark_color_reaction round=${roundIndex + 1} phase=round_done endToEndLatencyMs=$endToEndLatencyMs findColorLatencyMs=$findColorLatencyMs frameAcquireWaitMs=$frameAcquireWaitMs frameAnalysisMs=$frameAnalysisMs clickDispatchLatencyMs=$clickDispatchLatencyMs clickCompletionLatencyMs=$clickCompletionLatencyMs"
                )
            }
        } finally {
            if (useStreamPolling) {
                finalStreamStatus = runCatching { visionApi.streamStop() }.getOrElse { finalStreamStatus }
            }
        }

        val endToEndLatencies = roundResults.map { it.endToEndLatencyMs }
        val agentObservationLatencies = roundResults.map { it.agentObservationLatencyMs }
        val agentActionLatencies = roundResults.map { it.agentActionLatencyMs }
        val findColorLatencies = roundResults.map { it.findColorLatencyMs }
        val frameAcquireWaitLatencies = roundResults.map { it.frameAcquireWaitMs }
        val frameAnalysisLatencies = roundResults.map { it.frameAnalysisMs }
        val clickDispatchLatencies = roundResults.map { it.clickDispatchLatencyMs }
        val clickCompletionLatencies = roundResults.map { it.clickCompletionLatencyMs }
        val roiFrameIntervals = roundResults.mapNotNull { it.roiAverageFrameIntervalMs.takeIf { value -> value >= 0L } }
        val visibleUiFpsValues = roundResults.mapNotNull { it.targetVisibleUiFps.takeIf { fps -> fps >= 0 } }
        val clickedUiFpsValues = roundResults.mapNotNull { it.clickCompletedUiFps.takeIf { fps -> fps >= 0 } }
        val finalSnapshot = readInternalReactionSnapshot(runToken)
        val bridgeState = frameCoordinator.atomicStateSnapshotOrNull() ?: selectedAtomicRuntime?.stateSnapshot()
        return BenchmarkColorReactionResponse(
            packageName = packageName,
            success = roundResults.size == request.rounds,
            rounds = request.rounds,
            completedRounds = roundResults.size,
            streamIntervalMs = request.streamIntervalMs,
            targetHex = request.targetHex.uppercase(),
            tolerance = request.tolerance,
            totalDurationMs = monotonicNowMs() - startedAtMs,
            averageAgentObservationLatencyMs = agentObservationLatencies.averageOrZero(),
            averageAgentActionLatencyMs = agentActionLatencies.averageOrZero(),
            averageEndToEndLatencyMs = endToEndLatencies.averageOrZero(),
            minEndToEndLatencyMs = endToEndLatencies.minOrNull() ?: -1L,
            maxEndToEndLatencyMs = endToEndLatencies.maxOrNull() ?: -1L,
            averageFindColorLatencyMs = findColorLatencies.averageOrZero(),
            averageFrameAcquireWaitMs = frameAcquireWaitLatencies.averageOrZero(),
            averageFrameAnalysisMs = frameAnalysisLatencies.averageOrZero(),
            averageClickDispatchLatencyMs = clickDispatchLatencies.averageOrZero(),
            averageClickCompletionLatencyMs = clickCompletionLatencies.averageOrZero(),
            averageUiRenderFps = finalSnapshot?.averageUiFps ?: -1,
            maxUiRenderFps = finalSnapshot?.maxUiFps ?: -1,
            averageVisibleUiFps = visibleUiFpsValues.averageIntOrNegative(),
            averageClickedUiFps = clickedUiFpsValues.averageIntOrNegative(),
            averageRoiFrameIntervalMs = roiFrameIntervals.averageOrZero(),
            lastRoiFrameIntervalMs = roundResults.lastOrNull()?.roiLastFrameIntervalMs ?: -1L,
            averageStreamFrameIntervalMs = finalStreamStatus.averageFrameIntervalMs,
            averageStreamCaptureDurationMs = finalStreamStatus.averageCaptureDurationMs,
            maxStreamCaptureDurationMs = finalStreamStatus.maxCaptureDurationMs,
            averageBridgeFrameIntervalMs = bridgeState?.averageFrameIntervalMs?.takeIf { it >= 0L },
            frameSourceType = roundResults.lastOrNull()?.frameSourceType,
            clickProvider = roundResults.lastOrNull()?.clickProvider,
            roundsResult = roundResults,
        )
    }

    private fun waitForCapturedFrames(minimumFrames: Long, timeoutMs: Long) {
        val deadline = monotonicNowMs() + timeoutMs
        while (monotonicNowMs() <= deadline) {
            if (visionApi.streamStatus().capturedFrames >= minimumFrames) {
                return
            }
            Thread.sleep(40)
        }
        error("Timed out waiting for captured frames >= $minimumFrames")
    }

    private fun ensureScreenAwakeForBenchmark() {
        repeat(3) {
            if (!isLikelyBlackScreen()) {
                return
            }
            runCatching { operationApi.inputKeyevent(InputKeyeventRequest("KEYCODE_WAKEUP")) }
            runCatching { operationApi.inputKeyevent(InputKeyeventRequest("82")) }
            Thread.sleep(300)
        }
        Log.w("benchmark_color_reaction phase=screen_awake_check black_screen_persisted=true")
    }

    private fun isLikelyBlackScreen(): Boolean {
        val sample = sampleReactionPointOrNull(
            x = REACTION_SAMPLE_X,
            y = REACTION_SAMPLE_Y,
            observationMode = BenchmarkObservationMode.AUTO,
        ) ?: return false
        val black = sample.color.red <= 2 && sample.color.green <= 2 && sample.color.blue <= 2
        Log.i(
            "benchmark_color_reaction phase=screen_awake_check source=${sample.frameSourceType} sequence=${sample.sequence} color=${sample.color.toHex()} black=$black"
        )
        return black
    }

    private fun waitForTargetOnStreamFrame(
        minimumSequenceExclusive: Long,
        target: RgbColor,
        tolerance: Int,
        points: List<FixedDetectionPoint>,
        timeoutMs: Long,
        frameIntervalEstimateMs: Long?,
    ): FixedPointColorMatch = run {
        val deadline = monotonicNowMs() + timeoutMs
        var lastObservedSequence = minimumSequenceExclusive
        val loopStartedAtMs = monotonicNowMs()
        var totalAnalysisMs = 0L
        while (monotonicNowMs() <= deadline) {
            val streamFrame = frameCoordinator.latestStreamAnalysisFrameOrNull()
            if (streamFrame == null || streamFrame.sequence <= lastObservedSequence) {
                Thread.sleep(4)
                continue
            }
            lastObservedSequence = streamFrame.sequence
            try {
                for (point in points) {
                    val analysisStartedAtMs = monotonicNowMs()
                    val pixel = frameAnalysisRuntime.samplePixel(streamFrame.frame, point.x, point.y)
                    totalAnalysisMs += (monotonicNowMs() - analysisStartedAtMs).coerceAtLeast(0L)
                    if (colorCloseEnough(pixel.color, target, tolerance)) {
                        val totalObservationMs = (monotonicNowMs() - loopStartedAtMs).coerceAtLeast(0L)
                        return@run FixedPointColorMatch(
                            point = point,
                            hex = pixel.color.toHex(),
                            frameSourceType = streamFrame.frame.frameSourceType,
                            streamObservationLatencyMs = totalObservationMs,
                            frameAcquireWaitMs = (totalObservationMs - totalAnalysisMs).coerceAtLeast(0L),
                            frameAnalysisMs = totalAnalysisMs,
                            frameIntervalEstimateMs = frameIntervalEstimateMs,
                        )
                    }
                }
            } finally {
                streamFrame.frame.release()
            }
            Thread.sleep(4)
        }
        error("Timed out waiting for target color on stream fixed points")
    }

    private fun waitForTargetWithAtomicPixelPolling(
        target: RgbColor,
        tolerance: Int,
        point: FixedDetectionPoint,
        timeoutMs: Long,
        atomicRuntime: AtomicVisionRuntime,
    ): FixedPointColorMatch {
        val loopStartedAtMs = monotonicNowMs()
        atomicRuntime.waitPixel(
            target = target,
            tolerance = tolerance,
            x = point.x,
            y = point.y,
            timeoutMs = timeoutMs,
            pollMs = 4L,
        )?.let { result ->
            if (result.matched && result.color != null) {
                val bridgeState = atomicRuntime.stateSnapshot()
                val totalObservationMs = (monotonicNowMs() - loopStartedAtMs).coerceAtLeast(0L)
                return FixedPointColorMatch(
                    point = point,
                    hex = result.color.toHex(),
                    frameSourceType = result.frameSourceType,
                    streamObservationLatencyMs = totalObservationMs,
                    frameAcquireWaitMs = result.frameAcquireWaitMs,
                    frameAnalysisMs = result.frameAnalysisMs,
                    matchedFrameElapsedMs = result.matchedFrameElapsedMs.takeIf { it >= 0L },
                    frameIntervalEstimateMs = bridgeState?.averageFrameIntervalMs?.takeIf { it >= 0L },
                    roiLastFrameIntervalMs = result.roiLastFrameIntervalMs.takeIf { it >= 0L },
                    roiAverageFrameIntervalMs = result.roiAverageFrameIntervalMs.takeIf { it >= 0L },
                )
            }
        }
        val deadline = monotonicNowMs() + timeoutMs
        var lastObservedSequence = -1L
        var iteration = 0
        while (monotonicNowMs() <= deadline) {
            iteration += 1
            val sample = atomicRuntime.samplePixel(point.x, point.y)
            if (sample == null || sample.sequence <= lastObservedSequence) {
                if (iteration <= 5 || iteration % 50 == 0) {
                    Log.i(
                        "benchmark_color_reaction phase=atomic_wait skip=true iteration=$iteration sequence=${sample?.sequence ?: -1} lastObservedSequence=$lastObservedSequence"
                    )
                }
                Thread.sleep(4)
                continue
            }
            lastObservedSequence = sample.sequence
            if (iteration <= 5 || iteration % 50 == 0) {
                Log.i(
                    "benchmark_color_reaction phase=atomic_wait iteration=$iteration sequence=${sample.sequence} color=${sample.color.toHex()} point=${sample.x},${sample.y}"
                )
            }
            if (colorCloseEnough(sample.color, target, tolerance)) {
                return FixedPointColorMatch(
                    point = point,
                    hex = sample.color.toHex(),
                    frameSourceType = sample.frameSourceType,
                    streamObservationLatencyMs = monotonicNowMs() - loopStartedAtMs,
                    frameAcquireWaitMs = (monotonicNowMs() - loopStartedAtMs).coerceAtLeast(0L),
                    frameAnalysisMs = 0L,
                    frameIntervalEstimateMs = atomicRuntime.stateSnapshot()?.averageFrameIntervalMs?.takeIf { it >= 0L },
                )
            }
            Thread.sleep(4)
        }
        Log.w(
            "benchmark_color_reaction phase=atomic_wait timeout point=${point.x},${point.y} lastSequence=$lastObservedSequence timeoutMs=$timeoutMs"
        )
        error("Timed out waiting for target color on atomic fixed point")
    }

    private fun waitForTargetWithSnapshotRoiPolling(
        target: RgbColor,
        tolerance: Int,
        point: FixedDetectionPoint,
        timeoutMs: Long,
    ): FixedPointColorMatch {
        val deadline = monotonicNowMs() + timeoutMs
        val loopStartedAtMs = monotonicNowMs()
        var iteration = 0
        var totalAnalysisMs = 0L
        var previousCaptureStartedAtMs = -1L
        var frameIntervalsTotalMs = 0L
        var frameIntervalsCount = 0L
        while (monotonicNowMs() <= deadline) {
            iteration += 1
            val captureStartedAtMs = monotonicNowMs()
            if (previousCaptureStartedAtMs >= 0L) {
                frameIntervalsTotalMs += (captureStartedAtMs - previousCaptureStartedAtMs).coerceAtLeast(0L)
                frameIntervalsCount += 1L
            }
            previousCaptureStartedAtMs = captureStartedAtMs
            val radiusPx = snapshotCaptureRadiusPx(BenchmarkObservationMode.NATIVE_SNAPSHOT)
            val frame = frameCoordinator.captureSnapshotRegionFrame(
                point.x - radiusPx,
                point.y - radiusPx,
                point.x + radiusPx,
                point.y + radiusPx,
            )
            try {
                val analysisStartedAtMs = monotonicNowMs()
                val pixel = frameAnalysisRuntime.samplePixel(frame, point.x, point.y)
                totalAnalysisMs += (monotonicNowMs() - analysisStartedAtMs).coerceAtLeast(0L)
                if (iteration <= 5 || iteration % 50 == 0) {
                    Log.i(
                        "benchmark_color_reaction phase=roi_wait iteration=$iteration color=${pixel.color.toHex()} point=${pixel.x},${pixel.y} frameSource=${frame.frameSourceType}"
                    )
                }
                if (colorCloseEnough(pixel.color, target, tolerance)) {
                    val totalObservationMs = (monotonicNowMs() - loopStartedAtMs).coerceAtLeast(0L)
                    return FixedPointColorMatch(
                        point = point,
                        hex = pixel.color.toHex(),
                        frameSourceType = frame.frameSourceType,
                        streamObservationLatencyMs = totalObservationMs,
                        frameAcquireWaitMs = (totalObservationMs - totalAnalysisMs).coerceAtLeast(0L),
                        frameAnalysisMs = totalAnalysisMs,
                        frameIntervalEstimateMs = if (frameIntervalsCount > 0L) frameIntervalsTotalMs / frameIntervalsCount else null,
                    )
                }
            } finally {
                frame.release()
            }
            Thread.sleep(ROI_POLL_INTERVAL_MS)
        }
        Log.w(
            "benchmark_color_reaction phase=roi_wait timeout point=${point.x},${point.y} timeoutMs=$timeoutMs"
        )
        error("Timed out waiting for target color on snapshot roi fixed point")
    }

    private fun waitForTargetGone(
        target: RgbColor,
        tolerance: Int,
        point: FixedDetectionPoint,
        timeoutMs: Long,
        observationMode: BenchmarkObservationMode,
    ) {
        val deadline = monotonicNowMs() + timeoutMs
        while (monotonicNowMs() <= deadline) {
            val sample = sampleReactionPointOrNull(point.x, point.y, observationMode)
            if (sample != null && !colorCloseEnough(sample.color, target, tolerance)) {
                return
            }
            Thread.sleep(8)
        }
    }

    private fun waitForReactionIdleAtFixedPoint(
        point: FixedDetectionPoint,
        timeoutMs: Long,
        observationMode: BenchmarkObservationMode,
    ) {
        val deadline = monotonicNowMs() + timeoutMs
        while (monotonicNowMs() <= deadline) {
            val sample = sampleReactionPointOrNull(point.x, point.y, observationMode)
            if (sample != null && colorCloseEnough(sample.color, REACTION_IDLE_COLOR, REACTION_IDLE_TOLERANCE)) {
                Log.i(
                    "benchmark_color_reaction phase=wait_idle_ready source=${sample.frameSourceType} sequence=${sample.sequence} color=${sample.color.toHex()} point=${sample.x},${sample.y}"
                )
                return
            }
            Thread.sleep(20)
        }
        Log.w("benchmark_color_reaction phase=wait_idle_ready timeout point=${point.x},${point.y}")
    }

    private fun waitForReactionRoundCompletion(
        runToken: Long,
        expectedCycleId: Int,
        timeoutMs: Long,
    ): InternalBenchmarkReactionSnapshot {
        val deadline = monotonicNowMs() + timeoutMs
        var lastSnapshot: InternalBenchmarkReactionSnapshot? = null
        while (monotonicNowMs() <= deadline) {
            val snapshot = readInternalReactionSnapshot(runToken) ?: run {
                Thread.sleep(15)
                continue
            }
            lastSnapshot = snapshot
            if (snapshot.lastCompletedCycleId == expectedCycleId && snapshot.lastCompletedClickedAtMs >= 0L) {
                return snapshot
            }
            Thread.sleep(15)
        }
        error("Timed out waiting for reaction round completion cycle=$expectedCycleId lastSnapshot=$lastSnapshot")
    }

    private fun waitForReactionCycleReady(
        runToken: Long,
        expectedCycleId: Int,
        timeoutMs: Long,
    ) {
        val deadline = monotonicNowMs() + timeoutMs
        var lastSnapshot: InternalBenchmarkReactionSnapshot? = null
        while (monotonicNowMs() <= deadline) {
            val snapshot = readInternalReactionSnapshot(runToken) ?: run {
                Thread.sleep(15)
                continue
            }
            lastSnapshot = snapshot
            if (snapshot.cycleId == expectedCycleId && snapshot.state == "arming" && !snapshot.targetVisible) {
                return
            }
            if (snapshot.cycleId == expectedCycleId && snapshot.targetVisible && snapshot.targetVisibleCycleId == expectedCycleId) {
                Log.w("benchmark_color_reaction phase=cycle_ready_missed_arming cycle=$expectedCycleId state=${snapshot.state}")
                return
            }
            Thread.sleep(15)
        }
        error("Timed out waiting for reaction cycle ready=$expectedCycleId lastSnapshot=$lastSnapshot")
    }

    private fun waitForBenchmarkActivityReady(
        runToken: Long,
        timeoutMs: Long,
    ): InternalBenchmarkReactionSnapshot {
        val deadline = monotonicNowMs() + timeoutMs
        var lastSnapshot: InternalBenchmarkReactionSnapshot? = null
        while (monotonicNowMs() <= deadline) {
            val snapshot = readInternalReactionSnapshot(runToken)
            if (snapshot != null) {
                lastSnapshot = snapshot
                if (snapshot.activityReady && snapshot.blockCenterX >= 0 && snapshot.blockCenterY >= 0) {
                    return snapshot
                }
            }
            Thread.sleep(15)
        }
        error("Timed out waiting for benchmark activity ready runToken=$runToken lastSnapshot=$lastSnapshot")
    }

    private fun readInternalReactionSnapshot(runToken: Long): InternalBenchmarkReactionSnapshot? =
        InternalBenchmarkReactionStore.snapshot(
            applicationId = applicationId,
            runToken = runToken,
        )

    private fun waitForForegroundPackage(packageName: String, timeoutMs: Long) {
        val deadline = monotonicNowMs() + timeoutMs
        while (monotonicNowMs() <= deadline) {
            val foreground = systemApi.foregroundApp()
            if (foreground.packageName == packageName) {
                return
            }
            Thread.sleep(80)
        }
        error("Timed out waiting for foreground package: $packageName")
    }

    private fun List<Long>.averageOrZero(): Long =
        if (isEmpty()) -1L else average().toLong()

    private fun List<Int>.averageIntOrNegative(): Int =
        if (isEmpty()) -1 else average().toInt()

    private fun colorCloseEnough(actual: RgbColor, target: RgbColor, tolerance: Int): Boolean =
        kotlin.math.abs(actual.red - target.red) <= tolerance &&
            kotlin.math.abs(actual.green - target.green) <= tolerance &&
            kotlin.math.abs(actual.blue - target.blue) <= tolerance

    private fun sampleReactionPointOrNull(
        x: Int,
        y: Int,
        observationMode: BenchmarkObservationMode,
    ): PointColorSample? {
        if (observationMode != BenchmarkObservationMode.NATIVE_SNAPSHOT) {
            atomicRuntimeFor(observationMode)?.takeIf { it.isAvailable() }?.samplePixel(x, y)?.let { atomic ->
                return PointColorSample(
                    sequence = atomic.sequence,
                    x = atomic.x,
                    y = atomic.y,
                    color = atomic.color,
                    frameSourceType = atomic.frameSourceType,
                )
            }
        }
        val radiusPx = snapshotCaptureRadiusPx(observationMode)
        frameCoordinator.captureSnapshotRegionFrame(
            x - radiusPx,
            y - radiusPx,
            x + radiusPx,
            y + radiusPx,
        ).let { frame ->
            try {
                val pixel = frameAnalysisRuntime.samplePixel(frame, x, y)
                return PointColorSample(
                    sequence = -1L,
                    x = pixel.x,
                    y = pixel.y,
                    color = pixel.color,
                    frameSourceType = frame.frameSourceType,
                )
            } finally {
                frame.release()
            }
        }
    }

    private data class FixedDetectionPoint(
        val blockIndex: Int,
        val x: Int,
        val y: Int,
    )

    private data class FixedPointColorMatch(
        val point: FixedDetectionPoint,
        val hex: String,
        val frameSourceType: String,
        val streamObservationLatencyMs: Long,
        val frameAcquireWaitMs: Long,
        val frameAnalysisMs: Long,
        val frameIntervalEstimateMs: Long?,
        val matchedFrameElapsedMs: Long? = null,
        val roiLastFrameIntervalMs: Long? = null,
        val roiAverageFrameIntervalMs: Long? = null,
    )

    private data class PointColorSample(
        val sequence: Long,
        val x: Int,
        val y: Int,
        val color: RgbColor,
        val frameSourceType: String,
    )

    private fun snapshotCaptureRadiusPx(observationMode: BenchmarkObservationMode): Int =
        if (observationMode == BenchmarkObservationMode.NATIVE_SNAPSHOT) {
            NATIVE_SNAPSHOT_CAPTURE_RADIUS_PX
        } else {
            DEFAULT_ROI_CAPTURE_RADIUS_PX
        }

    private fun atomicRuntimeFor(observationMode: BenchmarkObservationMode): AtomicVisionRuntime? =
        when (observationMode) {
            BenchmarkObservationMode.SURFACE_MIRROR_ATOMIC -> surfaceMirrorAtomicVisionRuntime
            BenchmarkObservationMode.AUTO,
            -> defaultAtomicVisionRuntime ?: rootAtomicVisionRuntime
            BenchmarkObservationMode.ATOMIC,
            BenchmarkObservationMode.NATIVE_SNAPSHOT,
            -> rootAtomicVisionRuntime
        }

    private companion object {
        const val BENCHMARK_ACTIVITY_NAME: String = ".runtime.benchmark.BenchmarkColorReactionActivity"
        const val REACTION_SAMPLE_X: Int = 360
        const val REACTION_SAMPLE_Y: Int = 880
        const val DEFAULT_ROI_CAPTURE_RADIUS_PX: Int = 8
        const val NATIVE_SNAPSHOT_CAPTURE_RADIUS_PX: Int = 0
        const val ROI_POLL_INTERVAL_MS: Long = 1L
        const val REACTION_IDLE_TOLERANCE: Int = 24
        val REACTION_IDLE_COLOR: RgbColor = RgbColor(
            red = 0x4A,
            green = 0x59,
            blue = 0x60,
        )
    }
}

private enum class BenchmarkObservationMode(
    val wireValue: String,
) {
    AUTO("auto"),
    ATOMIC("atomic"),
    SURFACE_MIRROR_ATOMIC("surface_mirror_atomic"),
    NATIVE_SNAPSHOT("native_snapshot");

    companion object {
        fun from(value: String): BenchmarkObservationMode =
            entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) } ?: AUTO
    }
}
