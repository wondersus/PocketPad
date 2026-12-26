package com.dathaze.pocketpad.ui

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.dathaze.pocketpad.R
import kotlin.math.roundToInt

internal fun Context.px(dp: Int) = (resources.displayMetrics.density * dp).roundToInt()

internal fun TextView.padType(sp: Int, weight: Int, ink: Int) {
    setTextSize(TypedValue.COMPLEX_UNIT_PX, PadTheme.size(context, sp.toFloat()))
    typeface = PadTheme.font(context, weight)
    setTextColor(ink)
    includeFontPadding = false
}

internal fun Context.roundFill(fill: Int, top: Int, bottom: Int = top) =
    GradientDrawable().apply {
        val a = px(top).toFloat()
        val b = px(bottom).toFloat()
        cornerRadii = floatArrayOf(a, a, a, a, b, b, b, b)
        setColor(fill)
    }

internal fun View.silentAction(action: () -> Unit) {
    isSoundEffectsEnabled = false
    isHapticFeedbackEnabled = false
    setOnClickListener { action() }
}

internal fun View.tapFill(fill: Int, ink: Int, top: Int, bottom: Int = top) {
    val state = ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink, 46))
    background = RippleDrawable(state, context.roundFill(fill, top, bottom), null)
    isFocusable = true
}

class SettingsRowView(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs)
class SettingsHeadingView(context: Context, attrs: AttributeSet) : AppCompatTextView(context, attrs)

/** Keep the controller at its actual playing size during press-to-preview. */
internal class PanelDialog(private val activity: Activity) :
    Dialog(activity, R.style.Theme_PocketPad_Sheet) {
    private val frame = FrameLayout(activity)

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        val window = requireNotNull(window)
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.setDimAmount(0f)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30)
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val bars = WindowInsetsControllerCompat(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        frame.silentAction { cancel() }
        frame.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setContentView(frame)
        ViewCompat.setOnApplyWindowInsetsListener(frame) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            val edge = maxOf(safe.left, safe.right)
            view.setPadding(edge, safe.top, edge, safe.bottom)
            insets
        }
    }

    fun display(panel: View, maxWidth: Int, maxHeight: Int, color: Int) {
        frame.removeAllViews()
        frame.alpha = 1f
        frame.setBackgroundColor(color)
        panel.isHapticFeedbackEnabled = false
        panel.isSoundEffectsEnabled = false
        panel.isClickable = true
        panel.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        val params = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER
        )
        val container = object : FrameLayout(activity) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                fun limit(spec: Int, requested: Int) = MeasureSpec.makeMeasureSpec(
                    minOf(MeasureSpec.getSize(spec), requested), MeasureSpec.EXACTLY)
                super.onMeasure(limit(widthMeasureSpec, maxWidth), limit(heightMeasureSpec, maxHeight))
            }
        }
        container.addView(panel)
        frame.addView(container, params.apply {
            val margin = activity.px(8)
            setMargins(margin, margin, margin, margin)
        })
    }

    fun preview(active: Boolean) {
        frame.alpha = if (active) 0f else 1f
    }
}
