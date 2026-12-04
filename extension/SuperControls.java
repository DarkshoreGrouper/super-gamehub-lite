package com.xj.winemu.sidebar;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Switch;
import android.widget.TextView;

final class SuperControls {
    static final int CANVAS = 0xff14171f;
    static final int PANEL = 0xff20242f;
    static final int INSET = 0xff151923;
    static final int EDGE = 0xff363e50;
    static final int TEXT = 0xfff3f5fa;
    static final int MUTED = 0xffb7c0d1;
    static final int ACCENT = 0xff8edce9;

    private SuperControls() {}

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable surface(Context context, int color, int edge, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(context, radius));
        if (edge != 0) {
            drawable.setStroke(dp(context, 1), edge);
        }
        return drawable;
    }

    static StateListDrawable interactive(Context context, int fill, int edge, int radius) {
        StateListDrawable background = new StateListDrawable();
        background.addState(new int[]{-android.R.attr.state_enabled},
            surface(context, 0xff20242e, edge, radius));
        background.addState(new int[]{android.R.attr.state_pressed},
            surface(context, 0xff3c5268, ACCENT, radius));
        background.addState(new int[]{android.R.attr.state_focused},
            surface(context, 0xff314357, ACCENT, radius));
        background.addState(new int[]{}, surface(context, fill, edge, radius));
        return background;
    }

    static Button action(Context context, String title, boolean primary) {
        Button button = new Button(context);
        button.setText(title);
        button.setAllCaps(false);
        button.setTextSize(13);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(context, 40));
        button.setMinimumHeight(dp(context, 40));
        button.setPadding(dp(context, 10), dp(context, 5), dp(context, 10), dp(context, 5));
        button.setStateListAnimator(null);
        button.setBackgroundTintList(null);
        button.setBackground(interactive(context, primary ? 0xff2c4659 : 0xff2b3241,
            primary ? 0xff4b7788 : EDGE, 8));
        button.setTextColor(new ColorStateList(new int[][]{
            {-android.R.attr.state_enabled}, {}
        }, new int[]{0xff788496, primary ? ACCENT : TEXT}));
        return button;
    }

    static void input(EditText field) {
        Context context = field.getContext();
        field.setTextSize(14);
        field.setTextColor(TEXT);
        field.setHintTextColor(MUTED);
        field.setMinHeight(dp(context, 40));
        field.setPadding(dp(context, 10), dp(context, 7), dp(context, 10), dp(context, 7));
        field.setBackgroundTintList(null);
        field.setBackground(interactive(context, INSET, EDGE, 8));
    }

    static Switch toggle(Context context, String title, boolean checked) {
        Switch view = new Switch(context);
        view.setText(title);
        view.setTextSize(14);
        view.setTextColor(TEXT);
        view.setChecked(checked);
        view.setMinHeight(dp(context, 46));
        view.setPadding(dp(context, 8), dp(context, 4), dp(context, 8), dp(context, 4));
        view.setSwitchPadding(dp(context, 8));
        view.setBackground(interactive(context, PANEL, 0, 8));
        int[][] states = {{android.R.attr.state_checked}, {}};
        view.setThumbTintList(new ColorStateList(states, new int[]{ACCENT, 0xffaeb8c9}));
        view.setTrackTintList(new ColorStateList(states, new int[]{0xff557789, 0xff4e5769}));
        return view;
    }

    static TextView label(Context context, String title, int size, int color) {
        TextView text = new TextView(context);
        text.setText(title);
        text.setTextSize(size);
        text.setTextColor(color);
        return text;
    }
}
