package com.github.tvbox.osc.ui.tv.widget;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.github.tvbox.osc.R;

public final class HomeSidebar extends ScrollView {
    private final LinearLayout entries;
    private final LinearLayout expandedEntries;
    private TextView shortcutHint;
    private TextView focusedShortcut;
    private TextView hoveredShortcut;
    private boolean expanded;

    public HomeSidebar(Context context, AttributeSet attrs) {
        super(context, attrs);
        setFillViewport(false);
        setVerticalScrollBarEnabled(false);
        setFocusable(false);
        entries = newColumn();
        entries.setPadding(0, size(R.dimen.vs_20), 0, size(R.dimen.vs_20));
        addView(entries, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        expandedEntries = newColumn();
        setExpanded(false);
    }

    private LinearLayout newColumn() {
        LinearLayout column = new LinearLayout(getContext());
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    public TextView addShortcut(int label, int icon, OnClickListener action) {
        return addRow(entries, getResources().getText(label), icon, action);
    }

    public TextView addOption(int label, int icon, OnClickListener action) {
        return addRow(expandedEntries, getResources().getText(label), icon, action);
    }

    public void finishShortcuts() {
        entries.addView(expandedEntries);
    }

    public void setShortcutHint(TextView hint) {
        shortcutHint = hint;
    }

    private TextView addRow(LinearLayout column, CharSequence label, int icon, OnClickListener action) {
        TextView row = new TextView(getContext());
        row.setText(label);
        row.setContentDescription(label);
        row.setTextColor(Color.WHITE);
        row.setTextSize(TypedValue.COMPLEX_UNIT_PX, size(R.dimen.ts_20));
        row.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
        row.setSingleLine(true);
        row.setEllipsize(TextUtils.TruncateAt.END);
        row.setFocusable(true);
        row.setId(View.generateViewId());
        row.setBackgroundResource(R.drawable.home_control_focus);
        row.setOnClickListener(action);
        setIcon(row, icon);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, size(R.dimen.vs_50));
        int margin = size(R.dimen.vs_5);
        params.setMargins(margin, 0, margin, size(R.dimen.vs_3));
        column.addView(row, params);
        if (column == entries) {
            row.setText(expanded ? label : null);
            row.setOnFocusChangeListener((view, focused) -> {
                if (focused) focusedShortcut = row;
                else if (focusedShortcut == row) focusedShortcut = null;
                updateShortcutHint();
            });
            row.setOnHoverListener((view, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_HOVER_ENTER) hoveredShortcut = row;
                else if (event.getActionMasked() == MotionEvent.ACTION_HOVER_EXIT && hoveredShortcut == row) {
                    hoveredShortcut = null;
                }
                updateShortcutHint();
                return false;
            });
        }
        return row;
    }

    public void setIcon(TextView row, int icon) {
        Drawable drawable = icon == 0 ? null : getContext().getDrawable(icon);
        int padding = size(R.dimen.vs_10);
        if (drawable != null) {
            int iconSize = size(R.dimen.vs_30);
            drawable.setBounds(0, 0, iconSize, iconSize);
        }
        row.setCompoundDrawables(drawable, null, null, null);
        row.setCompoundDrawablePadding(size(R.dimen.vs_14));
        row.setPadding(padding, 0, drawable == null ? padding : 0, 0);
    }

    public boolean isExpanded() {
        return expanded;
    }

    public void setExpanded(boolean expanded) {
        this.expanded = expanded;
        if (getLayoutParams() != null) {
            getLayoutParams().width = size(expanded ? R.dimen.vs_240 : R.dimen.vs_60);
            requestLayout();
        }
        expandedEntries.setVisibility(expanded ? VISIBLE : GONE);
        for (int i = 0; i < entries.getChildCount(); i++) {
            if (entries.getChildAt(i) instanceof TextView) {
                TextView shortcut = (TextView) entries.getChildAt(i);
                shortcut.setText(expanded ? shortcut.getContentDescription() : null);
            }
        }
        setBackgroundColor(expanded ? 0xff101119 : 0x550b0c12);
        if (!expanded) scrollTo(0, 0);
        updateShortcutHint();
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (!hasWindowFocus) hoveredShortcut = null;
        updateShortcutHint();
    }

    @Override
    protected void onScrollChanged(int x, int y, int oldX, int oldY) {
        super.onScrollChanged(x, y, oldX, oldY);
        updateShortcutHint();
    }

    private void updateShortcutHint() {
        if (shortcutHint == null) return;
        TextView row = hoveredShortcut != null ? hoveredShortcut : focusedShortcut;
        if (expanded || row == null || !hasWindowFocus()) {
            shortcutHint.setVisibility(GONE);
            return;
        }
        shortcutHint.setText(row.getContentDescription());
        shortcutHint.setTranslationY(entries.getTop() + row.getTop() - getScrollY());
        shortcutHint.setVisibility(VISIBLE);
    }

    private int size(int dimen) {
        return getResources().getDimensionPixelSize(dimen);
    }
}
