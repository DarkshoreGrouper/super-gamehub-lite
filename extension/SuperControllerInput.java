package com.xj.winemu.sidebar;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Connects Wine's per-slot state to the diagnostics settings and UI-thread timer. */
public final class SuperControllerInput {
    static final String ENABLED_PREF = "controller_batching_enabled";
    static final String RATE_PREF = "controller_batching_rate_hz";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Set<SuperControllerBatcher> ACTIVE = new HashSet<>();
    private static final SuperMouseBatcher.Scheduler SCHEDULER = new SuperMouseBatcher.Scheduler() {
        public boolean postDelayed(Runnable task, long delay) { return MAIN.postDelayed(task, delay); }
        public void removeCallbacks(Runnable task) { MAIN.removeCallbacks(task); }
    };

    private static final long[] ANALOG_TOTALS = new long[2];
    private static long lastSampleAt;
    private static long lastReceived;
    private static long lastWritten;
    private static String liveCounts = "Sampling";

    private static SharedPreferences profile;
    private static boolean enabled;
    private static int rateHz = SuperControllerBatcher.DEFAULT_RATE_HZ;

    private SuperControllerInput() {}

    public static synchronized SuperControllerBatcher open(ByteBuffer buffer) {
        SuperControllerBatcher batcher = new SuperControllerBatcher(buffer, SCHEDULER);
        batcher.configure(enabled, rateHz);
        ACTIVE.add(batcher);
        lastSampleAt = 0;
        return batcher;
    }

    public static synchronized void close(SuperControllerBatcher batcher) {
        batcher.close();
        ACTIVE.remove(batcher);
        lastSampleAt = 0;
    }

    public static synchronized void selectProfile(Context context, String container, String gameRoot, String exe) {
        String identity = container + "\n" + gameRoot + "\n" + exe;
        UUID key = UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
        profile = context.getApplicationContext().getSharedPreferences("super_controller_" + key, Context.MODE_PRIVATE);
        configure(profile.getBoolean(ENABLED_PREF, false),
            profile.getInt(RATE_PREF, SuperControllerBatcher.DEFAULT_RATE_HZ));
    }

    static synchronized SharedPreferences profile() { return profile; }

    static synchronized void configure(boolean enabled, int rateHz) {
        SuperControllerInput.enabled = enabled;
        SuperControllerInput.rateHz = SuperMouseBatcher.isSupportedRateHz(rateHz)
            ? rateHz : SuperControllerBatcher.DEFAULT_RATE_HZ;
        lastSampleAt = 0;
        for (SuperControllerBatcher batcher : ACTIVE) {
            batcher.configure(enabled, SuperControllerInput.rateHz);
        }
    }

    static synchronized String liveSummary() {
        String status = enabled ? "ON @" + rateHz + " Hz" : "OFF";
        if (ACTIVE.isEmpty()) return "Controller " + status + "\nNo gamepad buffer";

        long now = SystemClock.uptimeMillis();
        long elapsed = now - lastSampleAt;
        if (lastSampleAt == 0 || elapsed >= 1000) {
            ANALOG_TOTALS[0] = 0;
            ANALOG_TOTALS[1] = 0;
            for (SuperControllerBatcher batcher : ACTIVE) batcher.addAnalogCounts(ANALOG_TOTALS);
            if (lastSampleAt == 0 || elapsed > 2500) {
                liveCounts = "Sampling";
            } else {
                long received = Math.round((ANALOG_TOTALS[0] - lastReceived) * 1000.0 / elapsed);
                long written = Math.round((ANALOG_TOTALS[1] - lastWritten) * 1000.0 / elapsed);
                liveCounts = "Axes/s: " + received + " in / " + written + " written";
            }
            lastReceived = ANALOG_TOTALS[0];
            lastWritten = ANALOG_TOTALS[1];
            lastSampleAt = now;
        }
        return "Controller " + status + "\n" + liveCounts;
    }

    static synchronized boolean isEnabled() { return enabled; }
    static synchronized int getRateHz() { return rateHz; }
}
