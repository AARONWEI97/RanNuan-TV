package com.github.tvbox.osc.ui.tv.widget;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.util.AttributeSet;
import android.widget.SeekBar;

import com.github.tvbox.osc.R;

public final class VodSeekBar extends SeekBar {
    private static final float RESTING_SCALE = .8f;

    private final BrandThumb brandThumb;
    private ValueAnimator thumbAnimator;
    private boolean thumbPressed;

    public VodSeekBar(Context context, AttributeSet attrs) {
        super(context, attrs);
        BitmapDrawable image = (BitmapDrawable) context.getDrawable(R.drawable.splash_wordmark_logo);
        brandThumb = new BrandThumb(getResources(), image.getBitmap());
        setThumb(brandThumb);
        int halfWidth = brandThumb.getIntrinsicWidth() / 2;
        int thumbSpace = (brandThumb.getIntrinsicWidth() + 1) / 2;
        setThumbOffset(halfWidth);
        setPaddingRelative(getPaddingStart() + thumbSpace, getPaddingTop(),
                getPaddingEnd() + thumbSpace, getPaddingBottom());
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        boolean pressed = isPressed() && isEnabled();
        if (brandThumb == null || pressed == thumbPressed) return;
        thumbPressed = pressed;
        if (thumbAnimator != null) thumbAnimator.cancel();
        thumbAnimator = ValueAnimator.ofFloat(brandThumb.scale, pressed ? 1f : RESTING_SCALE);
        thumbAnimator.setDuration(pressed ? 130 : 180);
        thumbAnimator.addUpdateListener(animation -> brandThumb.setScale((float) animation.getAnimatedValue()));
        thumbAnimator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (thumbAnimator != null) thumbAnimator.cancel();
        thumbPressed = false;
        brandThumb.setScale(RESTING_SCALE);
        super.onDetachedFromWindow();
    }

    private static final class BrandThumb extends BitmapDrawable {
        private final int width;
        private final int height;
        private float scale = RESTING_SCALE;

        BrandThumb(Resources resources, Bitmap bitmap) {
            super(resources, bitmap);
            height = resources.getDimensionPixelSize(R.dimen.vs_35);
            width = Math.round(height * bitmap.getWidth() / (float) bitmap.getHeight());
            setFilterBitmap(true);
        }

        @Override
        public int getIntrinsicWidth() {
            return width;
        }

        @Override
        public int getIntrinsicHeight() {
            return height;
        }

        void setScale(float scale) {
            this.scale = scale;
            invalidateSelf();
        }

        @Override
        public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            canvas.save();
            canvas.scale(scale, scale, bounds.exactCenterX(), bounds.exactCenterY());
            super.draw(canvas);
            canvas.restore();
        }
    }
}
