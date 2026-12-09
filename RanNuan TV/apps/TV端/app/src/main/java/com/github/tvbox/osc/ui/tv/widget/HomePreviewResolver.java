package com.github.tvbox.osc.ui.tv.widget;

import android.net.Uri;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.LruCache;

import androidx.media3.common.MimeTypes;

import com.github.tvbox.osc.api.ApiConfig;
import com.github.tvbox.osc.bean.AbsXml;
import com.github.tvbox.osc.bean.Movie;
import com.github.tvbox.osc.bean.Movie.Video.UrlBean.UrlInfo;
import com.github.tvbox.osc.bean.SourceBean;
import com.github.tvbox.osc.util.DefaultConfig;
import com.github.tvbox.osc.viewmodel.SourceViewModel;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

final class HomePreviewResolver {
    static final long FULL_MOVIE_START_MS = TimeUnit.MINUTES.toMillis(10);
    private static final String DOUBAN_REFERER = "https://movie.douban.com/";
    private static final String DOUBAN_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    private static final Pattern SOURCE_DECORATION = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern TITLE_SEPARATORS = Pattern.compile("[\\p{P}\\p{Z}\\s·・]+");
    private static final Pattern DOUBAN_ID = Pattern.compile("[1-9][0-9]{0,11}");
    private static final Pattern DOUBAN_CLIP = Pattern.compile(
            "https://vt[0-9]+\\.doubanio\\.com/[^?#]+/view/movie/[^?#]+\\.mp4(?:[?#].*)?",
            Pattern.CASE_INSENSITIVE);
    private static final Map<String, String> DOUBAN_HEADERS;

    static {
        Map<String, String> headers = new HashMap<>();
        headers.put("Referer", DOUBAN_REFERER);
        headers.put("User-Agent", DOUBAN_USER_AGENT);
        DOUBAN_HEADERS = Collections.unmodifiableMap(headers);
    }

    static final class Stream {
        final Uri uri;
        final Map<String, String> headers;
        final long startMs;
        final String mimeType;

        Stream(Uri uri, Map<String, String> headers, long startMs) {
            this(uri, headers, startMs, null);
        }

        Stream(Uri uri, Map<String, String> headers, long startMs, String mimeType) {
            this.uri = uri;
            this.headers = headers;
            this.startMs = startMs;
            this.mimeType = mimeType;
        }
    }

    static final class DoubanPreview {
        final Movie.Video details;
        final Stream trailer;

        DoubanPreview(Movie.Video details, Stream trailer) {
            this.details = details;
            this.trailer = trailer;
        }
    }

    static final class SourcePreview {
        final Movie.Video details;
        final Stream stream;
        final long expires = SystemClock.uptimeMillis() + TimeUnit.MINUTES.toMillis(3);

        SourcePreview(Movie.Video details, Stream stream) {
            this.details = details;
            this.stream = stream;
        }
    }

    private final OkHttpClient network = new OkHttpClient.Builder()
            .callTimeout(3500, TimeUnit.MILLISECONDS)
            .build();
    private final SourceViewModel sources = new SourceViewModel();
    private final LruCache<List<String>, SourcePreview> recentStreams = new LruCache<>(24);
    // Used only by the Douban worker. Signed URLs are refreshed after a short interval.
    private final Map<String, DoubanPreview> recentPreviews = new LinkedHashMap<>();
    private long trailerCacheUntil;

    static SourceBean preferredSource() {
        for (SourceBean source : ApiConfig.get().getSourceBeanList()) {
            if (source.getName() != null && SOURCE_DECORATION.matcher(
                    Normalizer.normalize(source.getName(), Normalizer.Form.NFKC)).replaceAll("")
                    .contains("非凡资源")) return source;
        }
        return null;
    }

