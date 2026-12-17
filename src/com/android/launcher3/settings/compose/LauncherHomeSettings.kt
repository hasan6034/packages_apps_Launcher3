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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.android.launcher3.BuildConfig
import com.android.launcher3.LauncherFiles
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.graphics.ThemeManager
import com.android.launcher3.R
import com.android.launcher3.SessionCommitReceiver
import com.android.launcher3.customization.IconDatabase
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
import com.android.settingslib.spa.widget.dialog.AlertDialogButton
import com.android.settingslib.spa.widget.dialog.rememberAlertDialogPresenter
import com.android.settingslib.spa.widget.preference.Preference
import com.android.settingslib.spa.widget.preference.PreferenceModel
import com.android.settingslib.spa.widget.preference.SwitchPreference
import com.android.settingslib.spa.widget.preference.SwitchPreferenceModel
import com.android.settingslib.spa.widget.scaffold.RegularScaffold
import com.android.settingslib.spa.widget.ui.Category

private const val ROUTE_HOME = "home"
private const val ROUTE_ICON_PACK = "icon_pack"
private const val ROUTE_APP_GRID = "app_grid"
private const val KEY_MINUS_ONE = "pref_enable_minus_one"
private const val SEARCH_PACKAGE = "com.google.android.googlequicksearchbox"
private const val SUGGESTIONS_PACKAGE = "com.google.android.as"
private const val NOTIFICATION_ENABLED_LISTENERS = "enabled_notification_listeners"
private const val EXTRA_SHOW_FRAGMENT_ARGS = ":settings:show_fragment_args"

