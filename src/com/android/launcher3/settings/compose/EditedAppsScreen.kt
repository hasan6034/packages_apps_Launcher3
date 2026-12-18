/*
 * SPDX-FileCopyrightText: 2026 AlphaDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.launcher3.settings.compose

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.android.launcher3.LauncherAppState
import com.android.launcher3.R
import com.android.launcher3.customization.IconDatabase
import com.android.launcher3.util.AppReloader
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.util.CustomAppNameStore
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import com.android.settingslib.spa.widget.preference.TwoTargetButtonPreference
import com.android.settingslib.spa.widget.scaffold.RegularScaffold
import com.android.settingslib.spa.widget.ui.Category
import com.android.settingslib.spa.widget.ui.Footer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val ICON_SIZE_PX = 96

/** An app whose icon or name was changed from its long-press menu. */
private class EditedApp(
    val key: ComponentKey,
    val label: String,
    val icon: ImageBitmap?,
    /** The icon's source for the summary: a pack's name, or null when the icon is unchanged. */
    val iconSource: String?,
    val customName: String?,
)

/** How many apps have a changed icon or name, read again each time the page resumes. */
@Composable
internal fun rememberEditedAppCount(): Int {
    val context = LocalContext.current
    fun count() =
        (IconDatabase.getComponentOverrides(context).keys +
                CustomAppNameStore.allCustomNames(context).keys)
            .size
    var count by remember { mutableIntStateOf(count()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) count = count()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return count
}

@Composable
internal fun editedAppsSummary(count: Int): String =
    if (count == 0) stringResource(R.string.edited_apps_none)
    else pluralStringResource(R.plurals.edited_apps_count, count, count)

/** Every app with a changed icon or name, each with Reset; tapping one picks its icon again. */
@Composable
internal fun EditedAppsScreen() {
    val context = LocalContext.current
    var generation by remember { mutableIntStateOf(0) }
    var apps by remember { mutableStateOf<List<EditedApp>?>(null) }
    LaunchedEffect(generation) {
        apps = withContext(Dispatchers.IO) { loadEditedApps(context) }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) generation++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    RegularScaffold(title = stringResource(R.string.edited_apps_title)) {
        val list = apps ?: return@RegularScaffold
        if (list.isEmpty()) {
            Footer(stringResource(R.string.edited_apps_empty))
        } else {
            Category {
                val reset = stringResource(R.string.rename_app_reset)
                for (app in list) {
                    val iconFrom = app.iconSource?.let {
                        stringResource(R.string.edited_apps_icon_from, it)
                    }
                    val named = app.customName?.let {
                        stringResource(R.string.edited_apps_named, it)
                    }
                    TwoTargetButtonPreference(
                        title = app.label,
                        summary = { listOfNotNull(iconFrom, named).joinToString(" · ") },
                        icon = app.icon?.let { bitmap ->
                            { Image(bitmap, contentDescription = null, Modifier.size(32.dp)) }
                        },
                        onClick = {
                            context.startActivity(
                                CustomIconPickerActivity.createIntent(context, app.key, app.label)
                            )
                        },
                        buttonIcon = Icons.Outlined.Restore,
                        buttonIconDescription = reset,
                        onButtonClick = {
                            resetEditedApp(context, app)
                            generation++
                        },
                    )
                }
            }
        }
        Footer(stringResource(R.string.edited_apps_hint))
    }
}

private fun loadEditedApps(context: Context): List<EditedApp> {
    val icons = IconDatabase.getComponentOverrides(context)
    val names = CustomAppNameStore.allCustomNames(context)
    val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return emptyList()
    return (icons.keys + names.keys)
        .mapNotNull { key ->
            val info =
                launcherApps.resolveActivity(
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setComponent(key.componentName),
                    key.user,
                ) ?: return@mapNotNull null
            EditedApp(
                key = key,
                label = info.label.toString(),
                icon =
                    runCatching {
                            info.getBadgedIcon(0)
                                .toBitmap(ICON_SIZE_PX, ICON_SIZE_PX)
                                .asImageBitmap()
                        }
                        .getOrNull(),
                iconSource = icons[key]?.let { packLabel(context, IconDatabase.packOf(it)) },
                customName = names[key],
            )
        }
        .sortedBy { it.label.lowercase() }
}

private fun packLabel(context: Context, pack: String): String {
    if (pack == IconDatabase.VALUE_DEFAULT) {
        return context.getString(R.string.icon_pack_default_label)
    }
    val pm = context.packageManager
    return try {
        pm.getApplicationLabel(pm.getApplicationInfo(pack, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        pack
    }
}

private fun resetEditedApp(context: Context, app: EditedApp) {
    val appContext = context.applicationContext
    if (app.iconSource != null) {
        IconDatabase.resetForComponent(appContext, app.key)
        AppReloader.get(appContext).reload(app.key)
    }
    if (app.customName != null) {
        CustomAppNameStore.removeCustomName(appContext, app.key.componentName, app.key.user)
        MODEL_EXECUTOR.execute {
            LauncherAppState.getInstance(appContext)
                .model
                .onCustomAppNameChanged(app.key.componentName, app.key.user)
        }
    }
}
