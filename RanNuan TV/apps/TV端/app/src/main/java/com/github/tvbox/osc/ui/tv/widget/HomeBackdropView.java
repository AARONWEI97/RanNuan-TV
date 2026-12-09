package com.github.tvbox.osc.ui.tv.widget;

import android.animation.ValueAnimator;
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
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.github.tvbox.osc.util.ImgUtil;

public class HomeBackdropView extends View {
    private static final int BASE_COLOR = 0xff0b0c12;
    private final Paint imagePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint overlayPaint = new Paint();
    private ArtworkTarget displayed;
    private ArtworkTarget outgoing;
    private ArtworkTarget pending;
    private Shader sideScrim;
    private Shader verticalScrim;
    private String artworkUrl;
    private float blend = 1f;
    private final Runnable loadArtwork = this::loadPendingArtwork;
    private final ValueAnimator fade = ValueAnimator.ofFloat(0f, 1f);

    private final class ArtworkTarget extends CustomTarget<Bitmap> {
        private final RectF backdropBounds = new RectF();
        private final RectF portraitBounds = new RectF();
        private Bitmap artwork;
        private Bitmap portrait;

        ArtworkTarget() {
            super(1600, 1000);
        }

        @Override
        public void onResourceReady(@NonNull Bitmap resource, @Nullable Transition<? super Bitmap> transition) {
            if (pending != this) return;
            pending = null;
            artwork = resource;
            portrait = artwork.getWidth() < artwork.getHeight() ? featherPortrait(artwork) : null;
            placeArtwork(this);
            showArtwork(this);
        }

        @Override
        public void onLoadFailed(@Nullable Drawable errorDrawable) {
            if (pending != this) return;
            pending = null;
            showArtwork(null);
        }

        @Override
        public void onLoadCleared(@Nullable Drawable placeholder) {
            artwork = null;
            portrait = null;
        }
    }

    public HomeBackdropView(Context context, AttributeSet attrs) {
        super(context, attrs);
        fade.setDuration(240);
        fade.addUpdateListener(animation -> {
            blend = (float) animation.getAnimatedValue();
            if (blend >= 1f) clearOutgoing();
            invalidate();
        });
    }

    public void setArtwork(@Nullable String url) {
        if (TextUtils.equals(artworkUrl, url)) return;
        artworkUrl = url;
        removeCallbacks(loadArtwork);
        if (pending != null) {
            Glide.with(this).clear(pending);
            pending = null;
        }
        // Keep the last frame while the user passes through several cards.
        postDelayed(loadArtwork, TextUtils.isEmpty(url) ? 450 : 150);
    }

    private void loadPendingArtwork() {
        if (TextUtils.isEmpty(artworkUrl)) {
            if (displayed != null) showArtwork(null);
            return;
        }
        pending = new ArtworkTarget();
        Glide.with(this).asBitmap()
                .load(ImgUtil.getImageModel(artworkUrl))
                .downsample(DownsampleStrategy.AT_MOST)
                .disallowHardwareConfig()
                .dontTransform()
                .into(pending);
    }

    private void showArtwork(@Nullable ArtworkTarget target) {
        fade.cancel();
        clearOutgoing();
        outgoing = displayed;
        displayed = target;
        fade.start();
    }

    private void clearOutgoing() {
        if (outgoing != null) {
            Glide.with(this).clear(outgoing);
            outgoing = null;
        }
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
        placeArtwork(displayed);
        placeArtwork(outgoing);
    }

    private void placeArtwork(ArtworkTarget layer) {
        if (layer == null || layer.artwork == null || getWidth() == 0 || getHeight() == 0) return;

        float width = getWidth();
        float height = getHeight();
        float imageWidth = layer.artwork.getWidth();
        float imageHeight = layer.artwork.getHeight();
        float cover = Math.max(width / imageWidth, height / imageHeight);
        float left = (width - imageWidth * cover) / 2f;
        float top = (height - imageHeight * cover) / 2f;
        layer.backdropBounds.set(left, top, left + imageWidth * cover, top + imageHeight * cover);

        if (layer.portrait == null) return;
        float portraitScale = height / imageHeight;
        float portraitWidth = imageWidth * portraitScale;
        float portraitLeft = Math.min(width * .75f - portraitWidth / 2f, width - portraitWidth);
        layer.portraitBounds.set(portraitLeft, 0, portraitLeft + portraitWidth, height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (displayed == null && outgoing == null) return;
        if (displayed == null) {
            int layer = canvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round((1f - blend) * 255));
            drawArtwork(canvas, outgoing);
            canvas.restoreToCount(layer);
        } else if (blend >= 1f) {
            drawArtwork(canvas, displayed);
        } else {
            if (outgoing != null) drawArtwork(canvas, outgoing);
            int layer = canvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(blend * 255));
            drawArtwork(canvas, displayed);
            canvas.restoreToCount(layer);
        }
    }

    private void drawArtwork(Canvas canvas, ArtworkTarget layer) {
        if (layer.artwork == null) return;
        canvas.drawColor(BASE_COLOR);
        canvas.drawBitmap(layer.artwork, null, layer.backdropBounds, imagePaint);
        if (layer.portrait != null) {
            canvas.drawColor(0xb90b0c12);
            canvas.drawBitmap(layer.portrait, null, layer.portraitBounds, imagePaint);
        }
        overlayPaint.setShader(sideScrim);
        canvas.drawRect(0, 0, getWidth(), getHeight(), overlayPaint);
        overlayPaint.setShader(verticalScrim);
        canvas.drawRect(0, 0, getWidth(), getHeight(), overlayPaint);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(loadArtwork);
        fade.cancel();
        if (pending != null) Glide.with(this).clear(pending);
        if (displayed != null) Glide.with(this).clear(displayed);
        clearOutgoing();
        pending = null;
        displayed = null;
        artworkUrl = null;
        super.onDetachedFromWindow();
    }
}
