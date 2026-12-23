/*
 * SPDX-FileCopyrightText: 2026 AlphaDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.launcher3.settings.compose

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Vibrator
import android.widget.Toast
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.android.launcher3.BuildConfig
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherFiles
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.R
import com.android.launcher3.SessionCommitReceiver
import com.android.launcher3.customization.IconDatabase
import com.android.launcher3.display.DisplayController
import com.android.launcher3.glance.AtAGlance
import com.android.launcher3.graphics.ThemeManager
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.settingslib.spa.framework.compose.LocalNavController
import com.android.settingslib.spa.widget.dialog.AlertDialogButton
import com.android.settingslib.spa.widget.dialog.rememberAlertDialogPresenter
import com.android.settingslib.spa.widget.preference.Preference
import com.android.settingslib.spa.widget.preference.PreferenceModel
import com.android.settingslib.spa.widget.scaffold.RegularScaffold
import com.android.settingslib.spa.widget.ui.Category
import kotlin.system.exitProcess

internal const val KEY_MINUS_ONE = "pref_enable_minus_one"
private const val ACTION_AT_A_GLANCE_SOURCES = "com.alpha.settings.action.AT_A_GLANCE"
private const val SEARCH_PACKAGE = "com.google.android.googlequicksearchbox"
private const val SUGGESTIONS_PACKAGE = "com.google.android.as"
private const val RESTART_DELAY_MS = 100L

/** The launcher's options as the pages and the top level's summaries read them. */
internal class HomeSettingsState(
    val prefs: SharedPreferences,
    val iconPackLabel: String,
    val gridChoices: List<GridChoice>,
    val hasSearchApp: Boolean,
    val hasSuggestionsApp: Boolean,
    val hasVibrator: Boolean,
    val canAllowRotation: Boolean,
    val allowRotation: BooleanPrefState,
    val workspaceLock: BooleanPrefState,
    val sleepGesture: BooleanPrefState,
    val sleepGestureHaptic: BooleanPrefState,
    val addIconToHome: BooleanPrefState,
    val desktopShowLabels: BooleanPrefState,
    val atAGlance: BooleanPrefState,
    val showHotseatQsb: BooleanPrefState,
    val enableMinusOne: BooleanPrefState,
    val showStatusBar: BooleanPrefState,
    val autoHideDots: BooleanPrefState,
    val wallpaperScrolling: BooleanPrefState,
    val shortParallax: BooleanPrefState,
    val centerSinglePage: BooleanPrefState,
    val drawerShowLabels: BooleanPrefState,
    val drawerTwoLineLabels: BooleanPrefState,
    val drawerOpenKeyboard: BooleanPrefState,
    val allAppsThemedIcons: BooleanPrefState,
    val homeThemedIcons: HomeThemedIconsState,
    val recentsClearAll: BooleanPrefState,
    val recentsMemInfo: BooleanPrefState,
) {
    val activeGridLabel: String
        get() = gridChoices.firstOrNull { it.isCurrent }?.title ?: ""
}

/** The home screen's themed icons, which [ThemeManager] keeps rather than the preferences. */
internal class HomeThemedIconsState(private val themeManager: ThemeManager) {
    @Suppress("DEPRECATION")
    var value by mutableStateOf(themeManager.isMonoThemeEnabled)
        private set

    @Suppress("DEPRECATION")
    fun set(on: Boolean) {
        value = on
        themeManager.isMonoThemeEnabled = on
    }
}

