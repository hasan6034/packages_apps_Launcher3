/*
 * SPDX-FileCopyrightText: 2026 AlphaDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.launcher3.glance

import android.content.ContentValues
import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.annotation.WorkerThread
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.R
import com.android.launcher3.WorkspaceLayoutManager.FIRST_SCREEN_ID
import com.android.launcher3.celllayout.CellLayoutLayoutParams
import com.android.launcher3.model.ModelDbController
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.ItemViewProvider
import com.android.launcher3.util.GridOccupancy
import com.android.launcher3.views.ActivityContext

/**
 * At a glance: the header across the top row of the first home screen page. It draws what
 * QuickLook gathers, and AlphaSettings chooses what that is.
 */
object AtAGlance {

    @JvmField val SHOW = LauncherPrefs.backedUpItem("pref_at_a_glance", true)

    @JvmStatic
    fun isEnabled(context: Context): Boolean =
        try {
            LauncherPrefs.get(context).get(SHOW)
        } catch (e: IllegalStateException) {
            // Credential-encrypted storage is still locked.
            false
        }

    /** The header for the model to place, or nothing when it is off. */
    @JvmStatic
    fun modelItems(context: Context, idp: InvariantDeviceProfile): Set<ItemInfo> =
        if (isEnabled(context) && idp.numRows > 1) setOf(AtAGlanceItem(idp.numColumns))
        else emptySet()

    /**
     * Moves the items in the first page's top row to free cells below it, or to a new page when
     * that one is full, so that the header does not make the loader drop them as overlapping.
     */
    @JvmStatic
    @WorkerThread
    fun makeRoom(context: Context, idp: InvariantDeviceProfile, db: ModelDbController) {
        if (modelItems(context, idp).isEmpty()) return
        val columns = idp.numColumns
        val rows = idp.numRows
        val items = desktopItems(db)
        val blocking = items.filter { it.screen == FIRST_SCREEN_ID && it.y == 0 }
        if (blocking.isEmpty()) return

        val firstPage =
            GridOccupancy(columns, rows).apply {
                items
                    .filter { it.screen == FIRST_SCREEN_ID && it.y > 0 }
                    .forEach { markCells(it.x, it.y, it.spanX, it.spanY, true) }
                markCells(0, 0, columns, 1, true)
            }
        val newScreen = items.maxOf { it.screen } + 1
        val newPage = GridOccupancy(columns, rows)
        val cell = IntArray(2)
        db.newTransaction().use { transaction ->
            for (item in blocking.sortedBy { it.x }) {
                val screen =
                    when {
                        firstPage.findVacantCell(cell, item.spanX, item.spanY) -> {
                            firstPage.markCells(cell[0], cell[1], item.spanX, item.spanY, true)
                            FIRST_SCREEN_ID
                        }
                        newPage.findVacantCell(cell, item.spanX, item.spanY) -> {
                            newPage.markCells(cell[0], cell[1], item.spanX, item.spanY, true)
                            newScreen
                        }
                        // Larger than a page: the loader drops it whatever we do.
                        else -> continue
                    }
                db.update(
                    ContentValues().apply {
                        put(Favorites.SCREEN, screen)
                        put(Favorites.CELLX, cell[0])
                        put(Favorites.CELLY, cell[1])
                    },
                    "${Favorites._ID} = ?",
                    arrayOf(item.id.toString()),
                )
            }
            transaction.commit()
        }
    }

    private class Cell(
        val id: Int,
        val screen: Int,
        val x: Int,
        val y: Int,
        val spanX: Int,
        val spanY: Int,
    )

    private fun desktopItems(db: ModelDbController): List<Cell> =
        db.query(
                arrayOf(
                    Favorites._ID,
                    Favorites.SCREEN,
                    Favorites.CELLX,
                    Favorites.CELLY,
                    Favorites.SPANX,
                    Favorites.SPANY,
                ),
                "${Favorites.CONTAINER} = ?",
                arrayOf(Favorites.CONTAINER_DESKTOP.toString()),
                null,
            )
            .use { c ->
                buildList {
                    while (c.moveToNext()) {
                        add(
                            Cell(
                                id = c.getInt(0),
                                screen = c.getInt(1),
                                x = c.getInt(2),
                                y = c.getInt(3),
                                spanX = c.getInt(4).coerceAtLeast(1),
                                spanY = c.getInt(5).coerceAtLeast(1),
                            )
                        )
                    }
                }
            }
}

/** The header as a workspace item: the whole top row of the first page, never moved. */
private class AtAGlanceItem(columns: Int) : ItemInfo(), ItemViewProvider {

    init {
        itemType = Favorites.ITEM_TYPE_CUSTOM_VIEW
        container = Favorites.CONTAINER_DESKTOP
        screenId = FIRST_SCREEN_ID
        cellX = 0
        cellY = 0
        spanX = columns
        spanY = 1
        minSpanX = columns
        minSpanY = 1
    }

    override fun makeShallowCopy(): ItemInfo = AtAGlanceItem(spanX)

    override fun inflateView(ctx: ActivityContext, parent: ViewGroup): View =
        AtAGlanceView(ctx.asContext()).apply {
            tag = this@AtAGlanceItem
            // Workspace leaves this id without the drag listener, as for the search bar it
            // stood for.
            id = R.id.search_container_workspace
            layoutParams =
                CellLayoutLayoutParams(cellX, cellY, spanX, spanY).apply { canReorder = false }
        }
}
