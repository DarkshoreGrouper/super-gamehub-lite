package com.xj.winemu.sidebar;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.Layout;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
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

/** A selectable snapshot of the same retained log entries shown by the WinEmu Log Server. */
final class SuperLogViewer extends Dialog {
    private static final int ACCENT = 0xff76e4ef;
    private static final int MATCH = 0xff535922;
    private static final int CURRENT_MATCH = 0xff166870;

    private final EditText query;
    private final Button search;
    private final Button copy;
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

    SuperLogViewer(Activity activity) {
        super(activity, android.R.style.Theme_Material_Dialog_NoActionBar);
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout content = new LinearLayout(getContext());
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(10), dp(16), dp(14));
        content.setFocusableInTouchMode(true);
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xff142238);
        background.setCornerRadius(dp(12));
        content.setBackground(background);

        LinearLayout header = row();
        TextView title = label("WinEmu Logs");
        title.setTextSize(20);
        title.setTextColor(ACCENT);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        header.addView(title, weighted());
        header.addView(iconButton("×", "Close log viewer", this::dismiss));
        content.addView(header);

        LinearLayout toolbar = row();
        query = new EditText(getContext());
        query.setSingleLine(true);
        query.setHint("Find in log");
        query.setContentDescription("Find in log");
        query.setTextColor(Color.WHITE);
        query.setHintTextColor(0xffb3c3d6);
        query.setTextSize(14);
        query.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        toolbar.addView(query, weighted());
        search = button("Search", this::runSearch);
        toolbar.addView(search);
        View spacer = new View(getContext());
        toolbar.addView(spacer, new LinearLayout.LayoutParams(dp(12), 1));
        copy = button("Copy log", this::copyLog);
        toolbar.addView(copy);
        toolbar.addView(button("Refresh", this::refresh));
        content.addView(toolbar);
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
        resultCount = label("");
        resultCount.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        results.addView(resultCount, weighted());
        previous = iconButton("↑", "Previous result", () -> moveMatch(-1));
        next = iconButton("↓", "Next result", () -> moveMatch(1));
        results.addView(previous);
        results.addView(next);
        results.addView(iconButton("×", "Close search results", this::clearSearch));
        results.setVisibility(View.GONE);
        content.addView(results);

        scroll = new ScrollView(getContext());
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(0xff0c1524);
        logView = label("");
        logView.setGravity(Gravity.TOP | Gravity.START);
        logView.setTextSize(12);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextIsSelectable(true);
        logView.setPadding(dp(10), dp(8), dp(10), dp(8));
        scroll.addView(logView, new ScrollView.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        content.addView(scroll, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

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

        setContentView(content);
        Window window = getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setGravity(Gravity.CENTER);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        content.requestFocus();
        refresh();
    }

    @Override
    protected void onStart() {
        super.onStart();
        DisplayMetrics metrics = getContext().getResources().getDisplayMetrics();
        View decor = getOwnerActivity() == null ? null : getOwnerActivity().getWindow().getDecorView();
        int width = decor != null && decor.getWidth() > 0 ? decor.getWidth() : metrics.widthPixels;
        int height = decor != null && decor.getHeight() > 0 ? decor.getHeight() : metrics.heightPixels;
        getWindow().setLayout(Math.max(1, width - dp(24)), Math.round(height * 0.88f));
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private LinearLayout.LayoutParams weighted() {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
    }

    private TextView label(String value) {
        TextView view = new TextView(getContext());
        view.setTextColor(0xffe4ebf6);
        view.setText(value);
        return view;
    }

    private Button button(String title, Runnable action) {
        Button button = new Button(getContext());
        button.setText(title);
        button.setAllCaps(false);
        button.setTextSize(13);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(9), 0, dp(9), 0);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private Button iconButton(String icon, String description, Runnable action) {
        Button button = button(icon, action);
        button.setTextSize(20);
        button.setMinimumWidth(dp(44));
        button.setContentDescription(description);
        return button;
    }

    private int dp(int value) {
        return Math.round(value * getContext().getResources().getDisplayMetrics().density);
    }

    private void refresh() {
        String updated = SuperLogHistory.snapshot();
        if (logText != null && logText.equals(updated)) {
            return;
        }
        int oldScroll = scroll.getScrollY();
        int oldMatch = currentMatch;
        logText = updated;
        if (logText == null || activeQuery.isEmpty()) {
            clearSearch();
            scroll.post(() -> scroll.scrollTo(0, oldScroll));
        } else {
            findMatches(oldMatch);
        }
        updateActions();
    }

    private void updateActions() {
        boolean hasLog = logText != null && !logText.isEmpty();
        search.setEnabled(hasLog && query.length() > 0);
        copy.setEnabled(hasLog);
    }

    private void showPlainLog() {
        if (logText == null) {
            logView.setText("Enable Log Server in Game Settings → Developer Options to view logs here.");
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
}
