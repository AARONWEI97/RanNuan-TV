package com.github.tvbox.osc.ui.tv.widget;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

public final class DefaultWallpaperDrawable extends Drawable {
    private static final ColorFilter DIM =
            new PorterDuffColorFilter(0x99080b12, PorterDuff.Mode.SRC_ATOP);

    private final Bitmap wallpaper;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF imageBounds = new RectF();

    public DefaultWallpaperDrawable(Bitmap wallpaper) {
        this.wallpaper = wallpaper;
        paint.setColorFilter(DIM);
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        float scale = Math.max(bounds.width() / (float) wallpaper.getWidth(),
                bounds.height() / (float) wallpaper.getHeight());
        float width = wallpaper.getWidth() * scale;
        float height = wallpaper.getHeight() * scale;
        // Keep the dog near the bottom of the photo in wide TV layouts.
        float left = bounds.exactCenterX() - width / 2f;
        imageBounds.set(left, bounds.bottom - height, left + width, bounds.bottom);
    }

    @Override
    public void draw(Canvas canvas) {
        canvas.save();
        canvas.clipRect(getBounds());
        canvas.drawBitmap(wallpaper, null, imageBounds, paint);
        canvas.restore();
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        paint.setColorFilter(colorFilter == null ? DIM : colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
