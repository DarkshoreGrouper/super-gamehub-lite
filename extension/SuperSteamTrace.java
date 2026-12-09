package com.xj.winemu.sidebar;

import android.util.Log;
import java.net.URI;
import java.util.Locale;

/** Launcher-only diagnostic messages. Never print headers, tokens or request bodies. */
public final class SuperSteamTrace {
    private static final String TAG = "SuperSteamTrace";
    private SuperSteamTrace() {}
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
            Log.i(TAG, "family appid=" + call(game,"getAppid") + " name=" + call(game,"getName")
                + " capsule=" + call(game,"getCapsuleFilename") + " icon=" + call(game,"getImgIconUrl"));
        } catch (Exception e) { Log.w(TAG,"family metadata unavailable"); }
    }
    public static void image(Object url) {
        Log.i(TAG,"image request " + safeUrl(url));
    }
    public static void imageStatus(int code) { Log.i(TAG,"image HTTP " + code); }
    public static void imageError(Object error) {
        if (error instanceof Throwable) {
            Throwable t=(Throwable)error;
            Log.w(TAG,"image failure " + t.getClass().getName());
            try { Log.w(TAG,"image status=" + call(t,"getStatusCode")); } catch(Exception ignored) {}
            if(t.getCause()!=null) Log.w(TAG,"image cause " + t.getCause().getClass().getName());
        }
    }
    public static void detailId(int id) { Log.i(TAG,"detail numeric id=" + id); }
    public static void detailString(Object id) {
        String s=String.valueOf(id);
        Log.i(TAG,"detail identifier=" + (s.matches("[0-9]{1,12}") ? s : "non-numeric length="+s.length()));
    }
    public static void detailResult(Object result) {
        if(result==null) { Log.i(TAG,"detail result null"); return; }
        Log.i(TAG,"detail result class=" + result.getClass().getName());
        try { Log.i(TAG,"detail result id=" + call(result,"getId")); } catch(Exception ignored) {}
        if(result instanceof Throwable) imageError(result);
    }
    public static void detailFailure(Object error) {
        if(error instanceof Throwable) {
            Throwable t=(Throwable)error;
            Log.w(TAG,"detail failure " + t.getClass().getName());
            if(t.getCause()!=null) Log.w(TAG,"detail cause " + t.getCause().getClass().getName());
        }
    }
    public static void request(Object call) {
        try {
            Object req=call(call,"getOriginalRequest");
            Object url=call(req,"url");
            String u=safeUrl(url);
            String l=u.toLowerCase(Locale.ROOT);
            if(l.contains("steam")||l.contains("game")||l.contains("detail")) Log.i(TAG,"HTTP start "+u);
        } catch(Exception ignored) {}
    }
    public static void response(Object response) {
        try {
            Object req=call(response,"request");
            String u=safeUrl(call(req,"url"));
            String l=u.toLowerCase(Locale.ROOT);
            if(l.contains("steam")||l.contains("game")||l.contains("detail")) Log.i(TAG,"HTTP end "+call(response,"code")+" "+u);
        } catch(Exception ignored) {}
    }
}
