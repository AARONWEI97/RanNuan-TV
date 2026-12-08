package com.github.tvbox.osc.ui.tv.widget;

import android.content.Context;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.github.tvbox.osc.R;
import com.github.tvbox.osc.bean.Movie;

import org.jsoup.Jsoup;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public final class HomeFeaturedView extends LinearLayout {
    private static final Pattern RATING_NOTE = Pattern.compile("^(?:评分\\s*[:：]|Rating\\s*[:：]?)\\s*", Pattern.CASE_INSENSITIVE);
    private TextView title;
    private TextView metadata;
    private TextView cast;
    private TextView synopsis;
    private Movie.Video currentMovie;
    private Movie.Video sourceDetails;
    private Movie.Video doubanDetails;

    public HomeFeaturedView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        title = findViewById(R.id.homeFeaturedTitle);
        metadata = findViewById(R.id.homeFeaturedMetadata);
        cast = findViewById(R.id.homeFeaturedCast);
        synopsis = findViewById(R.id.homeFeaturedSynopsis);
    }

    public void showMovie(Movie.Video movie) {
        if (currentMovie != movie) {
            currentMovie = movie;
            sourceDetails = null;
            doubanDetails = null;
        }
        setVisibility(movie == null ? GONE : VISIBLE);
        if (movie == null) return;
        renderMovie();
    }

    public void showDetails(Movie.Video movie, Movie.Video details, boolean fromDouban) {
        if (movie != currentMovie || details == null) return;
        if (fromDouban) doubanDetails = details;
        else sourceDetails = details;
        renderMovie();
    }

    private void renderMovie() {
        Movie.Video movie = currentMovie;
        Movie.Video source = sourceDetails == null ? movie : sourceDetails;
        Movie.Video douban = doubanDetails == null ? movie : doubanDetails;
        title.setText(movie.name);
        List<String> details = new ArrayList<>(5);
        int year = movie.year > 0 ? movie.year : source.year > 0 ? source.year : douban.year;
        if (year > 0) details.add(String.valueOf(year));
        String type = firstText(movie.type, source.type, douban.type);
        if (!type.isEmpty()) details.add(type);
        String area = firstText(movie.area, source.area, douban.area);
        if (!area.isEmpty()) details.add(area);
        String rating = firstText(ratingOf(movie), ratingOf(douban), ratingOf(source));
        if (!rating.isEmpty()) details.add(getContext().getString(R.string.home_featured_rating, rating));
        String note = firstText(movie.note);
        if (!note.isEmpty() && !note.equals(movie.rating) && !RATING_NOTE.matcher(note).find()) details.add(note);
        setText(metadata, TextUtils.join("  ·  ", details));

        String actors = firstText(movie.actor, source.actor, douban.actor);
        setText(cast, actors.isEmpty() ? "" : getContext().getString(R.string.home_featured_cast, actors));
        String description = firstText(plainSummary(movie.des), plainSummary(source.des), plainSummary(douban.des));
        setText(synopsis, description.isEmpty() ? "" : getContext().getString(R.string.home_featured_synopsis, description));
    }

    private static String ratingOf(Movie.Video movie) {
        String rating = firstText(movie.rating);
        if (rating.isEmpty() && movie.note != null && RATING_NOTE.matcher(movie.note).find()) {
            rating = RATING_NOTE.matcher(movie.note).replaceFirst("").trim();
        }
        if (rating.matches("[0-9]+(?:\\.[0-9]+)?")) {
            float value = Float.parseFloat(rating);
            if (value > 0 && value <= 10) return rating;
        }
        return "";
    }

    private static String plainSummary(String value) {
        return TextUtils.isEmpty(value) ? "" : Jsoup.parse(value).text();
    }

    private static String firstText(String... values) {
        for (String value : values) {
            if (value != null && !value.trim().isEmpty() && !"null".equalsIgnoreCase(value.trim())) return value.trim();
        }
        return "";
    }

    private static void setText(TextView view, String value) {
        view.setText(value);
        view.setVisibility(value.isEmpty() ? GONE : VISIBLE);
    }
}
