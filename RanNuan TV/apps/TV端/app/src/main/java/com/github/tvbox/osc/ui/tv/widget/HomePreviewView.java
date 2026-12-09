package com.github.tvbox.osc.ui.tv.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.util.Log;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;

import com.github.tvbox.osc.bean.Movie;
import com.github.tvbox.osc.bean.SourceBean;

import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class HomePreviewView extends FrameLayout {
    private static final String TAG = "HomePreview";
    private static final long FOCUS_DELAY_MS = 400;
    private static final long FRAME_HOLD_MS = 650;
    private static final long LOAD_TIMEOUT_MS = 5000;
    private static final long SOURCE_TIMEOUT_MS = 8000;

    private final TextureView video;
    private final ImageView lastFrame;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HomePreviewResolver resolver = new HomePreviewResolver();
    private final ThreadPoolExecutor sourceWorker = previewWorker("home-preview-source");
    private final ThreadPoolExecutor trailerWorker = previewWorker("home-preview-trailer");
    private final ThreadPoolExecutor preloadWorker = previewWorker("home-preview-preload");
    private final Runnable fadeLastFrame = this::fadeLastFrame;
    private final Runnable preload = this::preloadNext;
    private final Runnable resolve = this::resolvePreferredSource;
    private final Runnable sourceTimeout = () -> resolveDouban(true);
    private Runnable loadTimeout;
    private Future<?> lookup;
    private Future<?> preloading;
    private int lookupGeneration;
    private ExoPlayer player;
    private Movie.Video requestedMovie;
    private Movie.Video nextMovie;
    private SourceBean streamSource;
    private boolean videoVisible;
    private Movie.Video sourceDetails;
    private DetailsListener detailsListener;
    private VideoSize videoSize = VideoSize.UNKNOWN;

    private static ThreadPoolExecutor previewWorker(String name) {
        ThreadPoolExecutor worker = new ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(), task -> new Thread(task, name));
        return worker;
    }

    public HomePreviewView(Context context, AttributeSet attrs) {
        super(context, attrs);
        video = new TextureView(context);
        addView(video, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        lastFrame = new ImageView(context);
        lastFrame.setScaleType(ImageView.ScaleType.FIT_XY);
        lastFrame.setVisibility(INVISIBLE);
        addView(lastFrame, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        addScrim(GradientDrawable.Orientation.LEFT_RIGHT, 0xee0b0c12, 0x900b0c12, 0x200b0c12);
        addScrim(GradientDrawable.Orientation.TOP_BOTTOM, 0xa80b0c12, 0x080b0c12, 0xfa0b0c12);
        setVisibility(INVISIBLE);
    }

    private void addScrim(GradientDrawable.Orientation orientation, int... colors) {
        View scrim = new View(getContext());
        scrim.setBackground(new GradientDrawable(orientation, colors));
        addView(scrim, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    public interface DetailsListener {
        void onDetails(Movie.Video movie, Movie.Video details, boolean fromDouban);
    }

    public void setDetailsListener(DetailsListener listener) {
        detailsListener = listener;
    }

    public void request(Movie.Video movie, Movie.Video next) {
        if (!isPlayable(movie)) movie = null;
        if (movie == requestedMovie) return;

        holdCurrentFrame();
        releasePlayer();
        cancelLookup();
        cancelPreload();
        main.removeCallbacks(resolve);
        requestedMovie = movie;
        nextMovie = next;
        sourceDetails = null;
        streamSource = null;
        if (movie != null) main.postDelayed(resolve, FOCUS_DELAY_MS);
    }

    private static boolean isPlayable(Movie.Video movie) {
        return movie != null && !"folder".equals(movie.tag) && !"cover".equals(movie.tag)
                && movie.name != null && !movie.name.trim().isEmpty();
    }

    private void resolvePreferredSource() {
        SourceBean source = HomePreviewResolver.preferredSource();
        if (source == null) {
            resolveDouban(true);
            return;
        }
        Movie.Video movie = requestedMovie;
        int generation = ++lookupGeneration;
        sourceWorker.purge();
        main.postDelayed(sourceTimeout, SOURCE_TIMEOUT_MS);
        lookup = sourceWorker.submit(() -> {
            HomePreviewResolver.SourcePreview preview = resolver.preview(movie, source);
            main.post(() -> {
                if (generation != lookupGeneration) return;
                lookup = null;
                main.removeCallbacks(sourceTimeout);
                sourceDetails = preview.details;
                if (sourceDetails != null && detailsListener != null) {
                    detailsListener.onDetails(movie, sourceDetails, false);
                }
                if (preview.stream == null) {
                    resolveDouban(true);
                } else {
                    streamSource = source;
                    startPreview(preview.stream);
                    if (HomePreviewResolver.needsDetails(movie, sourceDetails)) resolveDouban(false);
                }
            });
        });
    }

    private void preloadNext() {
        Movie.Video next = nextMovie;
        SourceBean source = HomePreviewResolver.preferredSource();
        if (!isPlayable(next) || source == null) return;
        preloadWorker.purge();
        preloading = preloadWorker.submit(() -> resolver.preview(next, source));
    }

    private void cancelPreload() {
        main.removeCallbacks(preload);
        if (preloading != null) {
            preloading.cancel(true);
            preloading = null;
        }
    }

    private void holdCurrentFrame() {
        if (videoVisible && video.isAvailable()) {
            int width = Math.min(video.getWidth(), 480);
            if (width > 0 && video.getHeight() > 0) {
                int height = Math.max(1, video.getHeight() * width / video.getWidth());
                Bitmap frame = video.getBitmap(width, height);
                if (frame != null) {
                    lastFrame.setImageBitmap(frame);
                    lastFrame.setVisibility(VISIBLE);
                }
            }
        }
        if (!hasLastFrame()) return;
        animate().cancel();
        lastFrame.animate().cancel();
        setAlpha(1f);
        lastFrame.setAlpha(1f);
        main.removeCallbacks(fadeLastFrame);
        main.postDelayed(fadeLastFrame, FRAME_HOLD_MS);
    }

    private boolean hasLastFrame() {
        return lastFrame.getVisibility() == VISIBLE;
    }

    private void fadeLastFrame() {
        if (!hasLastFrame()) return;
        if (videoVisible) {
            lastFrame.animate().alpha(0f).setDuration(240).withEndAction(this::clearLastFrame).start();
        } else {
            animate().alpha(0f).setDuration(240).withEndAction(this::clearLastFrame).start();
        }
    }

    private void clearLastFrame() {
        main.removeCallbacks(fadeLastFrame);
        lastFrame.animate().cancel();
        lastFrame.setVisibility(INVISIBLE);
        lastFrame.setImageDrawable(null);
        if (player == null) setVisibility(INVISIBLE);
    }

    private void resolveDouban(boolean playTrailer) {
        cancelLookup();
        Movie.Video movie = requestedMovie;
        if (movie == null) return;
        Movie.Video details = sourceDetails;
        int generation = lookupGeneration;
        trailerWorker.purge();
        lookup = trailerWorker.submit(() -> {
            HomePreviewResolver.DoubanPreview preview = resolver.doubanPreview(movie, details);
            main.post(() -> {
                if (generation != lookupGeneration) return;
                lookup = null;
                if (preview == null) return;
                if (detailsListener != null) detailsListener.onDetails(movie, preview.details, true);
                if (playTrailer && preview.trailer != null) startPreview(preview.trailer);
            });
        });
    }

    private void startPreview(HomePreviewResolver.Stream stream) {
        if (!hasLastFrame()) setAlpha(0f);
        video.setAlpha(0f);
        setVisibility(VISIBLE);

        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setDefaultRequestProperties(stream.headers);
        Context context = getContext();
        DataSource.Factory upstream = new DefaultDataSource.Factory(context, http);
        ExoPlayer preview = new ExoPlayer.Builder(context).build();
        player = preview;
        preview.setTrackSelectionParameters(preview.getTrackSelectionParameters().buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build());
        preview.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(), true);
        preview.setHandleAudioBecomingNoisy(true);
        preview.setVideoTextureView(video);

        boolean fullMovie = stream.startMs > 0;
        Runnable fail = () -> {
            if (player != preview) return;
            if (fullMovie && streamSource != null && requestedMovie != null) {
                resolver.forgetStream(requestedMovie, streamSource);
            }
            holdCurrentFrame();
            releasePlayer();
            if (fullMovie) resolveDouban(true);
            else main.postDelayed(preload, 600);
        };
        loadTimeout = fail;
        main.postDelayed(fail, LOAD_TIMEOUT_MS);
        preview.addListener(new Player.Listener() {
            private boolean firstFrame;
            private boolean ready;
            private boolean revealed;

            @Override
            public void onVideoSizeChanged(@NonNull VideoSize size) {
                if (player != preview) return;
                videoSize = size;
                centerCrop();
            }

            @Override
            public void onRenderedFirstFrame() {
                firstFrame = true;
                revealWhenReady();
            }

            @Override
            public void onPlaybackStateChanged(int state) {
                if (player != preview) return;
                if (state == Player.STATE_READY && !ready) {
                    if (fullMovie && (!preview.isCurrentMediaItemSeekable()
                            || preview.getDuration() <= stream.startMs
                            || preview.getCurrentPosition() < stream.startMs)) {
                        fail.run();
                        return;
                    }
                    ready = true;
                    preview.play();
                    revealWhenReady();
                } else if (state == Player.STATE_ENDED) {
                    if (revealed) {
                        Log.d(TAG, "Background video ended");
                        holdCurrentFrame();
                        releasePlayer();
                    } else {
                        fail.run();
                    }
                }
            }

            @Override
            public void onPlayerError(@NonNull PlaybackException error) {
                fail.run();
            }

            private void revealWhenReady() {
                if (player != preview || !ready || !firstFrame || revealed) return;
                revealed = true;
                main.removeCallbacks(fail);
                loadTimeout = null;
                videoVisible = true;
                video.setAlpha(1f);
                animate().cancel();
                animate().alpha(1f).setDuration(240).start();
                fadeLastFrame();
                main.postDelayed(preload, 600);
                Log.d(TAG, "Background video started at " + preview.getCurrentPosition() + " ms, audio track: "
                        + preview.getCurrentTracks().isTypeSelected(C.TRACK_TYPE_AUDIO));
            }
        });
        MediaItem item = new MediaItem.Builder().setUri(stream.uri).setMimeType(stream.mimeType).build();
        if (fullMovie) {
            preview.setMediaSource(new HlsMediaSource.Factory(HomePreviewMediaCache.hls(context, upstream))
                    .createMediaSource(item), stream.startMs);
        } else {
            preview.setMediaSource(new DefaultMediaSourceFactory(HomePreviewMediaCache.withCache(context, upstream))
                    .createMediaSource(item), stream.startMs);
        }
        preview.prepare();
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        centerCrop();
    }

    private void centerCrop() {
        if (videoSize.width == 0 || getWidth() == 0 || getHeight() == 0) return;
        float frameAspect = (float) getWidth() / getHeight();
        float videoAspect = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height;
        Matrix transform = new Matrix();
        transform.setScale(Math.max(1f, videoAspect / frameAspect),
                Math.max(1f, frameAspect / videoAspect), getWidth() / 2f, getHeight() / 2f);
        video.setTransform(transform);
    }

    public void stop() {
        requestedMovie = null;
        nextMovie = null;
        sourceDetails = null;
        streamSource = null;
        main.removeCallbacks(resolve);
        cancelPreload();
        cancelLookup();
        animate().cancel();
        clearLastFrame();
        releasePlayer();
    }

    public void clearCache() {
        stop();
        resolver.clearStreamCache();
        HomePreviewMediaCache.release();
    }

    private void cancelLookup() {
        lookupGeneration++;
        main.removeCallbacks(sourceTimeout);
        if (lookup != null) {
            lookup.cancel(true);
            lookup = null;
        }
    }

    private void releasePlayer() {
        if (loadTimeout != null) {
            main.removeCallbacks(loadTimeout);
            loadTimeout = null;
        }
        videoVisible = false;
        video.setAlpha(0f);
        if (!hasLastFrame()) {
            animate().cancel();
            setVisibility(INVISIBLE);
        }
        videoSize = VideoSize.UNKNOWN;
        video.setTransform(new Matrix());
        if (player != null) {
            ExoPlayer preview = player;
            player = null;
            preview.release();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }
}