@Composable
internal fun rememberHomeSettingsState(): HomeSettingsState {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences(LauncherFiles.SHARED_PREFERENCES_KEY, Context.MODE_PRIVATE)
    }
    val iconPackPref = rememberStringPref(prefs, IconDatabase.KEY_ICON_PACK, IconDatabase.VALUE_DEFAULT)
    val iconPackLabel = remember(context, iconPackPref.value) {
        IconDatabase.getGlobalLabel(context)
    }
    val homeThemedIcons = remember(context) {
        HomeThemedIconsState(ThemeManager.INSTANCE.get(context))
    }
    return HomeSettingsState(
        prefs = prefs,
        iconPackLabel = iconPackLabel,
        gridChoices = rememberGridChoices(context),
        hasSearchApp = rememberPackageEnabled(context, SEARCH_PACKAGE),
        hasSuggestionsApp = rememberPackageEnabled(context, SUGGESTIONS_PACKAGE),
        hasVibrator =
            remember(context) {
                context.getSystemService(Vibrator::class.java)?.hasVibrator() == true
            },
        canAllowRotation =
            remember(context) {
                // Large screens and devices that force rotation always follow auto-rotate.
                val info = DisplayController.INSTANCE.get(context).info
                !info.isLargeScreen(info.realBounds) &&
                    !context.resources.getBoolean(R.bool.config_allowRotation)
            },
        allowRotation = rememberBooleanPref(prefs, LauncherPrefs.ALLOW_ROTATION.sharedPrefKey, false),
        workspaceLock = rememberBooleanPref(prefs, LauncherPrefs.WORKSPACE_LOCK.sharedPrefKey, false),
        sleepGesture = rememberBooleanPref(prefs, LauncherPrefs.SLEEP_GESTURE.sharedPrefKey, false),
        sleepGestureHaptic =
            rememberBooleanPref(prefs, LauncherPrefs.SLEEP_GESTURE_HAPTIC.sharedPrefKey, true),
        addIconToHome = rememberBooleanPref(prefs, SessionCommitReceiver.ADD_ICON_PREFERENCE_KEY, true),
        desktopShowLabels =
            rememberBooleanPref(prefs, LauncherPrefs.SHOW_DESKTOP_LABELS.sharedPrefKey, true),
        atAGlance =
            rememberBooleanPref(
                prefs,
                AtAGlance.SHOW.sharedPrefKey,
                AtAGlance.SHOW.defaultValue,
            ),
        showHotseatQsb =
            rememberBooleanPref(prefs, LauncherPrefs.SHOW_HOTSEAT_QSB.sharedPrefKey, false),
        enableMinusOne = rememberBooleanPref(prefs, KEY_MINUS_ONE, true),
        showStatusBar =
            rememberBooleanPref(prefs, LauncherPrefs.SHOW_STATUS_BAR.sharedPrefKey, true),
        autoHideDots =
            rememberBooleanPref(prefs, LauncherPrefs.AUTO_HIDE_DOTS.sharedPrefKey, true),
        wallpaperScrolling =
            rememberBooleanPref(prefs, LauncherPrefs.WALLPAPER_SCROLLING.sharedPrefKey, true),
        shortParallax =
            rememberBooleanPref(prefs, LauncherPrefs.SHORT_PARALLAX.sharedPrefKey, false),
        centerSinglePage =
            rememberBooleanPref(prefs, LauncherPrefs.SINGLE_PAGE_CENTER.sharedPrefKey, false),
        drawerShowLabels =
            rememberBooleanPref(prefs, LauncherPrefs.SHOW_DRAWER_LABELS.sharedPrefKey, true),
        drawerTwoLineLabels =
            rememberBooleanPref(
                prefs,
                LauncherPrefs.ENABLE_TWOLINE_ALLAPPS_TOGGLE.sharedPrefKey,
                remember(context) {
                    LauncherPrefs.ENABLE_TWOLINE_ALLAPPS_TOGGLE.defaultValueFromContext(context)
                },
            ),
        drawerOpenKeyboard =
            rememberBooleanPref(prefs, LauncherPrefs.DRAWER_OPEN_KEYBOARD.sharedPrefKey, false),
        allAppsThemedIcons =
            rememberBooleanPref(prefs, LauncherPrefs.ALLAPPS_THEMED_ICONS.sharedPrefKey, false),
        homeThemedIcons = homeThemedIcons,
        recentsClearAll =
            rememberBooleanPref(prefs, LauncherPrefs.RECENTS_CLEAR_ALL.sharedPrefKey, true),
        recentsMemInfo =
            rememberBooleanPref(prefs, LauncherPrefs.RECENTS_MEMINFO.sharedPrefKey, false),
    )
}

