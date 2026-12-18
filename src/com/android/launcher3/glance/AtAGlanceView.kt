/*
 * SPDX-FileCopyrightText: 2026 AlphaDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.launcher3.glance

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.IBinder
import android.os.RemoteException
import android.text.TextUtils
import android.text.format.DateFormat
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.alpha.quicklook.IQuickLookCallback
import com.alpha.quicklook.IQuickLookService
import com.alpha.quicklook.QuickLookAction
import com.alpha.quicklook.QuickLookTarget
import com.android.launcher3.CellLayout
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.util.Themes
import com.android.launcher3.views.ActivityContext
import java.util.Date
import java.util.Locale

/**
 * Draws At a glance: the date, or the first of QuickLook's targets with its subtitle, and the
 * weather beside them. Text and icons take the colour and shadows of the workspace's labels.
 */
class AtAGlanceView(context: Context) : LinearLayout(context) {

    private val textColor = Themes.getAttrColor(context, R.attr.workspaceTextColor)
    private val titleSize = resources.getDimension(R.dimen.at_a_glance_title_size)
    private val subtitleSize = resources.getDimension(R.dimen.at_a_glance_subtitle_size)

    private val primaryIcon = icon(titleSize)
    private val title = GlanceText(context, titleSize)
    private val titleWeather = WeatherChip(titleSize)
    private val subtitle = GlanceText(context, subtitleSize)
    private val subtitleWeather = WeatherChip(subtitleSize)
    private val subtitleRow = row(subtitle, subtitleWeather.view)

    private val iconVisibleSize: Int = run {
        val activityContext: ActivityContext = ActivityContext.lookupContext(context)
        Utilities.getIconVisibleSizePx(activityContext.deviceProfile.workspaceProfile.iconSizePx)
    }

    private var service: IQuickLookService? = null
    private var bound = false
    private var targets: List<QuickLookTarget> = emptyList()

    private val callback =
        object : IQuickLookCallback.Stub() {
            override fun onTargetsUpdated(targets: MutableList<QuickLookTarget>) {
                val copy = targets.toList()
                post { show(copy) }
            }
        }

