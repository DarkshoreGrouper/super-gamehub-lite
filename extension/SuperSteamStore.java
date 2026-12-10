package com.xj.winemu.sidebar;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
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
import android.widget.Toast;
import java.util.Map;
import java.util.WeakHashMap;

public final class SuperSteamStore {
    private static final String STORE_HOST = "store.steampowered.com";
    private static final Map<Activity, Dialog> pages = new WeakHashMap<>();

    private SuperSteamStore() {}

    public static void show(Object target) {
        Activity activity = (Activity) target;
        Intent intent = activity.getIntent();
        String appId = intent.getStringExtra("steamAppId");
        if (appId == null || !appId.matches("[1-9][0-9]{0,9}")
            || intent.getBooleanExtra("autoStartGame", false)
            || activity.isFinishing() || activity.isDestroyed() || pages.containsKey(activity)) {
            return;
        }

        pages.put(activity, null);
        StorePage page = new StorePage(activity, appId);
        page.show();
    }

    public static void close(Object target) {
        Dialog dialog = pages.remove((Activity) target);
        if (dialog != null) dialog.dismiss();
    }

    public static boolean isOpen(Object target) {
        Dialog dialog = pages.get(target);
        return dialog != null && dialog.isShowing();
    }

    public static void downloadResult(Object target, boolean launched, Object result) {
        Activity activity = (Activity) target;
        activity.runOnUiThread(() -> {
            if (!isOpen(activity)) return;
            boolean queued = "StartNewDownload".equals(result);
            SuperSteamTrace.storeDownloadResult(launched, queued, result);
            if (queued || launched) pages.get(activity).dismiss();
        });
    }

    private static final class StorePage {
        private final Activity activity;
        private final String appId;
        private final String url;
        private final Dialog dialog;
        private final FrameLayout content;
        private final Button retry;
        private WebView web;
        private String gameName;
        private long lastAction;

        StorePage(Activity activity, String appId) {
            this.activity = activity;
            this.appId = appId;
            this.url = "https://" + STORE_HOST + "/app/" + appId + "/";
            gameName = "Steam app " + appId;
            dialog = new Dialog(activity, android.R.style.Theme_Material_NoActionBar);

            LinearLayout body = new LinearLayout(activity);
            body.setOrientation(LinearLayout.VERTICAL);
            LinearLayout toolbar = new LinearLayout(activity);
            toolbar.addView(button("Back", activity::finish));
            toolbar.addView(button("Debug", () -> SuperSteamTrace.showDebug(activity)));
            Button action = button("Install / Play", this::runNativeAction);
            toolbar.addView(action, new LinearLayout.LayoutParams(0, -2, 1));
            body.addView(toolbar);

            content = new FrameLayout(activity);
            retry = button("Steam page unavailable · Retry", this::load);
            content.addView(retry, new FrameLayout.LayoutParams(-2, -2, android.view.Gravity.CENTER));
            body.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
            dialog.setContentView(body);
            dialog.setOnCancelListener(d -> activity.finish());
            dialog.setOnDismissListener(d -> {
                destroyWeb();
                if (pages.get(activity) == dialog) pages.put(activity, null);
            });
        }

        void show() {
            dialog.show();
            dialog.getWindow().setLayout(-1, -1);
            pages.put(activity, dialog);
            load();
        }

        private Button button(String label, Runnable click) {
            Button button = new Button(activity);
            button.setText(label);
            button.setAllCaps(false);
            button.setOnClickListener(v -> click.run());
            return button;
        }

        private void runNativeAction() {
            long now = SystemClock.elapsedRealtime();
            if (now - lastAction < 1200 || activity.isFinishing() || activity.isDestroyed()) return;
            lastAction = now;
            try {
                activity.getClass().getMethod("superLaunchSteamGame", String.class, String.class)
                    .invoke(activity, gameName,
                        "https://shared.steamstatic.com/store_item_assets/steam/apps/" + appId + "/header.jpg");
                SuperSteamTrace.storeAction(appId, null);
            } catch (ReflectiveOperationException e) {
                SuperSteamTrace.storeAction(appId, e);
                Toast.makeText(activity, "Could not open Steam game actions", Toast.LENGTH_SHORT).show();
            }
        }

        private boolean isGamePage(Uri destination) {
            java.util.List<String> path = destination.getPathSegments();
            return "https".equals(destination.getScheme()) && STORE_HOST.equals(destination.getHost())
                && path.size() >= 2 && "app".equals(path.get(0)) && appId.equals(path.get(1));
        }

        private boolean isGameAction(Uri destination) {
            String command = destination.getHost();
            return "steam".equals(destination.getScheme())
                && ("install".equals(command) || "run".equals(command) || "rungameid".equals(command))
                && ("/" + appId).equals(destination.getPath())
                && destination.getUserInfo() == null && destination.getPort() == -1
                && destination.getQuery() == null && destination.getFragment() == null;
        }

        private void load() {
            retry.setVisibility(View.GONE);
            if (web == null) {
                try {
                    web = new WebView(activity);
                } catch (RuntimeException e) {
                    retry.setVisibility(View.VISIBLE);
                    return;
                }
                WebSettings settings = web.getSettings();
                settings.setJavaScriptEnabled(true);
                settings.setDomStorageEnabled(true);
                settings.setAllowFileAccess(false);
                settings.setAllowContentAccess(false);
                settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
                web.setWebViewClient(new WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                        Uri destination = request.getUrl();
                        if (request.isForMainFrame() && request.hasGesture() && isGameAction(destination)) {
                            runNativeAction();
                            return true;
                        }
                        return !"https".equals(destination.getScheme())
                            || (request.isForMainFrame() && !STORE_HOST.equals(destination.getHost()));
                    }

                    @Override
                    public void onPageFinished(WebView view, String pageUrl) {
                        String title = view.getTitle();
                        if (title != null && isGamePage(Uri.parse(pageUrl)) && pageUrl.equals(view.getUrl())) {
                            String name = title.replaceFirst("(?i)\\s+on Steam$", "").trim();
                            if (!name.isEmpty()) gameName = name;
                        }
                    }

                    @Override
                    public void onReceivedError(WebView view, WebResourceRequest request,
                                                WebResourceError error) {
                        if (request.isForMainFrame()) showLoadError();
                    }

                    @Override
                    public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                                    WebResourceResponse error) {
                        if (request.isForMainFrame()) showLoadError();
                    }

                    @Override
                    public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                        destroyWeb();
                        retry.setVisibility(View.VISIBLE);
                        return true;
                    }
                });
                content.addView(web, 0, new FrameLayout.LayoutParams(-1, -1));
            }
            web.setVisibility(View.VISIBLE);
            web.loadUrl(url);
        }

        private void showLoadError() {
            web.setVisibility(View.GONE);
            retry.setVisibility(View.VISIBLE);
        }

        private void destroyWeb() {
            if (web == null) return;
            ViewGroup parent = (ViewGroup) web.getParent();
            if (parent != null) parent.removeView(web);
            web.destroy();
            web = null;
        }
    }
}
