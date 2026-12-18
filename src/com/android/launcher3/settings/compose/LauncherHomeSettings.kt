/*
 * SPDX-FileCopyrightText: 2026 AlphaDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.launcher3.settings.compose

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.LauncherApps
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.ScreenLockPortrait
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.android.launcher3.R
import com.android.launcher3.lineage.LineageUtils
import com.android.launcher3.lineage.trust.TrustAppsActivity
import com.android.launcher3.notification.NotificationListener
import com.android.launcher3.settings.SettingsActivity
import com.android.launcher3.util.SettingsCache
import com.android.launcher3.util.SettingsCache.NOTIFICATION_BADGING_URI
import com.android.settingslib.spa.framework.compose.LocalNavController
import com.android.settingslib.spa.framework.compose.localNavController
import com.android.settingslib.spa.framework.theme.LocalPageBackdrop
import com.android.settingslib.spa.framework.theme.SettingsTheme
import com.android.settingslib.spa.widget.preference.Preference
import com.android.settingslib.spa.widget.preference.PreferenceModel
import com.android.settingslib.spa.widget.preference.SwitchPreference
import com.android.settingslib.spa.widget.preference.SwitchPreferenceModel
import com.android.settingslib.spa.widget.scaffold.RegularScaffold
import com.android.settingslib.spa.widget.ui.Category
import com.android.settingslib.spa.widget.ui.createSettingsIcon

private const val ROUTE_HOME = "home"
private const val ROUTE_HOME_SCREEN = "home_screen"
private const val ROUTE_APP_DRAWER = "app_drawer"
private const val ROUTE_ICONS = "icons"
private const val ROUTE_GENERAL = "general"
internal const val ROUTE_ICON_PACK = "icon_pack"
internal const val ROUTE_APP_GRID = "app_grid"
internal const val ROUTE_EDITED_APPS = "edited_apps"
private const val ACTION_ALPHA_VISUALS = "com.alpha.visuals.action.VISUALS"
private const val EXTRA_VISUALS_SECTION = "section"
private const val SECTION_LOCKSCREEN = "lockscreen"
private const val SUMMARY_SEPARATOR = " · "
private const val NOTIFICATION_ENABLED_LISTENERS = "enabled_notification_listeners"
private const val EXTRA_SHOW_FRAGMENT_ARGS = ":settings:show_fragment_args"

object LauncherHomeSettingsHost {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        val pageBackdrop = activity.attachLauncherStylePage()
        activity.setContent {
            val navController = rememberNavController()
            val homePreview = remember { HomePreview(activity.applicationContext) }
            CompositionLocalProvider(
                LocalPageBackdrop provides pageBackdrop,
                navController.localNavController(),
            ) {
                SettingsTheme {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_HOME,
                    ) {
                        composable(ROUTE_HOME) {
                            LauncherHomeSettingsScreen(activity, homePreview)
                        }
                        composable(ROUTE_HOME_SCREEN) { HomeScreenSettingsPage() }
                        composable(ROUTE_APP_DRAWER) { AppDrawerSettingsPage() }
                        composable(ROUTE_ICONS) { IconsSettingsPage() }
                        composable(ROUTE_GENERAL) { GeneralSettingsPage() }
                        composable(ROUTE_EDITED_APPS) { EditedAppsScreen() }
                        composable(ROUTE_ICON_PACK) {
                            IconPackSettingsScreen()
                        }
                        composable(ROUTE_APP_GRID) {
                            AppGridSettingsScreen()
                        }
                    }
                }
            }
        }
    }
}

/**
 * The top level: the Home preview, one row per page with a summary of what it has set, then the
 * rows that open the wallpaper picker and Alpha Visuals' lock screen section.
 */
