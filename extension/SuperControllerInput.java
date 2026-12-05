package com.xj.winemu.sidebar;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import java.nio.charset.StandardCharsets;

import java.nio.ByteBuffer;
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

    private static SharedPreferences profile;
    private static boolean enabled;
    private static int rateHz = SuperControllerBatcher.DEFAULT_RATE_HZ;

    private SuperControllerInput() {}

    public static synchronized SuperControllerBatcher open(ByteBuffer buffer) {
        SuperControllerBatcher batcher = new SuperControllerBatcher(buffer, SCHEDULER);
        batcher.configure(enabled, rateHz);
        ACTIVE.add(batcher);
        return batcher;
    }

    public static synchronized void close(SuperControllerBatcher batcher) {
        batcher.close();
        ACTIVE.remove(batcher);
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
        for (SuperControllerBatcher batcher : ACTIVE) {
            batcher.configure(enabled, SuperControllerInput.rateHz);
        }
    }

    static synchronized boolean isEnabled() { return enabled; }
    static synchronized int getRateHz() { return rateHz; }
}
