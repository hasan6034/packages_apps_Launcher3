/*
 * SPDX-FileCopyrightText: 2026 AlphaDroid
 * SPDX-License-Identifier: Apache-2.0
 */
import com.android.quickstep.util.IslandLandingMath;

public class IslandLandingMathTest {
    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    /** Critically damped spring from {@code from}, as both the window and the pill follow. */
    private static double at(float from, float to, float v, float stiffness, double t) {
        double w = Math.sqrt(stiffness);
        double x0 = from - to;
        return to + (x0 + (v + w * x0) * t) * Math.exp(-w * t);
    }

    public static void main(String[] args) {
        float k = IslandLandingMath.STIFFNESS_Y;
        check(IslandLandingMath.launchVelocity(-300f, 500f, 14f, k) == -300f, "a gentle fling is kept");
        check(IslandLandingMath.launchVelocity(300f, 500f, 14f, k) == 0f, "away from the island: from rest");
        check(IslandLandingMath.launchVelocity(-300f, 14f, 14f, k) == 0f, "already there");
        float capped = IslandLandingMath.launchVelocity(-20000f, 500f, 14f, k);
        check(capped < -300f && capped > -20000f, "a hard fling is capped");
        for (double t = 0; t < 3; t += 0.01) {
            check(at(500f, 14f, capped, k, t) >= 14f, "so it never flies past the camera");
        }
        check(IslandLandingMath.launchVelocity(9000f, 100f, 700f, k) > 0f, "either direction");

        check(IslandLandingMath.windowAlpha(0f) == 1f, "opaque at first");
        check(IslandLandingMath.windowAlpha(0.70f) == 1f, "opaque until the pill covers it");
        check(IslandLandingMath.windowAlpha(0.90f) == 0f, "then gone");
        check(IslandLandingMath.windowAlpha(1f) == 0f, "and stays gone");
        check(IslandLandingMath.END_PROGRESS > 0.90f && IslandLandingMath.END_PROGRESS < 1f,
                "the transition ends once nothing is left to see");

        check(IslandLandingMath.cornerRadius(100f, 126f, 0f, 1000f, 2000f) == 100f, "starts as it was");
        check(IslandLandingMath.cornerRadius(100f, 126f, 1f, 1000f, 2000f) == 126f, "ends as the pill's");
        check(IslandLandingMath.cornerRadius(100f, 126f, 1f, 370f, 115f) == 57.5f, "round ends at most");
        System.out.println("IslandLandingMath: velocity, no overshoot, fade, corner passed");
    }
}
