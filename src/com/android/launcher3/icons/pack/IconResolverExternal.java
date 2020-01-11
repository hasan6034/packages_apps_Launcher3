package com.android.launcher3.icons.pack;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;

import com.android.launcher3.icons.clock.CustomClock;

import java.util.Calendar;

public class IconResolverExternal implements IconResolver {
    private final PackageManager mPm;
    private final ApplicationInfo mPackInfo;
    private final int mDrawableId;
    private final String mCalendarPrefix;
    private final IconPack.Clock mClockData;

    IconResolverExternal(PackageManager pm, ApplicationInfo packInfo, int drawableId,
                         String calendarPrefix, IconPack.Clock clockData) {
        mPm = pm;
        mPackInfo = packInfo;
        mDrawableId = drawableId;
        mCalendarPrefix = calendarPrefix;
        mClockData = clockData;
    }

    @Override
    public boolean isCalendar() {
        return mCalendarPrefix != null;
    }

    @Override
    public boolean isClock() {
        return mClockData != null;
    }

    @Override
    public CustomClock.Metadata clockData() {
        return new CustomClock.Metadata(
                mClockData.hourLayerIndex,
                mClockData.minuteLayerIndex,
                mClockData.secondLayerIndex,
                mClockData.defaultHour,
                mClockData.defaultMinute,
                mClockData.defaultSecond
        );
    }

    @Override
    public Drawable getIcon(int iconDpi, DefaultDrawableProvider fallback) {
        try {
            Resources res = mPm.getResourcesForApplication(mPackInfo);

            // First try loading the calendar.
            if (isCalendar()) {
                String calendarId =
                        mCalendarPrefix + Calendar.getInstance().get(Calendar.DAY_OF_MONTH);
                int drawableId = res.getIdentifier(calendarId, "drawable", mPackInfo.packageName);
                if (drawableId != 0) {
                    Drawable drawable;
                    if (iconDpi > 0) {
                        drawable = res.getDrawableForDensity(drawableId, iconDpi, null);
                        if (drawable != null) {
                            return drawable;
                        }
                    }

                    drawable = mPm.getDrawable(mPackInfo.packageName, drawableId, mPackInfo);
                    if (drawable != null) {
                        return drawable;
                    }
                }
            }

            if (iconDpi > 0) {
                Drawable drawable = res.getDrawableForDensity(mDrawableId, iconDpi, null);
                if (drawable != null) {
                    return drawable;
                }
            }
        } catch (PackageManager.NameNotFoundException | Resources.NotFoundException ignored) {
        }

        return mPm.getDrawable(mPackInfo.packageName, mDrawableId, mPackInfo);
    }
}
