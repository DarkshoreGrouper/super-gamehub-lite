package com.xj.winemu.sidebar;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputType;
import android.text.Layout;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Shared search, selection and copy controls for both log viewers. */
public final class SuperLogPanel extends LinearLayout {
    private static final int MATCH = 0xff5d4d24;
    private static final int CURRENT_MATCH = 0xff246d79;

    private final EditText query;
    private final Button search;
    private final Button copy;
    private final Button clear;
    private final boolean retained;
    private final LinearLayout results;
    private final TextView resultCount;
    private final Button previous;
    private final Button next;
    private final ScrollView scroll;
    private final TextView logView;

    private String logText;
    private String activeQuery = "";
    private final List<BackgroundColorSpan> matches = new ArrayList<>();
    private Spannable highlighted;
    private BackgroundColorSpan currentHighlight;
    private int currentMatch = -1;

    public static void bindDeveloperOptions(View root, TextView title, int debugTitle) {
        LinearLayout slot = root.findViewWithTag("super-inline-win-logs");
        if (slot == null) return;
        boolean visible = android.text.TextUtils.equals(title.getText(), root.getResources().getText(debugTitle));
        slot.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (!visible) return;
        if (slot.getChildCount() == 0) {
            slot.addView(new SuperLogPanel(root.getContext(), 0, null), new LinearLayout.LayoutParams(-1, -2));
        } else {
            ((SuperLogPanel) slot.getChildAt(0)).refresh();
        }
    }

