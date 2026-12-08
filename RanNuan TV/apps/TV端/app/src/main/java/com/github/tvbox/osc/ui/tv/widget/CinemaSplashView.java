package com.github.tvbox.osc.ui.tv.widget;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;

import androidx.core.view.animation.PathInterpolatorCompat;

import com.github.tvbox.osc.R;

public class CinemaSplashView extends View {
    private static final long DURATION_MS = 3750L;
    private static final int ROOM = 0xFF101014;
    private static final int PAPER = 0xFFF4EADA;
    private static final Interpolator CAMERA_EASE = PathInterpolatorCompat.create(.44f, 0f, .38f, 1f);
    private static final int VIEWER_FRAMES = 4;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint brand = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF screen = new RectF();
    private final RectF image = new RectF();
    private final Rect frame = new Rect();
    private final Bitmap viewer;
    private final Bitmap logo;
    private LinearGradient roomLight;
    private LinearGradient curtainLight;
    private float elapsed;
    private View page;
    private int pageAccessibility;
    private ValueAnimator animation;
    private final Runnable startAnimation = () -> {
        if (isAttachedToWindow() && animation != null && !animation.isStarted()) animation.start();
    };

    public CinemaSplashView(Context context) {
        super(context);
        setClickable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        viewer = BitmapFactory.decodeResource(getResources(), R.drawable.splash_ranran);
        logo = BitmapFactory.decodeResource(getResources(), R.drawable.splash_wordmark_logo);
        brand.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        brand.setColor(PAPER);
    }

