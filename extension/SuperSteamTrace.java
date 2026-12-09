package com.xj.winemu.sidebar;

import android.util.Log;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayDeque;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.net.URI;
import java.util.Locale;

/** Launcher-only diagnostic messages. Never print headers, tokens or request bodies. */
public final class SuperSteamTrace {
    private static final String TAG = "SuperSteamTrace";
    private SuperSteamTrace() {}
    private static final int MAX_LINES = 3000;
    private static final int MAX_CHARS = 240000;
    private static final ArrayDeque<String> lines = new ArrayDeque<>();
    private static int chars;
    private static final String BUTTON_TAG = "super-steam-temporary-debug";
    private static synchronized void record(boolean warning, String message) {
        String line = new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(new Date())
            + " " + (warning ? "W " : "I ") + message.replace('\n', ' ').replace('\r', ' ');
        if (line.length() > 1500) line = line.substring(0,1500);
        lines.addLast(line);
        chars += line.length() + 1;
        while (lines.size() > MAX_LINES || chars > MAX_CHARS) chars -= lines.removeFirst().length() + 1;
        if (warning) Log.w(TAG, message); else Log.i(TAG, message);
    }
    private static synchronized String snapshot() {
        return lines.isEmpty() ? "No Steam diagnostics yet." : String.join("\n", lines);
    }
    private static synchronized void clear() { lines.clear(); chars = 0; }
    private static int dp(Context c, int n) {
        return Math.round(n * c.getResources().getDisplayMetrics().density);
    }
    public static void attachDebug(Object fragment) {
        try {
            Object value = call(fragment, "getView");
            if (!(value instanceof View)) return;
            View view = (View) value;
            view.post(() -> {
                try {
                    if (!view.isAttachedToWindow()) {
                        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                            public void onViewAttachedToWindow(View v) {
                                v.removeOnAttachStateChangeListener(this);
                                v.post(() -> installDebug(v));
                            }
                            public void onViewDetachedFromWindow(View v) {}
                        });
                    } else installDebug(view);
                } catch (Exception e) {
                    record(true, "debug scheduling failed: " + e.getClass().getSimpleName());
                }
            });
        } catch (Exception e) { record(true,"debug button attach failed: "+e.getClass().getSimpleName()); }
    }
    private static void installDebug(View view) {
        try {
            android.view.ViewGroup root = view instanceof android.view.ViewGroup
                ? (android.view.ViewGroup) view : null;
            if (root == null || root.findViewWithTag(BUTTON_TAG) != null) return;
            if (view.getParent() instanceof FrameLayout && ((FrameLayout)view.getParent()).findViewWithTag(BUTTON_TAG) != null) return;
            if (!(root instanceof FrameLayout)) {
                android.view.ViewParent parent = view.getParent();
                if (!(parent instanceof android.view.ViewGroup)) return;
                android.view.ViewGroup group = (android.view.ViewGroup) parent;
                int index = group.indexOfChild(view);
                if (index < 0) return;
                android.view.ViewGroup.LayoutParams original = view.getLayoutParams();
                FrameLayout wrapper = new FrameLayout(view.getContext());
                group.removeViewAt(index);
                group.addView(wrapper, index, original);
                wrapper.addView(view, new FrameLayout.LayoutParams(-1, -1));
                root = wrapper;
            }
            Button button = new Button(root.getContext());
            button.setTag(BUTTON_TAG);
            button.setText("Debug");
            button.setAllCaps(false);
            button.setTextSize(12);
            button.setMinHeight(0);
            button.setMinimumHeight(0);
            button.setPadding(dp(root.getContext(),12),0,dp(root.getContext(),12),0);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, dp(root.getContext(),42),
                Gravity.BOTTOM | Gravity.END);
            lp.bottomMargin = dp(root.getContext(),16);
            lp.rightMargin = dp(root.getContext(),16);
            button.setElevation(dp(root.getContext(),24));
            root.addView(button,lp);
            button.bringToFront();
            button.setOnClickListener(v -> showDebug(v.getContext()));
            record(false,"Steam debug button attached");
        } catch (Exception e) { record(true,"debug button install failed: "+e.getClass().getSimpleName()); }
    }
    private static void showDebug(Context context) {
        ScrollView scroll = new ScrollView(context);
        TextView text = new TextView(context);
        text.setTextSize(12);
        text.setTypeface(Typeface.MONOSPACE);
        text.setTextIsSelectable(true);
        int pad = dp(context,12);
        text.setPadding(pad,pad,pad,pad);
        text.setText(snapshot());
        scroll.addView(text);
        AlertDialog dialog = new AlertDialog.Builder(context)
            .setTitle("Steam debug log")
            .setView(scroll)
            .setPositiveButton("Copy",null)
            .setNeutralButton("Clear",null)
            .setNegativeButton("Close",null)
            .create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String current = snapshot();
                ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("Steam debug log",current));
                    Toast.makeText(context,"Log copied",Toast.LENGTH_SHORT).show();
                }
            });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                clear(); text.setText(snapshot());
            });
        });
        dialog.show();
    }

    private static Object call(Object o, String name) throws Exception {
        return o.getClass().getMethod(name).invoke(o);
    }
    private static String safeUrl(Object value) {
        try {
            URI u = URI.create(String.valueOf(value));
            String path = u.getPath();
            if (path == null) path = "";
            path = path.replaceAll("(?i)[a-f0-9]{40,}", "[hash]");
            return u.getScheme() + "://" + u.getHost() + path;
        } catch (Exception e) { return "[invalid URL]"; }
    }
    public static void family(Object game) {
        try {
            record(false, "family appid=" + call(game,"getAppid") + " name=" + call(game,"getName")
                + " capsule=" + call(game,"getCapsuleFilename") + " icon=" + call(game,"getImgIconUrl"));
        } catch (Exception e) { record(true, "family metadata unavailable"); }
    }
    public static void image(Object url) {
        record(false, "image request " + safeUrl(url));
    }
    public static void imageStatus(int code) { record(false, "image HTTP " + code); }
    public static void imageError(Object error) {
        if (error instanceof Throwable) {
            Throwable t=(Throwable)error;
            record(true, "image failure " + t.getClass().getName());
            try { record(true, "image status=" + call(t,"getStatusCode")); } catch(Exception ignored) {}
            if(t.getCause()!=null) record(true, "image cause " + t.getCause().getClass().getName());
        }
    }
    public static void detailId(int id) { record(false, "detail numeric id=" + id); }
    public static void detailString(Object id) {
        String s=String.valueOf(id);
        record(false, "detail identifier=" + (s.matches("[0-9]{1,12}") ? s : "non-numeric length="+s.length()));
    }
    public static void detailResult(Object result) {
        if(result==null) { record(false, "detail result null"); return; }
        record(false, "detail result class=" + result.getClass().getName());
        try { record(false, "detail result id=" + call(result,"getId")); } catch(Exception ignored) {}
        if(result instanceof Throwable) imageError(result);
    }
    public static void detailFailure(Object error) {
        if(error instanceof Throwable) {
            Throwable t=(Throwable)error;
            record(true, "detail failure " + t.getClass().getName());
            if(t.getCause()!=null) record(true, "detail cause " + t.getCause().getClass().getName());
        }
    }
    public static void request(Object call) {
        try {
            Object req=call(call,"getOriginalRequest");
            Object url=call(req,"url");
            String u=safeUrl(url);
            String l=u.toLowerCase(Locale.ROOT);
            if(l.contains("steam")||l.contains("game")||l.contains("detail")) record(false, "HTTP start "+u);
        } catch(Exception ignored) {}
    }
    public static void response(Object response) {
        try {
            Object req=call(response,"request");
            String u=safeUrl(call(req,"url"));
            String l=u.toLowerCase(Locale.ROOT);
            if(l.contains("steam")||l.contains("game")||l.contains("detail")) record(false, "HTTP end "+call(response,"code")+" "+u);
        } catch(Exception ignored) {}
    }
}
