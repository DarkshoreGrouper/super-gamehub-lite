package com.xj.winemu.sidebar;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class SuperStorageReport {
    private static final long MIN_ENTRY_BYTES = 64L * 1024 * 1024;
    private static final int MAX_ENTRIES = 45;

    static void show(Context context) {
        TextView text = new TextView(context);
        text.setText("Measuring app storage…");
        text.setTextIsSelectable(true);
        int padding = Math.round(16 * context.getResources().getDisplayMetrics().density);
        text.setPadding(padding, padding, padding, padding);
        ScrollView scroll = new ScrollView(context);
        scroll.addView(text);
        AlertDialog dialog = new AlertDialog.Builder(context)
            .setTitle("App storage")
            .setView(scroll)
            .setPositiveButton("Copy", null)
            .setNegativeButton("Close", null)
            .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            ClipboardManager clipboard = context.getSystemService(ClipboardManager.class);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("GameHub app storage", text.getText()));
            }
        });
        Thread worker = new Thread(() -> {
            String report = new SuperStorageReport().measure(context);
            text.post(() -> {
                if (dialog.isShowing()) {
                    text.setText(report);
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                }
            });
        }, "gamehub-storage-report");
        dialog.setOnDismissListener(ignored -> worker.interrupt());
        worker.start();
    }

    private final Set<String> hardLinks = new HashSet<>();
    private final ArrayList<Entry> entries = new ArrayList<>();
    private int skipped;

    private String measure(Context context) {
        Map<File, String> roots = new LinkedHashMap<>();
        roots.put(context.getDataDir(), "Internal data");
        for (File files : context.getExternalFilesDirs(null)) {
            if (files != null && files.getParentFile() != null) {
                roots.putIfAbsent(files.getParentFile(), "External app data");
            }
        }
        for (File obb : context.getObbDirs()) {
            if (obb != null && obb.isDirectory()) roots.putIfAbsent(obb, "External OBB");
        }
        StringBuilder report = new StringBuilder();
        long total = 0;
        for (Map.Entry<File, String> root : roots.entrySet()) {
            Size size = scan(root.getKey(), root.getValue(), 0);
            if (size.allocated == 0 && size.logical == 0) continue;
            total += size.allocated;
            report.append(root.getValue()).append("  ").append(size).append('\n');
        }
        report.insert(0, "Total measured on disk  " + format(total) + "\n\n");
        if (!entries.isEmpty()) {
            report.append("\nLargest paths (parent totals include their contents)\n");
            entries.sort(Comparator.comparingLong((Entry entry) -> entry.size.allocated).reversed());
            for (int i = 0; i < Math.min(entries.size(), MAX_ENTRIES); i++) {
                Entry entry = entries.get(i);
                report.append(entry.size).append("  ").append(entry.path).append('\n');
            }
        }
        if (skipped > 0) {
            report.append("\nSkipped ").append(skipped).append(" paths that changed or couldn’t be read.\n");
        }
        return report.toString();
    }

    private Size scan(File file, String label, int depth) {
        Size size = new Size();
        if (Thread.currentThread().isInterrupted()) return size;
        StructStat stat;
        try {
            stat = Os.lstat(file.getPath());
        } catch (ErrnoException | SecurityException error) {
            skipped++;
            return size;
        }
        boolean directory = OsConstants.S_ISDIR(stat.st_mode);
        if (!directory && !OsConstants.S_ISREG(stat.st_mode)) return size;
        if (!directory && stat.st_nlink > 1 && !hardLinks.add(stat.st_dev + ":" + stat.st_ino)) return size;
        size.allocated = Math.max(0L, stat.st_blocks) * 512;
        if (directory) {
            File[] children = file.listFiles();
            if (children == null) skipped++;
            else for (File child : children) {
                size.add(scan(child, label + "/" + child.getName(), depth + 1));
                if (Thread.currentThread().isInterrupted()) return size;
            }
        } else {
            size.logical = Math.max(0L, stat.st_size);
        }
        if (depth > 0 && depth <= 6 && Math.max(size.allocated, size.logical) >= MIN_ENTRY_BYTES) {
            entries.add(new Entry(label, size));
        }
        return size;
    }

    private static String format(long bytes) {
        return bytes >= 1024L * 1024 * 1024
            ? String.format(Locale.ROOT, "%.2f GiB", bytes / (1024.0 * 1024 * 1024))
            : String.format(Locale.ROOT, "%.1f MiB", bytes / (1024.0 * 1024));
    }

    private static final class Size {
        long allocated;
        long logical;

        void add(Size item) {
            allocated += item.allocated;
            logical += item.logical;
        }

        @Override public String toString() {
            return logical - allocated >= MIN_ENTRY_BYTES
                ? format(allocated) + " on disk (" + format(logical) + " file size)"
                : format(allocated);
        }
    }

    private static final class Entry {
        final String path;
        final Size size;

        Entry(String path, Size size) {
            this.path = path;
            this.size = size;
        }
    }
}
