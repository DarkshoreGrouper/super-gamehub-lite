package com.xj.winemu.sidebar;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import com.xj.winemu.sidebar.SuperSteamLibraryOrder.Game;
import com.xj.winemu.sidebar.SuperSteamLibraryOrder.Mode;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.Executor;

public final class SuperSteamLibrarySort {
    private static final Map<Object, Controls> controllers = new WeakHashMap<>();
    private static final Executor LICENSE_WORK = Executors.newSingleThreadExecutor();
    private static final Map<Long, Long> LAST_REFRESH = new HashMap<>();
    private static final long REFRESH_INTERVAL_MS = 60_000;
    private static final String LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ#";
    private static final int PANEL_COLOR = 0xff111827;
    private static final int SORT_BACKGROUND = 0xb2353e4f;
    private static final int TEXT_COLOR = 0xfff0f0f0;
    private static final int MUTED_TEXT_COLOR = 0xffa8abb2;
    private static final int HIGHLIGHT = 0xff66adff;

    private SuperSteamLibrarySort() {}

    public static List<?> sort(Object owner, View list, List<?> games, Long accountId) {
        if (list == null || games == null) return games;
        Controls controls = controllers.get(owner);
        if (controls == null) {
            if (!(list.getParent() instanceof FrameLayout)) return games;
            controls = new Controls(owner, list);
            controllers.put(owner, controls);
        }
        try {
            return controls.sort(games, accountId);
        } catch (ReflectiveOperationException e) {
            android.util.Log.w("SuperSteamSort", "Could not read the Steam library", e);
            return games;
        }
    }

    public static void hide(Object owner) {
        Controls controls = controllers.remove(owner);
        if (controls != null) controls.close();
    }

    private static int dp(View view, int value) {
        return Math.round(value * view.getResources().getDisplayMetrics().density);
    }

