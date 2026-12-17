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
import java.io.IOException;
import java.nio.file.Files;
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
    private static final int PATH_OF_EXILE_APP_ID = 238960;
    private static final String STEAM_GAMES = "Steam/steamapps/common";
    private static final String PATH_OF_EXILE = "Path of Exile";
    private static final String PENDING_DELETE = ".super-poe-download-cleanup";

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
            .setNeutralButton("Remove partial PoE", null)
            .setNegativeButton("Close", null)
            .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            ClipboardManager clipboard = context.getSystemService(ClipboardManager.class);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("GameHub app storage", text.getText()));
            }
        });
        File games = new File(context.getFilesDir(), STEAM_GAMES);
        android.widget.Button cleanup = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        cleanup.setEnabled(false);
        cleanup.setOnClickListener(view -> new AlertDialog.Builder(context)
            .setTitle("Remove partial Path of Exile download?")
            .setMessage("This deletes the leftover Steam download for Path of Exile. "
                + "If you want to resume the Steam download later, keep these files.")
            .setNegativeButton("Keep files", null)
            .setPositiveButton("Delete files", (confirm, which) -> {
                cleanup.setEnabled(false);
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                text.setText("Removing partial Path of Exile files…");
                new Thread(() -> {
                    String result = removePartialPoe(context);
                    String report = new SuperStorageReport().measure(context);
                    text.post(() -> {
                        if (!dialog.isShowing()) return;
                        text.setText(result + "\n\n" + report);
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                        cleanup.setEnabled(hasPartialPoe(games));
                    });
                }, "gamehub-remove-partial-poe").start();
            })
            .show());
        Thread worker = new Thread(() -> {
            String report = new SuperStorageReport().measure(context);
            text.post(() -> {
                if (dialog.isShowing()) {
                    text.setText(report);
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                    cleanup.setEnabled(hasPartialPoe(games));
                }
            });
        }, "gamehub-storage-report");
        dialog.setOnDismissListener(ignored -> worker.interrupt());
        worker.start();
    }

    private static boolean hasPartialPoe(File games) {
        return new File(games, PATH_OF_EXILE).isDirectory()
            || new File(games, PENDING_DELETE).isDirectory();
    }

    private static String removePartialPoe(Context context) {
        try {
            File games = new File(context.getFilesDir().getCanonicalFile(), STEAM_GAMES);
            if (!games.getCanonicalFile().equals(games) || !games.isDirectory()) {
                return "Could not verify the Steam games folder.";
            }

            File game = new File(games, PATH_OF_EXILE);
            File pending = new File(games, PENDING_DELETE);
            if (!game.getCanonicalFile().equals(game) || !pending.getCanonicalFile().equals(pending)) {
                return "The Path of Exile folder resolves to an unexpected location.";
            }

            if (pending.isDirectory()) deleteTree(pending);
            if (!game.isDirectory()) return "No partial Path of Exile download remains.";
            if (new File(game, "Content.ggpk").exists()) {
                return "This folder contains a standalone Path of Exile installation.";
            }

            Class<?> type = Class.forName("com.xj.standalone.steam.core.SteamDownloadManager");
            Object manager = type.getField("a").get(null);
            if (Boolean.TRUE.equals(type.getMethod("t0", int.class).invoke(manager, PATH_OF_EXILE_APP_ID))) {
                return "Path of Exile is marked as installed. Uninstall it from the game library.";
            }
            Map<?, ?> tasks = (Map<?, ?>) type.getMethod("d0").invoke(manager);
            if (tasks.containsKey((long) PATH_OF_EXILE_APP_ID)
                || Boolean.TRUE.equals(type.getMethod("n0").invoke(manager))
                || Boolean.TRUE.equals(type.getMethod("u0", int.class).invoke(manager, PATH_OF_EXILE_APP_ID))) {
                return "Steam has an active download or a Path of Exile task. Cancel it before removing files.";
            }

            if (pending.exists()) return "An unexpected entry is blocking cleanup.";
            Os.rename(game.getPath(), pending.getPath());
            deleteTree(pending);
            return "Removed the partial Path of Exile download.";
        } catch (ReflectiveOperationException | ClassCastException error) {
            return "Could not verify whether the Steam download is safe to remove.";
        } catch (IOException | ErrnoException | SecurityException error) {
            return "Cleanup could not finish. You can retry from this window.";
        }
    }

    private static void deleteTree(File path) throws ErrnoException, IOException {
        if (OsConstants.S_ISDIR(Os.lstat(path.getPath()).st_mode)) {
            File[] children = path.listFiles();
            if (children == null) throw new IOException("Could not list download directory");
            for (File child : children) deleteTree(child);
        }
        Files.delete(path.toPath());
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