    SourcePreview preview(Movie.Video movie, SourceBean source) {
        List<String> key = streamKey(movie, source);
        SourcePreview cached = recentStreams.get(key);
        if (cached != null && cached.expires > SystemClock.uptimeMillis()) return cached;
        Movie.Video match = matchingMovie(movie, source);
        Stream stream = hlsMovie(match, source);
        SourcePreview resolved = new SourcePreview(match, stream);
        if (stream != null && !Thread.currentThread().isInterrupted()) recentStreams.put(key, resolved);
        return resolved;
    }

    void forgetStream(Movie.Video movie, SourceBean source) {
        recentStreams.remove(streamKey(movie, source));
    }

    void clearStreamCache() {
        recentStreams.evictAll();
    }

    private static List<String> streamKey(Movie.Video movie, SourceBean source) {
        return java.util.Arrays.asList(source.getKey(), source.getApi(), movie.sourceKey, movie.id,
                movie.doubanId, titleIdentity(movie.name), String.valueOf(movie.year));
    }

    Movie.Video matchingMovie(Movie.Video movie, SourceBean source) {
        Movie.Video match = null;
        try {
            if (source.getKey().equals(movie.sourceKey)) {
                match = movie;
            } else {
                if (!source.isSearchable()) return null;
                match = uniqueMovie(videos(sources.getPreviewVideos(source, movie.name, false, network)), movie);
            }
            if (match == null || TextUtils.isEmpty(match.id) || Thread.currentThread().isInterrupted()) return null;
            if (lines(match).isEmpty() || needsDetails(movie, match)) {
                for (Movie.Video detail : videos(sources.getPreviewVideos(source, match.id, true, network))) {
                    if (detail != null && match.id.equals(detail.id)) {
                        if (lines(detail).isEmpty()) detail.urlBean = match.urlBean;
                        return detail;
                    }
                }
            }
        } catch (Exception ignored) {
            // A failed detail lookup can still leave a usable search result.
        }
        return match;
    }

    static boolean needsDetails(Movie.Video movie, Movie.Video match) {
        return (TextUtils.isEmpty(movie.actor) && (match == null || TextUtils.isEmpty(match.actor)))
                || (TextUtils.isEmpty(movie.des) && (match == null || TextUtils.isEmpty(match.des)));
    }

    Stream hlsMovie(Movie.Video match, SourceBean source) {
        if (match == null) return null;
        int attempts = 0;
        for (boolean namedHlsLine : new boolean[]{true, false}) {
            for (UrlInfo line : lines(match)) {
                if (line == null || isPreviewLabel(line.flag) || isHlsLine(line.flag) != namedHlsLine) continue;
                for (UrlInfo.InfoBean entry : entries(line)) {
                    if (entry == null || TextUtils.isEmpty(entry.url) || isPreviewLabel(entry.name)) continue;
                    if (!namedHlsLine && !isPlaylist(httpUri(entry.url))) continue;
                    if (Thread.currentThread().isInterrupted() || attempts++ >= 3) return null;
                    try {
                        Stream stream = directHlsStream(sources.resolvePlay(source, line.flag, entry.url), namedHlsLine);
                        if (stream != null) return stream;
                    } catch (Exception ignored) {
                        // Try another M3U8 line when the provider cannot resolve this one.
                    }
                    break;
                }
            }
        }
        return null;
    }

    private static Stream directHlsStream(JSONObject play, boolean namedHlsLine) {
        if (play == null || play.optInt("parse", 0) != 0 || play.optInt("jx", 0) != 0) return null;
        String url = play.optString("url", "");
        if (url.isEmpty()) return null;
        Uri uri = httpUri(DefaultConfig.checkReplaceProxy(play.optString("playUrl", "") + url));
        if (uri == null) return null;
        String type = play.optString("type").toLowerCase(Locale.ROOT);
        if (!(isPlaylist(uri) || isHlsLine(type) || (namedHlsLine && !isDirectNonHlsMedia(uri)))) return null;
        Map<String, String> headers = new HashMap<>();
        JSONObject json = play.optJSONObject("header");
        if (json == null && play.opt("header") instanceof String) {
            try {
                json = new JSONObject(play.optString("header"));
            } catch (Exception ignored) {
            }
        }
        if (json != null) {
            for (Iterator<String> keys = json.keys(); keys.hasNext(); ) {
                String key = keys.next();
                headers.put(key, json.optString(key));
            }
        }
        return new Stream(uri, headers, FULL_MOVIE_START_MS, MimeTypes.APPLICATION_M3U8);
    }

