package com.dazecake.autodroidx.runtime.root

import android.hardware.input.InputManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import com.dazecake.autodroidx.loader.JNI

object RootInputCli {
    @JvmStatic
    fun main(args: Array<String>) {
        require(args.isNotEmpty()) { "Missing root input command" }

        val injector = ReflectionInputInjector()
        val evdevTapper = NativeEvdevTapper()
        val uinputTapper = NativeUinputTapper()
        when (args[0]) {
            "uinput_prepare" -> {
                require(args.size >= 3) { "uinput_prepare requires width height" }
                check(
                    uinputTapper.prepare(
                        width = args[1].toInt(),
                        height = args[2].toInt(),
                    )
                ) { "uinput prepare failed" }
            }

            "evdev_describe" -> {
                println(evdevTapper.describeTouchDevice().orEmpty())
            }

            "evdev_tap" -> {
                require(args.size >= 5) { "evdev_tap requires x y width height" }
                val detail = evdevTapper.tap(
                    x = args[1].toInt(),
                    y = args[2].toInt(),
                    displayWidth = args[3].toInt(),
                    displayHeight = args[4].toInt(),
                )
                check(detail != null) { "evdev tap failed" }
                println(detail)
            }

            "uinput_tap" -> {
                require(args.size >= 5) { "uinput_tap requires x y width height" }
                check(
                    uinputTapper.tap(
                        x = args[1].toInt(),
                        y = args[2].toInt(),
                        width = args[3].toInt(),
                        height = args[4].toInt(),
                    )
                ) { "uinput tap failed" }
            }

            "uinput_tap_burst" -> {
                require(args.size >= 7) { "uinput_tap_burst requires x y width height count intervalMs" }
                check(
                    uinputTapper.tapBurst(
                        x = args[1].toInt(),
                        y = args[2].toInt(),
                        width = args[3].toInt(),
                        height = args[4].toInt(),
                        count = args[5].toInt(),
                        intervalMs = args[6].toLong(),
                    )
                ) { "uinput tap burst failed" }
            }

            "tap_async" -> {
                require(args.size >= 3) { "tap_async requires x y" }
                injector.tapAsync(
                    x = args[1].toInt(),
                    y = args[2].toInt(),
                )
            }

            "tap" -> {
                require(args.size >= 3) { "tap requires x y" }
                injector.tap(
                    x = args[1].toInt(),
                    y = args[2].toInt(),
                )
            }

            "swipe" -> {
                require(args.size >= 5) { "swipe requires x y x2 y2 [durationMs]" }
                injector.swipe(
                    x1 = args[1].toInt(),
                    y1 = args[2].toInt(),
                    x2 = args[3].toInt(),
                    y2 = args[4].toInt(),
                    durationMs = args.getOrNull(5)?.toIntOrNull() ?: 250,
                )
            }

            "keyevent" -> {
                require(args.size >= 2) { "keyevent requires code" }
                injector.keyevent(args[1])
            }

            else -> error("Unsupported root input command: ${args[0]}")
        }
    }
}

internal class NativeUinputTapper(
    private val jni: JNI = JNI(),
) {
    fun prepare(width: Int, height: Int): Boolean {
        check(jni.isLoaded()) { "JNI library unavailable for uinput tap" }
        return jni.uinputPrepare(
            width = width,
            height = height,
        )
    }

    fun tap(x: Int, y: Int, width: Int, height: Int): Boolean {
        check(jni.isLoaded()) { "JNI library unavailable for uinput tap" }
        return jni.uinputTap(
            x = x,
            y = y,
            width = width,
            height = height,
        )
    }

    fun tapBurst(
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        count: Int,
        intervalMs: Long,
    ): Boolean {
        val safeCount = count.coerceAtLeast(1)
        val safeIntervalMs = intervalMs.coerceAtLeast(0L)
        repeat(safeCount) { index ->
            if (!tap(x = x, y = y, width = width, height = height)) {
                return false
            }
            if (index < safeCount - 1 && safeIntervalMs > 0L) {
                Thread.sleep(safeIntervalMs)
            }
        }
        return true
    }
}

class NativeEvdevTapper(
    private val jni: JNI = JNI(),
) {
    fun describeTouchDevice(): String? {
        check(jni.isLoaded()) { "JNI library unavailable for evdev direct tap" }
        return jni.evdevDescribeTouchDevice()
    }

    fun tap(x: Int, y: Int, displayWidth: Int, displayHeight: Int): String? {
        check(jni.isLoaded()) { "JNI library unavailable for evdev direct tap" }
        return jni.evdevTap(
            x = x,
            y = y,
            displayWidth = displayWidth,
            displayHeight = displayHeight,
        )
    }
}

