package com.xj.winemu.sidebar;

import android.net.Uri;
import android.webkit.WebResourceResponse;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class SuperSteamWebLibrary {
    private static final String HOST = "appassets.androidplatform.net";
    private static final String PATH = "/gamehub-steam/library/";
    static final String HOME = "https://" + HOST + PATH;
    private static final String ART = "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/";
    private static final String STYLE = "*{box-sizing:border-box}html{color-scheme:dark}body{margin:0;"
        + "background:#121a28;color:#f0f5ff;font:16px system-ui,sans-serif}"
        + "main{max-width:1220px;margin:auto;padding:clamp(18px,4vw,42px)}"
        + "header{display:flex;align-items:end;justify-content:space-between;gap:16px;flex-wrap:wrap;margin-bottom:24px}"
        + "h1{margin:0;font-size:clamp(26px,4.5vw,48px)}p{color:#b4c3d5;margin:8px 0}"
        + "input{max-width:100%;padding:12px;background:#202e41;border:1px solid #50637a;border-radius:8px;font:inherit}"
        + "a{color:inherit;text-decoration:none}a:focus-visible,input:focus-visible{outline:3px solid #a8e9c9;outline-offset:3px}"
        + ".grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(min(100%,180px),1fr));gap:16px}"
        + ".tile{background:#202e41;border-radius:9px;overflow:hidden}.tile b{display:block;padding:12px;overflow-wrap:anywhere}"
        + "img{width:100%;display:block;aspect-ratio:460/215;object-fit:cover;background:#2a394d}"
        + ".detail{display:grid;grid-template-columns:minmax(0,440px) minmax(0,1fr);gap:28px;align-items:center}"
        + ".detail img{border-radius:10px}.crumb{display:inline-block;margin-bottom:24px;color:#b7d8ff}"
        + ".actions{display:flex;flex-wrap:wrap;gap:12px;margin-top:20px}.actions a{display:inline-flex;align-items:center;"
        + "min-height:46px;padding:0 18px;border-radius:8px;background:#283c54;font-weight:650}"
        + ".actions .primary{color:#09281b;background:#a8e9c9}[hidden]{display:none!important}"
        + "@media(max-width:620px){.detail{grid-template-columns:1fr}}";
    final Map<Integer, String> games;

    private SuperSteamWebLibrary(Map<Integer, String> games) {
        this.games = Collections.unmodifiableMap(games);
    }

    static SuperSteamWebLibrary load(long account) throws Exception {
        if (account != SuperSteamWebSession.currentAccount()) throw new IllegalStateException("Steam account changed");
        Class<?> service = Class.forName("com.xj.steam.api.ISteamService");
        Class<?> companion = Class.forName(service.getName() + "$Companion");
        Object steam = companion.getMethod("a").invoke(service.getField("a").get(null));
        Method list = service.getMethod("f", boolean.class, Class.forName("kotlin.coroutines.Continuation"));
        Object result = SuperSteamWebSession.await(steam, list, 60, true);
        if (!(result instanceof List<?>) || account != SuperSteamWebSession.currentAccount()) {
            throw new IllegalStateException("Steam library unavailable");
        }
        Class<?> game = Class.forName("com.xj.steam.api.bean.SteamGame");
        Method id = game.getMethod("getAppid");
        Method name = game.getMethod("getName");
        Map<Integer, String> unique = new HashMap<>();
        for (Object entry : (List<?>) result) {
            if (!game.isInstance(entry)) continue;
            int appId = (Integer) id.invoke(entry);
            String title = (String) name.invoke(entry);
            if (appId > 0 && title != null && !title.trim().isEmpty()) unique.putIfAbsent(appId, title);
        }
        List<Map.Entry<Integer, String>> sorted = new ArrayList<>(unique.entrySet());
        sorted.sort(Map.Entry.<Integer, String>comparingByValue(String.CASE_INSENSITIVE_ORDER)
            .thenComparing(Comparator.comparingInt(Map.Entry::getKey)));
        Map<Integer, String> games = new LinkedHashMap<>();
        for (Map.Entry<Integer, String> entry : sorted) games.put(entry.getKey(), entry.getValue());
        return new SuperSteamWebLibrary(games);
    }

    static boolean owns(Uri uri) {
        return "https".equals(uri.getScheme()) && HOST.equals(uri.getHost())
            && uri.getUserInfo() == null && uri.getPort() == -1;
    }

    static boolean owns(String url) {
        return url != null && owns(Uri.parse(url));
    }

    static int appId(Uri uri) {
        String path = uri.getPath();
        if (!owns(uri) || path == null || !path.startsWith(PATH)) return 0;
        String id = path.substring(PATH.length());
        if (!id.matches("[1-9][0-9]{0,9}")) return 0;
        long value = Long.parseLong(id);
        return value <= Integer.MAX_VALUE ? (int) value : 0;
    }

    WebResourceResponse page(Uri uri) {
        int id = appId(uri);
        String title = games.get(id);
        String body;
        if (PATH.equals(uri.getPath())) body = listing();
        else if (title != null) body = details(id, title);
        else body = "<main><h1>Game unavailable</h1><a href='" + HOME + "'>Back to library</a></main>";
        String html = "<!doctype html><html lang='en'><meta charset='utf-8'>"
            + "<meta name='viewport' content='width=device-width, initial-scale=1'><title>"
            + (title == null ? "Steam Library" : escape(title)) + "</title><style>"
            + STYLE + "</style><body>" + body + "</body></html>";
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", "no-store");
        headers.put("Referrer-Policy", "no-referrer");
        headers.put("Cross-Origin-Resource-Policy", "same-origin");
        headers.put("Content-Security-Policy", "default-src 'none'; script-src 'unsafe-inline';"
            + " style-src 'unsafe-inline'; img-src https://shared.fastly.steamstatic.com;"
            + " base-uri 'none'; frame-ancestors 'none'; form-action 'none'");
        return new WebResourceResponse("text/html", "UTF-8", 200, "OK", headers,
            new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)));
    }

    private String listing() {
        StringBuilder html = new StringBuilder("<main><header><div><h1>Steam Library</h1><p>")
            .append(games.size()).append(games.size() == 1 ? " game" : " games")
            .append("</p></div><input id='search' type='search' aria-label='Search games' ")
            .append("placeholder='Search games' autocomplete='off'></header><div class='grid'>");
        for (Map.Entry<Integer, String> game : games.entrySet()) {
            int id = game.getKey();
            html.append("<a class='tile' href='").append(HOME).append(id).append("'>")
                .append(image(id, true)).append("<b>").append(escape(game.getValue())).append("</b></a>");
        }
        html.append("</div><p id='empty' hidden>No matching games.</p>");
        if (games.isEmpty()) html.append("<p>Steam returned an empty library. Use Refresh to check again.</p>");
        return html.append("<script>"
            + "const search=document.getElementById('search'),tiles=[...document.querySelectorAll('.tile')];"
            + "search.value=sessionStorage.getItem('library-search')||'';"
            + "function filter(){const q=search.value.trim().toLowerCase();let shown=0;"
            + "for(const tile of tiles){tile.hidden=!tile.textContent.toLowerCase().includes(q);if(!tile.hidden)shown++;}"
            + "document.getElementById('empty').hidden=shown>0||tiles.length===0;"
            + "sessionStorage.setItem('library-search',search.value);}"
            + "search.addEventListener('input',filter);filter();"
            + "</script></main>").toString();
    }

    private String details(int id, String title) {
        boolean installed = SuperSteamWebActions.installed(id);
        return "<main><a class='crumb' href='" + HOME + "'>← Steam Library</a><section class='detail'>"
            + image(id, false) + "<div><h1>" + escape(title) + "</h1>"
            + "<div class='actions'><a class='primary' id='super-gamehub-action' href='steam://"
            + (installed ? "run/" : "install/") + id + "'>" + (installed ? "Play" : "Install")
            + "</a><a href='https://store.steampowered.com/app/" + id
            + "/'>Store Page</a></div></div></section></main>";
    }

    private static String image(int id, boolean lazy) {
        return "<img" + (lazy ? " loading='lazy'" : "") + " width='460' height='215' alt='' src='"
            + ART + id + "/header.jpg'>";
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
