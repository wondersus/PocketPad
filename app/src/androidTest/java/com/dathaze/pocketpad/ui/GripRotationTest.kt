package com.dathaze.pocketpad.ui

import android.Manifest
import android.app.Dialog
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import androidx.core.view.descendants
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.dathaze.pocketpad.MainActivity
import com.dathaze.pocketpad.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GripRotationTest {
    @get:Rule
    val nearby: TestRule = if (Build.VERSION.SDK_INT >= 31) {
        GrantPermissionRule.grant(
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.BLUETOOTH_SCAN
        )
    } else RuleChain.emptyRuleChain()

    private val getSheet = MainActivity::class.java.getDeclaredMethod("getSettingsSheet")
        .apply { isAccessible = true }
    private val dialogField = SettingsSheet::class.java.getDeclaredField("dialog")
        .apply { isAccessible = true }

    @Test fun slideSwitchAppliesImmediatelyAndSurvivesRelaunch() {
        val runner = InstrumentationRegistry.getInstrumentation()
        fun visitSettings(change: (ControllerView, CheckBox) -> Unit) {
            val intent = Intent(runner.targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val activity = runner.startActivitySync(intent) as MainActivity
            runner.runOnMainSync {
                try {
                    activity.onOpenSettings()
                    val sheet = getSheet.invoke(activity)
                    val root = (dialogField.get(sheet) as Dialog).window!!.decorView as ViewGroup
                    val views = root.descendants
                    views.first { it.contentDescription == activity.getString(R.string.sheet_group_controller) }
                        .performClick()
                    val toggle = views.filterIsInstance<CheckBox>()
                        .single { it.text.toString() == activity.getString(R.string.slide_face_buttons) }
                    assertTrue(!toggle.isHapticFeedbackEnabled && !toggle.isSoundEffectsEnabled)
                    change(activity.findViewById(R.id.controller), toggle)
                } finally {
                    activity.finish()
                }
            }
            runner.waitForIdleSync()
        }
        var original = InputTuning()
        visitSettings { pad, toggle ->
            original = pad.tuning
            assertEquals(original.slideButtons, toggle.isChecked)
            toggle.performClick()
            assertEquals(original.copy(slideButtons = !original.slideButtons), pad.tuning)
        }
        visitSettings { pad, toggle ->
            assertEquals(!original.slideButtons, toggle.isChecked)
            assertEquals(toggle.isChecked, pad.tuning.slideButtons)
            toggle.performClick()
            assertEquals(original, pad.tuning)
        }
    }

    @Test fun gripSurvivesRecreationAndResetsAfterFinish() {
        val resolver = InstrumentationRegistry.getInstrumentation().targetContext.contentResolver
        fun autoRotate() = Settings.System.getInt(resolver, Settings.System.ACCELEROMETER_ROTATION, -1)
        val original = autoRotate()

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.awaitGrip(landscape = true) { _, rotate -> assertTrue(rotate.performClick()) }
            scenario.awaitGrip(landscape = false)
            scenario.recreate()
            scenario.awaitGrip(landscape = false) { activity, _ -> activity.onOpenSettings() }
            scenario.awaitGrip(landscape = false, sheet = true) { _, rotate -> assertTrue(rotate.performClick()) }
            scenario.awaitGrip(landscape = true, sheet = true) { _, rotate -> assertTrue(rotate.performClick()) }
            scenario.awaitGrip(landscape = false, sheet = true)
        }
        // Closing the previous scenario finishes the activity while still in portrait.
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.awaitGrip(landscape = true)
        }
        assertEquals("System auto-rotate changed", original, autoRotate())
    }

    @Test fun allSixLayoutPreviewsRenderInBothDirections() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            for (landscape in listOf(true, false)) {
                scenario.awaitGrip(landscape) { activity, rotate ->
                    val picker = LayoutPicker(activity, ControllerView.Skin.XBOX, {}, {})
                    try {
                        picker.show()
                        picker.resize()
                        val field = LayoutPicker::class.java.getDeclaredField("dialog").apply { isAccessible = true }
                        val window = requireNotNull((field.get(picker) as Dialog).window)
                        val views = window.findViewById<android.view.ViewGroup>(android.R.id.content)
                        val previews = views.descendants.filterIsInstance<ImageView>()
                        assertEquals(6, previews.count { it.drawable != null })
                    } finally {
                        picker.dismiss()
                    }
                    if (landscape) rotate.performClick()
                }
            }
        }
    }

    private fun ActivityScenario<MainActivity>.awaitGrip(
        landscape: Boolean,
        sheet: Boolean = false,
        action: (MainActivity, View) -> Unit = { _, _ -> }
    ) {
        val deadline = SystemClock.elapsedRealtime() + 8_000L
        var size = ""
        do {
            var ready = false
            onActivity { activity ->
                val pad = activity.findViewById<View>(R.id.controller)
                size = "${pad.width}x${pad.height}"
                if (!pad.isLaidOut || pad.isLayoutRequested || pad.width == pad.height ||
                    (pad.width > pad.height) != landscape) return@onActivity
                val rotate = if (sheet) {
                    val dialog = dialogField.get(getSheet.invoke(activity)) as? Dialog ?: return@onActivity
                    if (!dialog.isShowing) return@onActivity
                    dialog.findViewById<View>(R.id.sheetRotate)
                } else activity.findViewById<View>(R.id.rotateGrip)
                if (rotate == null || !rotate.isShown || !rotate.isEnabled || !rotate.hasWindowFocus() ||
                    !rotate.isLaidOut || rotate.isLayoutRequested || rotate.width == 0 || rotate.height == 0
                ) return@onActivity
                action(activity, rotate)
                ready = true
            }
            if (ready) return
            SystemClock.sleep(50)
        } while (SystemClock.elapsedRealtime() < deadline)
        fail("Rotation timed out (landscape=$landscape, sheet=$sheet, pad=$size)")
    }
}