internal class ReflectionInputInjector(
    private val inputManager: Any = inputManagerInstance(),
    private val injectInputEventMethod: java.lang.reflect.Method = injectInputEventMethod(),
    private val injectModeAsync: Int = injectModeAsync(),
    private val injectModeWaitForResult: Int = injectModeWaitForResult(),
    private val injectModeWaitForFinish: Int = injectModeWaitForFinish(),
) {
    fun tap(x: Int, y: Int) {
        tapWithMode(
            x = x,
            y = y,
            injectionMode = injectModeWaitForResult,
        )
    }

    fun tapAsync(x: Int, y: Int) {
        tapWithMode(
            x = x,
            y = y,
            injectionMode = injectModeAsync,
        )
    }

    private fun tapWithMode(x: Int, y: Int, injectionMode: Int) {
        val downTime = SystemClock.uptimeMillis()
        injectMotionEvent(
            action = MotionEvent.ACTION_DOWN,
            downTime = downTime,
            eventTime = downTime,
            x = x.toFloat(),
            y = y.toFloat(),
            injectionMode = injectionMode,
        )
        injectMotionEvent(
            action = MotionEvent.ACTION_UP,
            downTime = downTime,
            eventTime = maxOf(SystemClock.uptimeMillis(), downTime + TAP_UP_MIN_DELTA_MS),
            x = x.toFloat(),
            y = y.toFloat(),
            injectionMode = injectionMode,
        )
    }

    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int) {
        val clampedDuration = durationMs.coerceAtLeast(16)
        val downTime = SystemClock.uptimeMillis()
        injectMotionEvent(MotionEvent.ACTION_DOWN, downTime, downTime, x1.toFloat(), y1.toFloat())

        val steps = (clampedDuration / 16).coerceAtLeast(1)
        for (step in 1 until steps) {
            val progress = step.toFloat() / steps.toFloat()
            SystemClock.sleep((clampedDuration / steps).toLong())
            injectMotionEvent(
                MotionEvent.ACTION_MOVE,
                downTime,
                SystemClock.uptimeMillis(),
                lerp(x1, x2, progress),
                lerp(y1, y2, progress),
            )
        }

        val remaining = clampedDuration - ((steps - 1) * (clampedDuration / steps))
        if (remaining > 0) {
            SystemClock.sleep(remaining.toLong())
        }
        injectMotionEvent(
            MotionEvent.ACTION_UP,
            downTime,
            SystemClock.uptimeMillis(),
            x2.toFloat(),
            y2.toFloat(),
        )
    }

    fun keyevent(code: String) {
        val keyCode = parseKeyCode(code)
        val downTime = SystemClock.uptimeMillis()
        injectKeyEvent(KeyEvent.ACTION_DOWN, downTime, downTime, keyCode)
        injectKeyEvent(KeyEvent.ACTION_UP, downTime, SystemClock.uptimeMillis(), keyCode)
    }

    private fun injectMotionEvent(
        action: Int,
        downTime: Long,
        eventTime: Long,
        x: Float,
        y: Float,
        injectionMode: Int = injectModeWaitForFinish,
    ) {
        val event = MotionEvent.obtain(
            downTime,
            eventTime,
            action,
            x,
            y,
            0,
        ).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        inject(event, injectionMode)
        event.recycle()
    }

    private fun injectKeyEvent(
        action: Int,
        downTime: Long,
        eventTime: Long,
        keyCode: Int,
    ) {
        val event = KeyEvent(
            downTime,
            eventTime,
            action,
            keyCode,
            0,
            0,
            KeyCharacterMap.VIRTUAL_KEYBOARD,
            0,
            0,
            InputDevice.SOURCE_KEYBOARD,
        )
        inject(event, injectModeWaitForFinish)
    }

    private fun inject(event: Any, injectionMode: Int) {
        val accepted = injectInputEventMethod.invoke(inputManager, event, injectionMode) as? Boolean
        check(accepted == true) { "InputManager rejected event injection" }
    }

    private fun parseKeyCode(code: String): Int {
        if (code.all { it.isDigit() }) {
            return code.toInt()
        }

        val fieldName = if (code.startsWith("KEYCODE_")) code else "KEYCODE_${code.uppercase()}"
        return KeyEvent::class.java.getField(fieldName).getInt(null)
    }

    private fun lerp(start: Int, end: Int, progress: Float): Float =
        start + ((end - start) * progress)

    private companion object {
        const val TAP_UP_MIN_DELTA_MS: Long = 1L
    }
}

private fun inputManagerInstance(): Any =
    InputManager::class.java.getDeclaredMethod("getInstance")
        .apply { isAccessible = true }
        .invoke(null) ?: error("InputManager.getInstance returned null")

private fun injectInputEventMethod(): java.lang.reflect.Method =
    InputManager::class.java.getDeclaredMethod(
        "injectInputEvent",
        Class.forName("android.view.InputEvent"),
        Int::class.javaPrimitiveType,
    ).apply { isAccessible = true }

private fun injectModeWaitForResult(): Int =
    InputManager::class.java.getDeclaredField("INJECT_INPUT_EVENT_MODE_WAIT_FOR_RESULT")
        .apply { isAccessible = true }
        .getInt(null)

private fun injectModeAsync(): Int =
    InputManager::class.java.getDeclaredField("INJECT_INPUT_EVENT_MODE_ASYNC")
        .apply { isAccessible = true }
        .getInt(null)

private fun injectModeWaitForFinish(): Int =
    InputManager::class.java.getDeclaredField("INJECT_INPUT_EVENT_MODE_WAIT_FOR_FINISH")
        .apply { isAccessible = true }
        .getInt(null)
