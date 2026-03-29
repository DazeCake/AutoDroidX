package com.dazecake.autodroidx.runtime.root

import android.hardware.input.InputManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent

object RootInputCli {
    @JvmStatic
    fun main(args: Array<String>) {
        require(args.isNotEmpty()) { "Missing root input command" }

        val injector = ReflectionInputInjector()
        when (args[0]) {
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

internal class ReflectionInputInjector(
    private val inputManager: Any = inputManagerInstance(),
    private val injectInputEventMethod: java.lang.reflect.Method = injectInputEventMethod(),
    private val injectModeWaitForFinish: Int = injectModeWaitForFinish(),
) {
    fun tap(x: Int, y: Int) {
        val downTime = SystemClock.uptimeMillis()
        injectMotionEvent(MotionEvent.ACTION_DOWN, downTime, downTime, x.toFloat(), y.toFloat())
        SystemClock.sleep(8)
        injectMotionEvent(
            MotionEvent.ACTION_UP,
            downTime,
            SystemClock.uptimeMillis(),
            x.toFloat(),
            y.toFloat(),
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
        inject(event)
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
        inject(event)
    }

    private fun inject(event: Any) {
        val accepted = injectInputEventMethod.invoke(inputManager, event, injectModeWaitForFinish) as? Boolean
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

private fun injectModeWaitForFinish(): Int =
    InputManager::class.java.getDeclaredField("INJECT_INPUT_EVENT_MODE_WAIT_FOR_FINISH")
        .apply { isAccessible = true }
        .getInt(null)
