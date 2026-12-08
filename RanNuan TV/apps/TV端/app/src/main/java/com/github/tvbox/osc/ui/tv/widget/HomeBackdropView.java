package com.github.tvbox.osc.ui.tv.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy;
import com.bumptech.glide.request.target.CustomViewTarget;
import com.bumptech.glide.request.transition.Transition;
import com.github.tvbox.osc.util.ImgUtil;

public class HomeBackdropView extends View {
    private static final int BASE_COLOR = 0xff0b0c12;
    private final Paint imagePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint overlayPaint = new Paint();
    private final RectF backdropBounds = new RectF();
    private final RectF portraitBounds = new RectF();
    private Bitmap artwork;
    private Bitmap portrait;
    private Shader sideScrim;
    private Shader verticalScrim;
    private String artworkUrl;

    private final CustomViewTarget<HomeBackdropView, Bitmap> artworkTarget =
            new CustomViewTarget<HomeBackdropView, Bitmap>(this) {
                @Override
                public void onResourceReady(@NonNull Bitmap resource,
                                            @Nullable Transition<? super Bitmap> transition) {
                    setArtworkBitmap(resource);
                }

                @Override
                public void onLoadFailed(@Nullable Drawable errorDrawable) {
                    setArtworkBitmap(null);
                }

                @Override
                protected void onResourceCleared(@Nullable Drawable placeholder) {
                    setArtworkBitmap(null);
                }
            };

    public HomeBackdropView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public void setArtwork(@Nullable String url) {
        if (TextUtils.equals(artworkUrl, url)) return;
        artworkUrl = url;
        if (TextUtils.isEmpty(url)) {
            Glide.with(this).clear(artworkTarget);
            return;
        }
        Glide.with(this).asBitmap()
                .load(ImgUtil.getImageModel(url))
                .override(1600, 1000)
                .downsample(DownsampleStrategy.AT_MOST)
                .disallowHardwareConfig()
                .dontTransform()
                .into(artworkTarget);
    }

    private void setArtworkBitmap(@Nullable Bitmap bitmap) {
        artwork = bitmap;
        portrait = bitmap != null && bitmap.getWidth() < bitmap.getHeight()
                ? featherPortrait(bitmap) : null;
        placeArtwork();
        invalidate();
    }

    private static Bitmap featherPortrait(Bitmap image) {
        int width = image.getWidth();
        int height = image.getHeight();
        Bitmap result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        result.setDensity(image.getDensity());
        Canvas canvas = new Canvas(result);
        canvas.drawBitmap(image, 0, 0, null);
        Paint mask = new Paint();
        mask.setShader(new LinearGradient(0, 0, width, 0,
                new int[]{Color.TRANSPARENT, Color.WHITE, Color.WHITE, Color.TRANSPARENT},
                new float[]{.03f, .3f, .84f, .97f}, Shader.TileMode.CLAMP));
        mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        canvas.drawRect(0, 0, width, height, mask);
        return result;
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        if (width <= 0 || height <= 0) return;
        sideScrim = new LinearGradient(0, 0, width, 0,
                new int[]{0xd90b0c12, 0x900b0c12, 0x180b0c12},
                new float[]{0f, .43f, 1f}, Shader.TileMode.CLAMP);
        verticalScrim = new LinearGradient(0, 0, 0, height,
                new int[]{0xd90b0c12, 0x250b0c12, 0x100b0c12, 0xc90b0c12, BASE_COLOR},
                new float[]{0f, .22f, .42f, .76f, 1f}, Shader.TileMode.CLAMP);
        placeArtwork();
    }

    private void placeArtwork() {
        if (artwork == null || getWidth() == 0 || getHeight() == 0) return;

        float width = getWidth();
        float height = getHeight();
        float imageWidth = artwork.getWidth();
        float imageHeight = artwork.getHeight();
        float cover = Math.max(width / imageWidth, height / imageHeight);
        float left = (width - imageWidth * cover) / 2f;
        float top = (height - imageHeight * cover) / 2f;
        backdropBounds.set(left, top, left + imageWidth * cover, top + imageHeight * cover);

        if (portrait == null) return;
        float portraitScale = height / imageHeight;
        float portraitWidth = imageWidth * portraitScale;
        float portraitLeft = Math.min(width * .75f - portraitWidth / 2f, width - portraitWidth);
        portraitBounds.set(portraitLeft, 0, portraitLeft + portraitWidth, height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (artwork == null) return;

        canvas.drawColor(BASE_COLOR);
        canvas.drawBitmap(artwork, null, backdropBounds, imagePaint);
        if (portrait != null) {
            canvas.drawColor(0xb90b0c12);
            canvas.drawBitmap(portrait, null, portraitBounds, imagePaint);
        }
        overlayPaint.setShader(sideScrim);
        canvas.drawRect(0, 0, getWidth(), getHeight(), overlayPaint);
        overlayPaint.setShader(verticalScrim);
        canvas.drawRect(0, 0, getWidth(), getHeight(), overlayPaint);
    }
}
