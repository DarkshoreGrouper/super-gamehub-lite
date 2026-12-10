package com.xj.winemu.sidebar;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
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
    private static final String STORE = "store.steampowered.com";
    private static final int PANEL = 0xff18202d;
    private static final Map<Activity, Dialog> OPEN_PAGES = new WeakHashMap<>();

    private SuperSteamStore() {}

    public static void bind(View header, String appId) {
        int id = header.getResources().getIdentifier("super_steam_store_page", "id",
            header.getContext().getPackageName());
        Button button = id == 0 ? null : header.findViewById(id);
        if (button == null) return;
        Activity activity = activityFrom(header.getContext());
        boolean available = activity != null && appId != null && appId.matches("[1-9][0-9]{0,9}");
        button.setVisibility(available ? View.VISIBLE : View.GONE);
        button.setOnClickListener(available ? view -> show(activity, appId) : null);
        button.setTag("NeedScrollToNest");
        if (available) style(button, 0x755a6375);
    }

    public static void close(Activity activity) {
        Dialog dialog = OPEN_PAGES.remove(activity);
        if (dialog != null) dialog.dismiss();
    }

    private static Activity activityFrom(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return (Activity) context;
            Context base = ((ContextWrapper) context).getBaseContext();
            if (base == context) break;
            context = base;
        }
        return null;
    }

    private static void show(Activity activity, String appId) {
        if (activity.isFinishing() || activity.isDestroyed() || OPEN_PAGES.containsKey(activity)) return;
        new StorePage(activity, "https://" + STORE + "/app/" + appId + "/").show();
    }

    private static int dp(Context context, int value) {
        return Math.round(context.getResources().getDisplayMetrics().density * value);
    }

    private static GradientDrawable background(Context context, int color) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(context, 8));
        return background;
    }

    private static void style(Button button, int color) {
        Context context = button.getContext();
        GradientDrawable focused = background(context, color);
        focused.setStroke(dp(context, 1), 0xff70aaff);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{android.R.attr.state_pressed}, background(context, 0xff4b5563));
        states.addState(new int[0], background(context, color));
        button.setBackground(states);
    }

    private static final class StorePage {
        private final Activity activity;
        private final String url;
        private final Dialog dialog;
        private final FrameLayout body;
        private final Button retry;
        private WebView web;

        StorePage(Activity activity, String url) {
            this.activity = activity;
            this.url = url;
            dialog = new Dialog(activity, android.R.style.Theme_Material_NoActionBar);
            LinearLayout panel = new LinearLayout(activity);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setBackground(background(activity, PANEL));
            panel.setClipToOutline(true);

            LinearLayout toolbar = new LinearLayout(activity);
            toolbar.setGravity(Gravity.CENTER_VERTICAL);
            toolbar.setPadding(dp(activity, 16), 0, dp(activity, 8), 0);
            TextView title = new TextView(activity);
            title.setText("Steam Store");
            title.setTextColor(Color.WHITE);
            title.setTextSize(16);
            toolbar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

            Button close = button("×");
            close.setContentDescription("Close Steam Store");
            close.setTextSize(24);
            close.setOnClickListener(view -> dialog.dismiss());
            toolbar.addView(close, new LinearLayout.LayoutParams(dp(activity, 44), dp(activity, 44)));
            panel.addView(toolbar, new LinearLayout.LayoutParams(-1, dp(activity, 52)));

            body = new FrameLayout(activity);
            retry = button("Could not open the Steam Store · Retry");
            retry.setOnClickListener(view -> load());
            body.addView(retry, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            panel.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));

            dialog.setContentView(panel);
            dialog.setOnDismissListener(ignored -> {
                destroyWeb();
                if (OPEN_PAGES.get(activity) == dialog) OPEN_PAGES.remove(activity);
            });
        }

        void show() {
            OPEN_PAGES.put(activity, dialog);
            dialog.show();
            Window window = dialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                window.setDimAmount(0.75f);
                View decor = activity.getWindow().getDecorView();
                int width = Math.max(decor.getWidth(), 1);
                int height = Math.max(decor.getHeight(), 1);
                window.setLayout(Math.round(width * 0.94f), Math.round(height * 0.91f));
            }
            load();
        }

        private Button button(String label) {
            Button button = new Button(activity);
            button.setText(label);
            button.setTextColor(Color.WHITE);
            button.setAllCaps(false);
            button.setMinWidth(0);
            button.setMinimumWidth(0);
            button.setPadding(dp(activity, 8), 0, dp(activity, 8), 0);
            style(button, 0x665a6375);
            return button;
        }

        private void load() {
            retry.setVisibility(View.GONE);
            if (web == null) {
                try {
                    web = new WebView(activity);
                } catch (RuntimeException error) {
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
                        return !"https".equals(destination.getScheme()) || (request.isForMainFrame()
                            && !STORE.equals(destination.getHost()));
                    }

                    @Override
                    public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                        if (request.isForMainFrame()) showError();
                    }

                    @Override
                    public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                                    WebResourceResponse response) {
                        if (request.isForMainFrame()) showError();
                    }

                    @Override
                    public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                        destroyWeb();
                        retry.setVisibility(View.VISIBLE);
                        return true;
                    }
                });
                body.addView(web, 0, new FrameLayout.LayoutParams(-1, -1));
            }
            web.setVisibility(View.VISIBLE);
            web.loadUrl(url);
        }

        private void showError() {
            if (web != null) web.setVisibility(View.GONE);
            retry.setVisibility(View.VISIBLE);
        }

        private void destroyWeb() {
            if (web == null) return;
            body.removeView(web);
            web.destroy();
            web = null;
        }
    }
}
