package com.xj.winemu.sidebar;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.graphics.Typeface;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.regex.Pattern;

final class SuperSteamLogcat {
    private static final int MAX_LINES = 600;
    private static final int MAX_LINE_LENGTH = 1600;
    private static final int TIMEOUT_MS = 5000;
    private static final Pattern URL = Pattern.compile("(?i)\\b(?:https?|wss?)://[^\\s<>\"]+");
    private static final Pattern SECRET_FIELD = Pattern.compile(
        "(?i)\\b(?:[\\w-]*(?:authorization|cookie|password|passwd|token|secret|api[_-]?key|"
            + "credential|session[_-]?id|login[_-]?key|auth[_-]?code)[\\w-]*)[\"']?\\s*[:=]");
    private static final Pattern DEPOT_KEY = Pattern.compile(
        "(?i)(\\bdepotKey\\s*=\\s*)\\[[^\\]\\r\\n]*\\]");
    private static final Pattern LONG_VALUE = Pattern.compile(
        "(?i)(?<![\\w-])(?:[a-z0-9_-]{40,}|[a-f0-9]{32,}|7656119[0-9]{10})(?![\\w-])");

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Context context;
    private final TextView text;
    private final ScrollView scroll;
    private final Spinner filter;
    private AlertDialog dialog;
    private volatile java.lang.Process reader;
    private volatile boolean closed;

    private SuperSteamLogcat(Context context) {
        this.context = context;
        text = new TextView(context);
        text.setTextSize(12);
        text.setTypeface(Typeface.MONOSPACE);
        text.setTextIsSelectable(true);
        int pad = Math.round(12 * context.getResources().getDisplayMetrics().density);
        text.setPadding(pad, pad, pad, pad);
        scroll = new ScrollView(context);
        scroll.addView(text);
        filter = new Spinner(context);
        ArrayAdapter<String> options = new ArrayAdapter<>(context,
            android.R.layout.simple_spinner_item, new String[]{"Steam downloads", "All app logs"});
        options.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        filter.setAdapter(options);
    }

    static void show(Context context) {
        new SuperSteamLogcat(context).open();
    }

    private void open() {
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.addView(filter);
        int logHeight = context.getResources().getDisplayMetrics().heightPixels / 2;
        content.addView(scroll, new LinearLayout.LayoutParams(-1, logHeight));
        dialog = new AlertDialog.Builder(context)
            .setTitle("App logcat")
            .setView(content)
            .setPositiveButton("Copy", null)
            .setNeutralButton("Refresh", null)
            .setNegativeButton("Close", null)
            .create();
        dialog.setOnDismissListener(ignored -> {
            closed = true;
            java.lang.Process process = reader;
            if (process != null) process.destroy();
        });
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(ignored -> {
            ClipboardManager clipboard = context.getSystemService(ClipboardManager.class);
            if (clipboard != null) {
                ClipData clip = ClipData.newPlainText("App logcat", text.getText());
                if (android.os.Build.VERSION.SDK_INT >= 33) {
                    android.os.PersistableBundle extras = new android.os.PersistableBundle();
                    extras.putBoolean("android.content.extra.IS_SENSITIVE", true);
                    clip.getDescription().setExtras(extras);
                }
                clipboard.setPrimaryClip(clip);
                Toast.makeText(context, "Logcat copied", Toast.LENGTH_SHORT).show();
            }
        });
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(ignored -> refresh());
        filter.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                refresh();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        refresh();
    }

    private void refresh() {
        if (!dialog.getButton(AlertDialog.BUTTON_NEUTRAL).isEnabled()) return;
        boolean steamOnly = filter.getSelectedItemPosition() == 0;
        filter.setEnabled(false);
        text.setText("Reading app logs…");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(false);
        new Thread(() -> {
            String result = readLogcat(steamOnly);
            main.post(() -> {
                if (closed) return;
                text.setText(result);
                filter.setEnabled(true);
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(true);
                scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
            });
        }, "steam-logcat").start();
    }

    private String readLogcat(boolean steamOnly) {
        try {
            ProcessBuilder command = new ProcessBuilder(
                "/system/bin/logcat", "-d", "-b", "main", "-v", "threadtime",
                "--pid=" + Process.myPid());
            if (steamOnly) {
                command.command().addAll(java.util.Arrays.asList(
                    "SteamDownload:V", "SuperSteamDownload:V", "*:S"));
            } else {
                command.command().add("*:V");
            }
            java.lang.Process process = command.redirectErrorStream(true).start();
            reader = process;
            if (closed) process.destroy();
            Runnable timeout = process::destroy;
            main.postDelayed(timeout, TIMEOUT_MS);
            try {
                ArrayDeque<String> tail = new ArrayDeque<>();
                try (BufferedReader input = new BufferedReader(new InputStreamReader(
                    process.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = input.readLine()) != null) {
                        if (line.startsWith("---------") || line.trim().isEmpty()) continue;
                        if (tail.size() == MAX_LINES) tail.removeFirst();
                        tail.addLast(sanitize(line));
                    }
                }
                if (process.waitFor() != 0) return unavailable();
                return tail.isEmpty()
                    ? "No matching logs yet."
                    : String.join("\n", tail);
            } finally {
                main.removeCallbacks(timeout);
                reader = null;
                process.destroy();
            }
        } catch (IOException | SecurityException error) {
            return unavailable();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            return unavailable();
        }
    }

    static String sanitize(String line) {
        if (SECRET_FIELD.matcher(line).find()) return "[Credential-related log entry hidden]";
        String withoutKeys = DEPOT_KEY.matcher(line).replaceAll("$1[hidden]");
        String filtered = LONG_VALUE.matcher(URL.matcher(withoutKeys).replaceAll("[URL hidden]"))
            .replaceAll("[ID or secret hidden]");
        return filtered.length() <= MAX_LINE_LENGTH
            ? filtered : filtered.substring(0, MAX_LINE_LENGTH) + "…";
    }

    private static String unavailable() {
        return "Android could not read this app’s logcat. Steam Debug remains available.";
    }
}