    DoubanPreview doubanPreview(Movie.Video movie, Movie.Video sourceDetails) {
        if (Thread.currentThread().isInterrupted()) return null;
        String knownId = validDoubanId(movie.doubanId) ? movie.doubanId
                : sourceDetails != null && validDoubanId(sourceDetails.doubanId) ? sourceDetails.doubanId : null;
        long now = SystemClock.uptimeMillis();
        if (now >= trailerCacheUntil || recentPreviews.size() >= 32) {
            recentPreviews.clear();
            trailerCacheUntil = now + TimeUnit.MINUTES.toMillis(5);
        }
        String key = knownId != null ? knownId : titleIdentity(movie.name) + "|" + movie.year;
        if (recentPreviews.containsKey(key)) return recentPreviews.get(key);
        try {
            String id = knownId != null ? knownId : lookupDoubanId(movie);
            DoubanPreview preview = id == null ? null : readDoubanPreview(id);
            recentPreviews.put(key, preview);
            return preview;
        } catch (Exception ignored) {
            return null;
        }
    }

    private String lookupDoubanId(Movie.Video movie) throws Exception {
        HttpUrl url = HttpUrl.get(DOUBAN_REFERER + "j/subject_suggest").newBuilder()
                .addQueryParameter("q", movie.name).build();
        JSONArray suggestions = new JSONArray(doubanResponse(url));
        String title = titleIdentity(movie.name);
        String match = null;
        for (int i = 0; i < suggestions.length(); i++) {
            JSONObject item = suggestions.optJSONObject(i);
            if (item == null || !"movie".equals(item.optString("type"))
                    || !title.equals(titleIdentity(item.optString("title")))
                    || (movie.year > 0 && item.optInt("year") != movie.year)) continue;
            String id = item.optString("id");
            if (!validDoubanId(id)) continue;
            if (match != null && !match.equals(id)) return null;
            match = id;
        }
        return match;
    }

    private DoubanPreview readDoubanPreview(String id) throws Exception {
        if (Thread.currentThread().isInterrupted()) return null;
        HttpUrl url = HttpUrl.get("https://m.douban.com/rexxar/api/v2/movie/" + id);
        JSONObject subject = new JSONObject(doubanResponse(url));
        Movie.Video details = new Movie.Video();
        details.year = subject.optInt("year");
        details.type = joinItems(subject.optJSONArray("genres"), null, 3);
        details.area = joinItems(subject.optJSONArray("countries"), null, 2);
        details.actor = joinItems(subject.optJSONArray("actors"), "name", 5);
        details.des = subject.optString("intro", "");
        JSONObject rating = subject.optJSONObject("rating");
        if (rating != null) details.rating = rating.optString("value");
        return new DoubanPreview(details, doubanTrailer(subject.optJSONArray("trailers")));
    }

    private static String joinItems(JSONArray items, String field, int limit) {
        if (items == null) return "";
        List<String> values = new ArrayList<>();
        for (int i = 0; i < items.length() && values.size() < limit; i++) {
            JSONObject item = items.optJSONObject(i);
            String value = field == null ? items.optString(i) : item == null ? "" : item.optString(field);
            if (!TextUtils.isEmpty(value)) values.add(value);
        }
        return TextUtils.join(" / ", values);
    }

    private static Stream doubanTrailer(JSONArray trailers) {
        if (trailers == null) return null;
        Stream first = null;
        for (int i = 0; i < trailers.length(); i++) {
            JSONObject trailer = trailers.optJSONObject(i);
            if (trailer == null) continue;
            String urlString = trailer.optString("video_url");
            if (!DOUBAN_CLIP.matcher(urlString).matches()) continue;
            Stream stream = new Stream(Uri.parse(urlString), DOUBAN_HEADERS, 0);
            if ("A".equals(trailer.optString("type"))) return stream;
            if (first == null) first = stream;
        }
        return first;
    }

