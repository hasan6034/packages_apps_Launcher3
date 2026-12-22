/*
 * SPDX-FileCopyrightText: 2026 AlphaDroid
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.quickstep.util;

/**
 * The numbers of an app window closing into the dynamic island. No Android classes, so they can
 * be tested on the host. SystemUI's IslandLanding.kt draws the pill over the same path.
 */
public final class IslandLandingMath {

    /**
     * Critically damped springs. As on HyperOS the window shrinks faster than it climbs, so it is
     * a pill below the camera first; it is as good as docked after half a second.
     */
    public static final float STIFFNESS_X = 160f;
    public static final float STIFFNESS_Y = 120f;
    public static final float STIFFNESS_SIZE = 190f;

    /** Corner of a window too tall to have round ends, as SystemUI's pill. */
    public static final float MAX_CORNER_DP = 36f;

    /** Size progress at which nothing is left of the window and the transition can end. */
    public static final float END_PROGRESS = 0.92f;

    /** The pill is opaque at 0.70 (IslandLanding.PILL_IN_END); only then may the window go. */
    private static final float WINDOW_OUT_START = 0.70f;
    private static final float WINDOW_OUT_END = 0.90f;

    /** Keeps a little under the speed at which a critically damped spring passes its target. */
    private static final float VELOCITY_MARGIN = 0.9f;

    private IslandLandingMath() { }

    /**
     * The fling's velocity as far as the spring can take it without passing {@code to}; none if it
     * points away from there.
     */
    public static float launchVelocity(float velocity, float from, float to, float stiffness) {
        float distance = to - from;
        if (velocity * distance <= 0f) {
            return 0f;
        }
        float max = VELOCITY_MARGIN * (float) Math.sqrt(stiffness) * Math.abs(distance);
        return Math.signum(velocity) * Math.min(Math.abs(velocity), max);
    }

    /** Alpha of the app's window at {@code progress} of its shrinking. */
    public static float windowAlpha(float progress) {
        float out = (progress - WINDOW_OUT_START) / (WINDOW_OUT_END - WINDOW_OUT_START);
        return 1f - Math.max(0f, Math.min(1f, out));
    }

    /** On-screen corner radius of a window of the given size, on its way to the pill. */
    public static float cornerRadius(float startRadius, float maxRadius, float progress,
            float width, float height) {
        float radius = startRadius + (maxRadius - startRadius) * progress;
        return Math.min(radius, Math.min(width, height) / 2f);
    }
}
