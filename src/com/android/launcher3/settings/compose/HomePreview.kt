/*
 * SPDX-FileCopyrightText: 2026 AlphaDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.launcher3.settings.compose

import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Point
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.os.Process
import android.util.Log
import android.view.Display
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.R
import com.android.launcher3.display.DisplayController
import com.android.launcher3.preview.PreviewSurfaceRenderer
import com.android.launcher3.preview.PreviewSurfaceRenderer.KEY_DISPLAY_ID
import com.android.launcher3.preview.PreviewSurfaceRenderer.KEY_VIEW_HEIGHT
import com.android.launcher3.preview.PreviewSurfaceRenderer.KEY_VIEW_WIDTH
import com.android.launcher3.preview.PreviewSurfaceRenderer.MIN_BITMAP_GENERATION_DELAY_MS
import com.android.launcher3.util.ApiWrapper
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.RunnableList
import com.android.settingslib.spa.framework.theme.LocalSettingsStyle
import com.android.settingslib.spa.framework.theme.SettingsSpace
import com.android.settingslib.spa.widget.card.SettingsCard
import com.android.settingslib.spa.widget.card.SettingsCardContent
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "HomePreview"

private val PREVIEW_LONG_SIDE = 320.dp

/**
 * The top level's Home preview: the home wallpaper as page one shows it, under the launcher's own
 * preview of the Home screen. It lives above the pages, so coming back to the top level shows the
 * last frame while the next one renders.
 */
@Stable
internal class HomePreview(private val context: Context) {

    class Frame(val wallpaper: ImageBitmap?, val fill: Color, val home: ImageBitmap?)

    var frame by mutableStateOf<Frame?>(null)
        private set

    /** Renders a new frame of [width] × [height] pixels for a screen of [screen] pixels. */
    suspend fun refresh(displayId: Int, screen: Point, width: Int, height: Int) {
        val offset = pageOneWallpaperOffset()
        frame =
            withContext(Dispatchers.IO) {
                val wallpapers = context.getSystemService(WallpaperManager::class.java)
                Frame(
                    wallpaper =
                        wallpapers
                            ?.let { loadWallpaper(it, screen, offset, width, height) }
                            ?.asImageBitmap(),
                    fill =
                        wallpapers
                            ?.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                            ?.primaryColor
                            ?.let { Color(it.toArgb()) } ?: Color.Transparent,
                    home = renderHome(displayId, width, height)?.asImageBitmap(),
                )
            }
    }

    /** Page one's place in the wallpaper's scroll range, as WallpaperOffsetInterpolator puts it. */
    private fun pageOneWallpaperOffset(): Float {
        val prefs = LauncherPrefs.get(context)
        val workspace = Launcher.ACTIVITY_TRACKER.getCreatedContext<Launcher>()?.workspace
        val onePage = workspace != null && workspace.childCount <= workspace.panelCount
        return when {
            onePage &&
                prefs.get(LauncherPrefs.WALLPAPER_SCROLLING) &&
                prefs.get(LauncherPrefs.SINGLE_PAGE_CENTER) -> 0.5f
            context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL -> 1f
            else -> 0f
        }
    }

