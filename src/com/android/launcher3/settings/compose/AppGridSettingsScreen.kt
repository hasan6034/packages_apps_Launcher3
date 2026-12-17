/*
 * SPDX-FileCopyrightText: 2026 AlphaDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.launcher3.settings.compose

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.launcher3.BuildConfig
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.R
import com.android.launcher3.deviceprofile.parser.GridOption
import com.android.launcher3.graphics.GridCustomizationsProxy
import com.android.settingslib.spa.widget.preference.ListPreferenceModel
import com.android.settingslib.spa.widget.preference.ListPreferenceOption
import com.android.settingslib.spa.widget.preference.RadioPreferences
import com.android.settingslib.spa.widget.scaffold.RegularScaffold
import com.android.settingslib.spa.widget.ui.Category

internal data class GridChoice(
    val name: String,
    val title: String,
    val numColumns: Int,
    val numRows: Int,
    val isCurrent: Boolean,
)

internal fun loadGridChoices(context: Context): List<GridChoice> {
    val idp = InvariantDeviceProfile.INSTANCE.get(context)
    val options = idp.parseAllGridOptions(context)
    if (options.isEmpty()) return emptyList()

    val savedName = LauncherPrefs.get(context).get(LauncherPrefs.GRID_NAME)
    val hasExactName = savedName != null && options.any { it.name == savedName }
    return options
        .sortedByDescending { it.numColumns }
        .map { option ->
            val isCurrent = if (hasExactName) {
                option.name == savedName
            } else {
                idp.numColumns == option.numColumns && idp.numRows == option.numRows
            }
            GridChoice(
                name = option.name,
                title = formatGridTitle(context, option),
                numColumns = option.numColumns,
                numRows = option.numRows,
                isCurrent = isCurrent,
            )
        }
}

private fun formatGridTitle(context: Context, option: GridOption): String {
    val custom = option.gridTitle
    if (!custom.isNullOrBlank()) return custom
    return context.getString(R.string.app_grid_size_pattern, option.numColumns, option.numRows)
}

@Composable
internal fun rememberGridChoices(context: Context): List<GridChoice> {
    var choices by remember(context) { mutableStateOf(loadGridChoices(context)) }
    DisposableEffect(context) {
        val idp = InvariantDeviceProfile.INSTANCE.get(context)
        val listener = InvariantDeviceProfile.OnIDPChangeListener {
            choices = loadGridChoices(context)
        }
        idp.addOnChangeListener(listener)
        choices = loadGridChoices(context)
        onDispose { idp.removeOnChangeListener(listener) }
    }
    return choices
}

private fun applyGridChoice(context: Context, gridName: String) {
    val idp = InvariantDeviceProfile.INSTANCE.get(context)
    idp.setCurrentGrid(gridName)
    val uri = Uri.Builder()
        .scheme(ContentResolver.SCHEME_CONTENT)
        .authority("${BuildConfig.APPLICATION_ID}.grid_control")
        .path(GridCustomizationsProxy.KEY_DEFAULT_GRID)
        .build()
    context.contentResolver.notifyChange(uri, null)
}

@Composable
internal fun AppGridSettingsScreen() {
    val context = LocalContext.current
    val choices = rememberGridChoices(context)

    val selectedIndex = remember(choices) {
        mutableIntStateOf(choices.indexOfFirst { it.isCurrent }.coerceAtLeast(0))
    }
    val active = choices.getOrNull(selectedIndex.intValue)

    RegularScaffold(title = stringResource(R.string.app_grid_title)) {
        if (active != null) {
            Category {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GridLayoutPreview(
                        cols = active.numColumns,
                        rows = active.numRows,
                        modifier = Modifier.size(width = 112.dp, height = 186.dp),
                    )
                    Text(
                        text = active.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        if (choices.isNotEmpty()) {
            val sectionTitle = stringResource(R.string.app_grid_options_title)
            val options = remember(choices) {
                choices.mapIndexed { index, choice ->
                    ListPreferenceOption(
                        id = index,
                        text = choice.title,
                        icon = {
                            GridThumbnailGlyph(
                                cols = choice.numColumns,
                                rows = choice.numRows,
                                modifier = Modifier.size(28.dp),
                            )
                        },
                    )
                }
            }
            RadioPreferences(
                model = object : ListPreferenceModel {
                    override val title = sectionTitle
                    override val options = options
                    override val selectedId = selectedIndex
                    override val onIdSelected: (Int) -> Unit = { id ->
                        val chosen = choices.getOrNull(id)
                        if (chosen != null && !chosen.isCurrent) {
                            selectedIndex.intValue = id
                            applyGridChoice(context, chosen.name)
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun GridLayoutPreview(
    cols: Int,
    rows: Int,
    modifier: Modifier = Modifier,
) {
    val frameColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
    val surfaceColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    val cellColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.78f)
    val dockColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val strokePx = 1.5.dp.toPx()
            val outerRadius = 18.dp.toPx()
            drawRoundRect(
                color = surfaceColor,
                topLeft = Offset(strokePx / 2f, strokePx / 2f),
                size = Size(size.width - strokePx, size.height - strokePx),
                cornerRadius = CornerRadius(outerRadius, outerRadius),
            )
            drawRoundRect(
                color = frameColor,
                topLeft = Offset(strokePx / 2f, strokePx / 2f),
                size = Size(size.width - strokePx, size.height - strokePx),
                cornerRadius = CornerRadius(outerRadius, outerRadius),
                style = Stroke(width = strokePx),
            )

            val padX = size.width * 0.12f
            val padTop = size.height * 0.10f
            val padBottom = size.height * 0.08f
            val dockHeight = size.height * 0.11f
            val dockGap = size.height * 0.05f

            val gridWidth = size.width - padX * 2f
            val gridHeight = size.height - padTop - padBottom - dockHeight - dockGap
            val safeCols = cols.coerceAtLeast(1)
            val safeRows = rows.coerceAtLeast(1)

            val cellGapX = gridWidth * 0.08f / safeCols.coerceAtLeast(2)
            val cellGapY = gridHeight * 0.08f / safeRows.coerceAtLeast(2)
            val maxCellW = (gridWidth - cellGapX * (safeCols - 1)) / safeCols
            val maxCellH = (gridHeight - cellGapY * (safeRows - 1)) / safeRows
            val iconSize = minOf(maxCellW, maxCellH) * 0.78f

            val stepX = gridWidth / safeCols
            val stepY = gridHeight / safeRows
            val iconCorner = iconSize * 0.30f

            for (r in 0 until safeRows) {
                for (c in 0 until safeCols) {
                    val cx = padX + stepX * (c + 0.5f)
                    val cy = padTop + stepY * (r + 0.5f)
                    drawRoundRect(
                        color = cellColor,
                        topLeft = Offset(cx - iconSize / 2f, cy - iconSize / 2f),
                        size = Size(iconSize, iconSize),
                        cornerRadius = CornerRadius(iconCorner, iconCorner),
                    )
                }
            }

            // Dock strip at bottom of the home screen preview.
            val dockY = size.height - padBottom - dockHeight
            drawRoundRect(
                color = dockColor,
                topLeft = Offset(padX, dockY),
                size = Size(gridWidth, dockHeight),
                cornerRadius = CornerRadius(dockHeight / 2f, dockHeight / 2f),
            )
        }
    }
}

@Composable
private fun GridThumbnailGlyph(
    cols: Int,
    rows: Int,
    modifier: Modifier = Modifier,
) {
    val dotColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier = modifier) {
        val displayCols = cols.coerceIn(2, 6)
        val displayRows = rows.coerceIn(2, 6)
        val pad = size.minDimension * 0.10f
        val availW = size.width - pad * 2f
        val availH = size.height - pad * 2f
        val stepX = availW / displayCols
        val stepY = availH / displayRows
        val cell = minOf(stepX, stepY) * 0.62f
        val corner = cell * 0.30f
        for (r in 0 until displayRows) {
            for (c in 0 until displayCols) {
                val cx = pad + stepX * (c + 0.5f)
                val cy = pad + stepY * (r + 0.5f)
                drawRoundRect(
                    color = dotColor,
                    topLeft = Offset(cx - cell / 2f, cy - cell / 2f),
                    size = Size(cell, cell),
                    cornerRadius = CornerRadius(corner, corner),
                )
            }
        }
    }
}
