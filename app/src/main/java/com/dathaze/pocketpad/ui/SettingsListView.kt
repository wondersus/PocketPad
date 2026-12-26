package com.dathaze.pocketpad.ui

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout

/** Keep actions as native, individually focusable rows. */
class SettingsListView(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {
    init { orientation = VERTICAL }
    override fun shouldDelayChildPressedState() = false
}
