package com.xj.winemu.sidebar;

import android.app.Activity;
import android.app.Dialog;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

/** Dialog wrapper for the in-game log viewer. */
final class SuperLogViewer extends Dialog {
    SuperLogViewer(Activity activity) {
        super(activity, android.R.style.Theme_Material_Dialog_NoActionBar);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        SuperLogPanel content = new SuperLogPanel(getContext(), availableWidth(activity), this::dismiss);
        setContentView(content);
        Window window = getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setGravity(Gravity.CENTER);
        window.setDimAmount(0.64f);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        content.setFocusableInTouchMode(true);
        content.requestFocus();
    }

    @Override
    protected void onStart() {
        super.onStart();
        Activity owner = getOwnerActivity();
        DisplayMetrics metrics = getContext().getResources().getDisplayMetrics();
        View decor = owner == null ? null : owner.getWindow().getDecorView();
        int width = owner == null ? metrics.widthPixels : availableWidth(owner);
        int height = decor != null && decor.getHeight() > 0 ? decor.getHeight() : metrics.heightPixels;
        getWindow().setLayout(Math.min(dp(960), Math.max(1, width - dp(20))), Math.round(height * 0.88f));
    }

    private static int availableWidth(Activity activity) {
        View decor = activity.getWindow().getDecorView();
        return decor.getWidth() > 0 ? decor.getWidth() : activity.getResources().getDisplayMetrics().widthPixels;
    }

    private int dp(int value) {
        return SuperControls.dp(getContext(), value);
    }
}
