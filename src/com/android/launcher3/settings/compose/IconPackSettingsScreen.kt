/*
 * SPDX-FileCopyrightText: 2026 AlphaDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.launcher3.settings.compose

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Process
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.android.launcher3.LauncherFiles
import com.android.launcher3.R
import com.android.launcher3.customization.IconDatabase
import com.android.launcher3.graphics.ThemeManager
import com.android.launcher3.icons.PackIconWrapper
import com.android.launcher3.icons.clock.CustomClock
import com.android.launcher3.icons.pack.IconPackManager
import com.android.launcher3.util.ComponentKey
import com.android.settingslib.spa.framework.compose.rememberDrawablePainter
import com.android.settingslib.spa.widget.preference.ListPreferenceModel
import com.android.settingslib.spa.widget.preference.ListPreferenceOption
import com.android.settingslib.spa.widget.preference.Preference
import com.android.settingslib.spa.widget.preference.PreferenceModel
import com.android.settingslib.spa.widget.preference.RadioPreferences
import com.android.settingslib.spa.widget.scaffold.RegularScaffold
import com.android.settingslib.spa.widget.ui.Category
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class IconPackChoice(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val launchIntent: Intent?,
)

private data class PreviewAppIcon(
    val label: String,
    val drawable: Drawable,
)

@Composable
internal fun IconPackSettingsScreen() {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences(LauncherFiles.SHARED_PREFERENCES_KEY, Context.MODE_PRIVATE)
    }

    val selectedPack = rememberStringPref(
        prefs,
        IconDatabase.KEY_ICON_PACK,
        IconDatabase.VALUE_DEFAULT,
    )
    val reshapePackIcons = rememberBooleanPref(
        prefs,
        ThemeManager.PREF_RESHAPE_PACK_ICONS.sharedPrefKey,
        false,
    )

    var refreshTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var packs by remember { mutableStateOf<List<IconPackChoice>>(emptyList()) }
    LaunchedEffect(context, refreshTick) {
        packs = withContext(Dispatchers.IO) { loadInstalledIconPacks(context) }
    }

    var previewIcons by remember { mutableStateOf<List<PreviewAppIcon>>(emptyList()) }
    LaunchedEffect(context, selectedPack.value, reshapePackIcons.value, refreshTick) {
        previewIcons = withContext(Dispatchers.IO) {
            loadPreviewIcons(context, selectedPack.value, reshapePackIcons.value)
        }
    }

    val selectedIndex = remember(packs, selectedPack.value) {
        mutableIntStateOf(
            packs.indexOfFirst { it.packageName == selectedPack.value }.coerceAtLeast(0)
        )
    }
    val activePack = packs.getOrNull(selectedIndex.intValue)

    RegularScaffold(title = stringResource(R.string.icon_pack_title)) {
        if (previewIcons.isNotEmpty()) {
            Category {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 20.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    previewIcons.forEach { item ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f),
                        ) {
                            Image(
                                painter = rememberDrawablePainter(item.drawable),
                                contentDescription = item.label,
                                modifier = Modifier.size(48.dp),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        if (selectedPack.value != IconDatabase.VALUE_DEFAULT) {
            Category {
                val reshapeSummary = stringResource(R.string.icon_shape_reshape_pack_summary)
                LauncherSwitchItem(
                    title = stringResource(R.string.icon_shape_reshape_pack_title),
                    summary = { reshapeSummary },
                    checked = { reshapePackIcons.value },
                    onCheckedChange = { reshapePackIcons.set(it) },
                )

                val launchIntent = activePack?.launchIntent
                if (launchIntent != null) {
                    Preference(
                        model = object : PreferenceModel {
                            override val title = stringResource(R.string.icon_pack_open_app_title)
                            override val summary = { activePack.label }
                            override val onClick = {
                                context.startActivity(
                                    Intent(launchIntent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                    )
                }
            }
        }

        if (packs.isNotEmpty()) {
            val installedTitle = stringResource(R.string.icon_pack_installed_title)
            val options = remember(packs) {
                packs.mapIndexed { index, pack ->
                    ListPreferenceOption(
                        id = index,
                        text = pack.label,
                        icon = pack.icon?.let { drawable ->
                            {
                                Image(
                                    painter = rememberDrawablePainter(drawable),
                                    contentDescription = null,
                                    modifier = Modifier.size(32.dp),
                                )
                            }
                        },
                    )
                }
            }
            RadioPreferences(
                model = object : ListPreferenceModel {
                    override val title = installedTitle
                    override val options = options
                    override val selectedId = selectedIndex
                    override val onIdSelected: (Int) -> Unit = { id ->
                        val chosen = packs.getOrNull(id)
                        if (chosen != null && chosen.packageName != selectedPack.value) {
                            selectedIndex.intValue = id
                            IconDatabase.setGlobal(context, chosen.packageName)
                        }
                    }
                }
            )
        }
    }
}

private fun loadInstalledIconPacks(context: Context): List<IconPackChoice> {
    val pm = context.packageManager
    val manager = IconPackManager.get(context)
    manager.reloadProviders()

    val result = mutableListOf(
        IconPackChoice(
            packageName = IconDatabase.VALUE_DEFAULT,
            label = context.getString(R.string.icon_pack_default_label),
            icon = context.getDrawable(R.mipmap.ic_launcher),
            launchIntent = null,
        )
    )

    val installed = manager.providerNames.entries
        .sortedBy { it.value.toString().lowercase() }
        .map { (pkg, title) ->
            val icon = try {
                pm.getApplicationIcon(pkg)
            } catch (_: Exception) {
                null
            }
            val launchIntent = pm.getLaunchIntentForPackage(pkg)
            IconPackChoice(
                packageName = pkg,
                label = title.toString(),
                icon = icon,
                launchIntent = launchIntent,
            )
        }
    result.addAll(installed)
    return result
}

private fun loadPreviewIcons(
    context: Context,
    packPackage: String,
    reshape: Boolean,
): List<PreviewAppIcon> {
    val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return emptyList()
    val user = Process.myUserHandle()
    val activities = launcherApps.getActivityList(null, user)
    if (activities.isEmpty()) return emptyList()

    // Prefer familiar stock categories so previews stay recognizable across devices.
    val preferredIntents = listOf(
        Intent(Intent.ACTION_DIAL),
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING),
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER),
        Intent(android.provider.Settings.ACTION_SETTINGS),
    )
    val pm = context.packageManager
    val preferredPackages = preferredIntents
        .mapNotNull { pm.resolveActivity(it, 0)?.activityInfo?.packageName }
        .distinct()

    val chosen = linkedMapOf<ComponentName, android.content.pm.LauncherActivityInfo>()
    for (pkg in preferredPackages) {
        val match = activities.firstOrNull { it.componentName.packageName == pkg }
        if (match != null) {
            chosen[match.componentName] = match
        }
        if (chosen.size == 4) break
    }
    if (chosen.size < 4) {
        for (info in activities) {
            if (chosen.size == 4) break
            chosen.putIfAbsent(info.componentName, info)
        }
    }

    val dpi = context.resources.displayMetrics.densityDpi
    val manager = IconPackManager.get(context)
    return chosen.values.map { info ->
        val fallback = { info.getIcon(dpi) }
        val resolved: Drawable = if (packPackage == IconDatabase.VALUE_DEFAULT) {
            fallback()
        } else {
            val key = ComponentKey(info.componentName, user)
            val resolver = manager.resolveForPack(packPackage, key)
            val raw = resolver?.getIcon(dpi, fallback)?.let { d ->
                if (resolver.isClock()) CustomClock.getClock(context, d, resolver.clockData())
                else d
            } ?: fallback()
            if (reshape && raw !is AdaptiveIconDrawable) PackIconWrapper.wrap(raw) else raw
        }
        PreviewAppIcon(
            label = info.label.toString(),
            drawable = resolved,
        )
    }
}