    private static GradientDrawable background(int color, float radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private static StateListDrawable controlBackground(View view, int color, int radius) {
        StateListDrawable states = new StateListDrawable();
        GradientDrawable focus = background(color, dp(view, radius));
        focus.setStroke(dp(view, 1), HIGHLIGHT);
        states.addState(new int[]{android.R.attr.state_focused}, focus);
        states.addState(new int[]{android.R.attr.state_pressed}, background(0xff4b5563, dp(view, radius)));
        states.addState(new int[0], background(color, dp(view, radius)));
        return states;
    }

    /**
     * Replace a permutation of the same Steam rows. Headers and all other
     * adapter updates keep the existing diff path.
     */
    public static boolean reorderSteamRows(List<Object> current, List<?> next) {
        int firstGame = 2;
        if (current.size() <= firstGame || current.size() != next.size()
                || current.get(0) != next.get(0) || current.get(1) != next.get(1)) {
            return false;
        }
        Object first = current.get(firstGame);
        if (first == null || !"com.xj.game.entity.SteamGameEntity".equals(first.getClass().getName())) {
            return false;
        }

        Class<?> gameType = first.getClass();
        Map<Object, Boolean> remaining = new IdentityHashMap<>();
        for (int i = firstGame; i < current.size(); i++) {
            Object row = current.get(i);
            if (row == null || row.getClass() != gameType || remaining.put(row, true) != null) return false;
        }
        boolean changed = false;
        for (int i = firstGame; i < next.size(); i++) {
            Object row = next.get(i);
            if (remaining.remove(row) == null) return false;
            changed |= current.get(i) != row;
        }
        if (!changed) return false;

        for (int i = firstGame; i < next.size(); i++) current.set(i, next.get(i));
        return true;
    }

    private static Object licenseEntries(Long accountId) {
        if (accountId == null) return null;
        try {
            Class<?> type = Class.forName("com.xj.standalone.steam.wrapper.SteamCaches");
            Map<?, ?> cache = (Map<?, ?>) type.getField("b").get(null);
            return cache.get(accountId);
        } catch (ReflectiveOperationException error) {
            android.util.Log.d("SuperSteamSort", "Steam license dates unavailable");
            return null;
        }
    }

    private static Map<Integer, Long> licenseDates(Object entries) throws ReflectiveOperationException {
        Map<Integer, Long> dates = new HashMap<>();
        if (!(entries instanceof List) || ((List<?>) entries).isEmpty()) return dates;
        Class<?> entryType = ((List<?>) entries).get(0).getClass();
        Method getLicense = entryType.getMethod("getLicense");
        Method getAppId = entryType.getMethod("getAppId");
        Method getTimeCreated = getLicense.getReturnType().getMethod("getTimeCreated");
        for (Object entry : (List<?>) entries) {
            Object license = getLicense.invoke(entry);
            if (license == null) continue;
            Date date = (Date) getTimeCreated.invoke(license);
            if (date == null || date.getTime() <= 0) continue;
            int appId = (Integer) getAppId.invoke(entry);
            dates.merge(appId, date.getTime(), Math::min);
        }
        return dates;
    }

    private static void requestDates(Controls controls, Long accountId) {
        long now = android.os.SystemClock.elapsedRealtime();
        Long last = LAST_REFRESH.get(accountId);
        if (last != null && now - last < REFRESH_INTERVAL_MS) return;
        LAST_REFRESH.put(accountId, now);

        LICENSE_WORK.execute(() -> {
            try {
                Class<?> api = Class.forName("com.xj.standalone.steam.SteamAPI");
                Object activeUser = api.getField("b").get(null);
                if (activeUser == null || !accountId.equals(activeUser.getClass().getMethod("o").invoke(activeUser))) {
                    return;
                }
                Class<?> continuation = Class.forName("kotlin.coroutines.Continuation");
                Object context = Class.forName("kotlin.coroutines.EmptyCoroutineContext").getField("INSTANCE").get(null);
                Object callback = Proxy.newProxyInstance(continuation.getClassLoader(), new Class<?>[]{continuation},
                    (proxy, method, args) -> {
                        if ("getContext".equals(method.getName())) return context;
                        if ("resumeWith".equals(method.getName()) && Boolean.TRUE.equals(args[0])) {
                            controls.list.post(() -> controls.refreshDates(accountId));
                        }
                        return null;
                    });
                Object result = api.getMethod("f0", continuation).invoke(api.getField("a").get(null), callback);
                if (Boolean.TRUE.equals(result)) {
                    controls.list.post(() -> controls.refreshDates(accountId));
                }
            } catch (ReflectiveOperationException | RuntimeException error) {
                android.util.Log.w("SuperSteamSort", "Could not load Steam license dates", error);
            }
        });
    }

    private static final class Controls {
        final WeakReference<Object> owner;
        final View list;
        final FrameLayout parent;
        final LinearLayout column;
        final Button sortButton;
        final LetterRail rail;
        final int originalEndPadding;
        final int gutter;
        final SharedPreferences preferences;
        final Map<Character, Integer> positions = new HashMap<>();
        Mode mode = Mode.NEWEST;
        Long accountId;
        PopupWindow popup;

        Controls(Object owner, View list) {
            this.owner = new WeakReference<>(owner);
            this.list = list;
            parent = (FrameLayout) list.getParent();
            Context context = list.getContext();
            preferences = context.getSharedPreferences("super_steam_library_sort", Context.MODE_PRIVATE);
            gutter = dp(list, 68);
            originalEndPadding = list.getPaddingEnd();

            column = new LinearLayout(context);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setGravity(Gravity.CENTER_HORIZONTAL);
            sortButton = new Button(context);
            sortButton.setText("Sort");
            sortButton.setAllCaps(false);
            sortButton.setTextColor(TEXT_COLOR);
            sortButton.setTextSize(12);
            sortButton.setGravity(Gravity.CENTER);
            sortButton.setMinWidth(0);
            sortButton.setMinimumWidth(0);
            sortButton.setMinHeight(0);
            sortButton.setMinimumHeight(0);
            sortButton.setPadding(dp(list, 7), 0, dp(list, 7), 0);
            sortButton.setCompoundDrawablePadding(dp(list, 4));
            sortButton.setBackground(controlBackground(list, SORT_BACKGROUND, 6));
            int iconId = list.getResources().getIdentifier("order_sort", "drawable", context.getPackageName());
            if (iconId != 0) {
                Drawable icon = context.getDrawable(iconId);
                if (icon != null) {
                    icon.setBounds(0, 0, dp(list, 14), dp(list, 14));
                    icon.setTint(TEXT_COLOR);
                    sortButton.setCompoundDrawablesRelative(icon, null, null, null);
                }
            }
            sortButton.setTooltipText("Sort Steam games");
            sortButton.setOnClickListener(v -> showMenu());
            column.addView(sortButton, new LinearLayout.LayoutParams(dp(list, 60), dp(list, 34)));

            rail = new LetterRail(context, this);
            rail.setBackground(background(PANEL_COLOR, dp(list, 8)));
            LinearLayout.LayoutParams railLayout = new LinearLayout.LayoutParams(dp(list, 32), 0, 1);
            railLayout.topMargin = dp(list, 4);
            column.addView(rail, railLayout);
            FrameLayout.LayoutParams layout = new FrameLayout.LayoutParams(
                gutter, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.TOP | Gravity.END);
            FrameLayout.LayoutParams listLayout = (FrameLayout.LayoutParams) list.getLayoutParams();
            layout.topMargin = listLayout.topMargin;
            layout.bottomMargin = dp(list, 8);
            column.setElevation(dp(list, 5));
            parent.addView(column, layout);
            list.setPaddingRelative(list.getPaddingStart(), list.getPaddingTop(),
                originalEndPadding + gutter, list.getPaddingBottom());
        }

        List<?> lastOutput;
        Object lastLicenseEntries;
        Map<Integer, Long> dates = new HashMap<>();
        List<Game> preparedGames = new ArrayList<>();

        List<?> sort(List<?> items, Long id) throws ReflectiveOperationException {
            boolean accountChanged = !Objects.equals(accountId, id);
            if (accountChanged) {
                accountId = id;
                int saved = preferences.getInt(accountKey() + "mode", Mode.NEWEST.ordinal());
                mode = saved >= 0 && saved < Mode.values().length ? Mode.values()[saved] : Mode.NEWEST;
            }
            Object entries = licenseEntries(id);
            boolean licensesChanged = accountChanged || entries != lastLicenseEntries;
            if (licensesChanged) {
                dates = licenseDates(entries);
                lastLicenseEntries = entries;
            }
            if (!items.isEmpty() && id != null && id > 0 && !mode.alphabetical() && dates.isEmpty()) {
                requestDates(this, id);
            }
            if (items != lastOutput || licensesChanged) preparedGames = prepareGames(items, id);
            preparedGames.sort(SuperSteamLibraryOrder.comparator(mode));

            List<Object> result = new ArrayList<>(preparedGames.size());
            positions.clear();
            boolean showLetters = mode.alphabetical() && !preparedGames.isEmpty();
            for (Game game : preparedGames) {
                // The recycler prepends the platform tabs and Steam account header.
                if (showLetters) positions.putIfAbsent(game.section, result.size() + 2);
                result.add(game.item);
            }
            sortButton.setEnabled(!preparedGames.isEmpty());
            sortButton.setContentDescription("Sort games. " + mode.label);
            rail.setVisibility(showLetters ? View.VISIBLE : View.GONE);
            if (showLetters) rail.refresh();
            lastOutput = result;
            return result;
        }

        private List<Game> prepareGames(List<?> items, Long id) throws ReflectiveOperationException {
            List<Game> games = new ArrayList<>(items.size());
            if (items.isEmpty()) return games;
            boolean seenLibrary = id != null && preferences.getBoolean(accountKey() + "initialized", false);
            SharedPreferences.Editor updates = null;
            long now = System.currentTimeMillis();
            Method getItem = items.get(0).getClass().getMethod("getItem");
            Class<?> detail = getItem.getReturnType();
            Method getName = detail.getMethod("getName");
            Method getAppId = detail.getMethod("getSteamAppIdInt");
            for (Object item : items) {
                Object data = getItem.invoke(item);
                String name = (String) getName.invoke(data);
                int appId = (Integer) getAppId.invoke(data);
                String key = accountKey() + "seen/" + appId;
                long found = 0;
                if (id != null && appId > 0) {
                    found = preferences.getLong(key, -1);
                    if (found == -1) {
                        found = seenLibrary ? now : 0;
                        if (updates == null) updates = preferences.edit();
                        updates.putLong(key, found);
                    }
                }
                if (id != null && appId > 0) {
                    String licenseKey = accountKey() + "license/" + appId;
                    long savedDate = preferences.getLong(licenseKey, 0);
                    Long licenseDate = dates.get(appId);
                    if (licenseDate != null && savedDate != licenseDate) {
                        if (updates == null) updates = preferences.edit();
                        updates.putLong(licenseKey, licenseDate);
                    }
                    if (licenseDate != null) found = licenseDate;
                    else if (savedDate > 0) found = savedDate;
                }
                games.add(new Game(item, name == null ? "" : name, found));
            }
            if (updates != null) updates.putBoolean(accountKey() + "initialized", true).apply();
            return games;
        }

        String accountKey() {
            return "account/" + accountId + "/";
        }

        void showMenu() {
            RadioGroup choices = new RadioGroup(list.getContext());
            choices.setPadding(dp(list, 8), dp(list, 6), dp(list, 12), dp(list, 6));
            choices.setOrientation(LinearLayout.VERTICAL);
            choices.setBackground(background(PANEL_COLOR, dp(list, 8)));
            PopupWindow window = new PopupWindow(choices, dp(list, 244), ViewGroup.LayoutParams.WRAP_CONTENT, true);
            window.setBackgroundDrawable(background(PANEL_COLOR, dp(list, 8)));
            window.setElevation(dp(list, 12));
            window.setOutsideTouchable(true);
            for (Mode option : Mode.values()) {
                RadioButton choice = new RadioButton(list.getContext());
                choice.setId(View.generateViewId());
                choice.setText(option.label);
                choice.setTextColor(TEXT_COLOR);
                choice.setTextSize(14);
                choice.setBackground(controlBackground(list, Color.TRANSPARENT, 6));
                choice.setButtonTintList(new ColorStateList(
                    new int[][]{{android.R.attr.state_checked}, new int[0]},
                    new int[]{HIGHLIGHT, MUTED_TEXT_COLOR}));
                choice.setMinHeight(dp(list, 42));
                choices.addView(choice);
                if (option == mode) choices.check(choice.getId());
                choice.setOnClickListener(v -> {
                    window.dismiss();
                    select(option);
                });
            }
            popup = window;
            window.setOnDismissListener(() -> popup = null);
            window.showAsDropDown(sortButton, 0, 0, Gravity.END);
        }

        void select(Mode option) {
            if (mode == option) return;
            Object target = owner.get();
            if (target == null) return;
            mode = option;
            if (accountId != null) preferences.edit().putInt(accountKey() + "mode", option.ordinal()).apply();
            refresh(target);
            scrollTo(0);
        }

        void refreshDates(Long expectedAccount) {
            Object target = owner.get();
            if (target != null && controllers.get(target) == this
                    && expectedAccount.equals(accountId) && !mode.alphabetical()) {
                refresh(target);
            }
        }

        private void refresh(Object target) {
            try {
                target.getClass().getMethod("u").invoke(target);
            } catch (ReflectiveOperationException e) {
                android.util.Log.w("SuperSteamSort", "Could not update Steam sort order", e);
            }
        }

        void scrollTo(int position) {
            try {
                Object layout = list.getClass().getMethod("getLayoutManager").invoke(list);
                if (layout != null) {
                    layout.getClass().getMethod("scrollToPositionWithOffset", int.class, int.class)
                        .invoke(layout, position, 0);
                }
            } catch (ReflectiveOperationException e) {
                android.util.Log.w("SuperSteamSort", "Could not jump within the Steam library", e);
            }
        }

        void close() {
            if (popup != null) popup.dismiss();
            parent.removeView(column);
            list.setPaddingRelative(list.getPaddingStart(), list.getPaddingTop(), originalEndPadding, list.getPaddingBottom());
        }
    }

    private static final class LetterRail extends LinearLayout {
        final Controls controls;
        String letters = LETTERS;
        int lastTouch = -1;

        LetterRail(Context context, Controls controls) {
            super(context);
            this.controls = controls;
            setOrientation(VERTICAL);
            for (int i = 0; i < LETTERS.length(); i++) {
                final int position = i;
                TextView label = new TextView(context);
                label.setTextSize(10);
                label.setIncludeFontPadding(false);
                label.setGravity(Gravity.CENTER);
                label.setOnClickListener(v -> jump(position));
                addView(label, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            }
        }

        void refresh() {
            letters = controls.mode == Mode.Z_TO_A ? "ZYXWVUTSRQPONMLKJIHGFEDCBA#" : LETTERS;
            for (int i = 0; i < letters.length(); i++) {
                TextView label = (TextView) getChildAt(i);
                char letter = letters.charAt(i);
                boolean available = controls.positions.containsKey(letter);
                label.setText(String.valueOf(letter));
                label.setTextColor(available ? TEXT_COLOR : MUTED_TEXT_COLOR);
                label.setEnabled(available);
                label.setFocusable(available);
            }
        }

        void jump(int index) {
            Integer target = controls.positions.get(letters.charAt(index));
            if (target != null) controls.scrollTo(target);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent event) {
            return true;
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                lastTouch = -1;
                return true;
            }
            if ((action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) && getHeight() > 0) {
                // Match the actual weighted child bounds, including rounded pixel heights.
                for (int index = 0; index < getChildCount(); index++) {
                    if (event.getY() < getChildAt(index).getBottom() || index == getChildCount() - 1) {
                        if (index != lastTouch) {
                            lastTouch = index;
                            jump(index);
                        }
                        break;
                    }
                }
            }
            return true;
        }
    }
}
