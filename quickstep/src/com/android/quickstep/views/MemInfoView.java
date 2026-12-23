/*
 * SPDX-FileCopyrightText: 2026 AlphaDroid
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.quickstep.views;

import static com.android.launcher3.util.Executors.MAIN_EXECUTOR;
import static com.android.launcher3.util.Executors.MODEL_EXECUTOR;

import android.app.ActivityManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.os.Debug;
import android.os.Handler;
import android.text.format.Formatter;
import android.util.AttributeSet;
import android.widget.TextView;

import com.android.internal.util.MemInfoReader;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.R;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Locale;

/**
 * The memory available and in total, shown above the recents actions, as A16 had it
 * (Home settings > General > Recents > Memory info).
 */
public class MemInfoView extends TextView {
    private static final long UPDATE_INTERVAL_MS = 3000;
    private static final String[] RUNNING_SERVICES_ACTIVITIES = {
        "com.android.settings.Settings$RunningServicesActivity",
        "com.android.settings.Settings$DevRunningServicesActivity",
    };

    private final ActivityManager mActivityManager;
    private final MemInfoReader mMemInfoReader = new MemInfoReader();
    private final String mText;
    private final String mTotal;
    private final Worker mWorker = new Worker(this);
    private Handler mHandler;

    public MemInfoView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mActivityManager = context.getSystemService(ActivityManager.class);
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        mActivityManager.getMemoryInfo(info);
        mTotal = MemInfoMath.roundToKnownRamGb(info.totalMem) + " GB";
        mText = context.getString(R.string.meminfo_text);
        setOnClickListener(v -> openRunningServices(v.getContext()));
    }

    /** Opens Settings' running services, which A17 names RunningServicesActivity. */
    private static void openRunningServices(Context context) {
        for (String activity : RUNNING_SERVICES_ACTIVITIES) {
            Intent intent = new Intent(Intent.ACTION_MAIN)
                    .setClassName("com.android.settings", activity)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            try {
                context.startActivity(intent);
                return;
            } catch (ActivityNotFoundException e) {
                // Try the next name; a missing screen must never take the launcher down.
            }
        }
    }

    /** The recents actions' alphas drive this; it stays gone while the user keeps it off. */
    @Override
    public void setVisibility(int visibility) {
        if (visibility == VISIBLE && !LauncherPrefs.RECENTS_MEMINFO.get(getContext())) {
            visibility = GONE;
        }
        super.setVisibility(visibility);
        if (visibility == VISIBLE) {
            start();
        } else {
            stop();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    private void start() {
        if (mHandler == null) {
            mHandler = MODEL_EXECUTOR.getHandler();
            mHandler.post(mWorker);
        }
    }

    private void stop() {
        if (mHandler != null) {
            mHandler.removeCallbacks(mWorker);
            mHandler = null;
        }
    }

    /** Memory used by processes the system would kill first: free for the user's next app. */
    private long backgroundMemory() {
        List<ActivityManager.RunningAppProcessInfo> processes =
                mActivityManager.getRunningAppProcesses();
        if (processes == null) return 0;
        int[] pids = new int[processes.size()];
        for (int i = 0; i < pids.length; i++) pids[i] = processes.get(i).pid;
        Debug.MemoryInfo[] infos = mActivityManager.getProcessMemoryInfo(pids);
        long total = 0;
        for (int i = 0; i < infos.length; i++) {
            if (processes.get(i).importance
                    == ActivityManager.RunningAppProcessInfo.IMPORTANCE_BACKGROUND) {
                total += infos[i].getTotalPss() * 1024L;
            }
        }
        return total;
    }

    private static final class Worker implements Runnable {
        private final WeakReference<MemInfoView> mView;

        Worker(MemInfoView view) {
            mView = new WeakReference<>(view);
        }

        @Override
        public void run() {
            MemInfoView view = mView.get();
            if (view == null || view.mHandler == null) return;
            view.mMemInfoReader.readMemInfo();
            long available = view.mMemInfoReader.getFreeSize()
                    + view.mMemInfoReader.getCachedSize() + view.backgroundMemory();
            String text = String.format(Locale.getDefault(), view.mText,
                    Formatter.formatShortFileSize(view.getContext(), available), view.mTotal);
            MAIN_EXECUTOR.getHandler().post(() -> view.setText(text));
            Handler handler = view.mHandler;
            if (handler != null) handler.postDelayed(this, UPDATE_INTERVAL_MS);
        }
    }
}
