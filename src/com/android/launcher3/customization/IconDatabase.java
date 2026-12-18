package com.android.launcher3.customization;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;

import com.android.launcher3.BuildConfig;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.R;
import com.android.launcher3.util.ComponentKey;

import java.util.HashMap;
import java.util.Map;

public class IconDatabase {

    private static final String PREF_FILE_NAME = BuildConfig.APPLICATION_ID + ".ICON_DATABASE";
    public static final String KEY_ICON_PACK = "pref_icon_pack";
    public static final String VALUE_DEFAULT = "";
    private static final String DRAWABLE_SEPARATOR = "::";

    public static String getGlobal(Context context) {
        try {
            return LauncherPrefs.get(context).get(LauncherPrefs.ICON_PACK);
        } catch (IllegalStateException e) {
            // Credential-encrypted prefs are unavailable during Direct Boot.
            return VALUE_DEFAULT;
        }
    }

    public static String getGlobalLabel(Context context) {
        if (context == null) return "Default";
        final String defaultLabel = context.getString(R.string.icon_pack_default_label);
        final String pkgName = getGlobal(context);
        if (VALUE_DEFAULT.equals(pkgName)) {
            return defaultLabel;
        }

        final PackageManager pm = context.getPackageManager();
        try {
            final ApplicationInfo ai = pm.getApplicationInfo(pkgName, 0);
            return pm.getApplicationLabel(ai).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return defaultLabel;
        }
    }

    public static void setGlobal(Context context, String value) {
        LauncherPrefs.getPrefs(context).edit().putString(KEY_ICON_PACK, value).apply();
    }

    public static void resetGlobal(Context context) {
        LauncherPrefs.getPrefs(context).edit().remove(KEY_ICON_PACK).apply();
    }

    public static String getByComponent(Context context, ComponentKey key) {
        try {
            String raw = getIconPackPrefs(context).getString(key.toString(), getGlobal(context));
            int idx = raw.indexOf(DRAWABLE_SEPARATOR);
            return idx == -1 ? raw : raw.substring(0, idx);
        } catch (IllegalStateException e) {
            return VALUE_DEFAULT;
        }
    }

    public static void setForComponent(Context context, ComponentKey key, String value) {
        getIconPackPrefs(context).edit().putString(key.toString(), value).apply();
    }

    public static void setExplicitIconForComponent(
            Context context, ComponentKey key, String packPackage, String drawableName) {
        getIconPackPrefs(context).edit()
                .putString(key.toString(), packPackage + DRAWABLE_SEPARATOR + drawableName)
                .apply();
    }

    public static String getExplicitDrawableForComponent(Context context, ComponentKey key) {
        try {
            String raw = getIconPackPrefs(context).getString(key.toString(), null);
            if (raw == null) return null;
            int idx = raw.indexOf(DRAWABLE_SEPARATOR);
            return idx == -1 ? null : raw.substring(idx + DRAWABLE_SEPARATOR.length());
        } catch (IllegalStateException e) {
            return null;
        }
    }

    public static boolean hasComponentOverride(Context context, ComponentKey key) {
        try {
            return getIconPackPrefs(context).contains(key.toString());
        } catch (IllegalStateException e) {
            return false;
        }
    }

    /** Every per-app icon choice, by app: a pack, or a pack and one of its drawables. */
    public static Map<ComponentKey, String> getComponentOverrides(Context context) {
        final Map<ComponentKey, String> overrides = new HashMap<>();
        try {
            for (Map.Entry<String, ?> entry : getIconPackPrefs(context).getAll().entrySet()) {
                final ComponentKey key = ComponentKey.fromString(entry.getKey());
                if (key != null && entry.getValue() instanceof String) {
                    overrides.put(key, (String) entry.getValue());
                }
            }
        } catch (IllegalStateException e) {
            // Credential-encrypted storage is still locked.
        }
        return overrides;
    }

    /** The icon pack named by a value {@link #getComponentOverrides} returned. */
    public static String packOf(String value) {
        final int idx = value.indexOf(DRAWABLE_SEPARATOR);
        return idx == -1 ? value : value.substring(0, idx);
    }

    public static void resetForComponent(Context context, ComponentKey key) {
        getIconPackPrefs(context).edit().remove(key.toString()).apply();
    }

    protected static SharedPreferences getIconPackPrefs(Context context) {
        return context.getSharedPreferences(PREF_FILE_NAME, Context.MODE_PRIVATE);
    }
}