    private String doubanResponse(HttpUrl url) throws Exception {
        Request request = new Request.Builder().url(url)
                .header("User-Agent", DOUBAN_USER_AGENT).header("Referer", DOUBAN_REFERER).build();
        try (Response result = network.newCall(request).execute()) {
            if (result.isSuccessful() && result.body() != null) return result.body().string();
        }
        throw new IOException("Douban preview request failed");
    }

    private static Movie.Video uniqueMovie(List<Movie.Video> videos, Movie.Video target) {
        String title = titleIdentity(target.name);
        Map<String, Movie.Video> candidates = new LinkedHashMap<>();
        Map<String, Movie.Video> sameYear = new LinkedHashMap<>();
        for (Movie.Video video : videos) {
            if (video == null || TextUtils.isEmpty(video.id) || !title.equals(titleIdentity(video.name))) continue;
            if (target.year > 0 && video.year > 0 && video.year != target.year) continue;
            candidates.put(video.id, video);
            if (target.year > 0 && video.year == target.year) sameYear.put(video.id, video);
        }
        Map<String, Movie.Video> matches = sameYear.isEmpty() ? candidates : sameYear;
        return matches.size() == 1 ? matches.values().iterator().next() : null;
    }

    private static List<Movie.Video> videos(AbsXml response) {
        return response != null && response.movie != null && response.movie.videoList != null
                ? response.movie.videoList : Collections.emptyList();
    }

    private static List<UrlInfo> lines(Movie.Video movie) {
        return movie.urlBean != null && movie.urlBean.infoList != null
                ? movie.urlBean.infoList : Collections.emptyList();
    }

    private static List<UrlInfo.InfoBean> entries(UrlInfo line) {
        if (line.beanList != null) return line.beanList;
        List<UrlInfo.InfoBean> entries = new ArrayList<>();
        if (line.urls != null) {
            for (String raw : line.urls.split("#")) {
                int separator = raw.indexOf('$');
                entries.add(new UrlInfo.InfoBean(separator < 0 ? "" : raw.substring(0, separator),
                        raw.substring(separator + 1)));
            }
        }
        return entries;
    }

    private static boolean isPreviewLabel(String label) {
        if (label == null) return false;
        String value = label.trim().toLowerCase(Locale.ROOT);
        return value.startsWith("预告") || value.startsWith("先导片") || value.equals("trailer")
                || value.startsWith("trailer ") || value.equals("preview") || value.startsWith("preview ");
    }

    private static boolean validDoubanId(String id) {
        return id != null && DOUBAN_ID.matcher(id).matches();
    }

    private static String titleIdentity(String title) {
        if (title == null) return "";
        return TITLE_SEPARATORS.matcher(Normalizer.normalize(title, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT)).replaceAll("");
    }

    private static Uri httpUri(String url) {
        if (TextUtils.isEmpty(url)) return null;
        Uri uri = Uri.parse(url.trim()).normalizeScheme();
        return uri.getHost() != null && ("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))
                ? uri : null;
    }

    private static boolean isHlsLine(String label) {
        if (TextUtils.isEmpty(label)) return false;
        String normalized = label.toLowerCase(Locale.ROOT);
        return normalized.contains("m3u8") || normalized.contains("mpegurl")
                || normalized.equals("hls") || normalized.startsWith("hls ");
    }

    private static boolean isPlaylist(Uri uri) {
        String path = uri == null ? null : uri.getPath();
        return path != null && path.toLowerCase(Locale.ROOT).endsWith(".m3u8");
    }

    private static boolean isDirectNonHlsMedia(Uri uri) {
        String path = uri.getPath();
        if (path == null) return false;
        String normalized = path.toLowerCase(Locale.ROOT);
        return normalized.endsWith(".mp4") || normalized.endsWith(".mpd")
                || normalized.endsWith(".webm") || normalized.endsWith(".mkv");
    }
}
