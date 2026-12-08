package com.github.tvbox.osc.ui.adapter;

import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.chad.library.adapter.base.BaseViewHolder;
import com.github.tvbox.osc.R;
import com.github.tvbox.osc.api.ApiConfig;
import com.github.tvbox.osc.bean.Movie;
import com.github.tvbox.osc.bean.SourceBean;
import com.github.tvbox.osc.util.HawkConfig;
import com.github.tvbox.osc.util.ImgUtil;
import com.orhanobut.hawk.Hawk;

import java.util.ArrayList;
import me.jessyan.autosize.utils.AutoSizeUtils;
public class HomeHotVodAdapter extends BaseQuickAdapter<Movie.Video, BaseViewHolder> {
    private static final int LANDSCAPE_WIDTH = 192;
    private static final int LANDSCAPE_HEIGHT = 108;

    private int defaultWidth;
    private final ImgUtil.Style style;
    private final String tvYearValue;
    private final boolean category;
    private boolean compactCards;

    /**
     * style 数据结构：ratio 指定宽高比（宽 / 高），type 表示风格（例如 rect、list）
     */
    public HomeHotVodAdapter(ImgUtil.Style style, String tvYear) {
        this(style, tvYear, false);
    }

    public HomeHotVodAdapter() {
        this(null, "", true);
    }

    private HomeHotVodAdapter(ImgUtil.Style style, String tvYear, boolean category) {
        super(R.layout.item_user_hot_vod, new ArrayList<>());
        if(style!=null){
            this.defaultWidth=ImgUtil.getStyleDefaultWidth(style);
        }
        this.style=style;
        this.tvYearValue = tvYear;
        this.category = category;
        this.compactCards = category;
    }

    public void setCompactCards(boolean compactCards) {
        if (this.compactCards == compactCards) return;
        this.compactCards = compactCards;
        notifyDataSetChanged();
    }

    @Override
    protected void convert(BaseViewHolder helper, Movie.Video item) {
        // takagen99: Add Delete Mode
        FrameLayout tvDel = helper.getView(R.id.delFrameLayout);
        if (!category && HawkConfig.hotVodDelete) {
            tvDel.setVisibility(View.VISIBLE);
        } else {
            tvDel.setVisibility(View.GONE);
        }

        TextView tvYear = helper.getView(R.id.tvYear);
        boolean history = !category && Hawk.get(HawkConfig.HOME_REC, 0) == 2;
        String label = tvYearValue;
        if (history) {
            SourceBean source = ApiConfig.get().getSource(item.sourceKey);
            label = source == null ? "搜" : source.getName();
        }
        tvYear.setText(label);
        tvYear.setVisibility((compactCards && !history) || TextUtils.isEmpty(label) ? View.GONE : View.VISIBLE);
        TextView tvRate = helper.getView(R.id.tvNote);
        if (item.note == null || item.note.isEmpty()) {
            tvRate.setVisibility(View.GONE);
        } else {
            tvRate.setText(item.note);
            tvRate.setVisibility(View.VISIBLE);
        }
        helper.setText(R.id.tvName, item.name);

        ImageView ivThumb = helper.getView(R.id.ivThumb);

        int width = compactCards ? LANDSCAPE_WIDTH : style == null ? 214 : defaultWidth;
        int height = compactCards ? LANDSCAPE_HEIGHT : style == null ? 280 : (int) (width / style.ratio);
        ViewGroup container = helper.getView(R.id.mItemFrame);
        ViewGroup.LayoutParams params = container.getLayoutParams();
        int widthPx = AutoSizeUtils.mm2px(mContext, width);
        int heightPx = AutoSizeUtils.mm2px(mContext, height);
        if (params.width != widthPx || params.height != heightPx) {
            params.width = widthPx;
            params.height = heightPx;
            container.setLayoutParams(params);
        }
        if (!TextUtils.isEmpty(item.pic)) {
            ImgUtil.load(item.pic, ivThumb, 14, widthPx, heightPx);
        } else {
            ivThumb.setImageResource(R.drawable.img_loading_placeholder);
        }
    }
}