/** Home screen: its layout, what sits above and below the icons, and its gestures. */
@Composable
internal fun HomeScreenSettingsPage() {
    val state = rememberHomeSettingsState()
    val navController = LocalNavController.current
    RegularScaffold(title = stringResource(R.string.home_settings_category_home)) {
        Category(title = stringResource(R.string.home_settings_category_layout)) {
            if (state.gridChoices.isNotEmpty()) {
                Preference(
                    model = object : PreferenceModel {
                        override val title = stringResource(R.string.app_grid_title)
                        override val summary = { state.activeGridLabel }
                        override val onClick = { navController.navigate(ROUTE_APP_GRID) }
                    }
                )
            }

            val lockSummaryOn = stringResource(R.string.settings_lock_layout_summary_on)
            val lockSummaryOff = stringResource(R.string.settings_lock_layout_summary_off)
            LauncherSwitchItem(
                title = stringResource(R.string.settings_lock_layout_title),
                summary = { if (state.workspaceLock.value) lockSummaryOn else lockSummaryOff },
                checked = { state.workspaceLock.value },
                onCheckedChange = { state.workspaceLock.set(it) },
            )

            val addIconsSummary = stringResource(R.string.auto_add_shortcuts_description)
            LauncherSwitchItem(
                title = stringResource(R.string.auto_add_shortcuts_label),
                summary = { addIconsSummary },
                checked = { state.addIconToHome.value },
                onCheckedChange = { state.addIconToHome.set(it) },
            )

            LauncherSwitchItem(
                title = stringResource(R.string.desktop_show_labels),
                checked = { state.desktopShowLabels.value },
                onCheckedChange = { state.desktopShowLabels.set(it) },
            )
        }

        Category(title = stringResource(R.string.home_settings_category_top)) {
            val context = LocalContext.current
            val glanceSummary = stringResource(R.string.at_a_glance_summary)
            LauncherSwitchItem(
                title = stringResource(R.string.at_a_glance_title),
                summary = { glanceSummary },
                checked = { state.atAGlance.value },
                onCheckedChange = {
                    state.atAGlance.set(it)
                    LauncherAppState.getInstance(context).model.forceReload("AtAGlance")
                },
            )

            val sourcesIntent = remember(context) {
                Intent(ACTION_AT_A_GLANCE_SOURCES).takeIf {
                    it.resolveActivity(context.packageManager) != null
                }
            }
            if (sourcesIntent != null) {
                val sourcesSummary = stringResource(R.string.at_a_glance_sources_summary)
                Preference(
                    model = object : PreferenceModel {
                        override val title = stringResource(R.string.at_a_glance_sources_title)
                        override val summary = { sourcesSummary }
                        override val enabled = { state.atAGlance.value }
                        override val onClick = { context.startActivity(sourcesIntent) }
                    }
                )
            }

            if (state.hasSearchApp) {
                val minusOneSummary = stringResource(R.string.pref_show_google_now_summary)
                LauncherSwitchItem(
                    title = stringResource(R.string.title_show_google_app),
                    summary = { minusOneSummary },
                    checked = { state.enableMinusOne.value },
                    onCheckedChange = { state.enableMinusOne.set(it) },
                )
            }

            val statusBarSummary = stringResource(R.string.home_status_bar_summary)
            LauncherSwitchItem(
                title = stringResource(R.string.home_status_bar_title),
                summary = { statusBarSummary },
                checked = { state.showStatusBar.value },
                onCheckedChange = { state.showStatusBar.set(it) },
            )
        }

        if (state.hasSearchApp) {
            Category(title = stringResource(R.string.home_settings_category_dock)) {
                val qsbSummary = stringResource(R.string.pref_show_hotseat_qsb_summary)
                LauncherSwitchItem(
                    title = stringResource(R.string.pref_show_hotseat_qsb_title),
                    summary = { qsbSummary },
                    checked = { state.showHotseatQsb.value },
                    onCheckedChange = { state.showHotseatQsb.set(it) },
                )
            }
        }

        Category(title = stringResource(R.string.home_settings_category_pages)) {
            val dotsSummary = stringResource(R.string.home_auto_hide_dots_summary)
            LauncherSwitchItem(
                title = stringResource(R.string.home_auto_hide_dots_title),
                summary = { dotsSummary },
                checked = { state.autoHideDots.value },
                onCheckedChange = { state.autoHideDots.set(it) },
            )
        }

        Category(title = stringResource(R.string.home_settings_category_wallpaper)) {
            val scrollingSummary = stringResource(R.string.home_wallpaper_scrolling_summary)
            LauncherSwitchItem(
                title = stringResource(R.string.home_wallpaper_scrolling_title),
                summary = { scrollingSummary },
                checked = { state.wallpaperScrolling.value },
                onCheckedChange = { state.wallpaperScrolling.set(it) },
            )
            if (state.wallpaperScrolling.value) {
                val parallaxSummary = stringResource(R.string.home_short_parallax_summary)
                LauncherSwitchItem(
                    title = stringResource(R.string.home_short_parallax_title),
                    summary = { parallaxSummary },
                    checked = { state.shortParallax.value },
                    onCheckedChange = { state.shortParallax.set(it) },
                )
                val centerSummary = stringResource(R.string.home_single_page_center_summary)
                LauncherSwitchItem(
                    title = stringResource(R.string.home_single_page_center_title),
                    summary = { centerSummary },
                    checked = { state.centerSinglePage.value },
                    onCheckedChange = { state.centerSinglePage.set(it) },
                )
            }
        }

        Category(title = stringResource(R.string.home_settings_category_gestures)) {
            val sleepSummary = stringResource(R.string.pref_sleep_gesture_summary)
            LauncherSwitchItem(
                title = stringResource(R.string.pref_sleep_gesture_title),
                summary = { sleepSummary },
                checked = { state.sleepGesture.value },
                onCheckedChange = { state.sleepGesture.set(it) },
            )
            if (state.sleepGesture.value && state.hasVibrator) {
                val hapticSummary = stringResource(R.string.home_sleep_gesture_haptic_summary)
                LauncherSwitchItem(
                    title = stringResource(R.string.home_sleep_gesture_haptic_title),
                    summary = { hapticSummary },
                    checked = { state.sleepGestureHaptic.value },
                    onCheckedChange = { state.sleepGestureHaptic.set(it) },
                )
            }
        }
    }
}

