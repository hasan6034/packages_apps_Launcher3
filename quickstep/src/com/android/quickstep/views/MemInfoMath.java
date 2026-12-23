/*
 * SPDX-FileCopyrightText: 2026 AlphaDroid
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.quickstep.views;

/** Pure arithmetic for {@link MemInfoView}, kept free of Android types so it runs on the host. */
public final class MemInfoMath {
    private static final long GIB = 1024L * 1024 * 1024;
    private static final int[] KNOWN_RAM_GB = {1, 2, 3, 4, 6, 8, 10, 12, 16, 24, 32, 48, 64};

    private MemInfoMath() {}

    /**
     * The marketed RAM size for {@code totalBytes} (ActivityManager.MemoryInfo.totalMem): the
     * smallest known size that holds it, since the kernel keeps part of the RAM to itself.
     */
    public static int roundToKnownRamGb(long totalBytes) {
        if (totalBytes <= 0) return KNOWN_RAM_GB[0];
        double gb = totalBytes / (double) GIB;
        for (int size : KNOWN_RAM_GB) {
            if (gb <= size) return size;
        }
        return KNOWN_RAM_GB[KNOWN_RAM_GB.length - 1];
    }
}
