package com.github.tvbox.osc.ui.tv.widget;

import android.content.Context;

import androidx.media3.common.C;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.exoplayer.hls.HlsDataSourceFactory;

import java.io.File;

final class HomePreviewMediaCache {
    private static final long MAX_BYTES = 64L * 1024 * 1024;
    private static SimpleCache cache;

    private HomePreviewMediaCache() {}

    static synchronized DataSource.Factory withCache(Context context, DataSource.Factory upstream) {
        if (cache == null) {
            Context app = context.getApplicationContext();
            cache = new SimpleCache(new File(app.getCacheDir(), "home-preview-media"),
                    new LeastRecentlyUsedCacheEvictor(MAX_BYTES), new StandaloneDatabaseProvider(app));
        }
        return new CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(upstream)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
    }

    static HlsDataSourceFactory hls(Context context, DataSource.Factory upstream) {
        DataSource.Factory cached = withCache(context, upstream);
        // Fetch manifests and encryption keys from the origin on every playback.
        return type -> (type == C.DATA_TYPE_MEDIA || type == C.DATA_TYPE_MEDIA_INITIALIZATION
                ? cached : upstream).createDataSource();
    }

    static synchronized void release() {
        if (cache == null) return;
        cache.release();
        cache = null;
    }
}
