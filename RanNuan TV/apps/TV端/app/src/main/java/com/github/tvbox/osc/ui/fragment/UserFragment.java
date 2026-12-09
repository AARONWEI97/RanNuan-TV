package com.github.tvbox.osc.ui.fragment;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Toast;

import androidx.recyclerview.widget.RecyclerView;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.github.tvbox.osc.R;
import com.github.tvbox.osc.api.ApiConfig;
import com.github.tvbox.osc.base.BaseLazyFragment;
import com.github.tvbox.osc.bean.Movie;
import com.github.tvbox.osc.bean.VodInfo;
import com.github.tvbox.osc.cache.RoomDataManger;
import com.github.tvbox.osc.event.ServerEvent;
import com.github.tvbox.osc.ui.activity.*;
import com.github.tvbox.osc.ui.adapter.HomeHotVodAdapter;
import com.github.tvbox.osc.ui.tv.widget.HomeFeaturedView;
import com.github.tvbox.osc.ui.tv.widget.TouchCardSelection;
import com.github.tvbox.osc.util.HawkConfig;
import com.github.tvbox.osc.util.UA;
import com.github.tvbox.osc.util.ImgUtil;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lzy.okgo.OkGo;
import com.lzy.okgo.callback.AbsCallback;
import com.lzy.okgo.model.Response;
import com.orhanobut.hawk.Hawk;
import com.owen.tvrecyclerview.widget.TvRecyclerView;
import com.owen.tvrecyclerview.widget.V7GridLayoutManager;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * @author pj567
 * @date :2021/3/9
 * @description:
 */
public class UserFragment extends BaseLazyFragment {
    public static HomeHotVodAdapter homeHotVodAdapter;
    private HomeHotVodAdapter recommendationAdapter;
    private HomeFeaturedView featuredInfo;
    private Movie.Video featuredMovie;
    private final RecyclerView.AdapterDataObserver recommendationsObserver = new RecyclerView.AdapterDataObserver() {
        @Override public void onChanged() {
            updateFeaturedMovie();
        }

        @Override public void onItemRangeRemoved(int positionStart, int itemCount) {
            updateFeaturedMovie();
        }
    };
    private List<Movie.Video> homeSourceRec;
    public static TvRecyclerView tvHotListForGrid;
    public static TvRecyclerView tvHotListForLine;

    public static UserFragment newInstance() {
        return new UserFragment();
    }

    public static UserFragment newInstance(List<Movie.Video> recVod) {
        return new UserFragment().setArguments(recVod);
    }

    public UserFragment setArguments(List<Movie.Video> recVod) {
        this.homeSourceRec = recVod;
        return this;
    }

    @Override
    public void onFragmentResume() {

        super.onFragmentResume();
        if (Hawk.get(HawkConfig.HOME_REC, 0) == 2) {
            List<VodInfo> allVodRecord = RoomDataManger.getAllVodRecord(20);
            List<Movie.Video> vodList = new ArrayList<>();
            for (VodInfo vodInfo : allVodRecord) {
                Movie.Video vod = new Movie.Video();
                vod.id = vodInfo.id;
                vod.sourceKey = vodInfo.sourceKey;
                vod.name = vodInfo.name;
                vod.pic = vodInfo.pic;
                if (vodInfo.playNote != null && !vodInfo.playNote.isEmpty())
                    vod.note = "上次看到" + vodInfo.playNote;
                vodList.add(vod);
            }
            recommendationAdapter.setNewData(vodList);
        }
        updateFeaturedMovie();
    }

    private void updateFeaturedMovie() {
        if (!currentVisibleState) return;
        List<Movie.Video> recommendations = recommendationAdapter.getData();
        if (featuredMovie != null && recommendations.contains(featuredMovie)) {
            ((HomeActivity) mActivity).showHomeMovie(featuredMovie, featuredInfo, recommendations);
            return;
        }
        showFeaturedMovie(recommendations.isEmpty() ? null : recommendations.get(0));
    }

    private void showFeaturedMovie(Movie.Video movie) {
        featuredMovie = movie;
        featuredInfo.showMovie(movie);
        ((HomeActivity) mActivity).showHomeMovie(movie, featuredInfo, recommendationAdapter.getData());
    }

    public boolean focusRecommendations() {
        TvRecyclerView list = Hawk.get(HawkConfig.HOME_REC_STYLE, false) ? tvHotListForGrid : tvHotListForLine;
        return list != null && list.getAdapter() != null
                && list.getAdapter().getItemCount() > 0 && list.requestFocus();
    }