    SuperLogPanel(Context context, int availableWidth, Runnable dismiss) {
        super(context);
        retained = dismiss == null;
        setOrientation(LinearLayout.VERTICAL);
        setPadding(dp(16), dp(12), dp(16), dp(16));
        setBackground(SuperControls.surface(context, SuperControls.PANEL, SuperControls.EDGE, 14));

        LinearLayout header = row();
        TextView title = SuperControls.label(context, "WinEmu Logs", 19, SuperControls.TEXT);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        header.addView(title, weighted());
        if (!retained) header.addView(iconButton("×", "Close log viewer", dismiss));
        addView(header);

        LinearLayout searchGroup = row();
        query = new EditText(getContext());
        query.setSingleLine(true);
        query.setHint("Find in log");
        query.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        SuperControls.input(query);
        searchGroup.addView(query, weighted());
        search = button("Search", true, this::runSearch);
        appendButton(searchGroup, search);

        LinearLayout actions = row();
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        copy = button("Copy log", false, this::copyLog);
        actions.addView(copy);
        appendButton(actions, button("Refresh", false, this::refresh));

        clear = retained ? button("Clear", false, this::clearLog) : null;
        if (clear != null) appendButton(actions, clear);

        if (availableWidth >= dp(520)) {
            LinearLayout toolbar = row();
            toolbar.addView(searchGroup, weighted());
            LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(-2, -2);
            actionParams.setMarginStart(dp(18));
            toolbar.addView(actions, actionParams);
            addSpaced(this, toolbar);
        } else {
            addSpaced(this, searchGroup);
            addSpaced(this, actions);
        }
        query.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_SEARCH) {
                return false;
            }
            if (search.isEnabled()) {
                runSearch();
            }
            return true;
        });

        results = row();
        results.setPadding(dp(10), dp(4), dp(4), dp(4));
        results.setBackground(SuperControls.surface(getContext(), SuperControls.INSET, SuperControls.EDGE, 8));
        resultCount = SuperControls.label(getContext(), "", 13, SuperControls.MUTED);
        resultCount.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        results.addView(resultCount, weighted());
        previous = iconButton("↑", "Previous result", () -> moveMatch(-1));
        next = iconButton("↓", "Next result", () -> moveMatch(1));
        appendButton(results, previous);
        appendButton(results, next);
        appendButton(results, iconButton("×", "Close search results", this::clearSearch));
        results.setVisibility(View.GONE);
        addSpaced(this, results);

        scroll = retained ? new InlineLogScrollView(context) : new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setBackground(SuperControls.surface(getContext(), SuperControls.INSET, SuperControls.EDGE, 8));
        scroll.setClipToOutline(true);
        logView = SuperControls.label(getContext(), "", 12, SuperControls.TEXT);
        logView.setGravity(Gravity.TOP | Gravity.START);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextIsSelectable(true);
        logView.setPadding(dp(12), dp(10), dp(12), dp(10));
        logView.setLineSpacing(dp(2), 1f);
        scroll.addView(logView, new ScrollView.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams logParams = retained
            ? new LinearLayout.LayoutParams(-1, dp(300))
            : new LinearLayout.LayoutParams(-1, 0, 1);
        logParams.topMargin = dp(10);
        addView(scroll, logParams);

        query.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                if (!activeQuery.isEmpty() && !activeQuery.contentEquals(text)) {
                    clearSearch();
                }
                updateActions();
            }
        });

        refresh();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (retained) refresh();
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private LinearLayout.LayoutParams weighted() {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
    }

    private void appendButton(LinearLayout row, Button button) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.setMarginStart(dp(6));
        row.addView(button, params);
    }

    private void addSpaced(LinearLayout column, View row) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(8);
        column.addView(row, params);
    }

    private Button button(String title, boolean primary, Runnable action) {
        Button button = SuperControls.action(getContext(), title, primary);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private Button iconButton(String icon, String description, Runnable action) {
        Button button = button(icon, false, action);
        button.setTextSize(18);
        button.setMinimumWidth(dp(44));
        button.setContentDescription(description);
        return button;
    }

    private int dp(int value) {
        return SuperControls.dp(getContext(), value);
    }

    private void refresh() {
        String updated = retained ? SuperLogHistory.retained(getContext()) : SuperLogHistory.snapshot();
        if (logText != null && logText.equals(updated)) {
            return;
        }
        boolean showTail = retained && (logText == null || logText.isEmpty());
        int oldScroll = scroll.getScrollY();
        int oldMatch = currentMatch;
        logText = updated;
        if (logText == null || activeQuery.isEmpty()) {
            clearSearch();
            scroll.post(() -> scroll.scrollTo(0, showTail ? logView.getHeight() : oldScroll));
        } else {
            findMatches(oldMatch);
        }
        updateActions();
    }

    private void updateActions() {
        boolean hasLog = logText != null && !logText.isEmpty();
        search.setEnabled(hasLog && query.length() > 0);
        copy.setEnabled(hasLog);
        if (clear != null) clear.setEnabled(hasLog);
    }

    private void showPlainLog() {
        if (logText == null) {
            logView.setText(retained ? "No saved log. Enable Log Server and launch the game."
                : "Enable Log Server in Game Settings → Developer Options to view logs here.");
        } else {
            logView.setText(logText.isEmpty() ? "No log entries yet. Tap Refresh to check again." : logText);
        }
    }

    private void runSearch() {
        activeQuery = query.getText().toString();
        InputMethodManager keyboard =
            (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keyboard != null) {
            keyboard.hideSoftInputFromWindow(query.getWindowToken(), 0);
        }
        findMatches(0);
    }

    private void clearSearch() {
        activeQuery = "";
        matches.clear();
        currentMatch = -1;
        highlighted = null;
        currentHighlight = null;
        results.setVisibility(View.GONE);
        showPlainLog();
    }

    private void findMatches(int selected) {
        matches.clear();
        currentMatch = -1;
        currentHighlight = null;
        Matcher matcher = Pattern.compile(activeQuery,
            Pattern.LITERAL | Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(logText);
        SpannableString marked = new SpannableString(logText);
        while (matcher.find()) {
            BackgroundColorSpan match = new BackgroundColorSpan(MATCH);
            matches.add(match);
            marked.setSpan(match, matcher.start(), matcher.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        logView.setText(marked, TextView.BufferType.SPANNABLE);
        highlighted = (Spannable) logView.getText();
        results.setVisibility(View.VISIBLE);
        previous.setEnabled(matches.size() > 1);
        next.setEnabled(matches.size() > 1);
        if (matches.isEmpty()) {
            resultCount.setText("0 results");
        } else {
            selectMatch(Math.max(0, Math.min(selected, matches.size() - 1)));
        }
    }

    private void moveMatch(int direction) {
        int count = matches.size();
        if (count > 1) {
            selectMatch((currentMatch + direction + count) % count);
        }
    }

    private void selectMatch(int index) {
        if (currentHighlight != null) {
            int oldStart = highlighted.getSpanStart(currentHighlight);
            int oldEnd = highlighted.getSpanEnd(currentHighlight);
            highlighted.removeSpan(currentHighlight);
            highlighted.setSpan(matches.get(currentMatch), oldStart, oldEnd,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        currentMatch = index;
        BackgroundColorSpan match = matches.get(index);
        int start = highlighted.getSpanStart(match);
        int end = highlighted.getSpanEnd(match);
        highlighted.removeSpan(match);
        currentHighlight = new BackgroundColorSpan(CURRENT_MATCH);
        highlighted.setSpan(currentHighlight, start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        resultCount.setText((index + 1) + " of " + matches.size() + " results");
        BackgroundColorSpan target = currentHighlight;
        logView.post(() -> {
            Layout layout = logView.getLayout();
            if (layout != null && currentHighlight == target) {
                int lineTop = layout.getLineTop(layout.getLineForOffset(start));
                scroll.smoothScrollTo(0, Math.max(0, lineTop + logView.getTotalPaddingTop()
                    - scroll.getHeight() / 4));
            }
        });
    }

    private void clearLog() {
        if (SuperLogHistory.clearRetained(getContext())) {
            clearSearch();
            refresh();
        } else {
            Toast.makeText(getContext(), "Could not clear the saved log.", Toast.LENGTH_SHORT).show();
        }
    }

    private void copyLog() {
        ClipboardManager clipboard =
            (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null || logText == null) {
            return;
        }
        try {
            clipboard.setPrimaryClip(ClipData.newPlainText("WinEmu log", logText));
            Toast.makeText(getContext(), "Log copied", Toast.LENGTH_SHORT).show();
        } catch (RuntimeException error) {
            Toast.makeText(getContext(), "Could not copy the full log", Toast.LENGTH_SHORT).show();
        }
    }

    private static final class InlineLogScrollView extends ScrollView {
        InlineLogScrollView(Context context) {
            super(context);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            ViewParent parent = getParent();
            int action = event.getActionMasked();
            // The selectable text can consume DOWN before an OnTouchListener on
            // this ScrollView runs. Protect the gesture before dispatching it.
            if (parent != null && action == MotionEvent.ACTION_DOWN
                    && (canScrollVertically(-1) || canScrollVertically(1))) {
                parent.requestDisallowInterceptTouchEvent(true);
            }
            boolean handled = super.dispatchTouchEvent(event);
            if (parent != null && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
                parent.requestDisallowInterceptTouchEvent(false);
            }
            return handled;
        }
    }
}
