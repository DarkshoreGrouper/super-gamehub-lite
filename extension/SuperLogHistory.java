package com.xj.winemu.sidebar;

import java.util.Queue;
import java.util.concurrent.atomic.AtomicReference;

/** Shares the active WinEmu Log Server history with the sidebar. */
public final class SuperLogHistory {
    private static final AtomicReference<Queue<String>> active = new AtomicReference<>();

    private SuperLogHistory() {}

    public static void attach(Queue<String> entries) {
        active.set(entries);
    }

    public static void detach(Queue<String> entries) {
        active.compareAndSet(entries, null);
    }

    /** Null means the server is unavailable. An empty string means it has no entries yet. */
    static String snapshot() {
        Queue<String> entries = active.get();
        if (entries == null) {
            return null;
        }

        StringBuilder text = new StringBuilder();
        for (String line : entries.toArray(new String[0])) {
            if (text.length() > 0) {
                text.append('\n');
            }
            text.append(line);
        }
        return text.toString();
    }
}
