package com.android.launcher3.icons.calendar;

import static com.android.launcher3.util.Executors.MODEL_EXECUTOR;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;

import com.android.launcher3.util.AppReloader;
import com.android.launcher3.util.ComponentKey;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Listens for date change events and uses {@link AppReloader} to reload icon-pack calendar icons
 * when the date or time zone changes.
 */
public class DateChangeReceiver extends BroadcastReceiver {
    private static DateChangeReceiver sInstance;

    public static synchronized DateChangeReceiver get(Context context) {
        if (sInstance == null) {
            sInstance = new DateChangeReceiver(context.getApplicationContext());
        }
        return sInstance;
    }

    private final Set<ComponentKey> mDynamicCalendars = ConcurrentHashMap.newKeySet();

    private DateChangeReceiver(Context context) {
        super();

        IntentFilter filter = new IntentFilter(Intent.ACTION_DATE_CHANGED);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);

        Handler handler = new Handler(MODEL_EXECUTOR.getLooper());
        context.registerReceiver(this, filter, null, handler);
    }

    public void setIsDynamic(ComponentKey key, boolean calendar) {
        if (calendar) {
            mDynamicCalendars.add(key);
        } else {
            mDynamicCalendars.remove(key);
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!mDynamicCalendars.isEmpty()) {
            AppReloader.get(context).reload(mDynamicCalendars);
        }
    }
}