    private fun loadWallpaper(
        wallpapers: WallpaperManager,
        screen: Point,
        offset: Float,
        width: Int,
        height: Int,
    ): Bitmap? =
        try {
            val live = wallpapers.wallpaperInfo
            if (live != null) {
                (live.loadThumbnail(context.packageManager) as? BitmapDrawable)?.bitmap
            } else {
                (wallpapers.getDrawable(WallpaperManager.FLAG_SYSTEM) as? BitmapDrawable)
                    ?.bitmap
                    ?.let {
                        val crop = ApiWrapper.INSTANCE.get(context).getHomeWallpaperCrop(screen)
                        cutScreen(it, crop, screen, offset, width, height)
                    }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to load the home wallpaper", e)
            null
        } finally {
            // The full image stays cached in the process otherwise.
            wallpapers.forgetLoadedWallpaper()
        }

    /**
     * Cuts what a screen shows out of [image]: [crop] is the range the wallpaper scrolls over, and
     * [offset] places the screen in it.
     */
    private fun cutScreen(
        image: Bitmap,
        crop: Rect?,
        screen: Point,
        offset: Float,
        width: Int,
        height: Int,
    ): Bitmap {
        val range = Rect(0, 0, image.width, image.height)
        if (crop != null) range.intersect(crop)
        val aspect = screen.x.toFloat() / screen.y
        val cutWidth = minOf(range.width().toFloat(), range.height() * aspect)
        val cutHeight = cutWidth / aspect
        val left = range.left + (range.width() - cutWidth) * offset
        val top = range.top + (range.height() - cutHeight) / 2
        val scale = Matrix().apply { setScale(width / cutWidth, height / cutHeight) }
        return Bitmap.createBitmap(
            image,
            left.toInt(),
            top.toInt(),
            cutWidth.toInt(),
            cutHeight.toInt(),
            scale,
            true,
        )
    }

    /**
     * The launcher's own preview of page one, taken as GridCustomizationsProxy's bitmap preview
     * takes it, except that the renderer is released after a capture too.
     */
    private fun renderHome(displayId: Int, width: Int, height: Int): Bitmap? {
        val lifecycle = RunnableList()
        return try {
            val request =
                Bundle().apply {
                    putInt(KEY_VIEW_WIDTH, width)
                    putInt(KEY_VIEW_HEIGHT, height)
                    putInt(KEY_DISPLAY_ID, displayId)
                }
            val renderer =
                PreviewSurfaceRenderer(context, lifecycle, request, Process.myPid(), true)
            renderer
                .loadAsync()
                .thenRunAsync(
                    {},
                    CompletableFuture.delayedExecutor(
                        MIN_BITMAP_GENERATION_DELAY_MS,
                        TimeUnit.MILLISECONDS,
                        MAIN_EXECUTOR,
                    ),
                )
                .get()
            ApiWrapper.INSTANCE.get(context).captureSnapshot(renderer.host, width, height)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to render the Home preview", e)
            null
        } finally {
            MAIN_EXECUTOR.execute(lifecycle::executeAllAndDestroy)
        }
    }
}

/**
 * [preview] in a card, at the screen's proportions. It renders again whenever the top level is
 * resumed, so it shows what the pages and the wallpaper picker changed.
 */
@Composable
internal fun HomePreviewCard(preview: HomePreview) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val screen =
        remember(configuration) { Point(DisplayController.INSTANCE.get(context).info.currentSize) }
    val unit = PREVIEW_LONG_SIDE / maxOf(screen.x, screen.y)
    val width = unit * screen.x
    val height = unit * screen.y
    val widthPx = with(LocalDensity.current) { width.roundToPx() }
    val heightPx = with(LocalDensity.current) { height.roundToPx() }
    val displayId = LocalView.current.display?.displayId ?: Display.DEFAULT_DISPLAY
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, displayId, screen, widthPx, heightPx) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            preview.refresh(displayId, screen, widthPx, heightPx)
        }
    }

    val description = stringResource(R.string.home_preview_description)
    val frame = preview.frame
    SettingsCard {
        SettingsCardContent {
            Box(
                Modifier.fillMaxWidth().padding(vertical = SettingsSpace.small1),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(width, height)
                        .clip(RoundedCornerShape(shapeGroupRadius()))
                        .background(frame?.fill ?: Color.Transparent)
                        .semantics { contentDescription = description }
                ) {
                    frame?.wallpaper?.let {
                        Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                    frame?.home?.let { Image(it, null, Modifier.fillMaxSize()) }
                }
            }
        }
    }
}

/** The shape layer's group corner, which previews take; the style's group corner without one. */
@SuppressLint("DiscouragedApi")
@Composable
private fun shapeGroupRadius(): Dp {
    val resources = LocalContext.current.resources
    val id =
        remember(resources) { resources.getIdentifier("alpha_shape_group", "dimen", "android") }
    return if (id != 0) dimensionResource(id) else LocalSettingsStyle.current.groupRadius
}