@Composable
private fun LauncherHomeSettingsScreen(activity: ComponentActivity, homePreview: HomePreview) {
    val context = LocalContext.current
    val navController = LocalNavController.current
    val state = rememberHomeSettingsState()

    val locked = stringResource(R.string.home_settings_summary_locked)
    val glance = stringResource(R.string.at_a_glance_title)
    val searchBar = stringResource(R.string.home_settings_summary_search_bar)
    val googleApp = stringResource(R.string.home_settings_summary_google_app)
    val labels = stringResource(R.string.home_settings_summary_labels)
    val twoLineLabels = stringResource(R.string.home_settings_summary_two_line_labels)
    val themed = stringResource(R.string.home_settings_summary_themed)
    val swipeSearch = stringResource(R.string.home_settings_summary_swipe_search)
    val homeSummary = {
        listOfNotNull(
                state.activeGridLabel.ifEmpty { null },
                locked.takeIf { state.workspaceLock.value },
                glance.takeIf { state.atAGlance.value },
                searchBar.takeIf { state.hasSearchApp && state.showHotseatQsb.value },
                googleApp.takeIf { state.hasSearchApp && state.enableMinusOne.value },
            )
            .joinToString(SUMMARY_SEPARATOR)
    }
    val drawerSummary = {
        listOfNotNull(
                (if (state.drawerTwoLineLabels.value) twoLineLabels else labels)
                    .takeIf { state.drawerShowLabels.value },
                themed.takeIf { state.allAppsThemedIcons.value },
                swipeSearch.takeIf { state.drawerOpenKeyboard.value },
            )
            .joinToString(SUMMARY_SEPARATOR)
    }
    val iconsSummary = {
        listOfNotNull(state.iconPackLabel, themed.takeIf { state.homeThemedIcons.value })
            .joinToString(SUMMARY_SEPARATOR)
    }
    val visualsIntent = remember(context) {
        Intent(ACTION_ALPHA_VISUALS)
            .putExtra(EXTRA_VISUALS_SECTION, SECTION_LOCKSCREEN)
            .takeIf { it.resolveActivity(context.packageManager) != null }
    }

    RegularScaffold(title = stringResource(R.string.settings_button_text)) {
        HomePreviewCard(homePreview)
        Category {
            PageRow(
                Icons.Outlined.Home,
                stringResource(R.string.home_settings_category_home),
                homeSummary,
            ) {
                navController.navigate(ROUTE_HOME_SCREEN)
            }
            PageRow(
                Icons.Outlined.Apps,
                stringResource(R.string.home_settings_category_drawer),
                drawerSummary,
            ) {
                navController.navigate(ROUTE_APP_DRAWER)
            }
            PageRow(
                Icons.Outlined.Category,
                stringResource(R.string.home_settings_category_icons),
                iconsSummary,
            ) {
                navController.navigate(ROUTE_ICONS)
            }
            val appLockSummary = stringResource(R.string.home_settings_app_lock_summary)
            val trustTitle = stringResource(R.string.trust_apps_manager_name)
            PageRow(
                Icons.Outlined.Lock,
                stringResource(R.string.home_settings_app_lock_title),
                { appLockSummary },
            ) {
                LineageUtils.showLockScreen(activity, trustTitle) {
                    activity.startActivity(Intent(activity, TrustAppsActivity::class.java))
                }
            }
            val suggestions = stringResource(R.string.pref_suggestions_title)
            val rotation = stringResource(R.string.home_settings_summary_rotation)
            PageRow(
                Icons.Outlined.Tune,
                stringResource(R.string.home_settings_page_general),
                {
                    listOfNotNull(
                            suggestions.takeIf { state.hasSuggestionsApp },
                            rotation.takeIf {
                                state.canAllowRotation && state.allowRotation.value
                            },
                        )
                        .joinToString(SUMMARY_SEPARATOR)
                },
            ) {
                navController.navigate(ROUTE_GENERAL)
            }
        }

        Category {
            val wallpaperSummary = stringResource(R.string.home_settings_wallpaper_summary)
            PageRow(
                Icons.Outlined.Wallpaper,
                stringResource(R.string.styles_wallpaper_button_text),
                { wallpaperSummary },
            ) {
                val intent = Intent(Intent.ACTION_SET_WALLPAPER)
                val picker = context.getString(R.string.wallpaper_picker_package)
                if (picker.isNotEmpty()) intent.setPackage(picker)
                context.startActivity(intent)
            }
            if (visualsIntent != null) {
                val lockScreenSummary = stringResource(R.string.home_settings_lock_screen_summary)
                PageRow(
                    Icons.Outlined.ScreenLockPortrait,
                    stringResource(R.string.home_settings_lock_screen_title),
                    { lockScreenSummary },
                ) {
                    context.startActivity(visualsIntent)
                }
            }
        }
    }
}

@Composable
private fun PageRow(
    icon: ImageVector,
    title: String,
    summary: () -> String,
    onClick: () -> Unit,
) {
    Preference(
        model = object : PreferenceModel {
            override val title = title
            override val summary = summary
            override val icon = createSettingsIcon(icon)
            override val onClick = onClick
        }
    )
}

@Composable
internal fun LauncherSwitchItem(
    title: String,
    summary: () -> String = { "" },
    checked: () -> Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    SwitchPreference(
        model = object : SwitchPreferenceModel {
            override val title = title
            override val summary = summary
            override val checked = checked
            override val onCheckedChange = onCheckedChange
        }
    )
}