    public void setRecommendationGrid(boolean grid) {
        if (recommendationAdapter == null) return;
        TouchCardSelection.clear(getView());
        tvHotListForGrid.setVisibility(grid ? View.VISIBLE : View.GONE);
        tvHotListForLine.setVisibility(grid ? View.GONE : View.VISIBLE);
        recommendationAdapter.setCompactCards(!grid);
    }

    @Override
    protected int getLayoutResID() {
        return R.layout.fragment_user;
    }
    private ImgUtil.Style style;
    @Override
    protected void init() {
        EventBus.getDefault().register(this);
        featuredInfo = findViewById(R.id.homeFeaturedInfo);
        tvHotListForLine = findViewById(R.id.tvHotListForLine);
        tvHotListForGrid = findViewById(R.id.tvHotListForGrid);
        tvHotListForGrid.setHasFixedSize(true);
        int spanCount = 5;
        if (Hawk.get(HawkConfig.HOME_REC, 0) == 1 && homeSourceRec!=null) {
            style=ImgUtil.initStyle();
        }
        if(style!=null && Hawk.get(HawkConfig.HOME_REC, 0) == 1) {
            spanCount=ImgUtil.spanCountByStyle(style,spanCount);
        }
        tvHotListForGrid.setLayoutManager(new V7GridLayoutManager(this.mContext, spanCount)); 
        String tvRate="";
        if(Hawk.get(HawkConfig.HOME_REC, 0) == 0){
            tvRate="豆瓣热播";
        }else if(Hawk.get(HawkConfig.HOME_REC, 0) == 1){
          tvRate= homeSourceRec != null ? "站点推荐" : "豆瓣热播";
        }
        recommendationAdapter = new HomeHotVodAdapter(style, tvRate);
        homeHotVodAdapter = recommendationAdapter;
        recommendationAdapter.setOnItemClickListener((adapter, view, position) -> {
            Movie.Video vod = recommendationAdapter.getItem(position);
            if (vod == null || ApiConfig.get().getSourceBeanList().isEmpty()) return;
            if (!TouchCardSelection.confirm(view, vod)) {
                showFeaturedMovie(vod);
                return;
            }
            int recommendationMode = Hawk.get(HawkConfig.HOME_REC, 0);
            if (recommendationMode == 2 && !TextUtils.isEmpty(vod.id) && HawkConfig.hotVodDelete) {
                recommendationAdapter.remove(position);
                VodInfo vodInfo = RoomDataManger.getVodInfo(vod.sourceKey, vod.id);
                if (vodInfo != null) RoomDataManger.deleteVodRecord(vod.sourceKey, vodInfo);
                Toast.makeText(mContext, getString(R.string.hm_hist_del), Toast.LENGTH_SHORT).show();
                return;
            }

            Bundle bundle = new Bundle();
            bundle.putString("title", vod.name);
            if (recommendationMode != 2 || TextUtils.isEmpty(vod.id) || vod.id.startsWith("msearch:")) {
                jumpActivity(FastSearchActivity.class, bundle);
                return;
            }
            bundle.putString("id", vod.id);
            bundle.putString("sourceKey", vod.sourceKey);
            jumpActivity(DetailActivity.class, bundle);
        });
        // takagen99 : Long press to trigger Delete Mode for VOD History on Home Page
        homeHotVodAdapter.setOnItemLongClickListener(new BaseQuickAdapter.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(BaseQuickAdapter adapter, View view, int position) {
                if (ApiConfig.get().getSourceBeanList().isEmpty())
                    return false;
                Movie.Video vod = ((Movie.Video) adapter.getItem(position));
                // Additional Check if : Home Rec 0=豆瓣, 1=推荐, 2=历史
                if ((vod.id != null && !vod.id.isEmpty()) && (Hawk.get(HawkConfig.HOME_REC, 0) == 2)) {
                    HawkConfig.hotVodDelete = !HawkConfig.hotVodDelete;
                    homeHotVodAdapter.notifyDataSetChanged();
                } else {
                    Intent newIntent = new Intent(mContext, FastSearchActivity.class);
                    newIntent.putExtra("title", vod.name);
                    newIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    mActivity.startActivity(newIntent);
                }
                return true;
            }
        });
        
