package com.xj.winemu.sidebar;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.net.Uri;
import android.text.TextUtils;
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
import android.widget.TextView;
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
        StorePage page = new StorePage(activity, "https://" + STORE_HOST + "/app/" + appId + "/");
        page.show();
    }

    public static void close(Object target) {
        Dialog dialog = pages.remove((Activity) target);
        if (dialog != null) dialog.dismiss();
    }

    private static final class StorePage {
        private final Activity activity;
        private final String url;
        private final Dialog dialog;
        private final FrameLayout content;
        private final Button retry;
        private final Button action;
        private final int nativeActionId;
        private final int nativeLabelId;
        private WebView web;
        private final Runnable update = this::updateAction;

        StorePage(Activity activity, String url) {
            this.activity = activity;
            this.url = url;
            dialog = new Dialog(activity, android.R.style.Theme_Material_NoActionBar);
            nativeActionId = activity.getResources().getIdentifier(
                "download_cl", "id", activity.getPackageName());
            nativeLabelId = activity.getResources().getIdentifier(
                "btn_download", "id", activity.getPackageName());

            LinearLayout body = new LinearLayout(activity);
            body.setOrientation(LinearLayout.VERTICAL);
            LinearLayout toolbar = new LinearLayout(activity);
            toolbar.addView(button("Back", activity::finish));
            toolbar.addView(button("Debug", () -> SuperSteamTrace.showDebug(activity)));
            action = button("Loading game actions…", this::runNativeAction);
            toolbar.addView(action, new LinearLayout.LayoutParams(0, -2, 1));
            body.addView(toolbar);

            content = new FrameLayout(activity);
            retry = button("Steam page unavailable · Retry", this::load);
            content.addView(retry, new FrameLayout.LayoutParams(-2, -2, android.view.Gravity.CENTER));
            body.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
            dialog.setContentView(body);
            dialog.setOnCancelListener(d -> activity.finish());
            dialog.setOnDismissListener(d -> {
                content.removeCallbacks(update);
                destroyWeb();
                if (pages.get(activity) == dialog) pages.put(activity, null);
            });
        }

        void show() {
            dialog.show();
            dialog.getWindow().setLayout(-1, -1);
            pages.put(activity, dialog);
            updateAction();
            load();
        }

        private Button button(String label, Runnable click) {
            Button button = new Button(activity);
            button.setText(label);
            button.setAllCaps(false);
            button.setOnClickListener(v -> click.run());
            return button;
        }

        private View nativeAction() {
            View target = activity.findViewById(nativeActionId);
            return target != null && target.isShown() && target.isEnabled()
                && target.hasOnClickListeners() ? target : null;
        }

        private void updateAction() {
            View target = nativeAction();
            TextView label = target == null ? null : target.findViewById(nativeLabelId);
            CharSequence text = target == null ? "Loading game actions…" : "Game actions";
            if (label != null && label.isShown() && label.getText().length() > 0) {
                text = label.getText();
            }
            if (!TextUtils.equals(text, action.getText())) action.setText(text);
            action.setEnabled(target != null);
            content.postDelayed(update, 300);
        }

        private void runNativeAction() {
            View target = nativeAction();
            if (target == null) return;
            dialog.dismiss();
            target.performClick();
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
                        return !"https".equals(destination.getScheme())
                            || (request.isForMainFrame() && !STORE_HOST.equals(destination.getHost()));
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
