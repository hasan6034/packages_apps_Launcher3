/*
 * SPDX-FileCopyrightText: 2026 AlphaDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.launcher3.settings.compose

import android.app.Activity
import com.android.settingslib.collapsingtoolbar.AtmosBackdropDrawable
import com.android.settingslib.collapsingtoolbar.GlassPageDrawable
import com.android.settingslib.spa.framework.theme.PageBackdrop
import com.android.settingslib.widget.theme.R as ThemeR
import kotlin.math.roundToInt

/**
 * Under Dashboard glass and Atmos, the window draws the page Settings' screens draw, and the
 * returned backdrop lets SPA's bars paint the part of it they cover. Atmos Solid keeps SPA's own
 * page and bars. Call after the window's edge-to-edge setup.
 */
internal fun Activity.attachLauncherStylePage(): PageBackdrop? {
    when {
        GlassPageDrawable.isGlass(this) -> GlassPageDrawable.attach(this)
        AtmosBackdropDrawable.isAtmos(this) -> {
            AtmosBackdropDrawable.attach(this)
            if (resources.getBoolean(ThemeR.bool.alpha_style_atmos_solid)) return null
        }
        else -> return null
    }
    val owner = window.decorView
    val pageAt = IntArray(2)
    return PageBackdrop { canvas, left, top, width, height, alpha ->
        val page = owner.background ?: return@PageBackdrop
        owner.getLocationInWindow(pageAt)
        val saved =
            if (alpha < 1f) {
                canvas.saveLayerAlpha(0f, 0f, width, height, (alpha * 255).roundToInt())
            } else {
                canvas.save()
            }
        canvas.clipRect(0f, 0f, width, height)
        canvas.translate(pageAt[0] - left, pageAt[1] - top)
        page.draw(canvas)
        canvas.restoreToCount(saved)
    }
}
