package com.xj.winemu.sidebar;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.ByteArrayInputStream;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

public final class SuperSteamWebActivity extends Activity {
    private static final String COMMUNITY = "steamcommunity.com";
    private static final String STORE = "store.steampowered.com";
    private static final String[] COOKIE_ORIGINS = {"https://" + COMMUNITY, "https://" + STORE};
    private static final String COOKIE_NAME = "steamLoginSecure";
    private static final Pattern APP = Pattern.compile("^/app/([1-9][0-9]{0,9})(?:/|$)");
    private static final Pattern STATS = Pattern.compile(
        "^/(?:stats/|(?:id|profiles)/[^/]+/(?:stats|gamecards)/)([1-9][0-9]{0,9})(?:/|$)");
    private static final Pattern STEAM_PAGE = Pattern.compile(
        "^steam://(store|nav/games/details)/([1-9][0-9]{0,9})/?$");
    private static final Pattern STEAM_ACTION = Pattern.compile(
        "^steam://(?:install|run|rungameid)/([1-9][0-9]{0,9})/?$");
    private static final Executor LIBRARY_WORK = Executors.newSingleThreadExecutor();
    private static final Executor SESSION_WORK = Executors.newSingleThreadExecutor();

    private FrameLayout body;
    private TextView status;
    private Button forward;
    private WebView web;
    private volatile long account;
    private volatile SuperSteamWebLibrary library;
    private boolean loadingLibrary;
    private String pendingStoreUrl;
    private String lastStoreUrl;
    private int sessionGeneration;
    private boolean signingIn;
    private boolean signedIn;
    private boolean openingGame;
    private String loginCookie;
    private String sessionCookie;

    public static void bind(View root) {
        int id = root.getResources().getIdentifier("super_steam_web", "id", root.getContext().getPackageName());
        View entry = id == 0 ? null : root.findViewById(id);
        if (entry == null) return;
        if (entry instanceof Button) SuperSteamStore.style((Button) entry, 0x665a6375);
        entry.setOnClickListener(view -> {
            Context context = view.getContext();
            while (context instanceof ContextWrapper && !(context instanceof Activity)) {
                Context parent = ((ContextWrapper) context).getBaseContext();
                if (parent == context) break;
                context = parent;
            }
            if (context instanceof Activity) context.startActivity(new Intent(context, SuperSteamWebActivity.class));
        });
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xff121a28);
        page.addView(createTopBar(), new LinearLayout.LayoutParams(-1, -2));

        body = new FrameLayout(this);
        status = new TextView(this);
        status.setPadding(dp(20), dp(14), dp(20), dp(14));
        status.setTextColor(Color.WHITE);
        status.setTextSize(15);
        status.setGravity(Gravity.CENTER);
        status.setBackgroundColor(0xff121a28);
        body.addView(status, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        page.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(page);

        startSession();
    }