internal class BooleanPrefState(
    private val prefs: SharedPreferences,
    private val key: String,
    initialValue: Boolean,
) {
    var value by mutableStateOf(initialValue)

    fun set(newValue: Boolean) {
        value = newValue
        prefs.edit().putBoolean(key, newValue).apply()
    }
}

@Composable
internal fun rememberBooleanPref(
    prefs: SharedPreferences,
    key: String,
    defaultValue: Boolean,
): BooleanPrefState {
    val state = remember(prefs, key, defaultValue) {
        BooleanPrefState(prefs, key, prefs.getBoolean(key, defaultValue))
    }
    DisposableEffect(prefs, key, defaultValue) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, changedKey ->
            if (changedKey == key || changedKey == null) {
                state.value = sp.getBoolean(key, defaultValue)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        state.value = prefs.getBoolean(key, defaultValue)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    return state
}

internal class StringPrefState(
    private val prefs: SharedPreferences,
    private val key: String,
    initialValue: String,
) {
    var value by mutableStateOf(initialValue)

    fun set(newValue: String) {
        value = newValue
        prefs.edit().putString(key, newValue).apply()
    }
}

@Composable
internal fun rememberStringPref(
    prefs: SharedPreferences,
    key: String,
    defaultValue: String,
): StringPrefState {
    val state = remember(prefs, key, defaultValue) {
        StringPrefState(prefs, key, prefs.getString(key, defaultValue) ?: defaultValue)
    }
    DisposableEffect(prefs, key, defaultValue) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, changedKey ->
            if (changedKey == key || changedKey == null) {
                state.value = sp.getString(key, defaultValue) ?: defaultValue
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        state.value = prefs.getString(key, defaultValue) ?: defaultValue
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    return state
}

@Composable
internal fun rememberPackageEnabled(context: Context, packageName: String): Boolean {
    val launcherApps = remember(context) { context.getSystemService(LauncherApps::class.java) }
    val check = {
        launcherApps?.isPackageEnabled(packageName, Process.myUserHandle()) == true
    }
    var enabled by remember(context, packageName) { mutableStateOf(check()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context, packageName) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                enabled = check()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return enabled
}

internal data class NotificationDotsState(
    val badgingEnabled: Boolean,
    val serviceEnabled: Boolean,
)

@Composable
internal fun rememberNotificationDotsState(context: Context): NotificationDotsState {
    val compute = { badging: Boolean ->
        val serviceEnabled = if (!badging) {
            true
        } else {
            val enabledListeners = Settings.Secure.getString(
                context.contentResolver,
                NOTIFICATION_ENABLED_LISTENERS,
            )
            val myListener = ComponentName(context, NotificationListener::class.java)
            enabledListeners != null && (
                enabledListeners.contains(myListener.flattenToString()) ||
                    enabledListeners.contains(myListener.flattenToShortString())
                )
        }
        NotificationDotsState(badgingEnabled = badging, serviceEnabled = serviceEnabled)
    }

    var state by remember(context) {
        mutableStateOf(
            compute(SettingsCache.INSTANCE.get(context).getValue(NOTIFICATION_BADGING_URI))
        )
    }

    DisposableEffect(context) {
        val settingsCache = SettingsCache.INSTANCE.get(context)
        val cacheCloseable = settingsCache.getListenableRef(NOTIFICATION_BADGING_URI)
            .forEach(context.mainExecutor) { enabled ->
                state = compute(enabled)
                Unit
            }
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                state = compute(settingsCache.getValue(NOTIFICATION_BADGING_URI))
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(NOTIFICATION_ENABLED_LISTENERS),
            false,
            observer,
        )
        onDispose {
            cacheCloseable.close()
            context.contentResolver.unregisterContentObserver(observer)
        }
    }
    return state
}

internal fun openNotificationDotsSettings(context: Context) {
    val extras = Bundle().apply {
        putString(SettingsActivity.EXTRA_FRAGMENT_HIGHLIGHT_KEY, "notification_badging")
    }
    context.startActivity(
        Intent("android.settings.NOTIFICATION_SETTINGS")
            .putExtra(EXTRA_SHOW_FRAGMENT_ARGS, extras)
    )
}

internal fun openNotificationListenerSettings(context: Context) {
    val cn = ComponentName(context, NotificationListener::class.java)
    val showFragmentArgs = Bundle().apply {
        putString(SettingsActivity.EXTRA_FRAGMENT_HIGHLIGHT_KEY, cn.flattenToString())
    }
    context.startActivity(
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(SettingsActivity.EXTRA_FRAGMENT_HIGHLIGHT_KEY, cn.flattenToString())
            .putExtra(EXTRA_SHOW_FRAGMENT_ARGS, showFragmentArgs)
    )
}
