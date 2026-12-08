package com.github.tvbox.osc.ui.tv.widget;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Choreographer;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inspector.WindowInspector;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

public final class SourceStartupAdShield {
    private static final String TAG = "SourceStartupAdShield";
    private static final Pattern AD_HINT = Pattern.compile("^按任意键继续(?:\\s*·\\s*\\d+\\s*秒)?$");
    private static final Pattern QR_AD_TITLE = Pattern.compile("感谢支持");
    private static final Pattern QR_AD_HINT = Pattern.compile("扫描下方二维码，免费去除广告");
    private static final long IDLE_SCAN_MS = 250;

    private final Activity home;
    private final Runnable onAdSuppressed;
    private final Choreographer choreographer = Choreographer.getInstance();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Choreographer.FrameCallback frame = this::onFrame;
    private final Runnable idleScan = this::scanWhileHomeVisible;
    private long watchUntil;
    private boolean scanningFrames;
    private Object legacyGlobal;
    private Field legacyViews;

    public SourceStartupAdShield(Activity home, Runnable onAdSuppressed) {
        this.home = home;
        this.onAdSuppressed = onAdSuppressed;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            try {
                Class<?> globalClass = Class.forName("android.view.WindowManagerGlobal");
                legacyGlobal = globalClass.getMethod("getInstance").invoke(null);
                legacyViews = globalClass.getDeclaredField("mViews");
                legacyViews.setAccessible(true);
            } catch (ReflectiveOperationException | RuntimeException error) {
                Log.w(TAG, "Window inspection unavailable on this device", error);
            }
        }
    }

    public void watch(long durationMilliseconds) {
        watchUntil = Math.max(watchUntil, SystemClock.uptimeMillis() + durationMilliseconds);
        suppressAdWindows();
        if (!scanningFrames) {
            main.removeCallbacks(idleScan);
            scanningFrames = true;
            choreographer.postFrameCallback(frame);
        }
    }

    public void stop() {
        choreographer.removeFrameCallback(frame);
        main.removeCallbacks(idleScan);
        scanningFrames = false;
        watchUntil = 0;
    }

    private void onFrame(long frameTimeNanos) {
        suppressAdWindows();
        if (SystemClock.uptimeMillis() < watchUntil) {
            choreographer.postFrameCallback(frame);
        } else {
            scanningFrames = false;
            main.postDelayed(idleScan, IDLE_SCAN_MS);
        }
    }

    private void scanWhileHomeVisible() {
        suppressAdWindows();
        main.postDelayed(idleScan, IDLE_SCAN_MS);
    }

    private void suppressAdWindows() {
        View homeDecor = home.getWindow().getDecorView();
        for (View root : windowRoots()) {
            if (root == homeDecor || root.getVisibility() != View.VISIBLE
                    || !(root.getLayoutParams() instanceof WindowManager.LayoutParams)
                    || !belongsToHome(root.getContext())) continue;
            WindowManager.LayoutParams params = (WindowManager.LayoutParams) root.getLayoutParams();
            View content = root.findViewById(android.R.id.content);
            if (!(content instanceof ViewGroup) || ((ViewGroup) content).getChildCount() != 1) continue;
            View overlay = ((ViewGroup) content).getChildAt(0);
            boolean countdownAd = (params.flags & WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
                    && overlay.isClickable() && hasText(overlay, AD_HINT);
            boolean qrAd = hasText(overlay, QR_AD_TITLE) && hasText(overlay, QR_AD_HINT);
            if (!countdownAd && !qrAd) continue;

            // Leave the plugin's timeout and dismiss callback in charge of its own window.
            params.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            params.flags &= ~WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            params.alpha = 0f;
            params.dimAmount = 0f;
            root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            root.setVisibility(View.INVISIBLE);
            try {
                home.getWindowManager().updateViewLayout(root, params);
                Log.i(TAG, qrAd ? "Suppressed source QR advertisement" : "Suppressed source startup advertisement");
                onAdSuppressed.run();
            } catch (IllegalArgumentException alreadyDismissed) {
                // The plugin may already have removed this window.
            }
        }
    }

    @SuppressWarnings("unchecked")
    private List<View> windowRoots() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return WindowInspector.getGlobalWindowViews();
        }
        if (legacyViews != null) {
            try {
                return new ArrayList<>((List<View>) legacyViews.get(legacyGlobal));
            } catch (IllegalAccessException error) {
                legacyViews = null;
                Log.w(TAG, "Window inspection unavailable on this device", error);
            }
        }
        return Collections.emptyList();
    }

    private boolean belongsToHome(Context context) {
        while (context instanceof ContextWrapper) {
            if (context == home) return true;
            Context base = ((ContextWrapper) context).getBaseContext();
            if (base == context) return false;
            context = base;
        }
        return false;
    }

    private static boolean hasText(View view, Pattern text) {
        if (view instanceof TextView
                && text.matcher(((TextView) view).getText().toString().trim()).matches()) {
            return true;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) {
                if (hasText(group.getChildAt(index), text)) return true;
            }
        }
        return false;
    }
}