/** App drawer: how its icons are drawn and how its search opens. */
@Composable
internal fun AppDrawerSettingsPage() {
    val state = rememberHomeSettingsState()
    RegularScaffold(title = stringResource(R.string.home_settings_category_drawer)) {
        Category(title = stringResource(R.string.home_settings_category_icons)) {
            LauncherSwitchItem(
                title = stringResource(R.string.drawer_show_labels),
                checked = { state.drawerShowLabels.value },
                onCheckedChange = { state.drawerShowLabels.set(it) },
            )

            if (state.drawerShowLabels.value) {
                val twoLineSummary = stringResource(R.string.drawer_two_line_labels_summary)
                LauncherSwitchItem(
                    title = stringResource(R.string.drawer_two_line_labels_title),
                    summary = { twoLineSummary },
                    checked = { state.drawerTwoLineLabels.value },
                    onCheckedChange = { state.drawerTwoLineLabels.set(it) },
                )
            }

            val themedSummary = stringResource(R.string.pref_themed_icons_summary)
            LauncherSwitchItem(
                title = stringResource(R.string.pref_themed_icons_title),
                summary = { themedSummary },
                checked = { state.allAppsThemedIcons.value },
                onCheckedChange = { state.allAppsThemedIcons.set(it) },
            )
        }

        Category(title = stringResource(R.string.home_settings_category_search)) {
            val keyboardSummary = stringResource(R.string.drawer_open_keyboard_summary)
            LauncherSwitchItem(
                title = stringResource(R.string.drawer_open_keyboard_title),
                summary = { keyboardSummary },
                checked = { state.drawerOpenKeyboard.value },
                onCheckedChange = { state.drawerOpenKeyboard.set(it) },
            )
        }
    }
}

