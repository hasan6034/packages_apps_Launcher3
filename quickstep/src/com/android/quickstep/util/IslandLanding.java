/*
 * SPDX-FileCopyrightText: 2026 AlphaDroid
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.quickstep.util;

import static android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN;

import static com.android.launcher3.util.Executors.MAIN_EXECUTOR;

import android.animation.ValueAnimator;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.PointF;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Display;
import android.view.RemoteAnimationTarget;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.launcher3.DeviceProfile;
import com.android.launcher3.RemoveAnimationSettingsTracker;
import com.android.quickstep.SystemUiProxy;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * An app closing into the dynamic island: its window shrinks and climbs to the pill around the
 * camera, where SystemUI's island takes over.
 *
 * SystemUI tells which apps have something in the island and where the pill sits
 * ({@link #setDock}). When one of them closes, the window follows {@link IslandLandingMath}'s
 * springs, and SystemUI, told once at the first frame, draws the pill over the same path.
 * Nothing here waits for SystemUI: without it the window just fades out near the camera.
 */
public class IslandLanding implements RectFSpringAnim.OnUpdateListener {

    // Set from a binder thread as one object, read on the main thread.
    private static volatile Dock sDock = Dock.NONE;

    private final Context mContext;
    private final String mPackageName;
    private final RectF mTargetRect;
    private final float mMaxCornerRadius;

    @Nullable
    private RectFSpringAnim mAnim;
    private boolean mStarted;
    private boolean mEnding;

    private IslandLanding(Context context, String packageName, Rect dock) {
        mContext = context;
        mPackageName = packageName;
        mTargetRect = new RectF(dock);
        mMaxCornerRadius = IslandLandingMath.MAX_CORNER_DP
                * context.getResources().getDisplayMetrics().density;
    }

    /**
     * Which apps close into the island, which of them even instead of entering
     * picture-in-picture, and the pill's place on the screen; empty when off.
     */
    public static void setDock(@Nullable List<String> packages,
            @Nullable List<String> insteadOfPip, @Nullable Rect pill) {
        boolean usable = packages != null && pill != null && !pill.isEmpty();
        sDock = usable
                ? new Dock(new HashSet<>(packages),
                        insteadOfPip == null ? Collections.emptySet() : new HashSet<>(insteadOfPip),
                        new Rect(pill))
                : Dock.NONE;
    }

    /** Whether the closing app belongs in the island rather than in picture-in-picture. */
    public static boolean replacesPip(@Nullable RemoteAnimationTarget target) {
        String packageName = getPackageName(target);
        return packageName != null && sDock.insteadOfPip.contains(packageName);
    }

    /**
     * The landing for the closing app, or null if it closes the usual way. In that case SystemUI
     * is still told that the app is going, so that its pill need not wait any longer.
     */
    @Nullable
    public static IslandLanding forClosingApp(Context context, DeviceProfile dp,
            @Nullable RemoteAnimationTarget target, boolean canLand) {
        Dock dock = sDock;
        String packageName = getPackageName(target);
        SystemUiProxy sysUi = SystemUiProxy.INSTANCE.get(context);
        if (packageName == null || !dock.packages.contains(packageName) || !sysUi.isActive()) {
            return null;
        }
        if (canLand
                && target.taskInfo.displayId == Display.DEFAULT_DISPLAY
                && target.taskInfo.getWindowingMode() == WINDOWING_MODE_FULLSCREEN
                && !dp.getDeviceProperties().isLandscape()
                && !dp.isSeascape()
                && !RemoveAnimationSettingsTracker.INSTANCE.get(context)
                        .isRemoveAnimationEnabled()) {
            return new IslandLanding(context, packageName, dock.pill);
        }
        Bundle closing = new Bundle();
        closing.putString("package", packageName);
        sysUi.startIslandLanding(closing);
        return null;
    }

    @Nullable
    private static String getPackageName(@Nullable RemoteAnimationTarget target) {
        if (target == null || target.taskInfo == null) {
            return null;
        }
        ComponentName component = target.taskInfo.topActivity != null
                ? target.taskInfo.topActivity : target.taskInfo.baseActivity;
        return component == null ? null : component.getPackageName();
    }

    @NonNull
    public RectF getTargetRect() {
        return mTargetRect;
    }

    /** Starts following {@code anim}; call before it starts. */
    public void attachTo(RectFSpringAnim anim) {
        mAnim = anim;
        anim.addOnUpdateListener(this);
    }

    /** On-screen corner radius for the window's current size. */
    public float getCornerRadius(float startRadius, float progress, RectF currentRect) {
        return IslandLandingMath.cornerRadius(startRadius, mMaxCornerRadius, progress,
                currentRect.width(), currentRect.height());
    }

    @Override
    public void onUpdate(RectF currentRect, float progress) {
        if (mAnim == null) {
            return;
        }
        if (!mStarted) {
            mStarted = true;
            // The springs' clock starts with this frame.
            sendStart(currentRect, mAnim.getStartVelocityPxPerS());
        }
        if (!mEnding && progress >= IslandLandingMath.END_PROGRESS) {
            // Nothing is left of the window; the rest of the climb is SystemUI's. Posted, as this
            // is called from the middle of the animation's own update.
            mEnding = true;
            MAIN_EXECUTOR.getHandler().post(mAnim::end);
        }
    }

    private void sendStart(RectF from, PointF velocityPxPerS) {
        Bundle landing = new Bundle();
        landing.putString("package", mPackageName);
        landing.putLong("start_uptime_ms", SystemClock.uptimeMillis());
        landing.putFloat("duration_scale", ValueAnimator.getDurationScale());
        landing.putFloat("left", from.left);
        landing.putFloat("top", from.top);
        landing.putFloat("right", from.right);
        landing.putFloat("bottom", from.bottom);
        landing.putFloat("velocity_x", velocityPxPerS.x);
        landing.putFloat("velocity_y", velocityPxPerS.y);
        landing.putFloat("stiffness_x", IslandLandingMath.STIFFNESS_X);
        landing.putFloat("stiffness_y", IslandLandingMath.STIFFNESS_Y);
        landing.putFloat("stiffness_size", IslandLandingMath.STIFFNESS_SIZE);
        SystemUiProxy.INSTANCE.get(mContext).startIslandLanding(landing);
    }

    private static class Dock {
        static final Dock NONE = new Dock(Collections.emptySet(), Collections.emptySet(),
                new Rect());

        final Set<String> packages;
        final Set<String> insteadOfPip;
        final Rect pill;

        Dock(Set<String> packages, Set<String> insteadOfPip, Rect pill) {
            this.packages = packages;
            this.insteadOfPip = insteadOfPip;
            this.pill = pill;
        }
    }
}
