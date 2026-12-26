package com.dathaze.pocketpad.ui

import android.app.Activity
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListAdapter
import android.widget.ListView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import androidx.core.view.descendants
import androidx.core.view.doOnDetach
import com.dathaze.pocketpad.R
import kotlin.math.roundToInt

object PadDialogs {
    fun builder(activity: Activity): AlertDialog.Builder = object : AlertDialog.Builder(activity) {
        override fun create(): AlertDialog = super.create().also { dialog ->
            dialog.setOnShowListener { Style(activity).applyTo(dialog) }
        }
    }

    fun styleEditor(activity: Activity) = Style(activity).editor()

    private class Style(private val activity: Activity) {
        private val p = PadTheme.current(activity)
        private val density = activity.resources.displayMetrics.density
        private fun dp(value: Int) = (value * density).roundToInt()
        private fun tint(ink: Int, alpha: Int) = ColorUtils.setAlphaComponent(ink, alpha)

        private fun TextView.label(sp: Int, weight: Int, color: Int) {
            typeface = PadTheme.font(activity, weight)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, PadTheme.size(activity, sp.toFloat()))
            setTextColor(color)
            letterSpacing = 0f
            includeFontPadding = false
        }

        private fun TextView.wrapLabel(lines: Int) {
            setSingleLine(false)
            maxLines = lines
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                breakStrategy = android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED
            }
            hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
            ellipsize = TextUtils.TruncateAt.END
        }

        private fun shape(color: Int, radius: Int) = GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

        private fun ripple(ink: Int, fill: Drawable) =
            RippleDrawable(ColorStateList.valueOf(tint(ink, 40)), fill, null)

        private fun Button.action(fill: Int, ink: Int, radius: Int, padding: Int) {
            isSoundEffectsEnabled = false
            isHapticFeedbackEnabled = false
            label(17, 650, ink)
            backgroundTintList = null
            stateListAnimator = null
            background = ripple(ink, shape(fill, radius))
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            minHeight = dp(48)
            minWidth = 0
            minimumWidth = 0
            isAllCaps = false
            wrapLabel(2)
            setPadding(dp(padding), dp(6), dp(padding), dp(6))
        }

        fun applyTo(dialog: AlertDialog) {
            val window = dialog.window ?: return
            window.setBackgroundDrawable(shape(p.surface, 30))
            window.setDimAmount(.52f)
            val root = activity.window.decorView
            fun fit() {
                val available = dp(activity.resources.configuration.screenWidthDp - 32)
                val width = available.coerceIn(dp(200), dp(524))
                if (window.attributes.width != width) window.setLayout(width, WRAP_CONTENT)
            }
            fit()
            val resize = View.OnLayoutChangeListener { _, l, _, r, _, oldL, _, oldR, _ ->
                if (r - l != oldR - oldL) fit()
            }
            root.addOnLayoutChangeListener(resize)
            window.decorView.doOnDetach { root.removeOnLayoutChangeListener(resize) }

            val title = dialog.findViewById<ViewGroup>(android.R.id.content)
                ?.descendants?.filterIsInstance<TextView>()?.firstOrNull {
                    it !is Button && it.id != android.R.id.message && it.id != android.R.id.text1
                }
            title?.apply {
                label(24, 700, p.text)
                wrapLabel(4)
                gravity = Gravity.CENTER_VERTICAL
                compoundDrawablePadding = dp(12)
                setCompoundDrawablesRelative(titleIcon(text), null, null, null)
                (parent as? View)?.setPadding(dp(20), dp(20), dp(20), dp(12))
            }
            dialog.findViewById<TextView>(android.R.id.message)?.apply {
                label(17, 450, p.text)
                setPadding(dp(24), dp(6), dp(24), dp(8))
                setLineSpacing(dp(3).toFloat(), 1.12f)
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    breakStrategy = android.graphics.text.LineBreaker.BREAK_STRATEGY_HIGH_QUALITY
                }
                hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
                if (title?.text == activity.getString(R.string.action_help)) text = help(text)
            }

            dialog.listView?.let { list ->
                list.isSoundEffectsEnabled = false
                list.isHapticFeedbackEnabled = false
                val checked = list.checkedItemPosition
                val single = list.choiceMode == ListView.CHOICE_MODE_SINGLE
                val items = list.adapter
                list.divider = null
                list.dividerHeight = dp(3)
                list.setSelector(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
                list.setPadding(dp(16), 0, dp(16), 0)
                if (items != null) {
                    // Delegate data observers too, so an open Bluetooth scan keeps updating.
                    list.adapter = object : ListAdapter by items {
                        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                            val row = items.getView(position, convertView, parent)
                            if (row is TextView) row.bindChoice(position, count, single, position == checked)
                            return row
                        }
                    }
                    if (checked >= 0) {
                        list.setItemChecked(checked, true)
                        list.setSelection(checked)
                    }
                }
            }
            val cancel = dialog.getButton(DialogInterface.BUTTON_NEGATIVE)
            val accept = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
            cancel?.action(p.highest, p.text, 28, 25)
            accept?.action(p.primary, p.onPrimary, 28, 25)
            ((accept ?: cancel)?.parent as? View)?.setPadding(dp(16), dp(12), dp(16), dp(16))
        }

        private fun titleIcon(title: CharSequence): Drawable {
            val icon = when (title) {
                activity.getString(R.string.usb_title), activity.getString(R.string.usb_help) -> R.drawable.ic_pp_usb
                activity.getString(R.string.language_title) -> R.drawable.ic_pp_language
                activity.getString(R.string.action_host_type) -> R.drawable.ic_pp_bluetooth
                activity.getString(R.string.action_check_updates) -> R.drawable.ic_pp_about
                activity.getString(R.string.action_background) -> R.drawable.ic_pp_background
                activity.getString(R.string.sheet_keyboard_mode) -> R.drawable.ic_pp_tvkeys
                activity.getString(R.string.action_skin) -> R.drawable.ic_pp_gamepad
                activity.getString(R.string.action_haptics) -> R.drawable.ic_pp_vibration
                activity.getString(R.string.action_connect_paired) -> R.drawable.ic_pp_connect
                activity.getString(R.string.action_help) -> R.drawable.ic_pp_help
                else -> R.drawable.ic_pp_pair
            }
            val mark = requireNotNull(androidx.appcompat.content.res.AppCompatResources.getDrawable(activity, icon)).mutate().apply { setTint(p.onPrimary) }
            return LayerDrawable(arrayOf(shape(p.primary, 15), mark)).apply {
                setBounds(0, 0, dp(42), dp(42))
                val inset = dp(9)
                setLayerInset(1, inset, inset, inset, inset)
            }
        }

        private fun help(message: CharSequence) = SpannableString(message).apply {
            val chapters = listOf(R.string.help_windows, R.string.help_text, R.string.help_firetv, R.string.help_touch)
            for (id in chapters) {
                val chapter = activity.getString(id)
                val start = indexOf(chapter)
                if (start < 0) continue
                val end = start + chapter.substringBefore('\n').length
                val size = PadTheme.size(activity, 20f).roundToInt()
                setSpan(ForegroundColorSpan(p.primary), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(AbsoluteSizeSpan(size), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }

        private fun TextView.bindChoice(index: Int, count: Int, single: Boolean, checked: Boolean) {
            val ink = if (checked) p.onPrimary else p.text
            val top = dp(if (index == 0) 20 else 6).toFloat()
            val bottom = dp(if (index == count - 1) 20 else 6).toFloat()
            val tile = GradientDrawable().apply {
                setColor(if (checked) p.primary else p.raised)
                cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
            }
            background = ripple(ink, tile)
            label(18, if (checked) 700 else 500, ink)
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            minHeight = dp(56)
            layoutParams?.height = WRAP_CONTENT
            wrapLabel(if (single) Int.MAX_VALUE else 3)
            setPaddingRelative(dp(18), dp(10), dp(18), dp(10))
            val mark = if (single) {
                val ring = shape(Color.TRANSPARENT, 11).apply {
                    setStroke(dp(2), if (checked) p.onPrimary else p.muted)
                }
                val dot = shape(if (checked) p.onPrimary else Color.TRANSPARENT, 6)
                LayerDrawable(arrayOf(ring, dot)).apply {
                    val inset = dp(5)
                    setLayerInset(1, inset, inset, inset, inset)
                    setBounds(0, 0, dp(22), dp(22))
                }
            } else null
            compoundDrawablePadding = dp(12)
            setCompoundDrawablesRelative(null, null, mark, null)
        }

        fun editor() {
            val bar = activity.findViewById<LinearLayout>(R.id.editBar)
            bar.isClickable = true
            bar.background = shape(p.surface, 24).apply { setStroke(dp(1), p.outline) }
            bar.elevation = dp(5).toFloat()
            bar.setPadding(dp(10), dp(6), dp(10), dp(10))
            val handle = bar.findViewById<TextView>(R.id.editDragHandle)
            handle.apply {
                label(19, 700, p.primary)
                gravity = Gravity.CENTER
                minWidth = dp(44)
                minHeight = dp(44)
                setPadding(0, 0, 0, 0)
            }
            bar.findViewById<TextView>(R.id.sizeLabel).apply {
                label(16, 600, p.text)
                wrapLabel(2)
            }
            val config = activity.resources.configuration
            val panelWidth = config.screenWidthDp * activity.resources.getInteger(R.integer.edit_panel_width_percent) / 100
            bar.findViewById<Button>(R.id.sizeReset).apply {
                action(p.surface, p.primary, 18, 8)
                maxWidth = dp((panelWidth / 3).coerceAtLeast(90))
                setTextColor(ColorStateList(
                    arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
                    intArrayOf(p.muted, p.primary)
                ))
                minHeight = dp(44)
                minimumHeight = dp(44)
            }
            val section = bar.findViewById<LinearLayout>(R.id.sizeSection)
            val row = handle.parent as LinearLayout
            val slider = bar.findViewById<SeekBar>(R.id.sizeSlider)
            val sideBySide = panelWidth >= 456 && config.fontScale <= 1.12f
            val destination = if (sideBySide) row else section
            if (slider.parent !== destination) {
                (slider.parent as ViewGroup).removeView(slider)
                destination.addView(slider, if (sideBySide) 2 else 1)
            }
            slider.apply {
                layoutParams = LinearLayout.LayoutParams(if (sideBySide) 0 else MATCH_PARENT, dp(48),
                    if (sideBySide) 1.12f else 0f)
                val idle = shape(p.highest, 8)
                val fill = ClipDrawable(shape(p.primary, 8), Gravity.START, ClipDrawable.HORIZONTAL)
                progressDrawable = LayerDrawable(arrayOf(idle, fill)).apply {
                    setId(0, android.R.id.background)
                    setId(1, android.R.id.progress)
                    for (i in 0..1) {
                        setLayerHeight(i, dp(12))
                        setLayerGravity(i, Gravity.FILL_HORIZONTAL or Gravity.CENTER_VERTICAL)
                    }
                }
                thumb = shape(p.primary, 4).apply { setSize(dp(6), dp(28)) }
                thumbOffset = dp(3)
                setPadding(dp(10), 0, dp(10), 0)
                progressTintList = ColorStateList.valueOf(p.primary)
                progressBackgroundTintList = ColorStateList.valueOf(p.highest)
                thumbTintList = ColorStateList.valueOf(p.primary)
            }
            val save = bar.findViewById<Button>(R.id.editSave)
            val reset = bar.findViewById<Button>(R.id.editReset)
            val cancel = bar.findViewById<Button>(R.id.editCancel)
            val actions = save.parent as LinearLayout
            actions.layoutParams = actions.layoutParams.apply { width = MATCH_PARENT }
            save.action(p.primary, p.onPrimary, 24, 4)
            reset.action(p.raised, p.text, 12, 4)
            cancel.action(p.raised, p.text, 24, 4)
            for (button in listOf(save, reset, cancel)) {
                button.layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                    if (button !== save) marginStart = dp(6)
                }
            }
        }
    }
}