/** Icons: the icon pack, themed icons on the home screen and notification dots. */
@Composable
internal fun IconsSettingsPage() {
    val context = LocalContext.current
    val state = rememberHomeSettingsState()
    val navController = LocalNavController.current
    RegularScaffold(title = stringResource(R.string.home_settings_category_icons)) {
        Category(title = stringResource(R.string.home_settings_category_icons)) {
            Preference(
                model = object : PreferenceModel {
                    override val title = stringResource(R.string.icon_pack_title)
                    override val summary = { state.iconPackLabel }
                    override val onClick = { navController.navigate(ROUTE_ICON_PACK) }
                }
            )

            val homeThemedSummary = stringResource(R.string.home_settings_themed_icons_summary)
            LauncherSwitchItem(
                title = stringResource(R.string.home_settings_themed_icons_title),
                summary = { homeThemedSummary },
                checked = { state.homeThemedIcons.value },
                onCheckedChange = { state.homeThemedIcons.set(it) },
            )

            val editedSummary = editedAppsSummary(rememberEditedAppCount())
            Preference(
                model = object : PreferenceModel {
                    override val title = stringResource(R.string.edited_apps_title)
                    override val summary = { editedSummary }
                    override val onClick = { navController.navigate(ROUTE_EDITED_APPS) }
                }
            )
        }

        if (BuildConfig.NOTIFICATION_DOTS_ENABLED) {
            Category(title = stringResource(R.string.home_settings_category_notifications)) {
                NotificationDotsItem(context)
            }
        }
    }
}

@Composable
private fun NotificationDotsItem(context: Context) {
    val dotsState = rememberNotificationDotsState(context)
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
    val dotsOn = stringResource(R.string.notification_dots_desc_on)
    val dotsOff = stringResource(R.string.notification_dots_desc_off)
    val dotsMissing = stringResource(R.string.title_missing_notification_access)
    Preference(
        model = object : PreferenceModel {
            override val title = stringResource(R.string.notification_dots_title)
            override val summary = {
                when {
                    !dotsState.badgingEnabled -> dotsOff
                    !dotsState.serviceEnabled -> dotsMissing
                    else -> dotsOn
                }
            }
            override val onClick = {
                if (dotsState.badgingEnabled && !dotsState.serviceEnabled) {
                    missingAccessDialog.open()
                } else {
                    openNotificationDotsSettings(context)
                }
            }
        }
    )
}

/** General: what is not about one part of the launcher. */
@Composable
internal fun GeneralSettingsPage() {
    val context = LocalContext.current
    val state = rememberHomeSettingsState()
    RegularScaffold(title = stringResource(R.string.home_settings_page_general)) {
        if (state.hasSuggestionsApp || state.canAllowRotation) {
            Category {
                if (state.hasSuggestionsApp) {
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

                if (state.canAllowRotation) {
                    val rotationSummary = stringResource(R.string.home_allow_rotation_summary)
                    LauncherSwitchItem(
                        title = stringResource(R.string.home_allow_rotation_title),
                        summary = { rotationSummary },
                        checked = { state.allowRotation.value },
                        onCheckedChange = { state.allowRotation.set(it) },
                    )
                }
            }
        }

        // AlphaDroid: what the recents actions bar shows, as A16 had it.
        Category(title = stringResource(R.string.home_settings_category_recents)) {
            val clearAllSummary = stringResource(R.string.recents_clear_all_summary)
            LauncherSwitchItem(
                title = stringResource(R.string.recents_clear_all_title),
                summary = { clearAllSummary },
                checked = { state.recentsClearAll.value },
                onCheckedChange = { state.recentsClearAll.set(it) },
            )
            val memInfoSummary = stringResource(R.string.recents_meminfo_summary)
            LauncherSwitchItem(
                title = stringResource(R.string.recents_meminfo_title),
                summary = { memInfoSummary },
                checked = { state.recentsMemInfo.value },
                onCheckedChange = { state.recentsMemInfo.set(it) },
            )
        }

        Category {
            val restartSummary = stringResource(R.string.home_restart_summary)
            Preference(
                model = object : PreferenceModel {
                    override val title = stringResource(R.string.home_restart_title)
                    override val summary = { restartSummary }
                    override val onClick = {
                        Toast.makeText(context, R.string.home_restarting, Toast.LENGTH_SHORT)
                            .show()
                        MAIN_EXECUTOR.handler.postDelayed({ exitProcess(0) }, RESTART_DELAY_MS)
                        Unit
                    }
                }
            )
        }
    }
}
