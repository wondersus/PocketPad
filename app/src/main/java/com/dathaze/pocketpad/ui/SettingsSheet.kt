package com.dathaze.pocketpad.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.RotateDrawable
import androidx.core.view.doOnLayout
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import com.dathaze.pocketpad.R

class SettingsSheet(private val activity: Activity) {

    /** What the sheet needs to know, and what it does when a row is tapped. */
    interface Host {
        fun portrait(): Boolean
        fun onRotateGrip()
        fun faceSliding(): Boolean
        fun setFaceSliding(enabled: Boolean)
        /** The connected device's name, or null when nothing is connected right now. */
        fun connectedDeviceName(): String?
        fun controllerStyleLabel(): String
        fun keyboardModeLabel(): String
        fun hostTypeLabel(): String

        fun onAppearanceChanged()
        fun onPhotoDim(level: Int)

        fun usbStatus(): Int?
        fun onUsbMode()
        fun onUseBluetooth()
        fun onConnectToPaired()
        fun onMakeDiscoverable()
        fun onPairWithHost()
        fun onChooseHostType()
        fun canCancelConnection(): Boolean
        fun onDisconnect()
        fun onOpenTuning()
        fun onChooseStyle()
        fun onMoveButtons()
        fun onChooseVibration()
        fun onChooseKeyboardMode()
        fun onBackgroundPicture()
        fun onCheckForUpdates()
        fun onBluetoothSettings()
        fun onHelp()
    }

    private enum class Page(val title: Int, val icon: Int) {
        CONNECT(R.string.sheet_group_connection, R.drawable.ic_pp_bluetooth),
        GAMEPAD(R.string.sheet_group_controller, R.drawable.ic_pp_gamepad),
        STYLE(R.string.sheet_group_appearance, R.drawable.ic_pp_style),
        HELP(R.string.sheet_group_system, R.drawable.ic_pp_help)
    }

    private var page = Page.CONNECT
    private var dialog: PanelDialog? = null
    private lateinit var host: Host
    private lateinit var root: View
    private lateinit var panel: SettingsColumns.Panel
    private lateinit var palette: PadPalette
    private lateinit var scroll: ScrollView
    private lateinit var tabs: SectionTabs
    private lateinit var list: SettingsListView
    private fun dp(size: Int) = activity.px(size)

    fun show(host: Host, connection: Boolean = false) {
        dismiss()
        this.host = host
        if (connection) page = Page.CONNECT
        val sheet = PanelDialog(activity)
        sheet.setOnDismissListener { if (dialog === sheet) dialog = null }
        dialog = sheet
        build(sheet)
        sheet.show()
    }

    fun currentPage(): String? = page.name.takeIf { dialog?.isShowing == true }

    fun restore(host: Host, name: String) {
        page = Page.entries.firstOrNull { it.name == name } ?: Page.CONNECT
        show(host)
    }

