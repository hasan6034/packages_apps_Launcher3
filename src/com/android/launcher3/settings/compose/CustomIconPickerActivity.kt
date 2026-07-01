/*
 * SPDX-FileCopyrightText: 2026 AlphaDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.launcher3.settings.compose

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import android.util.LruCache
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.android.launcher3.R
import com.android.launcher3.customization.IconDatabase
import com.android.launcher3.icons.pack.IconPack
import com.android.launcher3.icons.pack.IconPackManager
import com.android.launcher3.util.AppReloader
import com.android.launcher3.util.ComponentKey
import com.android.settingslib.spa.framework.compose.LocalNavController
import com.android.settingslib.spa.framework.compose.NavControllerWrapper
import com.android.settingslib.spa.framework.compose.rememberDrawablePainter
import com.android.settingslib.spa.framework.theme.LocalPageBackdrop
import com.android.settingslib.spa.framework.theme.SettingsTheme
import com.android.settingslib.spa.widget.scaffold.SettingsScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Pure-Compose SPA screen for picking a custom icon for a single app from any installed icon pack.
 */
class CustomIconPickerActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val component = intent.getParcelableExtra(EXTRA_COMPONENT, ComponentName::class.java)
        if (component == null) {
            finish()
            return
        }
        val user = intent.getParcelableExtra(EXTRA_USER, UserHandle::class.java)
            ?: Process.myUserHandle()
        val appTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val key = ComponentKey(component, user)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        val pageBackdrop = attachLauncherStylePage()

        setContent {
            val navWrapper = remember {
                object : NavControllerWrapper {
                    override fun navigate(route: String, popUpCurrent: Boolean) {}
                    override fun navigateBack() {
                        finish()
                    }
                }
            }
            CompositionLocalProvider(
                LocalPageBackdrop provides pageBackdrop,
                LocalNavController provides navWrapper,
            ) {
                SettingsTheme {
                    CustomIconPickerScreen(
                        componentKey = key,
                        appTitle = appTitle,
                        onSelectIcon = { packPackage, drawableName ->
                            IconDatabase.setExplicitIconForComponent(
                                this,
                                key,
                                packPackage,
                                drawableName,
                            )
                            AppReloader.get(this).reload(key)
                            finish()
                        },
                        onReset = {
                            IconDatabase.resetForComponent(this, key)
                            AppReloader.get(this).reload(key)
                            finish()
                        },
                    )
                }
            }
        }
    }

    companion object {
        private const val EXTRA_COMPONENT = "extra_component"
        private const val EXTRA_USER = "extra_user"
        private const val EXTRA_TITLE = "extra_title"

        @JvmStatic
        fun createIntent(context: Context, key: ComponentKey, appTitle: CharSequence?): Intent =
            Intent(context, CustomIconPickerActivity::class.java)
                .putExtra(EXTRA_COMPONENT, key.componentName)
                .putExtra(EXTRA_USER, key.user)
                .putExtra(EXTRA_TITLE, appTitle?.toString().orEmpty())
    }
}

private data class PackTab(
    val packageName: String,
    val label: String,
)

@Composable
private fun CustomIconPickerScreen(
    componentKey: ComponentKey,
    appTitle: String,
    onSelectIcon: (packPackage: String, drawableName: String) -> Unit,
    onReset: () -> Unit,
) {
    val context = LocalContext.current
    val hasOverride = remember(context, componentKey) {
        IconDatabase.hasComponentOverride(context, componentKey)
    }

    var packs by remember { mutableStateOf<List<PackTab>>(emptyList()) }
    var selectedPack by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf<List<IconPack.IconEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(context, componentKey) {
        val loaded = withContext(Dispatchers.IO) {
            val manager = IconPackManager.get(context)
            manager.reloadProviders()
            manager.providerNames.entries
                .sortedBy { it.value.toString().lowercase() }
                .map { PackTab(it.key, it.value.toString()) }
        }
        packs = loaded
        val currentPack = IconDatabase.getByComponent(context, componentKey)
        selectedPack = loaded.firstOrNull { it.packageName == currentPack }?.packageName
            ?: loaded.firstOrNull()?.packageName.orEmpty()
        if (selectedPack.isEmpty()) {
            isLoading = false
        }
    }

    val packResources = remember(context, selectedPack) {
        if (selectedPack.isEmpty()) null
        else try {
            context.packageManager.getResourcesForApplication(selectedPack)
        } catch (_: Exception) {
            null
        }
    }
    val drawableCache = remember(selectedPack) { LruCache<Int, Drawable>(160) }

    LaunchedEffect(context, selectedPack) {
        if (selectedPack.isEmpty()) {
            entries = emptyList()
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        entries = withContext(Dispatchers.IO) {
            IconPackManager.get(context).getAllIconEntries(selectedPack)
        }
        isLoading = false
    }

    val filteredEntries = remember(entries, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            entries
        } else {
            val underscored = q.replace(' ', '_')
            entries.filter {
                val name = it.drawableName.lowercase()
                name.contains(q) || name.contains(underscored)
            }
        }
    }

    val title = appTitle.ifEmpty { stringResource(R.string.app_info_custom_icon_title) }
    SettingsScaffold(
        title = title,
        actions = {
            if (hasOverride) {
                TextButton(onClick = onReset) {
                    Text(stringResource(R.string.rename_app_reset))
                }
            }
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                placeholder = { Text(stringResource(R.string.icon_picker_search_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Clear, contentDescription = null)
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
            )

            if (packs.size > 1) {
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(packs, key = { it.packageName }) { pack ->
                        FilterChip(
                            selected = pack.packageName == selectedPack,
                            onClick = { selectedPack = pack.packageName },
                            label = { Text(pack.label) },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            when {
                isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                filteredEntries.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.icon_picker_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 68.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(
                            items = filteredEntries,
                            key = { "${selectedPack}_${it.resId}_${it.drawableName}" },
                        ) { entry ->
                            IconPickerCell(
                                packResources = packResources,
                                entry = entry,
                                cache = drawableCache,
                                onClick = { onSelectIcon(selectedPack, entry.drawableName) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IconPickerCell(
    packResources: Resources?,
    entry: IconPack.IconEntry,
    cache: LruCache<Int, Drawable>,
    onClick: () -> Unit,
) {
    val drawable by produceState<Drawable?>(
        initialValue = cache.get(entry.resId),
        key1 = packResources,
        key2 = entry.resId,
    ) {
        if (value != null || packResources == null) return@produceState
        val loaded = withContext(Dispatchers.IO) {
            try {
                packResources.getDrawable(entry.resId, null)
            } catch (_: Exception) {
                null
            }
        }
        if (loaded != null) {
            cache.put(entry.resId, loaded)
        }
        value = loaded
    }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        contentAlignment = Alignment.Center,
    ) {
        val d = drawable
        if (d != null) {
            Image(
                painter = rememberDrawablePainter(d),
                contentDescription = entry.drawableName,
                modifier = Modifier.size(48.dp),
            )
        }
    }
}
