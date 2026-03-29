package com.dazecake.autodroidx.testapp

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.abs
import kotlin.random.Random

class MainActivity : AppCompatActivity() {
    private lateinit var statusPrimaryView: TextView
    private lateinit var statusSecondaryView: TextView
    private lateinit var statusFocusView: TextView
    private lateinit var frameProbeStatusView: TextView
    private lateinit var frameProbeSurface: TextView
    private lateinit var reactionTestStatusView: TextView
    private lateinit var interactionSurface: FrameLayout
    private lateinit var inputTarget: EditText
    private lateinit var resetButton: Button
    private lateinit var semanticButtonAlpha: Button
    private lateinit var semanticButtonBeta: Button
    private lateinit var reactionBlocks: List<View>

    private var tapCount: Int = 0
    private var swipeCount: Int = 0
    private var lastTap: String = "none"
    private var lastSwipe: String = "none"
    private var lastInput: String = ""
    private var semanticState: String = "idle"
    private var focusState: String = "idle"

    private var interactionDownX: Float = 0f
    private var interactionDownY: Float = 0f

    private val frameProbeHandler = Handler(Looper.getMainLooper())
    private val frameProbeRandom = Random(System.currentTimeMillis())
    private var frameProbeSequence: Long = 0
    private var frameProbeHex: String = FRAME_PROBE_PALETTE.first()
    private var frameProbeRunning: Boolean = false
    private val frameProbeTicker = object : Runnable {
        override fun run() {
            if (!frameProbeRunning) {
                return
            }
            advanceFrameProbe()
            frameProbeHandler.postDelayed(this, FRAME_PROBE_INTERVAL_MS)
        }
    }

    private val reactionTestHandler = Handler(Looper.getMainLooper())
    private val reactionTestRandom = Random(System.currentTimeMillis() xor 0x5A17C3)
    private val reactionLatenciesMs = mutableListOf<Long>()
    private var reactionTestRunning: Boolean = false
    private var reactionCurrentRound: Int = 1
    private var reactionCompletedRounds: Int = 0
    private var reactionCurrentCycleId: Int = 0
    private var reactionState: String = "idle"
    private var reactionCycleArmedAtMs: Long = -1L
    private var reactionTargetVisible: Boolean = false
    private var reactionTargetIndex: Int = -1
    private var reactionTargetVisibleCycleId: Int = -1
    private var reactionTargetVisibleAtMs: Long? = null
    private var reactionTargetClickedAtMs: Long? = null
    private var reactionLastCompletedCycleId: Int = -1
    private var reactionLastCompletedArmedAtMs: Long = -1L
    private var reactionLastCompletedVisibleAtMs: Long = -1L
    private var reactionLastCompletedClickedAtMs: Long = -1L
    private var reactionLastLatencyMs: Long = -1L
    private val reactionPrepareRunnable = Runnable { prepareReactionRound() }
    private val reactionRevealRunnable = Runnable { revealReactionTarget() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusPrimaryView = findViewById(R.id.status_primary)
        statusSecondaryView = findViewById(R.id.status_secondary)
        statusFocusView = findViewById(R.id.status_focus)
        frameProbeStatusView = findViewById(R.id.frame_probe_status)
        frameProbeSurface = findViewById(R.id.frame_probe_surface)
        reactionTestStatusView = findViewById(R.id.reaction_test_status)
        interactionSurface = findViewById(R.id.interaction_surface)
        inputTarget = findViewById(R.id.input_target)
        resetButton = findViewById(R.id.reset_button)
        semanticButtonAlpha = findViewById(R.id.semantic_button_alpha)
        semanticButtonBeta = findViewById(R.id.semantic_button_beta)
        reactionBlocks = listOf(
            findViewById(R.id.reaction_block_1),
        )

        configureInteractionSurface()
        configureInputTarget()
        configureResetButton()
        configureSemanticButtons()
        configureFocusTracking()
        configureFrameProbe()
        configureReactionTest()

        updateStatusViews()
    }

    override fun onResume() {
        super.onResume()
        startFrameProbe()
        startReactionTest()
        inputTarget.requestFocus()
        inputTarget.setSelection(inputTarget.text?.length ?: 0)
        focusState = "activity_resumed"
        updateStatusViews()
    }