    public void playOver(ViewGroup content, Runnable onFinish) {
        page = content.getChildAt(0);
        pageAccessibility = page.getImportantForAccessibility();
        page.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        animation = ValueAnimator.ofFloat(0f, DURATION_MS);
        animation.setDuration(DURATION_MS);
        animation.setInterpolator(new LinearInterpolator());
        animation.addUpdateListener(animator -> {
            elapsed = (Float) animator.getAnimatedValue();
            updateProjection(getWidth(), getHeight());
            invalidate();
        });
        animation.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animator) {
                content.removeView(CinemaSplashView.this);
                onFinish.run();
            }
        });
        content.addView(this, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(startAnimation);
        if (animation != null) {
            animation.removeAllListeners();
            animation.cancel();
            animation = null;
        }
        if (page != null) {
            page.setScaleX(1f);
            page.setScaleY(1f);
            page.setTranslationX(0f);
            page.setTranslationY(0f);
            page.setImportantForAccessibility(pageAccessibility);
            page = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        if (h <= 0) return;
        roomLight = new LinearGradient(0f, 0f, 0f, h * .79f,
                new int[]{0xFF18181D, 0xFF302A29, ROOM}, null, Shader.TileMode.CLAMP);
        curtainLight = new LinearGradient(0f, h * .14f, 0f, h * .68f,
                0xFF66574C, 0xFF403934, Shader.TileMode.CLAMP);
        updateProjection(w, h);
        if (animation != null && !animation.isStarted()) postOnAnimation(startAnimation);
    }

    private void updateProjection(float w, float h) {
        if (w <= 0 || h <= 0) return;

        float push = beat(1480, 2160);
        float initialWidth = w * .52f;
        float screenWidth = mix(initialWidth, w, push);
        float screenHeight = mix(Math.min(h * .52f, initialWidth / 1.72f), h, push);
        float cx = w * mix(.59f, .5f, push);
        float cy = h * mix(.40f, .5f, push);
        screen.set(cx - screenWidth / 2f, cy - screenHeight / 2f,
                cx + screenWidth / 2f, cy + screenHeight / 2f);
        if (page != null) {
            page.setScaleX(screenWidth / w);
            page.setScaleY(screenWidth / w);
            page.setTranslationX(cx - w / 2f);
            page.setTranslationY(cy - h / 2f);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        fill(Color.WHITE, 1f);
        paint.setShader(roomLight);
        canvas.drawRect(0f, 0f, w, screen.top, paint);
        canvas.drawRect(0f, screen.top, screen.left, screen.bottom, paint);
        canvas.drawRect(screen.right, screen.top, w, screen.bottom, paint);
        canvas.drawRect(0f, screen.bottom, w, h, paint);
        fill(ROOM, 1f);
        canvas.drawRect(0f, Math.max(h * .72f, screen.bottom), w, h, paint);

        canvas.save();
        canvas.clipRect(screen);
        drawCurtain(canvas);
        drawBrand(canvas, h, w * .52f, screen.width());
        canvas.restore();

        if (elapsed < 3190f) drawViewer(canvas, w, h);
    }

    private void drawCurtain(Canvas canvas) {
        fill(0xFF282427, 1f - beat(1430, 320));
        canvas.drawRect(screen, paint);
        float light = 1f - beat(1720, 1080);
        float top = mix(screen.bottom, screen.top, beat(220, 940));
        fill(Color.WHITE, light);
        paint.setShader(curtainLight);
        canvas.drawRect(screen.left, top, screen.right, screen.bottom, paint);
        fill(PAPER, light * .68f);
        canvas.drawRect(screen.left, top, screen.right, top + getHeight() * .002f, paint);
    }

    private void drawBrand(Canvas canvas, float height, float initialWidth, float screenWidth) {
        float opacity = beat(680, 520) * (1f - beat(1620, 600));
        if (opacity <= 0f) return;
        float titleSize = height * .089f;
        brand.setTextSize(titleSize);
        float titleWidth = brand.measureText("冉暖");
        brand.setTextSize(titleSize * .60f);
        float suffixWidth = brand.measureText("TV");
        float logoHeight = titleSize * 1.30f;
        float logoWidth = logoHeight * logo.getWidth() / logo.getHeight();
        float gap = titleSize * .25f;
        float groupWidth = logoWidth + 2f * gap + titleWidth + suffixWidth;
        float scale = Math.min(initialWidth * .76f / groupWidth, 1.5f) * screenWidth / initialWidth;
        float cx = screen.centerX();
        float cy = screen.centerY() + (1f - beat(220, 940)) * screen.height() * .30f;
        float left = cx - groupWidth / 2f;
        canvas.save();
        canvas.scale(scale, scale, cx, cy);
        fill(Color.WHITE, opacity);
        image.set(left, cy - logoHeight / 2f, left + logoWidth, cy + logoHeight / 2f);
        canvas.drawBitmap(logo, null, image, paint);
        brand.setTextSize(titleSize);
        brand.setAlpha(Math.round(255f * opacity));
        float baseline = cy - (brand.ascent() + brand.descent()) / 2f;
        float x = left + logoWidth + gap;
        canvas.drawText("冉暖", x, baseline, brand);
        brand.setTextSize(titleSize * .60f);
        canvas.drawText("TV", x + titleWidth + gap, baseline, brand);
        canvas.restore();
    }

    private void drawViewer(Canvas canvas, float w, float h) {
        int frameWidth = viewer.getWidth() / VIEWER_FRAMES;
        int index = Math.max(0, Math.min(VIEWER_FRAMES - 1, (int) ((elapsed - 230f) / (530f / 3))));
        frame.set(index * frameWidth, 0, (index + 1) * frameWidth, viewer.getHeight());
        float width = Math.min(w * .24f, h * .39f);
        float height = width * viewer.getHeight() / frameWidth;
        float left = w * .15f;
        float top = h * .94f - height;
        float scale = 1f + 2.8f * beat(1480, 1710);
        canvas.save();
        canvas.scale(scale, scale, w * .59f, h * .40f);
        fill(Color.WHITE, .48f + .5f * beat(220, 740));
        image.set(left, top, left + width, top + height);
        canvas.drawBitmap(viewer, frame, image, paint);
        fill(0xFF292427, 1f);
        image.set(left - width * .12f, top + height * .78f, left + width * 1.12f, top + height * 2.78f);
        canvas.drawRoundRect(image, width * .18f, width * .18f, paint);
        canvas.restore();
    }

    private void fill(int color, float opacity) {
        paint.setShader(null);
        paint.setColor(color);
        paint.setAlpha(Math.round(255f * opacity));
    }

    private float beat(int start, int duration) {
        return CAMERA_EASE.getInterpolation(Math.max(0f, Math.min(1f, (elapsed - start) / duration)));
    }

    private static float mix(float start, float end, float progress) {
        return start + (end - start) * progress;
    }
}
