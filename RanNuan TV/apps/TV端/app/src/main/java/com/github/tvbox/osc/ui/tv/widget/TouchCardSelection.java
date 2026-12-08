package com.github.tvbox.osc.ui.tv.widget;

import android.view.View;
import android.view.ViewTreeObserver;

import com.github.tvbox.osc.R;

/** Tracks the card awaiting touch confirmation in each window. */
public final class TouchCardSelection implements View.OnAttachStateChangeListener,
        ViewTreeObserver.OnTouchModeChangeListener {
    private final View root;
    private final View card;
    private final Object item;
    private final ViewTreeObserver observer;

    private TouchCardSelection(View root, View card, Object item) {
        this.root = root;
        this.card = card;
        this.item = item;
        observer = root.getViewTreeObserver();
        observer.addOnTouchModeChangeListener(this);
        card.addOnAttachStateChangeListener(this);
        card.setActivated(true);
        root.setTag(R.id.touch_card_selection, this);
    }

    public static boolean confirm(View card, Object item) {
        View root = card.getRootView();
        TouchCardSelection previous = (TouchCardSelection) root.getTag(R.id.touch_card_selection);
        boolean confirmed = !card.isInTouchMode()
                || (previous != null && previous.card == card && previous.item == item);
        if (previous != null) previous.reset();
        if (!confirmed) new TouchCardSelection(root, card, item);
        return confirmed;
    }

    public static void clear(View view) {
        if (view == null) return;
        TouchCardSelection selection =
                (TouchCardSelection) view.getRootView().getTag(R.id.touch_card_selection);
        if (selection != null) selection.reset();
    }

    private void reset() {
        if (root.getTag(R.id.touch_card_selection) != this) return;
        root.setTag(R.id.touch_card_selection, null);
        card.setActivated(false);
        card.removeOnAttachStateChangeListener(this);
        if (observer.isAlive()) observer.removeOnTouchModeChangeListener(this);
    }

    @Override
    public void onViewAttachedToWindow(View view) {
    }

    @Override
    public void onViewDetachedFromWindow(View view) {
        reset();
    }

    @Override
    public void onTouchModeChanged(boolean inTouchMode) {
        if (!inTouchMode) reset();
    }
}