    override fun onPause() {
        stopFrameProbe()
        stopReactionTest()
        super.onPause()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            focusState = "key_down=${KeyEvent.keyCodeToString(event.keyCode)}"
            updateStatusViews()
        }
        return super.dispatchKeyEvent(event)
    }

    private fun configureInteractionSurface() {
        interactionSurface.isClickable = true
        interactionSurface.isFocusable = true
        interactionSurface.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    interactionDownX = event.x
                    interactionDownY = event.y
                    focusState = "interaction_down"
                    updateStatusViews()
                    true
                }

                MotionEvent.ACTION_UP -> {
                    val deltaX = event.x - interactionDownX
                    val deltaY = event.y - interactionDownY
                    if (abs(deltaX) <= 24f && abs(deltaY) <= 24f) {
                        tapCount += 1
                        lastTap = "${event.x.toInt()},${event.y.toInt()}"
                        focusState = "interaction_tap"
                        flashSurface(interactionSurface, "#D97757")
                    } else if (abs(deltaX) >= 48f || abs(deltaY) >= 48f) {
                        swipeCount += 1
                        lastSwipe = "${interactionDownX.toInt()},${interactionDownY.toInt()}->${event.x.toInt()},${event.y.toInt()}"
                        focusState = "interaction_swipe"
                        flashSurface(interactionSurface, "#F0C4B7")
                    }
                    updateStatusViews()
                    true
                }

                else -> false
            }
        }
    }

    private fun configureInputTarget() {
        inputTarget.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                lastInput = s?.toString().orEmpty()
                updateStatusViews()
            }

            override fun afterTextChanged(s: Editable?) = Unit
        })

        inputTarget.setOnFocusChangeListener { _, hasFocus ->
            focusState = if (hasFocus) "input_focused" else "input_blurred"
            updateStatusViews()
        }
    }

    private fun configureResetButton() {
        resetButton.setOnClickListener {
            tapCount = 0
            swipeCount = 0
            lastTap = "none"
            lastSwipe = "none"
            lastInput = ""
            semanticState = "idle"
            inputTarget.setText("")
            inputTarget.clearFocus()
            focusState = "reset"
            resetReactionTest()
            updateStatusViews()
        }
    }

    private fun configureSemanticButtons() {
        semanticButtonAlpha.setOnClickListener {
            semanticState = "alpha_clicked"
            focusState = "semantic_alpha"
            updateStatusViews()
        }
        semanticButtonBeta.setOnClickListener {
            semanticState = "beta_clicked"
            focusState = "semantic_beta"
            updateStatusViews()
        }
    }

    private fun configureFocusTracking() {
        window.decorView.findViewById<View>(android.R.id.content).isFocusableInTouchMode = true
    }

    private fun configureFrameProbe() {
        frameProbeSurface.isFocusable = false
        frameProbeSurface.isClickable = false
        updateFrameProbeViews()
    }

    private fun configureReactionTest() {
        reactionBlocks.forEachIndexed { index, block ->
            block.isClickable = true
            block.isFocusable = false
            block.setOnClickListener { handleReactionBlockTap(index) }
        }
        paintReactionBlocks()
        updateReactionTestViews()
    }

    private fun updateStatusViews() {
        statusPrimaryView.text = "ready_state=READY tap_count=$tapCount swipe_count=$swipeCount"
        statusSecondaryView.text = "input_text=$lastInput semantic_state=$semanticState"
        statusFocusView.text = "focus_state=$focusState"
    }

    private fun startFrameProbe() {
        if (frameProbeRunning) {
            return
        }
        frameProbeRunning = true
        updateFrameProbeViews()
        frameProbeHandler.removeCallbacks(frameProbeTicker)
        frameProbeHandler.post(frameProbeTicker)
    }

    private fun stopFrameProbe() {
        frameProbeRunning = false
        frameProbeHandler.removeCallbacks(frameProbeTicker)
        updateFrameProbeViews()
    }

    private fun advanceFrameProbe() {
        val nextHex = nextFrameProbeHex()
        frameProbeSequence += 1
        frameProbeHex = nextHex
        updateFrameProbeViews()
    }

    private fun nextFrameProbeHex(): String {
        if (FRAME_PROBE_PALETTE.size == 1) {
            return FRAME_PROBE_PALETTE.first()
        }
        var candidate = frameProbeHex
        while (candidate == frameProbeHex) {
            candidate = FRAME_PROBE_PALETTE[frameProbeRandom.nextInt(FRAME_PROBE_PALETTE.size)]
        }
        return candidate
    }

    private fun updateFrameProbeViews() {
        frameProbeStatusView.text =
            "frame_probe_seq=$frameProbeSequence frame_probe_hex=$frameProbeHex frame_probe_running=$frameProbeRunning"
        frameProbeSurface.setBackgroundColor(Color.parseColor(frameProbeHex))
    }

    private fun startReactionTest() {
        if (reactionTestRunning) {
            return
        }
        reactionTestRunning = true
        if (reactionCompletedRounds >= REACTION_TEST_TOTAL_ROUNDS && reactionState == "finished") {
            updateReactionTestViews()
            return
        }
        if (reactionState == "idle") {
            scheduleReactionPrepare(REACTION_PREPARE_DELAY_MS)
        }
        updateReactionTestViews()
    }

    private fun stopReactionTest() {
        reactionTestRunning = false
        reactionTestHandler.removeCallbacks(reactionPrepareRunnable)
        reactionTestHandler.removeCallbacks(reactionRevealRunnable)
        updateReactionTestViews()
    }

    private fun resetReactionTest() {
        reactionTestHandler.removeCallbacks(reactionPrepareRunnable)
        reactionTestHandler.removeCallbacks(reactionRevealRunnable)
        reactionLatenciesMs.clear()
        reactionCurrentRound = 1
        reactionCompletedRounds = 0
        reactionCurrentCycleId = 0
        reactionState = "idle"
        reactionCycleArmedAtMs = -1L
        reactionTargetVisible = false
        reactionTargetIndex = -1
        reactionTargetVisibleCycleId = -1
        reactionTargetVisibleAtMs = null
        reactionTargetClickedAtMs = null
        reactionLastCompletedCycleId = -1
        reactionLastCompletedArmedAtMs = -1L
        reactionLastCompletedVisibleAtMs = -1L
        reactionLastCompletedClickedAtMs = -1L
        reactionLastLatencyMs = -1L
        randomizeReactionBlocks(excludeTarget = false)
        updateReactionTestViews()
        if (reactionTestRunning) {
            scheduleReactionPrepare(REACTION_PREPARE_DELAY_MS)
        }
    }

    private fun scheduleReactionPrepare(delayMs: Long) {
        reactionTestHandler.removeCallbacks(reactionPrepareRunnable)
        reactionTestHandler.removeCallbacks(reactionRevealRunnable)
        reactionTestHandler.postDelayed(reactionPrepareRunnable, delayMs)
    }

    private fun prepareReactionRound() {
        if (!reactionTestRunning || reactionCompletedRounds >= REACTION_TEST_TOTAL_ROUNDS) {
            return
        }
        reactionCurrentCycleId += 1
        reactionState = "arming"
        reactionCycleArmedAtMs = SystemClock.elapsedRealtime()
        reactionTargetVisible = false
        reactionTargetIndex = -1
        reactionTargetVisibleCycleId = -1
        reactionTargetVisibleAtMs = null
        reactionTargetClickedAtMs = null
        randomizeReactionBlocks(excludeTarget = true)
        updateReactionTestViews()
        val revealDelayMs = reactionTestRandom.nextLong(
            REACTION_TARGET_DELAY_MIN_MS,
            REACTION_TARGET_DELAY_MAX_MS + 1,
        )
        reactionTestHandler.postDelayed(reactionRevealRunnable, revealDelayMs)
    }

    private fun revealReactionTarget() {
        if (!reactionTestRunning || reactionCompletedRounds >= REACTION_TEST_TOTAL_ROUNDS) {
            return
        }
        reactionTargetIndex = reactionTestRandom.nextInt(reactionBlocks.size)
        reactionTargetVisible = true
        reactionTargetVisibleCycleId = reactionCurrentCycleId
        reactionTargetVisibleAtMs = SystemClock.elapsedRealtime()
        reactionTargetClickedAtMs = null
        reactionState = "target_visible"
        paintReactionBlocks()
        updateReactionTestViews()
    }

    private fun handleReactionBlockTap(index: Int) {
        if (!reactionTargetVisible || index != reactionTargetIndex) {
            return
        }
        val visibleAtMs = reactionTargetVisibleAtMs ?: return
        val tapHandledAtMs = SystemClock.elapsedRealtime()
        val latencyMs = (tapHandledAtMs - visibleAtMs).coerceAtLeast(0L)
        reactionLatenciesMs += latencyMs
        reactionLastCompletedCycleId = reactionCurrentCycleId
        reactionLastCompletedArmedAtMs = reactionCycleArmedAtMs
        reactionLastCompletedVisibleAtMs = visibleAtMs
        reactionLastCompletedClickedAtMs = tapHandledAtMs
        reactionLastLatencyMs = latencyMs
        reactionCompletedRounds += 1
        reactionCurrentRound = (reactionCompletedRounds + 1).coerceAtMost(REACTION_TEST_TOTAL_ROUNDS)
        reactionTargetVisible = false
        reactionTargetIndex = -1
        reactionState = if (reactionCompletedRounds >= REACTION_TEST_TOTAL_ROUNDS) "finished" else "cooldown"
        randomizeReactionBlocks(excludeTarget = true)
        reactionTargetClickedAtMs = SystemClock.elapsedRealtime()
        updateReactionTestViews()
        if (reactionTestRunning && reactionCompletedRounds < REACTION_TEST_TOTAL_ROUNDS) {
            scheduleReactionPrepare(REACTION_ROUND_POST_COMPLETE_HOLD_MS)
        }
    }

    private fun randomizeReactionBlocks(excludeTarget: Boolean) {
        reactionBlocks.forEach { block ->
            val palette = if (excludeTarget) REACTION_IDLE_PALETTE else REACTION_IDLE_PALETTE + REACTION_TARGET_HEX
            block.setBackgroundColor(Color.parseColor(palette[reactionTestRandom.nextInt(palette.size)]))
        }
    }

    private fun paintReactionBlocks() {
        reactionBlocks.forEachIndexed { index, block ->
            val colorHex = when {
                reactionTargetVisible && index == reactionTargetIndex -> REACTION_TARGET_HEX
                else -> REACTION_IDLE_PALETTE.first()
            }
            block.setBackgroundColor(Color.parseColor(colorHex))
        }
    }

    private fun updateReactionTestViews() {
        if (!::reactionTestStatusView.isInitialized) {
            return
        }
        val averageLatencyMs = reactionLatenciesMs.takeIf { it.isNotEmpty() }?.average()?.toLong() ?: -1L
        val currentRoundDisplay = if (reactionCompletedRounds >= REACTION_TEST_TOTAL_ROUNDS) {
            REACTION_TEST_TOTAL_ROUNDS
        } else {
            reactionCurrentRound
        }
        reactionTestStatusView.text = buildString {
            append("reaction_test_round=")
            append(currentRoundDisplay)
            append(" reaction_test_completed=")
            append(reactionCompletedRounds)
            append(" reaction_test_cycle_id=")
            append(reactionCurrentCycleId)
            append(" reaction_test_state=")
            append(reactionState)
            append(" reaction_test_armed_at_ms=")
            append(reactionCycleArmedAtMs)
            append(" reaction_test_target_visible=")
            append(reactionTargetVisible)
            append(" reaction_test_target_visible_cycle_id=")
            append(reactionTargetVisibleCycleId)
            append(" reaction_test_target_hex=")
            append(REACTION_TARGET_HEX)
            append(" reaction_test_target_visible_at_ms=")
            append(reactionTargetVisibleAtMs ?: -1L)
            append(" reaction_test_target_clicked_at_ms=")
            append(reactionTargetClickedAtMs ?: -1L)
            append(" reaction_test_last_completed_cycle_id=")
            append(reactionLastCompletedCycleId)
            append(" reaction_test_last_completed_armed_at_ms=")
            append(reactionLastCompletedArmedAtMs)
            append(" reaction_test_last_completed_visible_at_ms=")
            append(reactionLastCompletedVisibleAtMs)
            append(" reaction_test_last_completed_clicked_at_ms=")
            append(reactionLastCompletedClickedAtMs)
            append(" reaction_test_last_latency_ms=")
            append(reactionLastLatencyMs)
            append(" reaction_test_avg_latency_ms=")
            append(averageLatencyMs)
            append(" reaction_test_latencies_ms=")
            append(reactionLatenciesMs.joinToString(",").ifBlank { "none" })
        }
    }

    private fun flashSurface(surface: View, flashColor: String) {
        val original = (surface.background ?: return).constantState?.newDrawable()?.mutate()
        surface.setBackgroundColor(Color.parseColor(flashColor))
        surface.postDelayed({
            if (original != null) {
                surface.background = original
            }
        }, 120)
    }

    private companion object {
        const val FRAME_PROBE_INTERVAL_MS: Long = 900L
        const val REACTION_TEST_TOTAL_ROUNDS: Int = 20
        const val REACTION_PREPARE_DELAY_MS: Long = 800L
        const val REACTION_ROUND_COOLDOWN_MS: Long = 700L
        const val REACTION_ROUND_POST_COMPLETE_HOLD_MS: Long = 2_400L
        const val REACTION_TARGET_DELAY_MIN_MS: Long = 1200L
        const val REACTION_TARGET_DELAY_MAX_MS: Long = 2600L
        const val REACTION_TARGET_HEX: String = "#FF4DDB"

        val FRAME_PROBE_PALETTE: List<String> = listOf(
            "#D64B3B",
            "#3E9F63",
            "#356FD6",
            "#F2A93B",
        )

        val REACTION_IDLE_PALETTE: List<String> = listOf("#4A5960")
    }
}
