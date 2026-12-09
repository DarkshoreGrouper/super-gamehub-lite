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
    public static void attachDebug(Object target) {
        if (!(target instanceof android.app.Activity)) return;
        android.app.Activity activity = (android.app.Activity) target;
        activity.runOnUiThread(() -> {
            View decor = activity.getWindow().getDecorView();
            decor.post(() -> installDebug(activity));
        });
    }
    private static void installDebug(android.app.Activity activity) {
        try {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            View decor = activity.getWindow().getDecorView();
            if (!(decor instanceof FrameLayout)) {
                record(true,"Unexpected activity decor: "+decor.getClass().getName());
                return;
            }
            FrameLayout root = (FrameLayout) decor;
            if (root.findViewWithTag(BUTTON_TAG) != null) return;
            Button button = new Button(activity);
            button.setTag(BUTTON_TAG);
            button.setText("Debug");
            button.setAllCaps(false);
            button.setTextColor(android.graphics.Color.WHITE);
            button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff245c73));
            button.setTextSize(14);
            button.setMinHeight(0);
            button.setMinimumHeight(0);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                dp(activity,96), dp(activity,48), Gravity.BOTTOM | Gravity.START);
            lp.bottomMargin = dp(activity,56);
            lp.leftMargin = dp(activity,20);
            button.setElevation(dp(activity,32));
            root.addView(button,lp);
            button.bringToFront();
            button.setOnClickListener(v -> showDebug(activity));
            record(false,"Steam debug button attached: "+activity.getClass().getSimpleName());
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
            if (l.endsWith("/card/getgamedetail")) {
                try {
                    Object peek = response.getClass().getMethod("peekBody", long.class).invoke(response, 65536L);
                    String raw = String.valueOf(call(peek, "string"));
                    record(false, "getGameDetail response length=" + raw.length());
                    Object parsed = new org.json.JSONTokener(raw).nextValue();
                    String summary = String.valueOf(publicFields(parsed, 0));
                    for (int i=0; i<Math.min(summary.length(),12000); i+=1000)
                        record(false, "getGameDetail JSON " + summary.substring(i,Math.min(i+1000,summary.length())));
                } catch(Exception e) {
                    record(true, "getGameDetail preview unavailable: " + e.getClass().getSimpleName());
                }
            }
        } catch(Exception ignored) {}
    }
    private static Object publicFields(Object value, int depth) throws org.json.JSONException {
        if (depth > 6) return "[depth limit]";
        if (value == null || value == org.json.JSONObject.NULL) return org.json.JSONObject.NULL;
        if (value instanceof org.json.JSONObject) {
            org.json.JSONObject in = (org.json.JSONObject)value, out = new org.json.JSONObject();
            java.util.Iterator<String> keys = in.keys();
            int count=0;
            while(keys.hasNext() && count++<80) {
                String key=keys.next();
                String k=key.toLowerCase(Locale.ROOT).replace("_","").replace("-","");
                if(k.matches(".*(token|secret|password|cookie|authorization|session|credential|email|phone|account|userid|steamid|signature|ticket|device|openid).*")) continue;
                Object v=in.opt(key);
                if(v==null || v==org.json.JSONObject.NULL) out.put(key,org.json.JSONObject.NULL);
                else if(v instanceof org.json.JSONObject || v instanceof org.json.JSONArray) out.put(key,publicFields(v,depth+1));
                else if(k.matches("id|appid|steamappid|gameid|localgameid|code|status|success|type|gametype|platform|errorcode|errno|count|total|fromsteamlib|result") && (v instanceof Number || v instanceof Boolean || String.valueOf(v).matches("-?[0-9]{1,15}|true|false"))) out.put(key,v);
                else if(k.matches("message|msg|error|errormessage") && String.valueOf(v).toLowerCase(Locale.ROOT).trim().matches("success|ok|not found|game not found|game does not exist|no data|failed|error|invalid appid|invalid game id|parameter error|invalid parameter|unsupported game")) out.put(key,v);
                else out.put(key,"["+v.getClass().getSimpleName()+", length="+String.valueOf(v).length()+"]");
            }
            return out;
        }
        if(value instanceof org.json.JSONArray) {
            org.json.JSONArray in=(org.json.JSONArray)value,out=new org.json.JSONArray();
            for(int i=0;i<Math.min(in.length(),5);i++) {
                Object v=in.opt(i);
                out.put(v instanceof org.json.JSONObject || v instanceof org.json.JSONArray ? publicFields(v,depth+1) : "[scalar]");
            }
            return out;
        }
        return "[non-object response]";
    }

}