    @Override
    protected void onResume() {
        super.onResume();
        openingGame = false;
        if (account != SuperSteamWebSession.currentAccount()) {
            startSession();
        } else if (web != null) {
            updatePageAction(web.getUrl());
        }
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused) return;
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController insets = getWindow().getInsetsController();
            if (insets != null) {
                insets.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                insets.hide(WindowInsets.Type.systemBars());
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
        }
    }

    @Override
    protected void onDestroy() {
        sessionGeneration++;
        destroyWeb();
        clearOwnedCookies();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        pendingStoreUrl = null;
        if (web != null && web.canGoBack()) {
            status.setVisibility(View.GONE);
            web.goBack();
        } else {
            finish();
        }
    }

    private View createTopBar() {
        try {
            Class<?> type = Class.forName("com.xj.common.view.CommonTopBarView");
            View topBar = (View) type.getConstructor(Context.class).newInstance(this);
            type.getMethod("setTitle", String.class).invoke(topBar, "Steam Web");
            type.getMethod("setDisableDeviceClick", boolean.class).invoke(topBar, true);
            View back = topBar.findViewById(resourceId("fl_open_nav"));
            back.setContentDescription("Back");
            back.setFocusable(true);
            back.setOnClickListener(view -> onBackPressed());
            ViewGroup controls = topBar.findViewById(resourceId("ll_right_top_status"));
            addWebControls(controls);
            return topBar;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            LinearLayout topBar = new LinearLayout(this);
            topBar.setGravity(Gravity.CENTER_VERTICAL);
            topBar.addView(button("←", "Back", this::onBackPressed), new LinearLayout.LayoutParams(dp(44), dp(48)));
            TextView title = new TextView(this);
            title.setText("Steam Web");
            title.setTextColor(Color.WHITE);
            title.setTextSize(17);
            topBar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            addWebControls(topBar);
            return topBar;
        }
    }

    private void addWebControls(ViewGroup controls) {
        forward = button("→", "Forward", () -> {
            if (web != null && web.canGoForward()) {
                pendingStoreUrl = null;
                status.setVisibility(View.GONE);
                web.goForward();
            }
        });
        forward.setEnabled(false);
        controls.addView(forward, 0, new LinearLayout.LayoutParams(dp(44), dp(44)));
        controls.addView(button("↻", "Refresh", this::refresh), 1,
            new LinearLayout.LayoutParams(dp(44), dp(44)));
    }

    private Button button(String text, String label, Runnable action) {
        Button button = new Button(this);
        button.setText(text);
        button.setContentDescription(label);
        button.setTextColor(Color.WHITE);
        button.setTextSize(21);
        button.setMinimumWidth(0);
        button.setMinWidth(0);
        button.setMinimumHeight(0);
        button.setMinHeight(0);
        button.setPadding(0, 0, 0, 0);
        SuperSteamStore.style(button, 0x665a6375);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private int dp(int size) {
        return Math.round(size * getResources().getDisplayMetrics().density);
    }

    private int resourceId(String name) {
        return getResources().getIdentifier(name, "id", getPackageName());
    }

    private void refresh() {
        if (web == null || account != SuperSteamWebSession.currentAccount()) {
            startSession();
        } else if (pendingStoreUrl != null) {
            openStore(pendingStoreUrl);
        } else if (web.getUrl() == null || SuperSteamWebLibrary.owns(web.getUrl())) {
            loadLibrary();
        } else if (!signedIn && lastStoreUrl != null) {
            openStore(lastStoreUrl);
        } else {
            status.setVisibility(View.GONE);
            web.reload();
        }
    }

    private void startSession() {
        sessionGeneration++;
        account = SuperSteamWebSession.currentAccount();
        signedIn = false;
        signingIn = false;
        loadingLibrary = false;
        pendingStoreUrl = null;
        lastStoreUrl = null;
        library = null;
        destroyWeb();
        clearOwnedCookies();
        if (account <= 0) {
            showStatus("Sign in to Steam in GameHub to open your library.");
            return;
        }
        try {
            createWeb();
            loadLibrary();
        } catch (RuntimeException exception) {
            destroyWeb();
            showStatus("Could not start Android WebView. Tap Refresh to retry.");
        }
    }

    private void loadLibrary() {
        if (loadingLibrary) return;
        loadingLibrary = true;
        int attempt = sessionGeneration;
        long requestedAccount = account;
        if (library == null) showStatus("Loading Steam library…");
        LIBRARY_WORK.execute(() -> {
            SuperSteamWebLibrary result = null;
            try {
                result = SuperSteamWebLibrary.load(requestedAccount);
            } catch (Exception ignored) {
                // Account data stays out of logs.
            }
            SuperSteamWebLibrary loaded = result;
            runOnUiThread(() -> {
                if (web == null || isFinishing() || isDestroyed() || sessionGeneration != attempt) return;
                if (requestedAccount != SuperSteamWebSession.currentAccount()) {
                    startSession();
                    return;
                }
                loadingLibrary = false;
                String url = web.getUrl();
                boolean libraryVisible = url == null || SuperSteamWebLibrary.owns(url);
                if (loaded == null) {
                    if (libraryVisible) showStatus("Could not load your Steam library. Tap Refresh to retry.");
                    return;
                }
                library = loaded;
                if (url == null) {
                    status.setVisibility(View.GONE);
                    web.loadUrl(SuperSteamWebLibrary.HOME);
                } else if (libraryVisible && pendingStoreUrl == null) {
                    status.setVisibility(View.GONE);
                    web.reload();
                }
            });
        });
    }

    private void openStore(String url) {
        pendingStoreUrl = url;
        if (signedIn) {
            loadStore();
            return;
        }
        if (signingIn) return;
        signingIn = true;
        showStatus("Connecting to the Steam Store…");
        int attempt = sessionGeneration;
        long requestedAccount = account;
        SESSION_WORK.execute(() -> {
            String token = null;
            try {
                token = SuperSteamWebSession.accessToken(requestedAccount);
            } catch (Exception ignored) {
                // Credentials and Steam response bodies stay out of logs.
            }
            String accessToken = token;
            runOnUiThread(() -> openSession(attempt, requestedAccount, accessToken));
        });
    }

    private boolean currentAttempt(int attempt, long requestedAccount) {
        return !isFinishing() && !isDestroyed() && sessionGeneration == attempt
            && requestedAccount == SuperSteamWebSession.currentAccount();
    }

    private void openSession(int attempt, long requestedAccount, String accessToken) {
        if (!currentAttempt(attempt, requestedAccount)) {
            if (!isFinishing() && !isDestroyed() && sessionGeneration == attempt) startSession();
            return;
        }
        if (accessToken == null || accessToken.isEmpty()) {
            signingIn = false;
            if (pendingStoreUrl == null) return;
            showStatus("Steam web sign-in failed. Tap Refresh to retry.");
            return;
        }
        loginCookie = COOKIE_NAME + "=" + Uri.encode(requestedAccount + "||" + accessToken);
        sessionCookie = "sessionid=" + UUID.randomUUID().toString().replace("-", "").substring(0, 24);
        writeCookies(attempt, requestedAccount, 0);
    }

    private void writeCookies(int attempt, long requestedAccount, int index) {
        if (!currentAttempt(attempt, requestedAccount)) {
            if (!isFinishing() && !isDestroyed() && sessionGeneration == attempt) startSession();
            return;
        }
        if (index == COOKIE_ORIGINS.length * 2) {
            signingIn = false;
            signedIn = true;
            if (pendingStoreUrl != null) loadStore();
            return;
        }
        boolean authentication = (index % 2 == 0);
        String cookie = authentication ? loginCookie : sessionCookie;
        String attributes = authentication ? "; Path=/; Secure; HttpOnly" : "; Path=/; Secure";
        CookieManager.getInstance().setCookie(COOKIE_ORIGINS[index / 2], cookie + attributes, accepted -> {
            if (Boolean.TRUE.equals(accepted)) {
                writeCookies(attempt, requestedAccount, index + 1);
            } else if (currentAttempt(attempt, requestedAccount)) {
                signingIn = false;
                clearOwnedCookies();
                if (pendingStoreUrl != null) showStatus("Steam web sign-in failed. Tap Refresh to retry.");
            }
        });
    }

    private void loadStore() {
        String url = pendingStoreUrl;
        pendingStoreUrl = null;
        lastStoreUrl = url;
        status.setVisibility(View.GONE);
        web.setVisibility(View.VISIBLE);
        web.loadUrl(url);
    }

    private void clearOwnedCookies() {
        if (loginCookie == null) return;
        CookieManager cookies = CookieManager.getInstance();
        for (String origin : COOKIE_ORIGINS) {
            String current = cookies.getCookie(origin);
            if (current == null) continue;
            for (String cookie : current.split("; ")) {
                if (cookie.equals(loginCookie)) {
                    cookies.setCookie(origin, COOKIE_NAME + "=; Max-Age=0; Path=/; Secure; HttpOnly");
                } else if (cookie.equals(sessionCookie)) {
                    cookies.setCookie(origin, "sessionid=; Max-Age=0; Path=/; Secure");
                }
            }
        }
        loginCookie = null;
        sessionCookie = null;
    }

    private void createWeb() {
        web = new WebView(this);
        web.setBackgroundColor(0xff121a28);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSupportMultipleWindows(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        web.setWebViewClient(new SteamPages());
        body.addView(web, 0, new FrameLayout.LayoutParams(-1, -1));
    }

    private void destroyWeb() {
        if (web != null) {
            body.removeView(web);
            web.destroy();
            web = null;
        }
        if (forward != null) forward.setEnabled(false);
    }

    private void showStatus(String message) {
        status.setText(message);
        status.setVisibility(View.VISIBLE);
    }

    private static boolean trusted(Uri uri) {
        if (!"https".equals(uri.getScheme()) || uri.getUserInfo() != null
                || (uri.getPort() != -1 && uri.getPort() != 443)) return false;
        String host = uri.getHost();
        return COMMUNITY.equals(host) || STORE.equals(host) || "help.steampowered.com".equals(host)
            || "login.steampowered.com".equals(host);
    }

    private static boolean loginPage(String url) {
        if (url == null) return false;
        Uri uri = Uri.parse(url);
        String path = uri.getPath();
        return "login.steampowered.com".equals(uri.getHost())
            || (path != null && (path.equals("/login") || path.startsWith("/login/")));
    }

    private static int gameAppId(Uri page) {
        if (!trusted(page) || page.getPath() == null) return 0;
        if (!STORE.equals(page.getHost()) && !COMMUNITY.equals(page.getHost())) return 0;
        int id = parseId(APP.matcher(page.getPath()));
        if (id != 0 || !COMMUNITY.equals(page.getHost())) return id;
        return parseId(STATS.matcher(page.getPath()));
    }

    private static int parseId(Matcher match) {
        if (!match.find()) return 0;
        long number = Long.parseLong(match.group(1));
        return number <= Integer.MAX_VALUE ? (int) number : 0;
    }

    private boolean nativeAction(WebView view, WebResourceRequest request) {
        if (!request.isForMainFrame() || !request.hasGesture() || openingGame
                || account != SuperSteamWebSession.currentAccount()) return true;
        String destination = request.getUrl().toString();
        String current = view.getUrl();
        if (current == null) return true;
        Uri page = Uri.parse(current);
        int id = parseId(STEAM_ACTION.matcher(destination));
        if (SuperSteamWebLibrary.owns(page)) {
            SuperSteamWebLibrary currentLibrary = library;
            if (id > 0 && id == SuperSteamWebLibrary.appId(page) && currentLibrary != null) {
                String title = currentLibrary.games.get(id);
                if (title != null) openGame(view, id, title);
            }
            return true;
        }
        if (!signedIn) return true;
        Matcher steamPage = STEAM_PAGE.matcher(destination);
        if (steamPage.matches()) {
            long targetId = Long.parseLong(steamPage.group(2));
            if (targetId <= Integer.MAX_VALUE) {
                String domain = "store".equals(steamPage.group(1)) ? STORE : COMMUNITY;
                view.loadUrl("https://" + domain + "/app/" + targetId + "/");
            }
            return true;
        }
        if (id <= 0) return true;
        if (gameAppId(page) != id) {
            if (!trusted(page) || !COMMUNITY.equals(page.getHost())
                    || page.getPath() == null || !page.getPath().matches(".*/games/?")) return true;
        }
        String title = view.getTitle();
        if (title == null || title.isEmpty() || gameAppId(page) != id) title = "Steam app " + id;
        else title = title.replaceFirst("^Steam Community\\s*::\\s*", "").replaceFirst("\\s+on Steam$", "").trim();
        openGame(view, id, title);
        return true;
    }

    private void openGame(WebView view, int id, String title) {
        openingGame = true;
        SuperSteamWebActions.open(this, account, id, title);
        // Allow another attempt if GameHub could not open the details activity.
        view.postDelayed(() -> openingGame = false, 800);
    }

    private void updatePageAction(String url) {
        if (web == null || url == null || !url.equals(web.getUrl())) return;
        Uri uri = Uri.parse(url);
        boolean local = SuperSteamWebLibrary.owns(uri);
        int id = local ? SuperSteamWebLibrary.appId(uri) : gameAppId(uri);
        if (id <= 0) return;
        boolean installed = SuperSteamWebActions.installed(id);
        String label = JSONObject.quote(installed ? "Play" : "Install");
        String href = JSONObject.quote("steam://" + (installed ? "run/" : "install/") + id);
        String urlLiteral = JSONObject.quote(url);
        if (local) {
            web.evaluateJavascript("(function(){if(location.href!==" + urlLiteral + ")return;"
                + "const button=document.getElementById('super-gamehub-action');if(!button)return;"
                + "button.href=" + href + ";button.textContent=" + label + ";})()", null);
            return;
        }
        web.evaluateJavascript("(function(){"
            + "if(location.href!==" + urlLiteral + ")return;"
            + "const label=" + label + ", href=" + href + ";"
            + "let button=document.getElementById('super-gamehub-action');"
            + "if(!button){"
            + " const links=Array.from(document.querySelectorAll('a[href^=\"steam://\"]'));"
            + " button=links.find(a=>/^steam:\\/\\/(install|run|rungameid)\\/" + id + "\\/?$/.test(a.getAttribute('href')));"
            + " if(!button){"
            + "  const title=document.querySelector('#appHubAppName,.apphub_AppName,.apphub_AppTitle,.gameLogoHolder h1');"
            + "  const container=title||document.querySelector('main,#responsive_page_template_content');"
            + "  if(!container)return;"
            + "  button=document.createElement('a');"
            + "  if(title)title.insertAdjacentElement('afterend',button);else container.prepend(button);"
            + " }"
            + " button.id='super-gamehub-action';"
            + "}"
            + "button.removeAttribute('onclick');button.removeAttribute('target');"
            + "button.href=href;"
            + "button.textContent=label;"
            + "button.setAttribute('aria-label',label+' in GameHub');"
            + "button.style.cssText='display:inline-flex;align-items:center;justify-content:center;"
            + "min-height:36px;padding:0 18px;margin:8px 10px;color:#fff;"
            + "background:#3977a8;border-radius:4px;font:600 15px Arial,sans-serif;text-decoration:none;';"
            + "})()", null);
    }

    private final class SteamPages extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            if (!SuperSteamWebLibrary.owns(request.getUrl())) return null;
            SuperSteamWebLibrary currentLibrary = library;
            if (request.isForMainFrame() && "GET".equals(request.getMethod()) && currentLibrary != null
                    && account == SuperSteamWebSession.currentAccount()) {
                return currentLibrary.page(request.getUrl());
            }
            return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri destination = request.getUrl();
            if (request.isForMainFrame() && account != SuperSteamWebSession.currentAccount()) {
                view.post(() -> {
                    if (view == web && !isFinishing()) startSession();
                });
                return true;
            }
            if ("steam".equals(destination.getScheme())) return nativeAction(view, request);
            if (request.isForMainFrame()) {
                boolean fromLibrary = SuperSteamWebLibrary.owns(view.getUrl());
                if (SuperSteamWebLibrary.owns(destination)) {
                    if (fromLibrary) {
                        pendingStoreUrl = null;
                        status.setVisibility(View.GONE);
                    }
                    return !fromLibrary;
                }
                if (!trusted(destination)) return true;
                if (fromLibrary && !signedIn) {
                    if (request.hasGesture() && STORE.equals(destination.getHost())) openStore(destination.toString());
                    return true;
                }
                if (STORE.equals(destination.getHost()) && !loginPage(destination.toString())) {
                    lastStoreUrl = destination.toString();
                }
                return false;
            }
            return !"https".equals(destination.getScheme());
        }

        @Override
        public void doUpdateVisitedHistory(WebView view, String url, boolean reload) {
            if (view != web) return;
            forward.setEnabled(view.canGoForward());
            updatePageAction(url);
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            if (view != web || !url.equals(view.getUrl())) return;
            forward.setEnabled(view.canGoForward());
            if (SuperSteamWebLibrary.owns(url)) {
                view.setVisibility(View.VISIBLE);
                updatePageAction(url);
            } else if (loginPage(url)) {
                signedIn = false;
                view.setVisibility(View.INVISIBLE);
                showStatus("Steam could not open the signed-in Store. Tap Refresh to retry.");
            } else {
                updatePageAction(url);
            }
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (view == web && request.isForMainFrame()) {
                showStatus("Could not load this Steam page. Tap Refresh to retry.");
            }
        }

        @Override
        public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
            if (view == web && request.isForMainFrame() && response.getStatusCode() == 401) {
                signedIn = false;
                view.setVisibility(View.INVISIBLE);
                showStatus("The Steam web session expired. Tap Refresh to reconnect.");
            }
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            if (view != web) return true;
            sessionGeneration++;
            destroyWeb();
            signedIn = false;
            signingIn = false;
            showStatus("Steam Web closed. Tap Refresh to reopen it.");
            return true;
        }
    }
}
