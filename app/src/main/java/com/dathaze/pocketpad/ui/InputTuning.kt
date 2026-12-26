package com.dathaze.pocketpad.ui

import android.content.SharedPreferences
import androidx.core.content.edit

/** Percentages match the sliders. Read preferences once, never in the touch path. */
data class InputTuning(
    val leftDeadZone: Int = 8,
    val rightDeadZone: Int = 8,
    val leftSensitivity: Int = 100,
    val rightSensitivity: Int = 100,
    val leftCurve: Int = 120,
    val rightCurve: Int = 135,
    val triggerSensitivity: Int = 100,
    val triggerDeadZone: Int = 4,
    val analogTriggers: Boolean = false,
    val opacity: Int = 100,
    val slideButtons: Boolean = true
) {
    val left = ControlGeometry.StickProfile(leftDeadZone, leftSensitivity, leftCurve)
    val right = ControlGeometry.StickProfile(rightDeadZone, rightSensitivity, rightCurve)

    fun save(prefs: SharedPreferences) {
        prefs.edit {
            putInt("stick.left.dead", leftDeadZone)
            putInt("stick.right.dead", rightDeadZone)
            putInt("stick.left.gain", leftSensitivity)
            putInt("stick.right.gain", rightSensitivity)
            putInt("stick.left.curve", leftCurve)
            putInt("stick.right.curve", rightCurve)
            putInt("trigger.gain", triggerSensitivity)
            putInt("trigger.dead", triggerDeadZone)
            putBoolean("trigger.racing", analogTriggers)
            putInt("controls.opacity", opacity)
            putBoolean("controls.slide", slideButtons)
        }
    }

    companion object {
        fun load(prefs: SharedPreferences): InputTuning {
            val defaults = InputTuning()
            return InputTuning(
                leftDeadZone = prefs.getInt("stick.left.dead", defaults.leftDeadZone).coerceIn(0, 35),
                rightDeadZone = prefs.getInt("stick.right.dead", defaults.rightDeadZone).coerceIn(0, 35),
                leftSensitivity = prefs.getInt("stick.left.gain", defaults.leftSensitivity).coerceIn(50, 150),
                rightSensitivity = prefs.getInt("stick.right.gain", defaults.rightSensitivity).coerceIn(50, 150),
                leftCurve = prefs.getInt("stick.left.curve", defaults.leftCurve).coerceIn(50, 200),
                rightCurve = prefs.getInt("stick.right.curve", defaults.rightCurve).coerceIn(50, 200),
                triggerSensitivity = prefs.getInt("trigger.gain", defaults.triggerSensitivity).coerceIn(50, 200),
                triggerDeadZone = prefs.getInt("trigger.dead", defaults.triggerDeadZone).coerceIn(0, 30),
                analogTriggers = prefs.getBoolean("trigger.racing", defaults.analogTriggers),
                opacity = prefs.getInt("controls.opacity", defaults.opacity).coerceIn(30, 100),
                slideButtons = prefs.getBoolean("controls.slide", defaults.slideButtons)
            )
        }
    }
}
