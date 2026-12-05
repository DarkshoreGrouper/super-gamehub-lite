package com.xj.winemu.sidebar;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import android.util.AttributeSet;
import java.lang.reflect.Proxy;
import org.json.JSONArray;
import org.json.JSONException;
import java.text.DateFormat;
import java.util.Date;

/** Programmatic fourth sidebar page; compiled with the existing Java extension. */
public final class SuperDiagnostics {
    private static final String PANEL = "super.diagnostics.panel";
    private static final String TAB = "super.diagnostics.tab";
    private static final String OVERLAY = "super.diagnostics.overlay";
    private static final int CYAN = 0xff76e4ef;
    private static volatile boolean hudEnabled;
    private SuperDiagnostics() {}
    public static void configureHud(Context c) {
        hudEnabled=c.getSharedPreferences("super_diagnostics",Context.MODE_PRIVATE).getBoolean("diagnostics_hud",false);
        SuperInputStats.setLiveEnabled(hudEnabled);
    }

    private static int dp(Context c, int value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }
    private static View named(View root, String name) {
        int id = root.getResources().getIdentifier(name, "id", root.getContext().getPackageName());
        return id == 0 ? null : root.findViewById(id);
    }
    private static Activity activity(Context c) {
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity)c;
            Context next = ((ContextWrapper)c).getBaseContext();
            if (next == c) break;
            c = next;
        }
        return c instanceof Activity ? (Activity)c : null;
    }
    private static GradientDrawable background(int color, boolean border) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(10);
        if (border) d.setStroke(2, CYAN);
        return d;
    }

    public static void onTouch(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) SuperCameraFrameGen.endGesture();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
            || action == MotionEvent.ACTION_POINTER_UP || action == MotionEvent.ACTION_DOWN
            || action == MotionEvent.ACTION_POINTER_DOWN) SuperMouseInput.flush();
        if (SuperInputStats.enabled && event.getActionMasked() == MotionEvent.ACTION_MOVE)
            SuperInputStats.recordTouch(event.getHistorySize(), event.getPointerCount());
    }

    public static void bindDrawer(final View root) {
        try {
            if (root.findViewWithTag(TAB) != null) return;
            final View controls = named(root, "sidebar_opt");
            final View content = named(root, "layout_container");
            if (controls == null || !(controls.getParent() instanceof LinearLayout)
                || !(content instanceof FrameLayout)) {
                Log.e("SuperDiagnostics", "Sidebar containers unavailable");
                return;
            }
            final Context c = root.getContext();
            final Button tab = SuperControls.action(c, "SUPER", false);
            tab.setTag(TAB);
            tab.setTextSize(10);
            tab.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            tab.setTextColor(CYAN);
            tab.setPadding(0, 0, 0, 0);
            tab.setMinWidth(0);
            tab.setMinimumWidth(0);
            tab.setContentDescription("Super Gamehub Lite diagnostics tab");
            tab.setBackground(SuperControls.interactive(c, SuperControls.PANEL, SuperControls.EDGE, 8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(c,48), dp(c,48));
            lp.gravity = Gravity.CENTER_HORIZONTAL;
            lp.topMargin = dp(c,16);
            ((LinearLayout)controls.getParent()).addView(tab, 3, lp);

            final DiagnosticsPanel panel = new DiagnosticsPanel(c);
            panel.setTag(PANEL);
            panel.setVisibility(View.GONE);
            panel.setElevation(dp(c,8));
            ((FrameLayout)content).addView(panel, new FrameLayout.LayoutParams(-1,-1));
            tab.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    for (String name : new String[]{"sidebar_opt","sidebar_performance","sidebar_setting"}) {
                        View old = named(root,name);
                        if (old != null) old.setAlpha(0.45f);
                    }
                    tab.setBackground(SuperControls.interactive(c, 0xff2c4659, CYAN, 8));
                    panel.setVisibility(View.VISIBLE);
                    panel.bringToFront();
                    panel.refreshControllerSettings();
                    panel.refresh();
                }
            });
        } catch (RuntimeException e) {
            Log.e("SuperDiagnostics", "Could not attach diagnostics tab", e);
        }
    }

    /** Called only when the native sidebar navigates to another page.
     * Focus changes inside native radio lists must never hide the SUPER page.
     */
    public static void hideDrawer(View root) {
        View panel = root.findViewWithTag(PANEL);
        if (panel == null || panel.getVisibility() != View.VISIBLE) return;
        panel.setVisibility(View.GONE);
        View tab = root.findViewWithTag(TAB);
        if (tab != null) tab.setBackground(SuperControls.interactive(root.getContext(), SuperControls.PANEL, SuperControls.EDGE, 8));
        for (String name : new String[]{"sidebar_opt","sidebar_performance","sidebar_setting"}) {
            View old = named(root,name);
            if (old != null) old.setAlpha(1f);
        }
    }

    public static void stop() {
        SuperCameraFrameGen.stopGame();
        SuperMouseInput.setEnabled(false);
        SuperInputStats.setEnabled(false);
        SuperInputStats.setLiveEnabled(false);
    }

    private static TextView text(Context c, String value, int size) {
        TextView t = new TextView(c);
        t.setText(value); t.setTextSize(size); t.setTextColor(Color.WHITE);
        t.setPadding(0,dp(c,6),0,dp(c,6));
        return t;
    }

    /** Reuse the app's own sidebar rows, assets and focus behavior. Reflection is UI-only. */
    private static View sidebarRow(Context c, String className) {
        try {
            return (View)Class.forName(className,true,c.getClassLoader())
                .getConstructor(Context.class,AttributeSet.class).newInstance(c,null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Native sidebar row unavailable: " + className,e);
        }
    }

    private interface ChoiceListener { void changed(int selection); }
    private static java.util.List<Object> menuItems(Context c, String[] labels, int selection)
            throws ReflectiveOperationException {
        java.lang.reflect.Constructor<?> constructor = Class.forName("com.xj.winemu.bean.CollapseItemMenu",true,c.getClassLoader())
            .getConstructor(String.class,boolean.class);
        java.util.List<Object> items = new java.util.ArrayList<>();
        for (int i=0; i<labels.length; i++) items.add(constructor.newInstance(labels[i],i==selection));
        return items;
    }
    private static View choiceList(Context c, String title, String[] labels, int selection, ChoiceListener listener) {
        final View row = sidebarRow(c,"com.xj.winemu.view.CollapseMenuSettingView");
        try {
            java.lang.reflect.Method items = row.getClass().getMethod("E",java.util.List.class);
            java.lang.reflect.Method heading = row.getClass().getMethod("G",String.class);
            items.invoke(row,menuItems(c,labels,selection));
            heading.invoke(row,title + ": " + labels[selection]);
            Class<?> function = Class.forName("kotlin.jvm.functions.Function2",true,c.getClassLoader());
            Object callback = Proxy.newProxyInstance(function.getClassLoader(),new Class<?>[]{function},(proxy,method,args) -> {
                if (method.getName().equals("invoke")) {
                    int index = ((Number)args[0]).intValue();
                    if (index >= 0 && index < labels.length) {
                        listener.changed(index);
                        items.invoke(row,menuItems(c,labels,index));
                        heading.invoke(row,title + ": " + labels[index]);
                    }
                    return null;
                }
                if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                if (method.getName().equals("equals")) return proxy == args[0];
                return "Super radio selection listener";
            });
            row.getClass().getMethod("F",function).invoke(row,callback);
            return row;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not configure native radio list",e);
        }
    }

    private static LinearLayout vertical(Context context) {
        LinearLayout view = new LinearLayout(context);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private static LinearLayout section(LinearLayout parent, String title) {
        Context context = parent.getContext();
        LinearLayout card = vertical(context);
        card.setPadding(dp(context,10),dp(context,9),dp(context,10),dp(context,10));
        card.setBackground(SuperControls.surface(context, SuperControls.PANEL, SuperControls.EDGE, 12));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1,-2);
        params.bottomMargin = dp(context,10);
        parent.addView(card, params);
        TextView header = SuperControls.label(context, title, 16, SuperControls.TEXT);
        header.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= 28) header.setAccessibilityHeading(true);
        header.setPadding(dp(context,8),0,dp(context,8),dp(context,6));
        card.addView(header);
        return card;
    }

    private static void addInset(LinearLayout parent, View child) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1,-2);
        params.topMargin = dp(parent.getContext(),6);
        parent.addView(child, params);
    }

    private static Button addAction(LinearLayout parent, String title, boolean primary) {
        Button button = SuperControls.action(parent.getContext(), title, primary);
        addInset(parent, button);
        return button;
    }

    private static TextView detail(Context context, String value) {
        TextView detail = SuperControls.label(context, value, 12, SuperControls.MUTED);
        detail.setPadding(dp(context,4),dp(context,5),dp(context,4),dp(context,5));
        detail.setLineSpacing(dp(context,2),1f);
        return detail;
    }

    private static Expandable help(LinearLayout parent, String title, String explanation) {
        Expandable help = new Expandable(parent.getContext(), title, false);
        help.body.addView(detail(parent.getContext(), explanation));
        addInset(parent, help);
        return help;
    }

    private static final class Expandable extends LinearLayout {
        private final String title;
        private final LinearLayout header;
        private final TextView label;
        private final TextView arrow;
        final LinearLayout body;
        Runnable onChange;

        Expandable(Context context, String title, boolean expanded) {
            super(context);
            this.title = title;
            setOrientation(VERTICAL);
            setBackground(SuperControls.surface(context, SuperControls.INSET, SuperControls.EDGE, 8));

            header = new LinearLayout(context);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setMinimumHeight(dp(context,42));
            header.setPadding(dp(context,10),dp(context,5),dp(context,10),dp(context,5));
            header.setFocusable(true);
            header.setBackground(SuperControls.interactive(context, SuperControls.INSET, 0, 8));
            label = SuperControls.label(context, title, 13, SuperControls.TEXT);
            header.addView(label,new LayoutParams(0,-2,1));
            arrow = SuperControls.label(context, "", 17, SuperControls.ACCENT);
            arrow.setGravity(Gravity.CENTER);
            arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            header.addView(arrow,new LayoutParams(dp(context,24),-2));
            addView(header, new LayoutParams(-1,-2));

            body = vertical(context);
            body.setPadding(dp(context,8),0,dp(context,8),dp(context,8));
            addView(body, new LayoutParams(-1,-2));
            setExpanded(expanded);
            header.setOnClickListener(view -> {
                setExpanded(!expanded());
                if (onChange != null) onChange.run();
            });
        }

        boolean expanded() {
            return body.getVisibility() == View.VISIBLE;
        }

        void setSummary(String summary) {
            String value = title + "\n" + summary;
            if (!TextUtils.equals(label.getText(), value)) {
                label.setText(value);
                updateAccessibility();
            }
        }

        private void setExpanded(boolean expanded) {
            body.setVisibility(expanded ? View.VISIBLE : View.GONE);
            arrow.setText(expanded ? "▴" : "▾");
            updateAccessibility();
        }

        private void updateAccessibility() {
            if (Build.VERSION.SDK_INT >= 30) {
                header.setStateDescription(expanded() ? "Expanded" : "Collapsed");
            }
            header.setContentDescription(label.getText());
        }
    }

    private static final class DiagnosticsPanel extends ScrollView implements Runnable {
        private final TextView counters;
        private final Switch toggle;
        private static final int[] BATCH_RATES = {40,45,50,55,60,75,90,100};
        private static final String[] BATCH_RATE_LABELS = {"40 Hz","45 Hz","50 Hz","55 Hz","60 Hz","75 Hz","90 Hz","100 Hz"};
        private final Switch batchToggle;
        private final LinearLayout controllerSettings;
        private SharedPreferences controllerProfile;
        private final Switch cameraToggle;
        private final TextView cameraStatus;
        private final TextView backgroundStatus;
        private final Button learnTrigger;
        private final Button resetTrigger;
        private final Expandable reports;
        private final TextView savedList;
        private final EditText label;
        private final SharedPreferences preferences;
        private JSONArray saved;
        DiagnosticsPanel(final Context c) {
            super(c);
            preferences = c.getApplicationContext().getSharedPreferences("super_diagnostics", Context.MODE_PRIVATE);
            configureHud(c);
            int storedRate = preferences.getInt("batching_rate_hz",SuperMouseBatcher.DEFAULT_RATE_HZ);
            SuperMouseInput.setRateHz(SuperMouseBatcher.isSupportedRateHz(storedRate) ? storedRate : SuperMouseBatcher.DEFAULT_RATE_HZ);
            SuperMouseInput.setFixedPacing(preferences.getBoolean("batching_fixed_pacing",false));
            try { saved = new JSONArray(preferences.getString("reports", "[]")); }
            catch (JSONException e) { saved = new JSONArray(); }
            setBackgroundColor(SuperControls.CANVAS);
            setFillViewport(true);
            LinearLayout column = vertical(c);
            column.setPadding(dp(c,12),dp(c,12),dp(c,12),dp(c,16));
            addView(column, new ScrollView.LayoutParams(-1,-2));

            LinearLayout logs = section(column, "Game logs");
            Button showLogs = addAction(logs, "Show logs", true);
            showLogs.setOnClickListener(v -> {
                Activity owner = activity(c);
                if (owner != null && !owner.isFinishing() && !owner.isDestroyed()) {
                    SuperLogViewer viewer = new SuperLogViewer(owner);
                    viewer.setOwnerActivity(owner);
                    viewer.show();
                }
            });

            LinearLayout background = section(column, "Background play");
            Switch backgroundToggle = SuperControls.toggle(c, "Keep game running in background",
                SuperBackground.enabled(c));
            background.addView(backgroundToggle);
            backgroundToggle.setOnCheckedChangeListener((button,checked) -> {
                SuperBackground.setEnabled(c,checked);
                refresh();
            });
            Switch cpuToggle = SuperControls.toggle(c, "Keep CPU awake", SuperBackground.cpuEnabled(c));
            background.addView(cpuToggle);
            cpuToggle.setOnCheckedChangeListener((button,checked) -> {
                SuperBackground.setCpuEnabled(c,checked);
                refresh();
            });
            Expandable backgroundHelp = help(background, "Help and status",
                "Background play keeps the game running with a notification. With GameScopeVK, it caps background rendering at 5 FPS and restores your limit on return. Keeping the CPU awake helps when the screen is off and uses more battery. Android restrictions and server idle timeouts still apply.");
            backgroundStatus = detail(c, "");
            backgroundHelp.body.addView(backgroundStatus);
            Button copyBackground = addAction(backgroundHelp.body, "Copy background diagnostics", false);
            copyBackground.setOnClickListener(v -> copyReport(c,SuperBackground.report(c)));

            LinearLayout camera = section(column, "Camera frame generation");
            cameraToggle = SuperControls.toggle(c, "Enable camera frame generation",
                SuperCameraFrameGen.isEnabled());
            camera.addView(cameraToggle);
            final BhFrameGenSettings.Preset[] presets = BhFrameGenSettings.Preset.values();
            String[] presetLabels = new String[presets.length];
            for (int i=0; i<presets.length; i++) presetLabels[i] = presets[i].getLabel(c);
            camera.addView(choiceList(c,"Preset",presetLabels,
                SuperCameraFrameGen.selectedPreset(c).ordinal(),index -> SuperCameraFrameGen.setPreset(c,presets[index])),
                new LinearLayout.LayoutParams(-1,-2));
            final SuperCameraMotion.Trigger[] triggers = SuperCameraMotion.Trigger.values();
            String[] triggerLabels = {"Right mouse held + movement","Left mouse held + movement","Middle mouse held + movement",
                "Left or right mouse held + movement","Learned key held + movement","Learned key toggle + movement"};
            camera.addView(choiceList(c,"Trigger",triggerLabels,SuperCameraFrameGen.selectedTrigger(c).ordinal(),
                index -> { SuperCameraFrameGen.setTrigger(c,triggers[index]); refresh(); }),new LinearLayout.LayoutParams(-1,-2));
            learnTrigger = addAction(camera, "Learn trigger key", false);
            learnTrigger.setOnClickListener(v -> {
                if (SuperCameraFrameGen.isLearning()) SuperCameraFrameGen.cancelLearning();
                else {
                    SuperCameraFrameGen.learnKey();
                    Toast.makeText(c,"Close the sidebar and press your mapped game key or keyboard key. Input is still sent to the game.",Toast.LENGTH_LONG).show();
                }
                refresh();
            });
            resetTrigger = addAction(camera, "Reset learned toggle", false);
            resetTrigger.setOnClickListener(v -> { SuperCameraFrameGen.resetTrigger(); refresh(); });
            Expandable cameraHelp = help(camera, "Help and status",
                "Choose the game’s camera button or key. Frame generation runs while you move the camera with the trigger held or toggled on. It stops on release or after 100 ms of inactivity. A latched mouse button counts as held. Left-button item dragging is ignored except in left-button trigger modes. If a learned toggle is out of sync, reset it here. This feature requires GameScopeVK and restores your Performance-tab settings when disabled.");
            cameraStatus = detail(c, "");
            cameraHelp.body.addView(cameraStatus);
            cameraToggle.setOnCheckedChangeListener((button,checked) -> {
                if (checked && !SuperCameraFrameGen.supported(c)) {
                    Toast.makeText(c,"Camera frame generation requires the GameScopeVK driver",Toast.LENGTH_LONG).show();
                    button.setChecked(false);
                    return;
                }
                SuperCameraFrameGen.setEnabled(c,checked);
                refresh();
            });

            LinearLayout mouse = section(column, "Mouse batching");
            batchToggle = SuperControls.toggle(c, "Enable mouse batching", SuperMouseInput.isEnabled());
            mouse.addView(batchToggle);
            int selectedRate = 4;
            for (int i=0;i<BATCH_RATES.length;i++) if (BATCH_RATES[i]==SuperMouseInput.getRateHz()) selectedRate=i;
            mouse.addView(choiceList(c,"Batching rate",BATCH_RATE_LABELS,
                selectedRate,index -> {
                    SuperMouseInput.setRateHz(BATCH_RATES[index]);
                    preferences.edit().putInt("batching_rate_hz",BATCH_RATES[index]).apply();
                }),new LinearLayout.LayoutParams(-1,-2));
            mouse.addView(choiceList(c,"Mouse delivery timing",new String[]{"Batch windows (original)","Fixed pacing (experimental)"},
                SuperMouseInput.isFixedPacing()?1:0,index -> {
                    SuperMouseInput.setFixedPacing(index==1);
                    preferences.edit().putBoolean("batching_fixed_pacing",index==1).apply();
                }),new LinearLayout.LayoutParams(-1,-2));
            help(mouse, "How batching works",
                "Batching groups mouse movement before sending it to the game. Fixed pacing sends pending movement on a regular schedule and skips idle ticks. Android can still delay delivery. Your choices are remembered.");

            controllerSettings = vertical(c);
            column.addView(controllerSettings);

            LinearLayout diagnostics = section(column, "Input diagnostics");
            Switch hudToggle = SuperControls.toggle(c, "Diagnostics HUD", hudEnabled);
            diagnostics.addView(hudToggle);
            hudToggle.setOnCheckedChangeListener((button,checked) -> {
                hudEnabled=checked;
                SuperInputStats.setLiveEnabled(checked);
                preferences.edit().putBoolean("diagnostics_hud",checked).apply();
                updateOverlay(c);
            });
            reports = new Expandable(c, "Mouse reports", preferences.getBoolean("reports_expanded",false));
            addInset(diagnostics, reports);
            reports.onChange = () -> {
                preferences.edit().putBoolean("reports_expanded", reports.expanded()).apply();
                refresh();
            };
            LinearLayout reportBody = reports.body;
            toggle = SuperControls.toggle(c, "Record and show overlay", SuperInputStats.enabled);
            reportBody.addView(toggle);
            Expandable measurements = new Expandable(c, "Live measurements", false);
            addInset(reportBody, measurements);
            counters = detail(c, "");
            counters.setTypeface(Typeface.MONOSPACE);
            measurements.body.addView(counters);
            LinearLayout reportActions = new LinearLayout(c);
            Button reset = SuperControls.action(c, "Reset", false);
            reset.setContentDescription("Reset measurements");
            reportActions.addView(reset, new LinearLayout.LayoutParams(0,-2,1));
            Button copy = SuperControls.action(c, "Copy report", false);
            LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(0,-2,1);
            copyParams.setMarginStart(dp(c,6));
            reportActions.addView(copy, copyParams);
            addInset(reportBody, reportActions);

            label = new EditText(c);
            label.setHint("Test label or FPS (optional)");
            label.setMaxLines(3);
            SuperControls.input(label);
            addInset(reportBody, label);
            Button save = addAction(reportBody, "Stop and save report", true);
            Expandable savedReports = new Expandable(c, "Saved reports", false);
            addInset(reportBody, savedReports);
            savedList = detail(c, "");
            savedReports.body.addView(savedList);
            Button copyAll = addAction(savedReports.body, "Copy all saved reports", false);
            Button clear = addAction(savedReports.body, "Clear saved reports", false);
            help(reportBody, "How to record a test",
                "Choose your batching settings, record a test, then stop and save it. Start recording again for another test. Collapsing the reports section keeps recording active. Incoming counts show the original input, and forwarded counts show native calls. Send time measures those calls.");
            batchToggle.setOnCheckedChangeListener((button,checked) -> {
                SuperMouseInput.setEnabled(checked);
                preferences.edit().putBoolean("batching_enabled",checked).apply();
                refresh();
            });
            toggle.setOnCheckedChangeListener((button,checked) -> {
                SuperMouseInput.flush();
                SuperInputStats.setEnabled(checked);
                updateOverlay(c);
                refresh();
            });
            reset.setOnClickListener(v -> { SuperMouseInput.flush(); SuperInputStats.reset(); refresh(); });
            copy.setOnClickListener(v -> copyReport(c,currentReport(c)));
            save.setOnClickListener(v -> {
                SuperMouseInput.flush();
                SuperInputStats.setEnabled(false);
                updateOverlay(c);
                String name = label.getText().toString().trim();
                if (name.isEmpty()) name = "Test " + (saved.length() + 1);
                String report = "Test: " + name + "\nSaved: " + DateFormat.getDateTimeInstance().format(new Date())
                    + "\n\n" + currentReport(c);
                // Save a new array first so a failed write does not alter the displayed collection.
                try {
                    JSONArray next = new JSONArray(saved.toString());
                    next.put(report);
                    if (preferences.edit().putString("reports",next.toString()).commit()) {
                        saved = next;
                        label.setText("");
                        Toast.makeText(c,"Report saved",Toast.LENGTH_SHORT).show();
                    } else Toast.makeText(c,"Could not save report; current report is still available",Toast.LENGTH_LONG).show();
                } catch (JSONException e) { Log.e("SuperDiagnostics","Could not save report",e); }
                refresh();
            });
            copyAll.setOnClickListener(v -> {
                if (saved.length() == 0) {
                    Toast.makeText(c,"No saved reports yet",Toast.LENGTH_SHORT).show();
                    return;
                }
                StringBuilder reports = new StringBuilder("Super Gamehub Lite - Saved diagnostics reports (" + saved.length() + ")\n");
                for (int i=0; i<saved.length(); i++)
                    reports.append("\n========== Report ").append(i+1).append(" ==========\n").append(saved.optString(i)).append("\n");
                copyReport(c,reports.toString());
            });
            clear.setOnClickListener(v -> new AlertDialog.Builder(c)
                .setTitle("Clear saved reports?")
                .setMessage("This deletes the saved reports on this device. The current session is kept.")
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Clear",(dialog,which) -> {
                    if (preferences.edit().remove("reports").commit()) { saved = new JSONArray(); refresh(); }
                    else Toast.makeText(c,"Could not clear reports",Toast.LENGTH_SHORT).show();
                }).show());
            refresh();
        }
        void refreshControllerSettings() {
            SharedPreferences profile = SuperControllerInput.profile();
            if (profile == controllerProfile) return;
            controllerProfile = profile;
            controllerSettings.removeAllViews();
            if (profile == null) return;

            Context context = getContext();
            LinearLayout controller = section(controllerSettings, "Controller batching");
            Switch controllerToggle = SuperControls.toggle(context, "Enable controller batching",
                SuperControllerInput.isEnabled());
            controller.addView(controllerToggle);
            controllerToggle.setOnCheckedChangeListener((button, checked) -> {
                SuperControllerInput.configure(checked, SuperControllerInput.getRateHz());
                profile.edit().putBoolean(SuperControllerInput.ENABLED_PREF, checked).apply();
            });
            int selectedRate = 5;
            for (int i = 0; i < BATCH_RATES.length; i++) {
                if (BATCH_RATES[i] == SuperControllerInput.getRateHz()) selectedRate = i;
            }
            controller.addView(choiceList(context, "Batching rate", BATCH_RATE_LABELS, selectedRate, index -> {
                SuperControllerInput.configure(SuperControllerInput.isEnabled(), BATCH_RATES[index]);
                profile.edit().putInt(SuperControllerInput.RATE_PREF, BATCH_RATES[index]).apply();
            }), new LinearLayout.LayoutParams(-1,-2));
            help(controller, "How batching works",
                "Groups stick and trigger updates and skips duplicate button and D-pad states. Button changes and analog releases are sent immediately. Applies to physical and on-screen gamepads. Your choices are saved for this game.");
        }

        void refresh() {
            backgroundStatus.setText(SuperBackground.summary(getContext()));
            if (cameraToggle.isChecked() != SuperCameraFrameGen.isEnabled()) cameraToggle.setChecked(SuperCameraFrameGen.isEnabled());
            boolean keyTrigger = SuperCameraFrameGen.selectedTrigger(getContext()) == SuperCameraMotion.Trigger.KEY_HELD
                || SuperCameraFrameGen.selectedTrigger(getContext()) == SuperCameraMotion.Trigger.KEY_TOGGLE;
            learnTrigger.setVisibility(keyTrigger ? View.VISIBLE : View.GONE);
            resetTrigger.setVisibility(SuperCameraFrameGen.selectedTrigger(getContext()) == SuperCameraMotion.Trigger.KEY_TOGGLE ? View.VISIBLE : View.GONE);
            learnTrigger.setText(SuperCameraFrameGen.isLearning() ? "Cancel learning" : "Learn trigger key (" + SuperCameraFrameGen.keyLabel(getContext()) + ")");
            cameraStatus.setText(SuperCameraFrameGen.hudSummary()
                + (SuperCameraFrameGen.supported(getContext()) ? "" : " · GameScopeVK unavailable"));
            if (batchToggle.isChecked() != SuperMouseInput.isEnabled()) batchToggle.setChecked(SuperMouseInput.isEnabled());
            reports.setSummary(saved.length() + " saved" + (SuperInputStats.enabled ? " · Recording" : ""));
            if (toggle.isChecked() != SuperInputStats.enabled) toggle.setChecked(SuperInputStats.enabled);
            counters.setText((SuperInputStats.enabled ? "RECORDING\n" : "STOPPED (last session)\n") + SuperInputStats.summary());
            StringBuilder list = new StringBuilder("Saved reports: " + saved.length());
            for (int i=0; i<saved.length(); i++) {
                String report = saved.optString(i);
                int end = report.indexOf("\n\n");
                list.append("\n\n").append(i+1).append(". ").append(end < 0 ? report : report.substring(0,end));
            }
            savedList.setText(list.toString());
        }
        public void run() { if (isShown()) refresh(); postDelayed(this,1000); }
        protected void onAttachedToWindow() { super.onAttachedToWindow(); removeCallbacks(this); post(this); post(() -> updateOverlay(getContext())); }
        protected void onDetachedFromWindow() { removeCallbacks(this); super.onDetachedFromWindow(); }
    }

    private static String currentReport(Context c) {
        String version = "unknown";
        try { version = c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionName; }
        catch (android.content.pm.PackageManager.NameNotFoundException ignored) {}
        return SuperInputStats.report() + "\n"+SuperMouseInput.liveSummary()+"\n" + SuperCameraFrameGen.summary(c) + "\n" + SuperBackground.report(c) + "\nDevice: " + Build.MANUFACTURER + " " + Build.MODEL
            + "\nAndroid: " + Build.VERSION.RELEASE + "\nApp: " + c.getPackageName() + " " + version;
    }

    private static void copyReport(Context c, String report) {
        ClipboardManager clipboard = (ClipboardManager)c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            try {
                clipboard.setPrimaryClip(ClipData.newPlainText("Super Gamehub Lite diagnostics",report));
                Toast.makeText(c,"Diagnostics copied",Toast.LENGTH_SHORT).show();
            } catch (RuntimeException e) {
                Toast.makeText(c,"Could not copy reports; saved reports are kept",Toast.LENGTH_LONG).show();
            }
        }
    }

    private static void updateOverlay(Context c) {
        Activity a = activity(c);
        if (a == null) return;
        ViewGroup content = a.findViewById(android.R.id.content);
        if (!(content instanceof FrameLayout)) return;
        DiagnosticsOverlay overlay = content.findViewWithTag(OVERLAY);
        if (overlay == null && (SuperInputStats.enabled || hudEnabled)) {
            overlay = new DiagnosticsOverlay(a);
            overlay.setTag(OVERLAY);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.RIGHT);
            lp.topMargin=dp(c,8); lp.rightMargin=dp(c,8);
            content.addView(overlay,lp);
        }
        if (overlay != null) overlay.start();
    }

    private static final class DiagnosticsOverlay extends TextView implements Runnable {
        DiagnosticsOverlay(Context c) {
            super(c);
            setTextColor(CYAN); setTextSize(11); setTypeface(Typeface.MONOSPACE);
            setBackground(background(0xdd07101d,false));
            setPadding(dp(c,8),dp(c,5),dp(c,8),dp(c,5));
            setClickable(false); setFocusable(false); setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            setElevation(dp(c,20));
        }
        void start() { removeCallbacks(this); run(); }
        public void run() {
            if (!SuperInputStats.enabled && !hudEnabled) { setVisibility(View.GONE); return; }
            setVisibility(View.VISIBLE);
            setText("SUPER INPUT\n" + (hudEnabled
                ? SuperMouseInput.liveSummary() + "\n" + SuperControllerInput.liveSummary() + "\n" + SuperCameraFrameGen.hudSummary()
                : SuperInputStats.summary()));
            postDelayed(this,hudEnabled ? 200 : 1000);
        }
        protected void onDetachedFromWindow() { removeCallbacks(this); super.onDetachedFromWindow(); }
    }
}
