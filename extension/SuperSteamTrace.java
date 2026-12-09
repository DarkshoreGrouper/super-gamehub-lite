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
        if(activity.getClass().getSimpleName().equals("GameDetailActivity")) detailActivity = new java.lang.ref.WeakReference<>(activity);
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

    private static final java.util.concurrent.ConcurrentHashMap<Integer,org.json.JSONObject> storeCache =
        new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<Integer,Long> storeFailures =
        new java.util.concurrent.ConcurrentHashMap<>();
    private static org.json.JSONObject storeData(int id) throws Exception {
        org.json.JSONObject cached = storeCache.get(id);
        if(cached != null) return cached;
        Long failed = storeFailures.get(id);
        if(failed != null && System.currentTimeMillis()-failed < 60000) return null;
        java.net.HttpURLConnection c = (java.net.HttpURLConnection)new java.net.URL(
            "https://store.steampowered.com/api/appdetails?appids="+id+"&l=english").openConnection();
        c.setConnectTimeout(5000); c.setReadTimeout(6000);
        try {
            if(c.getResponseCode()!=200) return null;
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            try(java.io.InputStream in=c.getInputStream()) {
                byte[] buf=new byte[8192];
                for(int n;(n=in.read(buf))!=-1;) {
                    if(bytes.size()+n>2097152) throw new java.io.IOException("Store response too large");
                    bytes.write(buf,0,n);
                }
            }
            org.json.JSONObject entry=new org.json.JSONObject(bytes.toString("UTF-8")).optJSONObject(String.valueOf(id));
            org.json.JSONObject data=entry!=null && entry.optBoolean("success") ? entry.optJSONObject("data") : null;
            if(data!=null && data.optInt("steam_appid")==id) {
                if(storeCache.size()>128) storeCache.clear();
                storeCache.put(id,data);
                record(false,"Steam Store metadata loaded appid="+id);
                return data;
            }
            return null;
        } finally {
            c.disconnect();
            if(!storeCache.containsKey(id)) {
                if(storeFailures.size()>128) storeFailures.clear();
                storeFailures.put(id,System.currentTimeMillis());
            }
        }
    }
    private static String header(org.json.JSONObject data) {
        if(data==null) return "";
        String url=data.optString("header_image","");
        try {
            URI u=URI.create(url);
            String host=u.getHost();
            if("https".equals(u.getScheme()) && host!=null &&
                (host.endsWith(".steamstatic.com") || host.endsWith(".akamaihd.net"))) return url;
        } catch(Exception ignored) {}
        return "";
    }
    // Invoked only after Glide receives a 404 for a standard Steam header.
    public static java.net.URL fallbackImage(java.net.URL original) {
        try {
            String host=original.getHost();
            if(!host.endsWith(".steamstatic.com")) return null;
            java.util.regex.Matcher m=java.util.regex.Pattern.compile(
                "^/(?:store_item_assets/steam/)?apps/([0-9]+)/header[.]jpg$").matcher(original.getPath());
            if(!m.matches()) return null;
            int id=Integer.parseInt(m.group(1));
            String replacement=header(storeData(id));
            if(replacement.isEmpty() || replacement.equals(original.toString())) return null;
            record(false,"Steam image fallback appid="+id+" "+safeUrl(replacement));
            return new java.net.URL(replacement);
        } catch(Exception e) {
            record(true,"Steam image fallback failed: "+e.getClass().getSimpleName());
            return null;
        }
    }
    // Keep the actual Steam app ID; never fabricate a positive GameHub catalog ID.
    // A missing catalog record is handled using a separate informational screen.
    private static final java.util.concurrent.ExecutorService fallbackExecutor =
        java.util.concurrent.Executors.newSingleThreadExecutor();
    public static void missingDetail(Object vm, Object identifier, Object entity) {
        try {
            if(entity==null || ((Number)call(entity,"getId")).intValue()>0) return;
            String idText=String.valueOf(identifier);
            if(!idText.matches("[1-9][0-9]{0,9}")) return;
            int id=Integer.parseInt(idText);
            android.app.Activity activity=detailActivity.get();
            if(activity==null || activity.isFinishing() || activity.isDestroyed()) return;
            if(!idText.equals(currentDetailId)) return;
            if(!missingShown.compareAndSet(false,true)) return;
            fallbackExecutor.execute(() -> {
                org.json.JSONObject data=null;
                try { data=storeData(id); } catch(Exception e) {
                    record(true,"Steam detail fallback failed: "+e.getClass().getSimpleName());
                }
                final org.json.JSONObject result=data;
                activity.runOnUiThread(() -> {
                    if(activity.isFinishing() || activity.isDestroyed() || detailActivity.get()!=activity
                       || !idText.equals(currentDetailId)) return;
                    showMissingDetail(activity,id,result);
                });
            });
        } catch(Exception e) { record(true,"Missing detail handler: "+e.getClass().getSimpleName()); }
    }
    private static volatile java.lang.ref.WeakReference<android.app.Activity> detailActivity =
        new java.lang.ref.WeakReference<>(null);
    private static volatile String currentDetailId="";
    private static final java.util.concurrent.atomic.AtomicBoolean missingShown =
        new java.util.concurrent.atomic.AtomicBoolean();
    public static void beginSteamDetail(int type, Object identifier) {
        currentDetailId=type==1 ? String.valueOf(identifier) : "";
        missingShown.set(false);
    }
    private static void showMissingDetail(android.app.Activity activity,int id,org.json.JSONObject data) {
        String name=data==null ? "Steam app "+id : data.optString("name","Steam app "+id);
        String description=data==null ? "" : android.text.Html.fromHtml(
            data.optString("short_description",""),android.text.Html.FROM_HTML_MODE_LEGACY).toString();
        new AlertDialog.Builder(activity).setTitle(name)
            .setMessage(description+"\n\nSteam App ID: "+id+
                "\nGameHub has no catalog entry for this game. Native installation controls are unavailable.")
            .setPositiveButton("Steam Store",(d,w)->{
                try { activity.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://store.steampowered.com/app/"+id+"/"))); }
                catch(Exception ignored) {}
                activity.finish();
            })
            .setNegativeButton("Back",(d,w)->activity.finish())
            .setOnCancelListener(d->activity.finish()).show();
        record(false,"Steam fallback detail displayed appid="+id);
    }

}
