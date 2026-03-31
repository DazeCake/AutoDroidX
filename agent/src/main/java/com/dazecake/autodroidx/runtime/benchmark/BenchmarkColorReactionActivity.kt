package com.dazecake.autodroidx.runtime.benchmark

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.Choreographer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import com.dazecake.autodroidx.utils.Log
import kotlin.random.Random

internal class BenchmarkColorReactionActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val random = Random(System.currentTimeMillis() xor 0x9D1A4B)
    private val choreographer: Choreographer by lazy { Choreographer.getInstance() }

    private lateinit var rootView: FrameLayout
    private lateinit var motionView: BenchmarkMotionView
    private lateinit var blockView: View
    private lateinit var statusView: TextView
    private lateinit var debugView: TextView

    private var currentConfig: InternalBenchmarkRunConfig? = null
    private var blockCenterX: Int = -1
    private var blockCenterY: Int = -1

    private var completedRounds: Int = 0
    private var cycleId: Int = 0
    private var state: String = "idle"
    private var targetVisible: Boolean = false
    private var targetVisibleCycleId: Int = -1
    private var armedAtMs: Long = -1L
    private var targetVisibleAtMs: Long = -1L
    private var targetClickedAtMs: Long = -1L
    private var currentUiFps: Int = -1
    private var averageUiFps: Int = -1
    private var maxUiFps: Int = -1
    private var frameSampleCount: Long = 0L
    private var targetVisibleUiFps: Int = -1
    private var lastCompletedCycleId: Int = -1
    private var lastCompletedArmedAtMs: Long = -1L
    private var lastCompletedVisibleAtMs: Long = -1L
    private var lastCompletedClickedAtMs: Long = -1L
    private var lastCompletedVisibleUiFps: Int = -1
    private var lastCompletedClickedUiFps: Int = -1
    private var lastLatencyMs: Long = -1L
    private var fpsWindowStartNs: Long = 0L
    private var fpsWindowFrameCount: Int = 0
    private var fpsAccumulated: Long = 0L
    private var activityDownCount: Int = 0
    private var activityUpCount: Int = 0
    private var blockDownCount: Int = 0
    private var blockUpCount: Int = 0
    private var blockClickCount: Int = 0
    private var acceptedClickCount: Int = 0
    private var rejectedClickCount: Int = 0
    private var lastTapAccepted: Boolean = false
    private var lastTapReason: String = "none"

    private val prepareRunnable = Runnable { prepareCycle() }
    private val revealRunnable = Runnable { revealTarget() }
    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            onFrame(frameTimeNanos)
            choreographer.postFrameCallback(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupContentView()
        applyConfigIfNeeded(force = true)
    }

    override fun onResume() {
        super.onResume()
        choreographer.postFrameCallback(frameCallback)
        motionView.start()
        applyConfigIfNeeded(force = false)
    }

    override fun onNewIntent(intent: android.content.Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyConfigIfNeeded(force = false)
    }

    override fun onPause() {
        choreographer.removeFrameCallback(frameCallback)
        motionView.stop()
        handler.removeCallbacks(prepareRunnable)
        handler.removeCallbacks(revealRunnable)
        super.onPause()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        logMotion("activity", ev)
        return super.dispatchTouchEvent(ev)
    }

    private fun setupContentView() {
        rootView = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#10151B"))
            setOnTouchListener { _, event ->
                logMotion("root", event)
                false
            }
        }
        motionView = BenchmarkMotionView(this)
        blockView = View(this).apply {
            setBackgroundColor(Color.parseColor(IDLE_HEX))
            isClickable = true
            setOnTouchListener { _, event ->
                logMotion("block", event)
                false
            }
            setOnClickListener { handleBlockTap() }
        }
        statusView = TextView(this).apply {
            setTextColor(Color.parseColor("#E8EEF7"))
            textSize = 14f
            setBackgroundColor(Color.parseColor("#66000000"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        debugView = TextView(this).apply {
            setTextColor(Color.parseColor("#F7F2E8"))
            textSize = 13f
            setBackgroundColor(Color.parseColor("#77220F0B"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        rootView.addView(
            motionView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        )
        rootView.addView(
            blockView,
            FrameLayout.LayoutParams(dp(BLOCK_SIZE_DP), dp(BLOCK_SIZE_DP)).apply {
                gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
                topMargin = dp(BLOCK_TOP_MARGIN_DP)
            }
        )
        rootView.addView(
            debugView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.TOP
                leftMargin = dp(16)
                rightMargin = dp(16)
                topMargin = dp(24)
            }
        )
        rootView.addView(
            statusView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.BOTTOM
                leftMargin = dp(16)
                rightMargin = dp(16)
                bottomMargin = dp(24)
            }
        )
        setContentView(rootView)
        blockView.post {
            val location = IntArray(2)
            blockView.getLocationOnScreen(location)
            blockCenterX = location[0] + blockView.width / 2
            blockCenterY = location[1] + blockView.height / 2
            publishSnapshot(activityReady = true)
        }
    }

    private fun applyConfigIfNeeded(force: Boolean) {
        val config = InternalBenchmarkReactionStore.currentConfig(packageName) ?: return
        if (!force && currentConfig?.runToken == config.runToken) {
            publishSnapshot(activityReady = blockCenterX >= 0 && blockCenterY >= 0)
            return
        }
        currentConfig = config
        resetStateForRun()
        schedulePrepare(PREPARE_DELAY_MS)
        Log.i("benchmark_activity apply_config runToken=${config.runToken} rounds=${config.rounds} target=${config.targetHex}")
    }

    private fun resetStateForRun() {
        handler.removeCallbacks(prepareRunnable)
        handler.removeCallbacks(revealRunnable)
        completedRounds = 0
        cycleId = 0
        state = "idle"
        targetVisible = false
        targetVisibleCycleId = -1
        armedAtMs = -1L
        targetVisibleAtMs = -1L
        targetClickedAtMs = -1L
        targetVisibleUiFps = -1
        lastCompletedCycleId = -1
        lastCompletedArmedAtMs = -1L
        lastCompletedVisibleAtMs = -1L
        lastCompletedClickedAtMs = -1L
        lastCompletedVisibleUiFps = -1
        lastCompletedClickedUiFps = -1
        lastLatencyMs = -1L
        activityDownCount = 0
        activityUpCount = 0
        blockDownCount = 0
        blockUpCount = 0
        blockClickCount = 0
        acceptedClickCount = 0
        rejectedClickCount = 0
        lastTapAccepted = false
        lastTapReason = "reset"
        blockView.setBackgroundColor(Color.parseColor(IDLE_HEX))
        publishSnapshot(activityReady = blockCenterX >= 0 && blockCenterY >= 0)
    }

    private fun schedulePrepare(delayMs: Long) {
        handler.removeCallbacks(prepareRunnable)
        handler.removeCallbacks(revealRunnable)
        handler.postDelayed(prepareRunnable, delayMs)
    }

    private fun prepareCycle() {
        val config = currentConfig ?: return
        if (completedRounds >= config.rounds) {
            state = "finished"
            publishSnapshot(activityReady = true)
            return
        }
        cycleId += 1
        state = "arming"
        armedAtMs = SystemClock.elapsedRealtime()
        targetVisible = false
        targetVisibleCycleId = -1
        targetVisibleAtMs = -1L
        targetClickedAtMs = -1L
        blockView.setBackgroundColor(Color.parseColor(IDLE_HEX))
        publishSnapshot(activityReady = true)
        val revealDelayMs = random.nextLong(TARGET_DELAY_MIN_MS, TARGET_DELAY_MAX_MS + 1L)
        handler.postDelayed(revealRunnable, revealDelayMs)
    }

    private fun revealTarget() {
        val config = currentConfig ?: return
        if (completedRounds >= config.rounds) {
            return
        }
        state = "target_visible"
        targetVisible = true
        targetVisibleCycleId = cycleId
        targetVisibleAtMs = SystemClock.elapsedRealtime()
        targetVisibleUiFps = currentUiFps
        targetClickedAtMs = -1L
        Log.i(
            "benchmark_activity target visible cycle=$cycleId visibleAtMs=$targetVisibleAtMs uiFps=$targetVisibleUiFps"
        )
        blockView.setBackgroundColor(Color.parseColor(config.targetHex))
        publishSnapshot(activityReady = true)
    }

    private fun handleBlockTap() {
        val config = currentConfig ?: return
        blockClickCount += 1
        val rejectReason = when {
            completedRounds >= config.rounds -> "finished"
            !targetVisible -> "not_visible"
            targetVisibleCycleId != cycleId -> "cycle_mismatch"
            else -> null
        }
        if (rejectReason != null) {
            rejectedClickCount += 1
            lastTapAccepted = false
            lastTapReason = rejectReason
            Log.i("benchmark_activity click rejected cycle=$cycleId reason=$rejectReason x=$blockCenterX y=$blockCenterY")
            publishSnapshot(activityReady = true)
            return
        }
        lastTapAccepted = true
        lastTapReason = "accepted"
        val clickedAtMs = SystemClock.elapsedRealtime()
        Log.i(
            "benchmark_activity click accepted cycle=$cycleId x=$blockCenterX y=$blockCenterY visibleAtMs=$targetVisibleAtMs clickedAtMs=$clickedAtMs latencyMs=${(clickedAtMs - targetVisibleAtMs).coerceAtLeast(0L)}"
        )
        lastCompletedCycleId = cycleId
        lastCompletedArmedAtMs = armedAtMs
        lastCompletedVisibleAtMs = targetVisibleAtMs
        lastCompletedClickedAtMs = clickedAtMs
        lastCompletedVisibleUiFps = targetVisibleUiFps
        lastCompletedClickedUiFps = currentUiFps
        lastLatencyMs = (clickedAtMs - targetVisibleAtMs).coerceAtLeast(0L)
        acceptedClickCount += 1
        completedRounds += 1
        targetClickedAtMs = clickedAtMs
        targetVisible = false
        targetVisibleCycleId = -1
        state = if (completedRounds >= config.rounds) "finished" else "cooldown"
        blockView.setBackgroundColor(Color.parseColor(IDLE_HEX))
        publishSnapshot(activityReady = true)
        if (completedRounds < config.rounds) {
            schedulePrepare(POST_COMPLETE_HOLD_MS)
        }
    }

    private fun publishSnapshot(activityReady: Boolean) {
        val config = currentConfig ?: return
        statusView.text = buildString {
            append("run=").append(config.runToken)
            append(" round=").append((completedRounds + 1).coerceAtMost(config.rounds))
            append('/').append(config.rounds)
            append(" state=").append(state)
            append(" cycle=").append(cycleId)
            append(" visible=").append(targetVisible)
            append(" ui_fps=").append(currentUiFps)
            append(" avg_ui_fps=").append(averageUiFps)
            append(" center=(").append(blockCenterX).append(',').append(blockCenterY).append(')')
            append('\n')
            append("touch activity d/u=").append(activityDownCount).append('/').append(activityUpCount)
            append(" block d/u=").append(blockDownCount).append('/').append(blockUpCount)
            append(" accepted=").append(acceptedClickCount)
        }
        debugView.text = buildString {
            append("block click=").append(blockClickCount)
            append(" accepted=").append(acceptedClickCount)
            append(" rejected=").append(rejectedClickCount)
            append('\n')
            append("last tap accepted=").append(lastTapAccepted)
            append(" reason=").append(lastTapReason)
            append('\n')
            append("armed_at=").append(armedAtMs)
            append(" visible_at=").append(targetVisibleAtMs)
            append(" clicked_at=").append(targetClickedAtMs)
            append(" latency=").append(lastLatencyMs)
        }
        InternalBenchmarkReactionStore.updateSnapshot(
            context = this,
            InternalBenchmarkReactionSnapshot(
                runToken = config.runToken,
                rounds = config.rounds,
                completedRounds = completedRounds,
                cycleId = cycleId,
                state = state,
                activityReady = activityReady,
                blockCenterX = blockCenterX,
                blockCenterY = blockCenterY,
                armedAtMs = armedAtMs,
                targetVisible = targetVisible,
                targetVisibleCycleId = targetVisibleCycleId,
                targetHex = config.targetHex,
                targetVisibleAtMs = targetVisibleAtMs,
                targetClickedAtMs = targetClickedAtMs,
                currentUiFps = currentUiFps,
                averageUiFps = averageUiFps,
                maxUiFps = maxUiFps,
                frameSampleCount = frameSampleCount,
                targetVisibleUiFps = targetVisibleUiFps,
                lastCompletedCycleId = lastCompletedCycleId,
                lastCompletedArmedAtMs = lastCompletedArmedAtMs,
                lastCompletedVisibleAtMs = lastCompletedVisibleAtMs,
                lastCompletedClickedAtMs = lastCompletedClickedAtMs,
                lastCompletedVisibleUiFps = lastCompletedVisibleUiFps,
                lastCompletedClickedUiFps = lastCompletedClickedUiFps,
                lastLatencyMs = lastLatencyMs,
                activityDownCount = activityDownCount,
                activityUpCount = activityUpCount,
                blockDownCount = blockDownCount,
                blockUpCount = blockUpCount,
                blockClickCount = blockClickCount,
                acceptedClickCount = acceptedClickCount,
                rejectedClickCount = rejectedClickCount,
                lastTapAccepted = lastTapAccepted,
                lastTapReason = lastTapReason,
            )
        )
    }

    private fun onFrame(frameTimeNanos: Long) {
        if (fpsWindowStartNs == 0L) {
            fpsWindowStartNs = frameTimeNanos
        }
        fpsWindowFrameCount += 1
        val elapsedNs = frameTimeNanos - fpsWindowStartNs
        if (elapsedNs >= FPS_SAMPLE_WINDOW_NS) {
            val fps = ((fpsWindowFrameCount * 1_000_000_000L) / elapsedNs).toInt().coerceAtLeast(0)
            currentUiFps = fps
            maxUiFps = maxOf(maxUiFps, fps)
            fpsAccumulated += fps.toLong()
            frameSampleCount += 1L
            averageUiFps = if (frameSampleCount <= 0L) -1 else (fpsAccumulated / frameSampleCount).toInt()
            fpsWindowStartNs = frameTimeNanos
            fpsWindowFrameCount = 0
            publishSnapshot(activityReady = blockCenterX >= 0 && blockCenterY >= 0)
        }
    }

    private fun dp(value: Int): Int = (resources.displayMetrics.density * value).toInt()

    private fun logMotion(source: String, event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> when (source) {
                "activity" -> activityDownCount += 1
                "block" -> blockDownCount += 1
            }
            MotionEvent.ACTION_UP -> when (source) {
                "activity" -> activityUpCount += 1
                "block" -> blockUpCount += 1
            }
        }
        Log.i(
            "benchmark_activity motion source=$source action=${motionActionName(event.actionMasked)} " +
                "x=${event.rawX.toInt()} y=${event.rawY.toInt()} downTime=${event.downTime} eventTime=${event.eventTime}"
        )
        if (source == "activity" || source == "block") {
            publishSnapshot(activityReady = blockCenterX >= 0 && blockCenterY >= 0)
        }
    }

    private fun motionActionName(action: Int): String = when (action) {
        MotionEvent.ACTION_DOWN -> "down"
        MotionEvent.ACTION_UP -> "up"
        MotionEvent.ACTION_MOVE -> "move"
        MotionEvent.ACTION_CANCEL -> "cancel"
        else -> action.toString()
    }

    private companion object {
        const val BLOCK_SIZE_DP: Int = 160
        const val BLOCK_TOP_MARGIN_DP: Int = 360
        const val PREPARE_DELAY_MS: Long = 400L
        const val POST_COMPLETE_HOLD_MS: Long = 900L
        const val TARGET_DELAY_MIN_MS: Long = 1200L
        const val TARGET_DELAY_MAX_MS: Long = 2200L
        const val IDLE_HEX: String = "#4A5960"
        const val FPS_SAMPLE_WINDOW_NS: Long = 500_000_000L
    }
}

private class BenchmarkMotionView(
    context: android.content.Context,
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var startedAtMs: Long = 0L
    private var running: Boolean = false

    fun start() {
        if (!running) {
            running = true
            startedAtMs = SystemClock.elapsedRealtime()
            postInvalidateOnAnimation()
        }
    }

    fun stop() {
        running = false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val elapsedMs = (SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L)
        val widthF = width.toFloat().coerceAtLeast(1f)
        val heightF = height.toFloat().coerceAtLeast(1f)
        canvas.drawColor(Color.parseColor("#10151B"))

        val barCount = 18
        val bandWidth = widthF / barCount
        for (index in 0 until barCount) {
            val phase = (elapsedMs / 1000f * 5.2f) + index * 0.55f
            val x = ((index * bandWidth) + (kotlin.math.sin(phase.toDouble()).toFloat() * bandWidth * 0.45f))
            val top = heightF * (0.08f + (index % 5) * 0.1f)
            val bottom = top + heightF * (0.12f + ((index % 4) * 0.03f))
            val hue = (elapsedMs / 10f + index * 21f) % 360f
            paint.color = Color.HSVToColor(84, floatArrayOf(hue, 0.72f, 0.96f))
            canvas.drawRoundRect(x, top, x + bandWidth * 0.72f, bottom, 22f, 22f, paint)
        }

        val orbRadius = widthF * 0.06f
        val orbX = widthF * 0.5f + kotlin.math.cos(elapsedMs / 180.0).toFloat() * widthF * 0.28f
        val orbY = heightF * 0.22f + kotlin.math.sin(elapsedMs / 145.0).toFloat() * heightF * 0.1f
        paint.color = Color.HSVToColor(120, floatArrayOf((elapsedMs / 6f) % 360f, 0.45f, 1f))
        canvas.drawCircle(orbX, orbY, orbRadius, paint)

        if (running) {
            postInvalidateOnAnimation()
        }
    }
}
