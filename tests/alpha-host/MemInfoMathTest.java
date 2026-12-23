/*
 * SPDX-FileCopyrightText: 2026 AlphaDroid
 * SPDX-License-Identifier: Apache-2.0
 */
import com.android.quickstep.views.MemInfoMath;

/** Host checks for how the recents memory info rounds the device's RAM, as A16 did. */
public class MemInfoMathTest {
    private static final long GIB = 1024L * 1024 * 1024;

    private static void check(boolean condition, String what) {
        if (!condition) throw new AssertionError(what);
    }

    public static void main(String[] args) {
        // The kernel reserves some RAM, so totalMem is below the marketed size.
        check(MemInfoMath.roundToKnownRamGb(15 * GIB) == 16, "15 GiB reads as 16 GB");
        check(MemInfoMath.roundToKnownRamGb(11 * GIB + GIB / 2) == 12, "11.5 GiB reads as 12 GB");
        check(MemInfoMath.roundToKnownRamGb(7 * GIB) == 8, "7 GiB reads as 8 GB");
        check(MemInfoMath.roundToKnownRamGb(5 * GIB) == 6, "5 GiB reads as 6 GB");
        check(MemInfoMath.roundToKnownRamGb(16 * GIB) == 16, "exactly 16 GiB stays 16");
        check(MemInfoMath.roundToKnownRamGb(100 * GIB) == 64, "beyond the table: largest size");
        check(MemInfoMath.roundToKnownRamGb(0) == 1, "unknown: 1 GB");
        check(MemInfoMath.roundToKnownRamGb(-5) == 1, "negative: 1 GB");
        System.out.println("MemInfoMath: 6/8/12/16 GB, exact, beyond table, unknown passed");
    }
}