        TvRecyclerView.OnItemListener recFocusListener = new TvRecyclerView.OnItemListener() {
            @Override
            public void onItemPreSelected(TvRecyclerView parent, View itemView, int position) {
                itemView.animate().scaleX(1f).scaleY(1f).setDuration(150).start();
            }

            @Override
            public void onItemSelected(TvRecyclerView parent, View itemView, int position) {
                itemView.animate().scaleX(1.04f).scaleY(1.04f).setDuration(150).start();
                if (currentVisibleState && itemView.hasFocus()) {
                    Movie.Video vod = recommendationAdapter.getItem(position);
                    if (vod != null) showFeaturedMovie(vod);
                }
            }

            @Override
            public void onItemClick(TvRecyclerView parent, View itemView, int position) {}
        };
        TvRecyclerView.OnInBorderKeyEventListener pageNavigation = (direction, view) -> {
            HomeActivity home = (HomeActivity) mActivity;
            if (direction == View.FOCUS_LEFT) return home.focusSidebarFrom(view);
            return direction == View.FOCUS_UP && home.focusTab();
        };
        tvHotListForGrid.setOnInBorderKeyEventListener(pageNavigation);
        tvHotListForLine.setOnInBorderKeyEventListener(pageNavigation);
        tvHotListForGrid.setOnItemListener(recFocusListener);
        tvHotListForLine.setOnItemListener(recFocusListener);
        tvHotListForGrid.setAdapter(recommendationAdapter);
        tvHotListForLine.setAdapter(recommendationAdapter);
        recommendationAdapter.registerAdapterDataObserver(recommendationsObserver);
        setRecommendationGrid(Hawk.get(HawkConfig.HOME_REC_STYLE, false));
        initHomeHotVod(recommendationAdapter);
    }

    private void initHomeHotVod(HomeHotVodAdapter adapter) {
        if (Hawk.get(HawkConfig.HOME_REC, 0) == 1) {
            if (homeSourceRec != null) {
                adapter.setNewData(homeSourceRec);
            }
            return;
        } else if (Hawk.get(HawkConfig.HOME_REC, 0) == 2) {
            return;
        }
        try {
            Calendar cal = Calendar.getInstance();
            int year = cal.get(Calendar.YEAR);
            int month = cal.get(Calendar.MONTH) + 1;
            int day = cal.get(Calendar.DATE);
            String today = String.format("%d%d%d", year, month, day);
            String requestDay = Hawk.get("home_hot_day", "");
            if (requestDay.equals(today)) {
                String json = Hawk.get("home_hot", "");
                if (!json.isEmpty()) {
                    adapter.setNewData(loadHots(json));
                    return;
                }
            }
            String doubanHotURL = "https://movie.douban.com/j/new_search_subjects?sort=U&range=0,10&tags=&playable=1&start=0&year_range=" + year + "," + year;
            String userAgent = UA.random();
            OkGo.<String>get(doubanHotURL).headers("User-Agent", userAgent).execute(new AbsCallback<String>() {
                @Override
                public void onSuccess(Response<String> response) {
                    String netJson = response.body();
                    Hawk.put("home_hot_day", today);
                    Hawk.put("home_hot", netJson);
                    mActivity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            adapter.setNewData(loadHots(netJson));
                        }
                    });
                }

                @Override
                public String convertResponse(okhttp3.Response response) throws Throwable {
                    return response.body().string();
                }
            });
        } catch (Throwable th) {
            th.printStackTrace();
        }
    }

    private ArrayList<Movie.Video> loadHots(String json) {
        ArrayList<Movie.Video> result = new ArrayList<>();
        try {
            JsonObject infoJson = new Gson().fromJson(json, JsonObject.class);
            JsonArray array = infoJson.getAsJsonArray("data");
            for (JsonElement ele : array) {
                JsonObject obj = (JsonObject) ele;
                Movie.Video vod = new Movie.Video();
                vod.name = obj.get("title").getAsString();
                if (obj.has("id") && obj.get("id").isJsonPrimitive()) {
                    vod.doubanId = obj.get("id").getAsString();
                }
                if (obj.has("year") && obj.get("year").isJsonPrimitive() && vod.doubanId != null) {
                    String year = obj.get("year").getAsString();
                    if (year.matches("[0-9]{4}")) vod.year = Integer.parseInt(year);
                }
                vod.note = obj.get("rate").getAsString();
                vod.rating = vod.note;
                vod.pic = obj.get("cover").getAsString() + "@User-Agent=" + UA.random() + "@Referer=https://www.douban.com/";                
                result.add(vod);
            }
        } catch (Throwable th) {

        }
        return result;
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void server(ServerEvent event) {
        if (event.type == ServerEvent.SERVER_CONNECTION) {
        }
    }

    @Override
    public void onDestroyView() {
        TouchCardSelection.clear(getView());
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        if (recommendationAdapter != null) {
            recommendationAdapter.unregisterAdapterDataObserver(recommendationsObserver);
        }
        super.onDestroy();
        EventBus.getDefault().unregister(this);
    }
}