    private fun pickLanguage() {
        val tags = arrayOf("", "zh-CN", "en")
        val locales = AppCompatDelegate.getApplicationLocales()
        val language = if (locales.isEmpty) null else locales[0]?.language
        val selected = when (language) {
            "zh" -> 1
            "en" -> 2
            else -> 0
        }
        val labels = arrayOf(activity.getString(R.string.language_system), "简体中文", "English")
        PadDialogs.builder(activity)
            .setTitle(R.string.language_title)
            .setSingleChoiceItems(labels, selected) { picker, index ->
                picker.dismiss()
                if (index != selected) AppCompatDelegate.setApplicationLocales(
                    LocaleListCompat.forLanguageTags(tags[index]))
            }
            .setNegativeButton(R.string.edit_cancel, null)
            .show()
    }

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
    }

    fun onConfigurationChanged() {
        val sheet = dialog?.takeIf { it.isShowing } ?: return
        val range = list.height - scroll.height
        val fraction = if (range > 0) scroll.scrollY.toFloat() / range else 0f
        build(sheet, fraction)
    }

    private fun build(sheet: PanelDialog, position: Float = 0f) {
        val space = activity.panelSpace()
        val res = activity.resources
        panel = SettingsColumns.panel(space.width, space.height,
            res.getInteger(R.integer.settings_list_columns), res.configuration.fontScale)
        palette = PadTheme.current(activity)
        root = LayoutInflater.from(activity).inflate(R.layout.sheet_settings, FrameLayout(activity), false)
        root.background = activity.roundFill(palette.surface, 28)
        val edge = dp(panel.edge)
        root.setPadding(edge, dp(if (panel.compact) 6 else 10), edge, dp(if (panel.compact) 8 else 12))
        buildHeader()
        val body = root.findViewById<LinearLayout>(R.id.sheetBody)
        val rail = body.findViewById<ScrollView>(R.id.sheetRail)
        tabs = rail.findViewById(R.id.sheetTabs)
        scroll = body.findViewById(R.id.sheetScroll)
        list = scroll.findViewById(R.id.sheetList)
        if (panel.wide) {
            rail.isFillViewport = true
            rail.layoutParams = LayoutParams(dp(panel.rail), MATCH_PARENT).apply { marginEnd = dp(panel.gap) }
            scroll.layoutParams = LayoutParams(0, MATCH_PARENT, 1f)
        } else {
            body.orientation = LinearLayout.VERTICAL
            tabs.orientation = LinearLayout.HORIZONTAL
            tabs.isBaselineAligned = false
            scroll.layoutParams = LayoutParams(MATCH_PARENT, 0, 1f)
            // Keep page switching within thumb reach while only the contents scroll.
            body.removeView(rail)
            body.addView(rail, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(panel.gap) })
        }
        sheet.display(root, dp(panel.width), dp(panel.height), palette.background)
        createTabs()
        render(position)
    }

    private fun buildHeader() {
        val name = host.connectedDeviceName()
        val title = root.findViewById<TextView>(R.id.sheetTitle)
        val status = root.findViewById<TextView>(R.id.sheetStatusText)
        val brand = root.findViewById<ImageView>(R.id.sheetBrand)
        val language = root.findViewById<TextView>(R.id.sheetLanguage)
        val rotate = root.findViewById<TextView>(R.id.sheetRotate)
        val done = root.findViewById<TextView>(R.id.sheetDone)
        val header = brand.parent as LinearLayout
        (header.layoutParams as LayoutParams).bottomMargin = dp(if (panel.compact) 6 else 12)
        title.padType(if (panel.compact) 20 else 23, 700, palette.text)
        val ink = if (name == null) palette.muted else palette.success
        status.padType(15, 550, ink)
        status.text = when {
            name == null -> activity.getString(R.string.sheet_status_disconnected)
            panel.wide -> activity.getString(R.string.sheet_status_connected, name)
            else -> activity.getString(R.string.sheet_status_connected_short)
        }
        val dot = activity.roundFill(if (name == null) palette.outline else ink, 6)
        dot.setBounds(0, 0, dp(8), dp(8))
        status.setCompoundDrawablesRelative(dot, null, null, null)
        done.padType(17, 660, palette.onPrimary)
        done.tapFill(palette.primary, palette.onPrimary, 26)
        done.silentAction { dismiss() }
        done.contentDescription = activity.getString(R.string.sheet_done)
        val available = dp(panel.width - panel.edge * 2)
        val doneWidth = maxOf(dp(74), done.paint.measureText(done.text.toString()).toInt() + dp(34))
        val titleWidth = title.paint.measureText(title.text.toString()).toInt() + dp(12)
        val compactDone = available < doneWidth + dp(112) + minOf(titleWidth, dp(114))
        if (compactDone) {
            done.text = "✓"
            done.minWidth = dp(48)
            done.setPadding(dp(6), 0, dp(6), 0)
        }
        var free = available - (if (compactDone) dp(48) else doneWidth) - dp(112)
        val withBrand = free >= titleWidth + dp(60) && (panel.wide || panel.width >= 470)
        if (withBrand) {
            brand.background = activity.roundFill(palette.highest, 16)
            brand.setColorFilter(palette.primary)
            free -= dp(54)
        } else {
            brand.visibility = View.GONE
            ((title.parent as View).layoutParams as LayoutParams).marginStart = 0
        }
        if (free < titleWidth) {
            title.setText(page.title)
            status.visibility = View.GONE
        }
        val target = if (host.portrait()) R.string.grip_landscape else R.string.grip_portrait
        rotate.contentDescription = activity.getString(target)
        rotate.silentAction { host.onRotateGrip() }
        language.silentAction { pickLanguage() }
        fun action(button: TextView, icon: Int, label: Int, turn: Boolean = false) {
            button.padType(16, 640, palette.primary)
            val base = AppCompatResources.getDrawable(activity, icon)!!.mutate()
            val glyph = if (!turn) base else RotateDrawable().apply {
                drawable = base
                fromDegrees = 90f
                toDegrees = 90f
                level = 10000
            }
            glyph.setTint(palette.primary)
            glyph.setBounds(0, 0, dp(22), dp(22))
            button.setCompoundDrawablesRelative(glyph, null, null, null)
            val extra = button.paint.measureText(activity.getString(label)).toInt() + dp(10)
            if (free >= titleWidth + extra) {
                button.setText(label)
                free -= extra
            } else {
                button.compoundDrawablePadding = 0
            }
            button.setPadding(dp(13), 0, dp(13), 0)
            button.tapFill(palette.raised, palette.primary, 26)
        }
        action(rotate, R.drawable.ic_pp_rotate,
            if (host.portrait()) R.string.grip_landscape_short else R.string.grip_portrait_short,
            host.portrait())
        action(language, R.drawable.ic_pp_language, R.string.language_short)
    }

    private fun createTabs() {
        val width = dp(if (panel.wide) panel.rail - 8 else (panel.content - 8) / Page.entries.size)
        val labels = Page.entries.map { item ->
            TextView(activity).apply {
                setText(item.title)
                contentDescription = text
                padType(if (panel.wide) 19 else 16, 640, palette.muted)
            }
        }
        val longest = labels.maxOf { it.paint.measureText(it.text.toString()) }
        val showIcon = if (panel.wide) longest + dp(54) <= width else panel.height >= 460
        val iconsOnly = longest + dp(6) > width
        for (item in Page.entries) {
            val tab = labels[item.ordinal].apply {
                gravity = Gravity.CENTER
                minHeight = dp(if (panel.compact || iconsOnly) 48 else if (panel.wide) 56 else 64)
                tapFill(Color.TRANSPARENT, palette.text, 26)
                if (showIcon || iconsOnly) {
                    val glyph = AppCompatResources.getDrawable(activity, item.icon)!!.mutate()
                    val size = dp(if (panel.wide || iconsOnly) 24 else 22)
                    glyph.setBounds(0, 0, size, size)
                    when {
                        iconsOnly -> {
                            text = null
                            setCompoundDrawablesRelative(glyph, null, null, null)
                        }
                        panel.wide -> {
                            compoundDrawablePadding = dp(12)
                            setCompoundDrawablesRelative(glyph, null, null, null)
                            gravity = Gravity.START or Gravity.CENTER_VERTICAL
                            val inset = ((width - longest.toInt() - dp(36)) / 2).coerceIn(dp(6), dp(32))
                            setPaddingRelative(inset, 0, dp(4), 0)
                        }
                        else -> {
                            compoundDrawablePadding = dp(3)
                            setCompoundDrawablesRelative(null, glyph, null, null)
                            setPadding(0, dp(6), 0, dp(6))
                        }
                    }
                }
                silentAction {
                    if (page != item) {
                        val forward = item.ordinal > page.ordinal
                        page = item
                        render(animate = true)
                        list.enterPage(forward)
                    } else scroll.smoothScrollTo(0, 0)
                }
            }
            tabs.addView(tab, if (panel.wide) LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f).apply {
                if (tabs.childCount > 0) topMargin = dp(4)
            } else LayoutParams(0, MATCH_PARENT, 1f))
        }
    }

    private fun render(position: Float = 0f, animate: Boolean = false) {
        tabs.select(page.ordinal, animate)
        if (root.findViewById<View>(R.id.sheetStatusText).visibility == View.GONE) {
            root.findViewById<TextView>(R.id.sheetTitle).setText(page.title)
        }
        list.removeAllViews()
        scroll.isFillViewport = page != Page.STYLE && panel.height <= if (panel.wide) 470 else 640
        buildRows()
        val target = scroll
        val content = list
        content.doOnLayout {
            target.scrollTo(0, ((content.height - target.height).coerceAtLeast(0) * position).toInt())
        }
    }

    private fun pairedRow(): LinearLayout? {
        if (!panel.wide || panel.content < 490 || activity.resources.configuration.fontScale > 1.22f) return null
        return LinearLayout(activity).also {
            it.isBaselineAligned = false
            it.gravity = Gravity.CENTER_VERTICAL
            list.addView(it, LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f).apply { topMargin = dp(4) })
        }
    }

    private fun buildRows() {
        when (page) {
            Page.CONNECT -> {
                val usb = host.usbStatus()
                if (usb != null) {
                    row(R.drawable.ic_pp_usb, usb, subtitle = when (usb) {
                        R.string.usb_monitor -> R.string.usb_test_hint
                        R.string.usb_ready -> R.string.usb_active_hint
                        else -> R.string.usb_hint
                    }, featured = true, action = host::onUsbMode)
                    row(R.drawable.ic_pp_bluetooth, R.string.usb_back, last = true, action = host::onUseBluetooth)
                    return
                }
                row(R.drawable.ic_pp_discoverable, R.string.action_discoverable,
                    subtitle = R.string.sheet_sub_discoverable, featured = true, action = host::onMakeDiscoverable)
                val shortcuts = pairedRow()
                row(R.drawable.ic_pp_connect, R.string.action_connect_paired, pair = shortcuts,
                    action = host::onConnectToPaired)
                row(R.drawable.ic_pp_usb, R.string.usb_title, pair = shortcuts, action = host::onUsbMode)
                val devices = pairedRow()
                val connected = host.connectedDeviceName() != null
                val canStop = connected || host.canCancelConnection()
                row(R.drawable.ic_pp_pair, R.string.action_pair_host, pair = devices,
                    last = devices != null && !canStop, action = host::onPairWithHost)
                row(R.drawable.ic_pp_bluetooth, R.string.action_host_type, value = host.hostTypeLabel(), pair = devices,
                    last = !canStop, action = host::onChooseHostType)
                if (canStop) row(R.drawable.ic_pp_disconnect,
                    if (connected) R.string.action_disconnect else R.string.tuning_cancel_connection,
                    danger = true, last = true, action = host::onDisconnect)
            }
            Page.GAMEPAD -> {
                row(R.drawable.ic_pp_tuning, R.string.action_tuning, subtitle = R.string.sheet_sub_tuning,
                    featured = true, action = host::onOpenTuning)
                val layout = pairedRow()
                row(R.drawable.ic_pp_gamepad, R.string.action_skin, value = host.controllerStyleLabel(), pair = layout,
                    action = host::onChooseStyle)
                row(R.drawable.ic_pp_move, R.string.action_edit_layout, pair = layout, action = host::onMoveButtons)
                val slide = TuningSwitch(activity, palette, host.faceSliding(), host::setFaceSliding).apply {
                    setText(R.string.slide_face_buttons)
                    padType(18, 580, palette.text)
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    minHeight = dp(if (panel.compact) 52 else 62)
                    val glyph = AppCompatResources.getDrawable(activity, R.drawable.ic_pp_slide)?.mutate()
                    glyph?.setBounds(0, 0, dp(26), dp(26))
                    glyph?.setTint(palette.primary)
                    setCompoundDrawablesRelative(glyph, null, null, null)
                    compoundDrawablePadding = dp(15)
                    val inset = if (panel.compact) 15 else if (panel.wide) 23 else 18
                    setPadding(dp(inset), dp(8), dp(80), dp(8))
                    tapFill(palette.raised, palette.primary, 7)
                }
                list.addView(slide, LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f).apply { topMargin = dp(4) })
                val pair = pairedRow()
                row(R.drawable.ic_pp_vibration, R.string.action_haptics,
                    pair = pair, last = pair != null, action = host::onChooseVibration)
                row(R.drawable.ic_pp_tvkeys, R.string.sheet_keyboard_mode,
                    value = host.keyboardModeLabel(), pair = pair, last = true, action = host::onChooseKeyboardMode)
            }
            Page.STYLE -> {
                val panelView = root
                val sheet = dialog
                AppearancePanel(list, panel.content, preview = { active ->
                    if (root === panelView) sheet?.preview(active)
                }, refresh = {
                    host.onAppearanceChanged()
                    onConfigurationChanged()
                }, onDim = host::onPhotoDim).show(R.string.action_background) {
                    dismiss()
                    host.onBackgroundPicture()
                }
            }
            Page.HELP -> {
                row(R.drawable.ic_pp_help, R.string.action_help, subtitle = R.string.sheet_sub_help,
                    featured = true, action = host::onHelp)
                row(R.drawable.ic_pp_bluetooth, R.string.action_bt_settings,
                    subtitle = R.string.sheet_sub_bluetooth, action = host::onBluetoothSettings)
                row(R.drawable.ic_pp_about, R.string.action_check_updates, value = com.dathaze.pocketpad.BuildConfig.VERSION_NAME, last = true,
                    action = host::onCheckForUpdates)
            }
        }
    }

    private fun row(icon: Int, label: Int, subtitle: Int? = null, value: String? = null,
                    featured: Boolean = false, danger: Boolean = false, last: Boolean = false,
                    pair: LinearLayout? = null,
                    action: () -> Unit) {
        val view = LayoutInflater.from(activity).inflate(R.layout.row_settings, list, false) as SettingsRowView
        val first = list.childCount == 0
        val color = when {
            danger -> palette.danger
            featured -> palette.primary
            else -> palette.text
        }
        view.tapFill(if (featured) palette.highest else palette.raised, color,
            if (first) 24 else 7, if (last) 24 else 7)
        (view.layoutParams as LayoutParams).apply {
            if (!first) topMargin = dp(4)
            weight = 1f
        }
        view.minimumHeight = dp(when {
            panel.compact -> 52
            !panel.wide -> 74
            pair != null -> 68
            else -> 60
        })
        view.findViewById<ImageView>(R.id.rowIcon).apply {
            setImageResource(icon)
            if (featured) background = activity.roundFill(palette.primary, 13)
            setColorFilter(if (featured) palette.onPrimary else if (danger) palette.danger else palette.primary)
        }
        val valueView = view.findViewById<TextView>(R.id.rowValue)
        if (pair != null || panel.compact) {
            val inset = dp(if (panel.compact) 6 else 10)
            view.setPaddingRelative(dp(10), inset, dp(10), inset)
            if (pair != null) valueView.maxWidth = dp(85)
        }
        val rowWidth = if (pair == null) panel.content else (panel.content - 4) / 2
        val titleView = view.findViewById<TextView>(R.id.rowLabel)
        titleView.padType(18, if (featured) 700 else 580, color)
        valueView.padType(16, 550, palette.muted)
        val needed = titleView.paint.measureText(activity.getString(label))
        val valueWidth = if (value == null) 0f else valueView.paint.measureText(value)
        val padding = dp(if (pair != null) 84 else if (panel.compact) 90 else 114)
        val compact = needed + valueWidth + padding > dp(rowWidth) || valueWidth > valueView.maxWidth ||
            (pair != null && value != null)
        titleView.apply {
            setText(label)
            if (compact) maxLines = 3
        }
        val underneath = if (compact) value else null
        if (subtitle != null || underneath != null) {
            view.findViewById<TextView>(R.id.rowSubtitle).apply {
                text = underneath ?: activity.getString(requireNotNull(subtitle))
                padType(15, 500, palette.muted)
                maxLines = 3
                visibility = View.VISIBLE
            }
        }
        if (value != null && !compact) valueView.apply {
            text = value
            visibility = View.VISIBLE
        }
        view.findViewById<TextView>(R.id.rowChevron).apply {
            padType(26, 500, palette.muted)
            if (danger || pair != null || panel.content < 300) visibility = View.GONE
        }
        view.silentAction {
            dismiss()
            action()
        }
        if (pair == null) list.addView(view)
        else pair.addView(view, LayoutParams(0, MATCH_PARENT, 1f).apply {
            if (pair.childCount > 0) marginStart = dp(4)
        })
    }
}