    private val connection =
        object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                val connected = IQuickLookService.Stub.asInterface(binder)
                service = connected
                try {
                    connected.registerCallback(callback)
                    show(connected.currentTargets)
                } catch (e: RemoteException) {
                    Log.w(TAG, "QuickLook went away while connecting", e)
                }
            }

            override fun onServiceDisconnected(name: ComponentName) {
                service = null
                show(emptyList())
            }
        }

    private val dateReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = show(targets)
        }

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        addView(row(primaryIcon, title, titleWeather.view))
        addView(subtitleRow)
        show(emptyList())
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Line up with the icons' visible edge. The page stretches its cells past the
        // profile's cell width, so read the width it laid them out at.
        val cellWidth = (parent?.parent as? CellLayout)?.cellWidth ?: 0
        val inset = ((cellWidth - iconVisibleSize) / 2).coerceAtLeast(0)
        if (inset != paddingStart) setPaddingRelative(inset, 0, inset, 0)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        context.registerReceiver(
            dateReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_LOCALE_CHANGED)
            },
        )
        bound =
            try {
                context.bindService(
                    Intent(ACTION_SERVICE).setPackage(QUICKLOOK_PACKAGE),
                    connection,
                    Context.BIND_AUTO_CREATE,
                )
            } catch (e: SecurityException) {
                Log.w(TAG, "Cannot bind QuickLook", e)
                false
            }
        show(targets)
    }

    override fun onDetachedFromWindow() {
        context.unregisterReceiver(dateReceiver)
        try {
            service?.unregisterCallback(callback)
        } catch (e: RemoteException) {
            // QuickLook is already gone.
        }
        service = null
        if (bound) {
            context.unbindService(connection)
            bound = false
        }
        super.onDetachedFromWindow()
    }

    private fun show(newTargets: List<QuickLookTarget>) {
        targets = newTargets
        val live = newTargets.filter { !it.isExpired }
        val weather = live.firstOrNull { it.targetType == QuickLookTarget.TYPE_WEATHER }
        val primary =
            live.firstOrNull {
                it.targetType != QuickLookTarget.TYPE_WEATHER && !it.title.isNullOrEmpty()
            }

        if (primary == null) {
            primaryIcon.visibility = GONE
            title.text = todayText()
            title.setOnClickListener { openCalendar() }
            titleWeather.show(weather)
            subtitleRow.visibility = GONE
        } else {
            val icon = iconOf(primary)
            primaryIcon.setImageDrawable(icon?.mutate()?.apply { setTint(textColor) })
            primaryIcon.visibility = if (icon == null) GONE else VISIBLE
            title.text = primary.title
            title.setOnClickListener { run(primary.primaryAction) }
            titleWeather.show(null)
            subtitle.text = primary.subtitle
            subtitle.visibility = if (primary.subtitle.isNullOrEmpty()) GONE else VISIBLE
            subtitle.setOnClickListener { run(primary.primaryAction) }
            subtitleWeather.show(weather)
            subtitleRow.visibility =
                if (subtitle.visibility == GONE && weather == null) GONE else VISIBLE
        }
    }

    private fun todayText(): String {
        val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), DATE_SKELETON)
        return DateFormat.format(pattern, Date()).toString()
    }

    private fun iconOf(target: QuickLookTarget): Drawable? {
        target.iconBytes?.let { bytes ->
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let {
                return BitmapDrawable(resources, it)
            }
        }
        if (target.iconResId == 0) return null
        // The id belongs to QuickLook's own resources.
        return try {
            context.packageManager
                .getResourcesForApplication(QUICKLOOK_PACKAGE)
                .getDrawable(target.iconResId, null)
        } catch (e: Exception) {
            null
        }
    }

    private fun run(action: QuickLookAction?) {
        if (action == null) return
        try {
            val pendingIntent = action.pendingIntent
            if (pendingIntent != null) {
                pendingIntent.send(
                    context,
                    0,
                    null,
                    null,
                    null,
                    null,
                    ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                        )
                        .toBundle(),
                )
            } else {
                action.intent?.let {
                    context.startActivity(Intent(it).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        } catch (e: PendingIntent.CanceledException) {
            Log.w(TAG, "Target action was cancelled", e)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Cannot open target", e)
        }
    }

    private fun openCalendar() {
        try {
            context.startActivity(
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: RuntimeException) {
            Log.w(TAG, "No calendar app", e)
        }
    }

    private fun icon(size: Float) =
        ImageView(context).apply {
            val px = size.toInt()
            layoutParams =
                LayoutParams(px, px).apply {
                    marginEnd = resources.getDimensionPixelSize(R.dimen.at_a_glance_icon_gap)
                }
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

    private fun row(vararg views: View) =
        LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            views.forEach { addView(it) }
        }

    /** The weather's icon and temperature; tapping it opens what the weather target opens. */
    private inner class WeatherChip(size: Float) {
        private val icon = icon(size)
        private val temperature = GlanceText(context, size)
        val view =
            row(icon, temperature).apply {
                setPaddingRelative(
                    resources.getDimensionPixelSize(R.dimen.at_a_glance_weather_gap),
                    0,
                    0,
                    0,
                )
            }

        fun show(weather: QuickLookTarget?) {
            if (weather == null || weather.title.isNullOrEmpty()) {
                view.visibility = GONE
                return
            }
            view.visibility = VISIBLE
            val drawable = iconOf(weather)
            icon.setImageDrawable(drawable)
            icon.visibility = if (drawable == null) GONE else VISIBLE
            temperature.text = weather.title
            view.setOnClickListener { run(weather.primaryAction) }
        }
    }

    /** One line of header text, shadowed as the workspace's labels are. */
    private class GlanceText(context: Context, size: Float) : TextView(context) {
        private val ambientBlur: Float
        private val ambientColor: Int
        private val keyBlur: Float
        private val keyOffsetX: Float
        private val keyOffsetY: Float
        private val keyColor: Int

        init {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
            setTextColor(Themes.getAttrColor(context, R.attr.workspaceTextColor))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            val a =
                context.obtainStyledAttributes(
                    R.style.BaseIcon_Workspace_Shadows,
                    R.styleable.ShadowInfo,
                )
            ambientBlur = a.getDimension(R.styleable.ShadowInfo_ambientShadowBlur, 0f)
            ambientColor = a.getColor(R.styleable.ShadowInfo_ambientShadowColor, 0)
            keyBlur = a.getDimension(R.styleable.ShadowInfo_keyShadowBlur, 0f)
            keyOffsetX = a.getDimension(R.styleable.ShadowInfo_keyShadowOffsetX, 0f)
            keyOffsetY = a.getDimension(R.styleable.ShadowInfo_keyShadowOffsetY, 0f)
            keyColor = a.getColor(R.styleable.ShadowInfo_keyShadowColor, 0)
            a.recycle()
        }

        override fun onDraw(canvas: Canvas) {
            if (Color.alpha(ambientColor) == 0 && Color.alpha(keyColor) == 0) {
                paint.clearShadowLayer()
                super.onDraw(canvas)
                return
            }
            paint.setShadowLayer(ambientBlur, 0f, 0f, ambientColor)
            super.onDraw(canvas)
            paint.setShadowLayer(keyBlur, keyOffsetX, keyOffsetY, keyColor)
            super.onDraw(canvas)
        }
    }

    private companion object {
        const val TAG = "AtAGlanceView"
        const val QUICKLOOK_PACKAGE = "com.alpha.quicklook"
        const val ACTION_SERVICE = "com.alpha.quicklook.SERVICE"
        const val DATE_SKELETON = "EEEMMMd"
    }
}