object LauncherHomeSettingsHost {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        val pageBackdrop = activity.attachLauncherStylePage()
        activity.setContent {
            val navController = rememberNavController()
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
                            LauncherHomeSettingsScreen(activity = activity)
                        }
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

@Composable
private fun LauncherHomeSettingsScreen(activity: ComponentActivity) {
    val context = LocalContext.current
    val navController = LocalNavController.current
    val prefs = remember(context) {
        context.getSharedPreferences(LauncherFiles.SHARED_PREFERENCES_KEY, Context.MODE_PRIVATE)
    }

    val iconPackPref = rememberStringPref(
        prefs,
        IconDatabase.KEY_ICON_PACK,
        IconDatabase.VALUE_DEFAULT,
    )
    val iconPackLabel = remember(context, iconPackPref.value) {
        IconDatabase.getGlobalLabel(context)
    }
    val gridChoices = rememberGridChoices(context)
    val activeGridLabel = gridChoices.firstOrNull { it.isCurrent }?.title ?: ""

    val hasSearchApp = rememberPackageEnabled(context, SEARCH_PACKAGE)
    val hasSuggestionsApp = rememberPackageEnabled(context, SUGGESTIONS_PACKAGE)

    val workspaceLock = rememberBooleanPref(prefs, LauncherPrefs.WORKSPACE_LOCK.sharedPrefKey, false)
    val sleepGesture = rememberBooleanPref(prefs, LauncherPrefs.SLEEP_GESTURE.sharedPrefKey, false)
    val addIconToHome = rememberBooleanPref(
        prefs,
        SessionCommitReceiver.ADD_ICON_PREFERENCE_KEY,
        true,
    )
    val desktopShowLabels = rememberBooleanPref(
        prefs,
        LauncherPrefs.SHOW_DESKTOP_LABELS.sharedPrefKey,
        true,
    )
    val showHotseatQsb = rememberBooleanPref(
        prefs,
        LauncherPrefs.SHOW_HOTSEAT_QSB.sharedPrefKey,
        false,
    )
    val enableMinusOne = rememberBooleanPref(prefs, KEY_MINUS_ONE, true)

    val drawerShowLabels = rememberBooleanPref(
        prefs,
        LauncherPrefs.SHOW_DRAWER_LABELS.sharedPrefKey,
        true,
    )
    val drawerOpenKeyboard = rememberBooleanPref(
        prefs,
        LauncherPrefs.DRAWER_OPEN_KEYBOARD.sharedPrefKey,
        false,
    )
    val allAppsThemedIcons = rememberBooleanPref(
        prefs,
        LauncherPrefs.ALLAPPS_THEMED_ICONS.sharedPrefKey,
        false,
    )

    val notificationDotsState = rememberNotificationDotsState(context)
    val missingAccessMessage = stringResource(
        R.string.msg_missing_notification_access,
        stringResource(R.string.derived_app_name),
    )
    val missingAccessDialog = rememberAlertDialogPresenter(
        title = stringResource(R.string.title_missing_notification_access),
        text = { Text(missingAccessMessage) },
        confirmButton = AlertDialogButton(
            text = stringResource(R.string.title_change_settings),
            onClick = { openNotificationListenerSettings(context) },
        ),
        dismissButton = AlertDialogButton(
            text = stringResource(android.R.string.cancel),
        ),
    )

    RegularScaffold(title = stringResource(R.string.settings_button_text)) {
        Category(title = stringResource(R.string.home_settings_category_icons)) {
            Preference(
                model = object : PreferenceModel {
                    override val title = stringResource(R.string.icon_pack_title)
                    override val summary = { iconPackLabel }
                    override val onClick = { navController.navigate(ROUTE_ICON_PACK) }
                }
            )

            val themeManager = remember { ThemeManager.INSTANCE.get(context) }
            @Suppress("DEPRECATION")
            fun setMonoTheme(on: Boolean) { themeManager.isMonoThemeEnabled = on }
            @Suppress("DEPRECATION")
            var homeThemedIcons by remember { mutableStateOf(themeManager.isMonoThemeEnabled) }
            val homeThemedSummary = stringResource(R.string.home_settings_themed_icons_summary)
            LauncherSwitchItem(
                title = stringResource(R.string.home_settings_themed_icons_title),
                summary = { homeThemedSummary },
                checked = { homeThemedIcons },
                onCheckedChange = {
                    homeThemedIcons = it
                    setMonoTheme(it)
                },
            )
        }

        Category(title = stringResource(R.string.home_settings_category_home)) {
            if (gridChoices.isNotEmpty()) {
                Preference(
                    model = object : PreferenceModel {
                        override val title = stringResource(R.string.app_grid_title)
                        override val summary = { activeGridLabel }
                        override val onClick = { navController.navigate(ROUTE_APP_GRID) }
                    }
                )
            }

            val lockSummaryOn = stringResource(R.string.settings_lock_layout_summary_on)
            val lockSummaryOff = stringResource(R.string.settings_lock_layout_summary_off)
            LauncherSwitchItem(
                title = stringResource(R.string.settings_lock_layout_title),
                summary = { if (workspaceLock.value) lockSummaryOn else lockSummaryOff },
                checked = { workspaceLock.value },
                onCheckedChange = { workspaceLock.set(it) },
            )

            val sleepSummary = stringResource(R.string.pref_sleep_gesture_summary)
            LauncherSwitchItem(
                title = stringResource(R.string.pref_sleep_gesture_title),
                summary = { sleepSummary },
                checked = { sleepGesture.value },
                onCheckedChange = { sleepGesture.set(it) },
            )

            val addIconsSummary = stringResource(R.string.auto_add_shortcuts_description)
            LauncherSwitchItem(
                title = stringResource(R.string.auto_add_shortcuts_label),
                summary = { addIconsSummary },
                checked = { addIconToHome.value },
                onCheckedChange = { addIconToHome.set(it) },
            )

            LauncherSwitchItem(
                title = stringResource(R.string.desktop_show_labels),
                checked = { desktopShowLabels.value },
                onCheckedChange = { desktopShowLabels.set(it) },
            )

            if (hasSearchApp) {
                val qsbSummary = stringResource(R.string.pref_show_hotseat_qsb_summary)
                LauncherSwitchItem(
                    title = stringResource(R.string.pref_show_hotseat_qsb_title),
                    summary = { qsbSummary },
                    checked = { showHotseatQsb.value },
                    onCheckedChange = { showHotseatQsb.set(it) },
                )

                val minusOneSummary = stringResource(R.string.pref_show_google_now_summary)
                LauncherSwitchItem(
                    title = stringResource(R.string.title_show_google_app),
                    summary = { minusOneSummary },
                    checked = { enableMinusOne.value },
                    onCheckedChange = { enableMinusOne.set(it) },
                )
            }
        }

        Category(title = stringResource(R.string.home_settings_category_drawer)) {
            LauncherSwitchItem(
                title = stringResource(R.string.drawer_show_labels),
                checked = { drawerShowLabels.value },
                onCheckedChange = { drawerShowLabels.set(it) },
            )

            val keyboardSummary = stringResource(R.string.drawer_open_keyboard_summary)
            LauncherSwitchItem(
                title = stringResource(R.string.drawer_open_keyboard_title),
                summary = { keyboardSummary },
                checked = { drawerOpenKeyboard.value },
                onCheckedChange = { drawerOpenKeyboard.set(it) },
            )

            val themedSummary = stringResource(R.string.pref_themed_icons_summary)
            LauncherSwitchItem(
                title = stringResource(R.string.pref_themed_icons_title),
                summary = { themedSummary },
                checked = { allAppsThemedIcons.value },
                onCheckedChange = { allAppsThemedIcons.set(it) },
            )
        }

        Category(title = stringResource(R.string.home_settings_category_other)) {
            if (BuildConfig.NOTIFICATION_DOTS_ENABLED) {
                val dotsOn = stringResource(R.string.notification_dots_desc_on)
                val dotsOff = stringResource(R.string.notification_dots_desc_off)
                val dotsMissing = stringResource(R.string.title_missing_notification_access)
                Preference(
                    model = object : PreferenceModel {
                        override val title = stringResource(R.string.notification_dots_title)
                        override val summary = {
                            when {
                                !notificationDotsState.badgingEnabled -> dotsOff
                                !notificationDotsState.serviceEnabled -> dotsMissing
                                else -> dotsOn
                            }
                        }
                        override val onClick = {
                            if (notificationDotsState.badgingEnabled &&
                                !notificationDotsState.serviceEnabled
                            ) {
                                missingAccessDialog.open()
                            } else {
                                openNotificationDotsSettings(context)
                            }
                        }
                    }
                )
            }

            if (hasSuggestionsApp) {
                val suggestionsSummary = stringResource(R.string.pref_suggestions_summary)
                Preference(
                    model = object : PreferenceModel {
                        override val title = stringResource(R.string.pref_suggestions_title)
                        override val summary = { suggestionsSummary }
                        override val onClick = {
                            context.startActivity(
                                Intent("android.settings.ACTION_CONTENT_SUGGESTIONS_SETTINGS")
                            )
                        }
                    }
                )
            }

            val trustTitle = stringResource(R.string.trust_apps_manager_name)
            Preference(
                model = object : PreferenceModel {
                    override val title = trustTitle
                    override val onClick = {
                        LineageUtils.showLockScreen(activity, trustTitle) {
                            activity.startActivity(Intent(activity, TrustAppsActivity::class.java))
                        }
                    }
                }
            )
        }
    }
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
private fun rememberPackageEnabled(context: Context, packageName: String): Boolean {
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

private data class NotificationDotsState(
    val badgingEnabled: Boolean,
    val serviceEnabled: Boolean,
)

@Composable
private fun rememberNotificationDotsState(context: Context): NotificationDotsState {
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

private fun openNotificationDotsSettings(context: Context) {
    val extras = Bundle().apply {
        putString(SettingsActivity.EXTRA_FRAGMENT_HIGHLIGHT_KEY, "notification_badging")
    }
    context.startActivity(
        Intent("android.settings.NOTIFICATION_SETTINGS")
            .putExtra(EXTRA_SHOW_FRAGMENT_ARGS, extras)
    )
}

private fun openNotificationListenerSettings(context: Context) {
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
