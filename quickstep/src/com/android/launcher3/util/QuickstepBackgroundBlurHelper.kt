/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.launcher3.util

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.View
import com.android.internal.R as InternalR
import com.android.internal.graphics.drawable.BackgroundBlurDrawable
import com.android.launcher3.Flags.blurOnMoreSurfaces
import com.android.launcher3.R
import com.android.launcher3.dagger.ActivityContextSingleton
import com.android.launcher3.folder.Folder
import com.android.launcher3.graphics.PathWrapper
import com.android.launcher3.util.WindowBlurState.WINDOW_BLUR_STATE
import com.android.launcher3.views.ActivityContext
import javax.inject.Inject
import javax.inject.Named

/**
 * Quickstep implementation of the helper class that creates and updates the blur drawable used
 * for folders and the homescreen popup.
 */
@ActivityContextSingleton
class QuickstepBackgroundBlurHelper
@Inject
constructor(
    private val activityContext: ActivityContext,
    @Named(WINDOW_BLUR_STATE) private val blurState: ListenableRef<Boolean>,
) : BlurBackgroundHelper() {

    private val folderBlurRadius = activityContext.asContext().resources.getDimension(
        R.dimen.folder_blur_radius
    )

    private val cornerRadius = Themes.getDialogCornerRadius(activityContext.asContext())
    private val workspaceBlurRenderNode = RenderNode("workspaceBlur")
    private val workspaceBlurRenderNodeOutline = Outline()
    private val bounds = Rect()
    private val folderBlurDrawable: BackgroundBlurDrawable? by lazy {
        if (!isBlurEnabled()) null
        else
            activityContext.dragLayer.getViewRootImpl()
                .createBackgroundBlurDrawable()?.apply {
                    setBlurRadius(folderBlurRadius.toInt())
                    setVisible(false, false)
                }
    }

    override fun prepareToOpenFolder(folder: Folder) {
        if (!isBlurEnabled()) {
            return
        }

        val folderIcon = folder.folderIcon
        val folderNameVisibility: Int = folderIcon.folderName.visibility
        val isIconVisible = folderIcon.iconVisible

        folderIcon.setTextVisible(false)
        folderIcon.setIconVisible(false)

        val dragLayer = activityContext.dragLayer
        val canvas =
            workspaceBlurRenderNode.beginRecording(dragLayer.getWidth(), dragLayer.getHeight())
        dragLayer.draw(canvas)
        workspaceBlurRenderNode.endRecording()
        workspaceBlurRenderNode.setPosition(0, 0, dragLayer.getWidth(), dragLayer.getHeight())

        folderIcon.folderName.visibility = folderNameVisibility
        folderIcon.setIconVisible(isIconVisible)
    }

    override fun drawFolderBlur(canvas: Canvas, pathWrapper: PathWrapper?, view: View) {
        if (!isBlurEnabled()) {
            return
        }

        drawCrossWindowBlur(canvas, pathWrapper, view)
        drawWorkspaceBlur(canvas, pathWrapper?.path, view)
    }

    private fun drawWorkspaceBlur(canvas: Canvas, path: Path?, view: View) {
        if (!workspaceBlurRenderNode.hasDisplayList()) {
            return
        }
        workspaceBlurRenderNode.translationX = -view.left.toFloat()
        workspaceBlurRenderNode.translationY = -view.top.toFloat()

        if (path != null && !path.isEmpty) {
            workspaceBlurRenderNodeOutline.setPath(path)
            workspaceBlurRenderNodeOutline.mPath.offset(view.left.toFloat(), view.top.toFloat())
        } else {
            workspaceBlurRenderNodeOutline.setRoundRect(
                view.left,
                view.top,
                view.right,
                view.bottom,
                cornerRadius,
            )
        }
        workspaceBlurRenderNode.setOutline(workspaceBlurRenderNodeOutline)
        workspaceBlurRenderNode.setClipToOutline(true)

        workspaceBlurRenderNode.setRenderEffect(
            RenderEffect.createBlurEffect(
                folderBlurRadius,
                folderBlurRadius,
                Shader.TileMode.CLAMP
            )
        )
        canvas.drawRenderNode(workspaceBlurRenderNode)
    }

    private fun drawCrossWindowBlur(canvas: Canvas, pathWrapper: PathWrapper?, view: View) {
        val d = folderBlurDrawable ?: return

        d.setVisible(true, false)
        if (pathWrapper != null) {
            pathWrapper.bounds.roundOut(bounds)
            d.bounds = bounds
            d.setCornerRadius(pathWrapper.cornerRadius)
        } else {
            d.setBounds(0, 0, view.width, view.height)
            d.setCornerRadius(cornerRadius)
        }
        d.draw(canvas)
    }

    override fun folderCloseComplete() {
        if (workspaceBlurRenderNode.hasDisplayList()) {
            workspaceBlurRenderNode.discardDisplayList()
        }
        folderBlurDrawable?.setVisible(false, false)
    }

    override fun isBlurEnabled(): Boolean {
        return blurOnMoreSurfaces() && blurState.value
    }

    override fun createPopupGlass(container: View): PopupGlass? =
        if (container.resources.getBoolean(InternalR.bool.alpha_style_blur)) {
            QuickstepPopupGlass(container)
        } else {
            null
        }

    private companion object {
        // Dashboard glass's pop-up blur (LiquidGlassDrawable).
        const val POPUP_GLASS_BLUR_DP = 24f
    }

    /**
     * Each pane blurs the wallpaper behind the window, like a folder, and the window's own
     * content as it was drawn before the pop-up opened. The content's views stay live: the
     * recording draws their display lists.
     */
    private inner class QuickstepPopupGlass(private val container: View) : PopupGlass {
        private val blurRadius =
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                POPUP_GLASS_BLUR_DP,
                container.resources.displayMetrics,
            )
        private val content =
            RenderNode("popupGlass").apply {
                val canvas = beginRecording(container.width, container.height)
                try {
                    container.draw(canvas)
                } finally {
                    endRecording()
                }
                setPosition(0, 0, container.width, container.height)
                setRenderEffect(
                    RenderEffect.createBlurEffect(blurRadius, blurRadius, Shader.TileMode.CLAMP)
                )
            }

        private val wallpaperBlurs = mutableListOf<BackgroundBlurDrawable>()

        override fun backdrop(pane: View): Drawable = Backdrop(pane)

        override fun close() {
            wallpaperBlurs.forEach { it.setVisible(false, false) }
            wallpaperBlurs.clear()
            content.discardDisplayList()
        }

        /** Without blur, the opaque panel: the pane's coat alone would show the content sharp. */
        private inner class Backdrop(private val pane: View) : Drawable() {
            private val corner = Themes.getDialogCornerRadius(pane.context)
            private val panel = pane.context.getColor(R.color.materialColorSurfaceContainer)
            private val wallpaper: BackgroundBlurDrawable? =
                container.viewRootImpl?.createBackgroundBlurDrawable()?.apply {
                    setBlurRadius(blurRadius.toInt())
                    setCornerRadius(corner)
                    wallpaperBlurs += this
                }
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            private val path = Path()
            private val rect = RectF()
            private val paneAt = kotlin.IntArray(2)
            private val containerAt = kotlin.IntArray(2)

            override fun draw(canvas: Canvas) {
                rect.set(bounds)
                if (rect.isEmpty) return
                path.reset()
                path.addRoundRect(rect, corner, corner, Path.Direction.CW)
                if (!blurState.value || !canvas.isHardwareAccelerated) {
                    paint.color = panel
                    canvas.drawPath(path, paint)
                    return
                }
                wallpaper?.let {
                    it.bounds = bounds
                    it.draw(canvas)
                }
                if (!content.hasDisplayList()) return
                pane.getLocationInWindow(paneAt)
                container.getLocationInWindow(containerAt)
                val saved = canvas.save()
                canvas.clipPath(path)
                canvas.translate(
                    (containerAt[0] - paneAt[0]).toFloat(),
                    (containerAt[1] - paneAt[1]).toFloat(),
                )
                canvas.drawRenderNode(content)
                canvas.restoreToCount(saved)
            }

            // Glass casts no shadow: under a translucent pane it would darken the glass.
            override fun getOutline(outline: Outline) {
                outline.setRoundRect(bounds, corner)
                outline.alpha = 0f
            }

            override fun setAlpha(alpha: Int) {}

            override fun setColorFilter(colorFilter: ColorFilter?) {}

            @Deprecated("Deprecated in Java")
            override fun getOpacity() = PixelFormat.TRANSLUCENT
        }
    }
}
