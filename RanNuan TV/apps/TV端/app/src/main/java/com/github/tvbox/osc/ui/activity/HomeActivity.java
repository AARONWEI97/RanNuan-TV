package com.github.tvbox.osc.ui.activity;

import android.Manifest;
import android.content.Context;
import android.annotation.SuppressLint;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.recyclerview.widget.DiffUtil;
import androidx.viewpager.widget.ViewPager;

import com.github.tvbox.osc.R;
import com.github.tvbox.osc.api.ApiConfig;
import com.github.tvbox.osc.base.App;
import com.github.tvbox.osc.base.BaseActivity;
import com.github.tvbox.osc.base.BaseLazyFragment;
import com.github.tvbox.osc.bean.AbsSortXml;
import com.github.tvbox.osc.bean.Movie;
import com.github.tvbox.osc.bean.MovieSort;
import com.github.tvbox.osc.bean.SourceBean;
import com.github.tvbox.osc.event.RefreshEvent;
import com.github.tvbox.osc.server.ControlManager;
import com.github.tvbox.osc.ui.adapter.HomePageAdapter;
import com.github.tvbox.osc.ui.adapter.SelectDialogAdapter;
import com.github.tvbox.osc.ui.dialog.SelectDialog;
import com.github.tvbox.osc.ui.dialog.TipDialog;
import com.github.tvbox.osc.ui.fragment.GridFragment;
import com.github.tvbox.osc.ui.fragment.UserFragment;
import com.github.tvbox.osc.ui.tv.widget.DefaultTransformer;
import com.github.tvbox.osc.ui.tv.widget.FixedSpeedScroller;
import com.github.tvbox.osc.ui.tv.widget.CinemaSplashView;
import com.github.tvbox.osc.ui.tv.widget.HomeBackdropView;
import com.github.tvbox.osc.ui.tv.widget.HomeFeaturedView;
import com.github.tvbox.osc.ui.tv.widget.HomePreviewView;
import com.github.tvbox.osc.ui.tv.widget.HomeSidebar;
import com.github.tvbox.osc.ui.tv.widget.NoScrollViewPager;
import com.github.tvbox.osc.ui.tv.widget.SourceStartupAdShield;
import com.github.tvbox.osc.ui.tv.widget.TouchCardSelection;
import com.github.tvbox.osc.util.AppManager;
import com.github.tvbox.osc.util.DefaultConfig;
import com.github.tvbox.osc.util.FastClickCheckUtil;
import com.github.tvbox.osc.util.FileUtils;
import com.github.tvbox.osc.util.HawkConfig;
import com.github.tvbox.osc.util.LOG;
import com.github.tvbox.osc.util.MD5;
import com.github.tvbox.osc.viewmodel.SourceViewModel;
import com.orhanobut.hawk.Hawk;
import com.owen.tvrecyclerview.widget.TvRecyclerView;
import com.owen.tvrecyclerview.widget.V7GridLayoutManager;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.lang.reflect.Field;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import me.jessyan.autosize.utils.AutoSizeUtils;

public class HomeActivity extends BaseActivity {

    // takagen99: Added to allow read string
    private static Resources res;

    private LinearLayout tabs;
    private List<MovieSort.SortData> categories;
    private LinearLayout contentLayout;
    private TextView tvName;
    private TextView tvWifi;
    private TextView tvStyle;
    private HomeSidebar sidebar;
    private View sidebarToggle;
    private View sidebarScrim;
    private View contentFocusBeforeSidebar;
    private HomePreviewView homePreview;
    private Movie.Video featuredMovie;
    private Movie.Video nextFeaturedMovie;
    private HomeFeaturedView featuredInfo;
    private boolean homeActive;
    private SourceStartupAdShield startupAdShield;
    private TextView tvDate;
    private View adNotice;
    private final Runnable hideAdNotice = () -> adNotice.setVisibility(View.GONE);
    private NoScrollViewPager mViewPager;
    private HomeBackdropView homeBackdrop;
    private static boolean openingPlayed;
    private CinemaSplashView opening;
    private boolean openLiveAfterOpening;
    private SourceViewModel sourceViewModel;
    private final List<BaseLazyFragment> fragments = new ArrayList<>();
    private int currentSelected = 0;
    private final Handler mHandler = new Handler();
    private long mExitTime = 0;
    private final Runnable mRunnable = new Runnable() {
        @SuppressLint({"DefaultLocale", "SetTextI18n"})
        @Override
        public void run() {
            Date date = new Date();
            @SuppressLint("SimpleDateFormat")
			//修改时间分隔符
            SimpleDateFormat timeFormat = new SimpleDateFormat(getString(R.string.hm_date1) + " | " + getString(R.string.hm_date2));
            tvDate.setText(timeFormat.format(date));
            mHandler.postDelayed(this, 1000);
        }
    };

    @Override
    protected int getLayoutResID() {
        return R.layout.activity_home;
    }

    boolean useCacheConfig = false;

    @Override
    protected void init() {
        // takagen99: Added to allow read string
        res = getResources();

        EventBus.getDefault().register(this);
        ControlManager.get().startServer();
        App.startWebserver();
        setupHomeWindow();
        initView();
        startupAdShield = new SourceStartupAdShield(this, this::showAdNotice);
        initViewModel();
        useCacheConfig = false;
        Intent intent = getIntent();
        if (intent != null && intent.getExtras() != null) {
            Bundle bundle = intent.getExtras();
            useCacheConfig = bundle.getBoolean("useCache", false);
        }
        if (!openingPlayed) {
            openingPlayed = true;
            opening = new CinemaSplashView(this);
            opening.playOver(findViewById(android.R.id.content), this::finishOpening);
        }
        initData();
    }

    private void finishOpening() {
        opening = null;
        if (openLiveAfterOpening && !isFinishing() && !isDestroyed()) {
            openLiveAfterOpening = false;
            jumpActivity(LivePlayActivity.class);
        } else {
            updatePreview();
        }
    }

    private void setupHomeWindow() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getWindow().setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowManager.LayoutParams attributes = getWindow().getAttributes();
            attributes.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            getWindow().setAttributes(attributes);
        }
        View safeArea = findViewById(R.id.homeSafeArea);
        ViewCompat.setOnApplyWindowInsetsListener(safeArea, (view, insets) -> {
            Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
            if (params.leftMargin != safe.left || params.topMargin != safe.top
                    || params.rightMargin != safe.right || params.bottomMargin != safe.bottom) {
                params.setMargins(safe.left, safe.top, safe.right, safe.bottom);
                view.setLayoutParams(params);
            }
            return insets;
        });
        ViewCompat.requestApplyInsets(safeArea);
    }

    public void showHomeMovie(Movie.Video movie, HomeFeaturedView info) {
        showHomeMovie(movie, info, null);
    }

    public void showHomeMovie(Movie.Video movie, HomeFeaturedView info, List<Movie.Video> movies) {
        int position = movies == null ? -1 : movies.indexOf(movie);
        int previous = movies == null ? -1 : movies.indexOf(featuredMovie);
        int next = position + (previous > position ? -1 : 1);
        if (position >= 0 && (next < 0 || next >= movies.size())) next = 2 * position - next;
        nextFeaturedMovie = position >= 0 && next >= 0 && next < movies.size() ? movies.get(next) : null;
        homeBackdrop.setArtwork(movie == null ? null : movie.pic);
        featuredMovie = movie;
        featuredInfo = info;
        updatePreview();
    }

    private void updatePreview() {
        if (homeActive && hasWindowFocus() && opening == null && !sidebar.isExpanded()
                && !isInside(getCurrentFocus(), sidebar)) {
            homePreview.request(featuredMovie, nextFeaturedMovie);
        } else {
            homePreview.stop();
        }
    }

    // takagen99: Added to allow read string
    public static Resources getRes() {
        return res;
    }

    private void initView() {
        tabs = findViewById(R.id.homeTabs);
        tvDate = findViewById(R.id.tvDate);
        contentLayout = findViewById(R.id.contentLayout);
        mViewPager = findViewById(R.id.mViewPager);
        homeBackdrop = findViewById(R.id.homeBackdrop);
        homePreview = findViewById(R.id.homePreview);
        homePreview.setDetailsListener((movie, details, fromDouban) -> {
            if (movie == featuredMovie && featuredInfo != null) featuredInfo.showDetails(movie, details, fromDouban);
        });
        adNotice = findViewById(R.id.homeAdNotice);
        adNotice.setOnClickListener(view -> dismissAdNotice());
        adNotice.setFocusable(false);
        setupSidebar();
        getWindow().getDecorView().getViewTreeObserver().addOnGlobalFocusChangeListener((oldFocus, newFocus) -> {
            if (isInside(oldFocus, sidebar) != isInside(newFocus, sidebar)) updatePreview();
        });
        tvDate.setOnClickListener(view -> startActivity(new Intent(Settings.ACTION_DATE_SETTINGS)));
        setLoadSir(contentLayout);
    }

    private void showAdNotice() {
        adNotice.setVisibility(View.VISIBLE);
        mHandler.removeCallbacks(hideAdNotice);
        mHandler.postDelayed(hideAdNotice, 5000);
    }

    private boolean dismissAdNotice() {
        if (adNotice.getVisibility() != View.VISIBLE) return false;
        mHandler.removeCallbacks(hideAdNotice);
        hideAdNotice.run();
        return true;
    }

    private void setupSidebar() {
        sidebar = findViewById(R.id.homeSidebar);
        sidebar.setShortcutHint(findViewById(R.id.homeSidebarHint));
        sidebarScrim = findViewById(R.id.homeSidebarScrim);
        sidebarScrim.setOnClickListener(v -> closeSidebar(false));
        sidebarToggle = sidebar.addShortcut(R.string.home_sidebar_menu, R.drawable.hm_drawer, v -> {
            if (sidebar.isExpanded()) closeSidebar(true);
            else openSidebarFrom(getCurrentFocus());
        });
        sidebarToggle.setId(R.id.homeSidebarToggle);
        sidebar.addShortcut(R.string.hm_search, R.drawable.hm_search, v -> openShortcut(SearchActivity.class));
        TextView history = sidebar.addShortcut(R.string.hm_hist, R.drawable.hm_history,
                v -> openShortcut(HistoryActivity.class));
        history.setOnLongClickListener(v -> {
            homeRecf();
            return reHome(mContext);
        });
        sidebar.addShortcut(R.string.hm_live, R.drawable.hm_live, v -> openShortcut(LivePlayActivity.class));
        sidebar.addShortcut(R.string.hm_fav, R.drawable.hm_fav, v -> openShortcut(CollectActivity.class));
        sidebar.finishShortcuts();

        tvName = sidebar.addOption(R.string.home_source_label, R.drawable.hm_folder, v -> {
            closeSidebar(true);
            showSiteSwitch();
        });
        TextView settings = sidebar.addOption(R.string.hm_setting, R.drawable.hm_settings,
                v -> openShortcut(SettingActivity.class));
        settings.setOnLongClickListener(v -> {
            closeSidebar(true);
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
            return true;
        });
        sidebar.addOption(R.string.hm_push, R.drawable.hm_push, v -> openShortcut(PushActivity.class));
        sidebar.addOption(R.string.hm_file, R.drawable.hm_folder, v -> openShortcut(DriveActivity.class));
        sidebar.addOption(R.string.home_sidebar_apps, R.drawable.hm_drawer, v -> openShortcut(AppsActivity.class));
        tvStyle = sidebar.addOption(R.string.hm_style_line, R.drawable.hm_left_right, v -> {
            boolean grid = !Hawk.get(HawkConfig.HOME_REC_STYLE, false);
            Hawk.put(HawkConfig.HOME_REC_STYLE, grid);
            if (!fragments.isEmpty() && fragments.get(0) instanceof UserFragment) {
                ((UserFragment) fragments.get(0)).setRecommendationGrid(grid);
            }
            updateSidebarStyle(grid);
            closeSidebar(true);
        });
        tvWifi = sidebar.addOption(R.string.home_sidebar_network, R.drawable.hm_wifi_no, v -> {
            closeSidebar(true);
            try {
                startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
            } catch (Exception ignored) {
            }
        });
        TextView cache = sidebar.addOption(R.string.home_sidebar_cache, R.drawable.hm_settings, this::clearHomeCache);
        cache.setOnLongClickListener(v -> {
            reloadHome();
            return true;
        });
    }

    private void updateSidebarStyle(boolean grid) {
        sidebar.setIcon(tvStyle, grid ? R.drawable.hm_up_down : R.drawable.hm_left_right);
        tvStyle.setText(grid ? R.string.hm_style_line : R.string.hm_style_grid);
        tvStyle.setContentDescription(tvStyle.getText());
    }

    private void clearHomeCache(View v) {
        FastClickCheckUtil.check(v);
        homePreview.clearCache();
        File dir = getCacheDir();
        FileUtils.recursiveDelete(dir);
        dir = getExternalCacheDir();
        FileUtils.recursiveDelete(dir);
        Toast.makeText(HomeActivity.this, getString(R.string.hm_cache_del), Toast.LENGTH_SHORT).show();
        if(dataInitOk && jarInitOk){
            String cspCachePath = FileUtils.getFilePath()+"/csp/";
            String jar=ApiConfig.get().getHomeSourceBean().getJar();
            String jarUrl=!jar.isEmpty()?jar:ApiConfig.get().getSpider();
            File cspCacheDir = new File(cspCachePath + MD5.string2MD5(jarUrl)+".jar");
            if (!cspCacheDir.exists()){
                reloadHome();
                return;
            }
            new Thread(() -> {
                try {
                    FileUtils.deleteFile(cspCacheDir);
                    ApiConfig.get().clearJarLoader();
                    reloadHome();
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }).start();
        }
    }

    private void openShortcut(Class<? extends BaseActivity> activity) {
        HawkConfig.hotVodDelete = false;
        closeSidebar(true);
        jumpActivity(activity);
    }

    public boolean focusSidebarFrom(View previousFocus) {
        if (opening != null || sidebar.isExpanded()) return false;
        contentFocusBeforeSidebar = previousFocus;
        return sidebarToggle.requestFocus();
    }

    private boolean openSidebarFrom(View previousFocus) {
        if (sidebar.isExpanded() || opening != null) return false;
        if (!isInside(previousFocus, sidebar)) contentFocusBeforeSidebar = previousFocus;
        sidebar.setExpanded(true);
        sidebarScrim.setVisibility(View.VISIBLE);
        if (!sidebar.isInTouchMode()) sidebarToggle.requestFocus();
        updatePreview();
        return true;
    }

    private static boolean isInside(View view, View container) {
        while (view != null) {
            if (view == container) return true;
            if (!(view.getParent() instanceof View)) return false;
            view = (View) view.getParent();
        }
        return false;
    }

    private void restoreContentFocus() {
        View previous = contentFocusBeforeSidebar;
        contentFocusBeforeSidebar = null;
        if (previous == null || !previous.isShown() || !previous.requestFocus()) focusTab();
    }

    private void closeSidebar(boolean restoreFocus) {
        if (!sidebar.isExpanded()) return;
        sidebar.setExpanded(false);
        sidebarScrim.setVisibility(View.GONE);
        if (restoreFocus && !sidebar.isInTouchMode()) restoreContentFocus();
        else contentFocusBeforeSidebar = null;
        updatePreview();
    }

    public boolean focusTab() {
        View tab = tabs.getChildAt(currentSelected);
        return tab != null && tab.requestFocus();
    }

    private boolean focusPage() {
        if (currentSelected >= fragments.size()) return false;
        BaseLazyFragment fragment = fragments.get(currentSelected);
        if (fragment instanceof UserFragment) return ((UserFragment) fragment).focusRecommendations();
        return ((GridFragment) fragment).focusMovies();
    }

    private void selectTab(int position) {
        if (currentSelected != position) {
            TouchCardSelection.clear(tabs);
            currentSelected = position;
            showHomeMovie(null, null);
            mViewPager.setCurrentItem(position, false);
        }
        updateTabs();
        View activeTab = tabs.getChildAt(position);
        activeTab.requestRectangleOnScreen(new Rect(0, 0, activeTab.getWidth(),
                activeTab.getHeight()), true);
    }

    private void updateTabs() {
        for (int position = 0; position < tabs.getChildCount(); position++) {
            View tab = tabs.getChildAt(position);
            MovieSort.SortData category = categories.get(position);
            boolean selected = position == currentSelected;
            tab.setActivated(selected);
            tab.setSelected(selected);
            TextView title = tab.findViewById(R.id.tvTitle);
            title.setTextColor(selected ? Color.WHITE : ContextCompat.getColor(this, R.color.color_FFFFFF_70));
            title.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);

            ImageView filter = tab.findViewById(R.id.tvFilter);
            filter.setVisibility(selected && !category.filters.isEmpty() ? View.VISIBLE : View.GONE);
            filter.setColorFilter(category.filterSelectCount() > 0 ? getThemeColor() : Color.WHITE);
        }
    }

    //站点切换
    public static void homeRecf() {
        int homeRec = Hawk.get(HawkConfig.HOME_REC, -1);
        int limit = 2;
        if (homeRec == limit) homeRec = -1;
        homeRec++;
        Hawk.put(HawkConfig.HOME_REC, homeRec);
    }
    
    public static boolean reHome(Context appContext) {
        Intent intent = new Intent(appContext, HomeActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
        Bundle bundle = new Bundle();
        bundle.putBoolean("useCache", true);
        intent.putExtras(bundle);
        appContext.startActivity(intent);
        return true;
    }

    private boolean skipNextUpdate = false;	
    private void initViewModel() {
        sourceViewModel = new ViewModelProvider(this).get(SourceViewModel.class);
        sourceViewModel.sortResult.observe(this, new Observer<AbsSortXml>() {
            @Override
            public void onChanged(AbsSortXml absXml) {
                if (skipNextUpdate) {
                    skipNextUpdate = false;
                    return;
                }
                showSuccess();
                initViewPager(absXml);
                // takagen99 : Switch to show / hide source title
                SourceBean home = ApiConfig.get().getHomeSourceBean();
                if (HomeShow) {
                    if (home != null && home.getName() != null && !home.getName().isEmpty()) tvName.setText(home.getName());
                    tvName.setContentDescription(tvName.getText());
                    tvName.clearAnimation();
                }
            }
        });
    }

    private boolean dataInitOk = false;
    private boolean jarInitOk = false;

    // takagen99 : Switch to show / hide source title
    boolean HomeShow = Hawk.get(HawkConfig.HOME_SHOW_SOURCE, false);

    // takagen99 : Check if network is available
    boolean isNetworkAvailable() {
        ConnectivityManager cm
                = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        NetworkInfo activeNetworkInfo = cm.getActiveNetworkInfo();
        return activeNetworkInfo != null && activeNetworkInfo.isConnectedOrConnecting();
    }

    private void initData() {
        // takagen99: If network available, check connected Wifi or Lan
        if (isNetworkAvailable()) {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm.getActiveNetworkInfo().getType() == ConnectivityManager.TYPE_WIFI) {
                sidebar.setIcon(tvWifi, R.drawable.hm_wifi);
            } else if (cm.getActiveNetworkInfo().getType() == ConnectivityManager.TYPE_MOBILE) {
                sidebar.setIcon(tvWifi, R.drawable.hm_mobile);
            } else if (cm.getActiveNetworkInfo().getType() == ConnectivityManager.TYPE_ETHERNET) {
                sidebar.setIcon(tvWifi, R.drawable.hm_lan);
            }
        }

        updateSidebarStyle(Hawk.get(HawkConfig.HOME_REC_STYLE, false));

        if (dataInitOk && jarInitOk) {
            sourceViewModel.getSort(ApiConfig.get().getHomeSourceBean().getKey());
            if (hasPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                LOG.e("有");
            } else {
                LOG.e("无");
            }
            if (Hawk.get(HawkConfig.HOME_DEFAULT_SHOW, false)) {
                if (opening == null) jumpActivity(LivePlayActivity.class);
                else openLiveAfterOpening = true;
            }         
            return;
        }
        tvNameAnimation();
        showLoading();
        if (dataInitOk && !jarInitOk) {
            if (!ApiConfig.get().getSpider().isEmpty()) {
                ApiConfig.get().loadJar(useCacheConfig, ApiConfig.get().getSpider(), new ApiConfig.LoadConfigCallback() {
                    @Override
                    public void success() {
                        jarInitOk = true;
                        mHandler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                if (!useCacheConfig) {
                                    Toast.makeText(HomeActivity.this, getString(R.string.hm_ok), Toast.LENGTH_SHORT).show();
                                }
                                initData();
                            }
                        }, 50);
                    }

                    @Override
                    public void retry() {

                    }

                    @Override
                    public void error(String msg) {
                        jarInitOk = true;
                        dataInitOk = true;
                        mHandler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                if ("".equals(msg))
                                    Toast.makeText(HomeActivity.this, getString(R.string.hm_notok), Toast.LENGTH_SHORT).show();
                                else
                                    Toast.makeText(HomeActivity.this, msg, Toast.LENGTH_SHORT).show();
                                initData();
                            }
                        },50);
                    }
                });
            }
            return;
        }
        ApiConfig.get().loadConfig(useCacheConfig, new ApiConfig.LoadConfigCallback() {
            TipDialog dialog = null;

            @Override
            public void retry() {
                mHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        initData();
                    }
                });
            }

            @Override
            public void success() {
                dataInitOk = true;
                if (ApiConfig.get().getSpider().isEmpty()) {
                    jarInitOk = true;
                }
                mHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        initData();
                    }
                }, 50);
            }

            @Override
            public void error(String msg) {
                if (msg.equalsIgnoreCase("-1")) {
                    mHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            dataInitOk = true;
                            jarInitOk = true;
                            initData();
                        }
                    });
                    return;
                }
                mHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (dialog == null)
                            dialog = new TipDialog(HomeActivity.this, msg, getString(R.string.hm_retry), getString(R.string.hm_cancel), new TipDialog.OnListener() {
                                @Override
                                public void left() {
                                    mHandler.post(new Runnable() {
                                        @Override
                                        public void run() {
                                            initData();
                                            dialog.hide();
                                        }
                                    });
                                }

                                @Override
                                public void right() {
                                    dataInitOk = true;
                                    jarInitOk = true;
                                    mHandler.post(new Runnable() {
                                        @Override
                                        public void run() {
                                            initData();
                                            dialog.hide();
                                        }
                                    });
                                }

                                @Override
                                public void cancel() {
                                    dataInitOk = true;
                                    jarInitOk = true;
                                    mHandler.post(new Runnable() {
                                        @Override
                                        public void run() {
                                            initData();
                                            dialog.hide();
                                        }
                                    });
                                }
                            });
                        if (!dialog.isShowing())
                            dialog.show();
                    }
                });
            }
        }, this);
    }

    private void initViewPager(AbsSortXml absXml) {
        if (!fragments.isEmpty()) return;
        List<MovieSort.SortData> sourceCategories = absXml != null && absXml.classes != null
                && absXml.classes.sortList != null ? absXml.classes.sortList : new ArrayList<>();
        categories = DefaultConfig.adjustSort(ApiConfig.get().getHomeSourceBean().getKey(), sourceCategories, true);
        for (int index = 0; index < categories.size(); index++) {
            MovieSort.SortData category = categories.get(index);
            if ("my0".equals(category.id)) {
                fragments.add(UserFragment.newInstance(absXml == null ? null : absXml.videoList));
            } else {
                fragments.add(GridFragment.newInstance(category));
            }
            int position = index;
            View tab = LayoutInflater.from(this).inflate(R.layout.item_home_sort, tabs, false);
            TextView title = tab.findViewById(R.id.tvTitle);
            title.setText(category.name);
            tab.setOnFocusChangeListener((view, focused) -> {
                if (focused && !view.isInTouchMode() && !sidebar.isExpanded()
                        && mViewPager.getAdapter() != null && currentSelected != position) {
                    selectTab(position);
                }
            });
            tab.setOnClickListener(view -> {
                if (sidebar.isExpanded()) return;
                if (currentSelected != position) {
                    selectTab(position);
                } else if (fragments.get(position) instanceof GridFragment && !category.filters.isEmpty()) {
                    ((GridFragment) fragments.get(position)).showFilter();
                } else if (!view.isInTouchMode()) {
                    focusPage();
                }
            });
            tabs.addView(tab);
        }
        updateTabs();
        try {
            Field field = ViewPager.class.getDeclaredField("mScroller");
            field.setAccessible(true);
            FixedSpeedScroller scroller = new FixedSpeedScroller(mContext, new AccelerateInterpolator());
            field.set(mViewPager, scroller);
            scroller.setmDuration(300);
        } catch (Exception ignored) {
        }
        mViewPager.setPageTransformer(true, new DefaultTransformer());
        mViewPager.setAdapter(new HomePageAdapter(getSupportFragmentManager(), fragments));
        mViewPager.post(() -> {
            if (!mViewPager.isInTouchMode() && getCurrentFocus() == null && !focusPage()) focusTab();
        });
    }

    @Override
    public void onBackPressed() {
        if (dismissAdNotice()) return;
        if (sidebar.isExpanded()) {
            closeSidebar(true);
            return;
        }
        if (isLoading()) {
            refreshEmpty();
            return;
        }
        if (HawkConfig.hotVodDelete) {
            HawkConfig.hotVodDelete = false;
            if (UserFragment.homeHotVodAdapter != null) UserFragment.homeHotVodAdapter.notifyDataSetChanged();
            return;
        }
        if (currentSelected < fragments.size() && fragments.get(currentSelected) instanceof GridFragment) {
            if (((GridFragment) fragments.get(currentSelected)).restoreView()) return;
            if (!tabs.isInTouchMode() && !isInside(getCurrentFocus(), tabs) && focusTab()) return;
            selectTab(0);
            if (!tabs.isInTouchMode()) focusTab();
        } else if (UserFragment.tvHotListForGrid != null && UserFragment.tvHotListForGrid.canScrollVertically(-1)) {
            UserFragment.tvHotListForGrid.scrollToPosition(0);
        } else {
            doExit();
        }
    }

    private void doExit() {
        // 如果两次返回间隔小于 2000 毫秒，则退出应用
        if (System.currentTimeMillis() - mExitTime < 2000) {
            AppManager.getInstance().finishAllActivity();
            EventBus.getDefault().unregister(this);
            ControlManager.get().stopServer();
            finish();
            android.os.Process.killProcess(android.os.Process.myPid());
            System.exit(0);
        } else {
            // 否则仅提示用户，再按一次退出应用
            mExitTime = System.currentTimeMillis();
            Toast.makeText(mContext, getString(R.string.hm_exit), Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        startupAdShield.watch(45000);

        // takagen99 : Switch to show / hide source title
        SourceBean home = ApiConfig.get().getHomeSourceBean();
        if (Hawk.get(HawkConfig.HOME_SHOW_SOURCE, false)) {
            if (home != null && home.getName() != null && !home.getName().isEmpty()) {
                tvName.setText(home.getName());
                tvName.clearAnimation();
            }
        } else {
            tvName.setText(R.string.home_source_label);
        }

        tvName.setContentDescription(tvName.getText());
        homeActive = true;
        updatePreview();
        mHandler.post(mRunnable);
    }

    @Override
    protected void onPause() {
        homeActive = false;
        homePreview.stop();
        startupAdShield.stop();
        super.onPause();
        mHandler.removeCallbacksAndMessages(null);
        hideAdNotice.run();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (homeActive && startupAdShield != null) {
            startupAdShield.watch(800);
            updatePreview();
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void refresh(RefreshEvent event) {
        if (event.type == RefreshEvent.TYPE_PUSH_URL) {
            if (ApiConfig.get().getSource("push_agent") != null) {
                Intent newIntent = new Intent(mContext, DetailActivity.class);
                newIntent.putExtra("id", (String) event.obj);
                newIntent.putExtra("sourceKey", "push_agent");
                newIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                HomeActivity.this.startActivity(newIntent);
            }
        } else if (event.type == RefreshEvent.TYPE_FILTER_CHANGE && categories != null) {
            updateTabs();
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int keyCode = event.getKeyCode();
        if (opening != null && keyCode != KeyEvent.KEYCODE_BACK
                && keyCode != KeyEvent.KEYCODE_VOLUME_UP && keyCode != KeyEvent.KEYCODE_VOLUME_DOWN
                && keyCode != KeyEvent.KEYCODE_VOLUME_MUTE) return true;
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            View focus = getCurrentFocus();
            if (isInside(focus, sidebar)) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if (sidebar.isExpanded()) closeSidebar(true);
                    else restoreContentFocus();
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) return openSidebarFrom(focus);
            } else if (isInside(focus, tabs)) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN && focusPage()) return true;
                if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && focus == tabs.getChildAt(0)) {
                    return focusSidebarFrom(focus);
                }
            }
            if (keyCode == KeyEvent.KEYCODE_MENU) {
                closeSidebar(true);
                showSiteSwitch();
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        EventBus.getDefault().unregister(this);
        AppManager.getInstance().appExit(0);
        ControlManager.get().stopServer();
    }

    // Site Switch on Home Button
    void showSiteSwitch() {
        List<SourceBean> sites = new ArrayList<>();
        for (SourceBean sb : ApiConfig.get().getSourceBeanList()) {
            if (sb.getHide() == 0) sites.add(sb);
        }
        if (sites.size() > 0) {
            SelectDialog<SourceBean> dialog = new SelectDialog<>(HomeActivity.this);

            // Multi Column Selection
            int spanCount = (int) Math.floor(sites.size() / 10);
            if (spanCount <= 1) spanCount = 1;
            if (spanCount >= 3) spanCount = 3;

            TvRecyclerView tvRecyclerView = dialog.findViewById(R.id.list);
            tvRecyclerView.setLayoutManager(new V7GridLayoutManager(dialog.getContext(), spanCount));
            ConstraintLayout cl_root = dialog.findViewById(R.id.cl_root);
            ViewGroup.LayoutParams clp = cl_root.getLayoutParams();
            if (spanCount != 1) {
                clp.width = AutoSizeUtils.mm2px(dialog.getContext(), 400 + 260 * (spanCount - 1));
            }

            dialog.setTip(getString(R.string.dia_source));
            dialog.setAdapter(tvRecyclerView, new SelectDialogAdapter.SelectDialogInterface<SourceBean>() {
                @Override
                public void click(SourceBean value, int pos) {
                    ApiConfig.get().setSourceBean(value);
                    reloadHome();
                }

                @Override
                public String getDisplay(SourceBean val) {
                    return val.getName();
                }
            }, new DiffUtil.ItemCallback<SourceBean>() {
                @Override
                public boolean areItemsTheSame(@NonNull @NotNull SourceBean oldItem, @NonNull @NotNull SourceBean newItem) {
                    return oldItem == newItem;
                }

                @Override
                public boolean areContentsTheSame(@NonNull @NotNull SourceBean oldItem, @NonNull @NotNull SourceBean newItem) {
                    return oldItem.getKey().equals(newItem.getKey());
                }
            }, sites, sites.indexOf(ApiConfig.get().getHomeSourceBean()));
            dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
                @Override
                public void onDismiss(DialogInterface dialog) {
//                    if (homeSourceKey != null && !homeSourceKey.equals(Hawk.get(HawkConfig.HOME_API, ""))) {
//                        Intent intent = new Intent(getApplicationContext(), HomeActivity.class);
//                        intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
//                        Bundle bundle = new Bundle();
//                        bundle.putBoolean("useCache", true);
//                        intent.putExtras(bundle);
//                        HomeActivity.this.startActivity(intent);
//                    }
                }
            });
            dialog.show();
        }
    }

    void reloadHome() {
        Intent intent = new Intent(getApplicationContext(), HomeActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
        Bundle bundle = new Bundle();
        bundle.putBoolean("useCache", true);
        intent.putExtras(bundle);
        HomeActivity.this.startActivity(intent);
    }

    private void refreshEmpty() {
        skipNextUpdate=true;
        showSuccess();
        initViewPager(null);
        tvName.clearAnimation();
    }

    private void tvNameAnimation()
    {
        AlphaAnimation blinkAnimation = new AlphaAnimation(0.0f, 1.0f);
        blinkAnimation.setDuration(500);
        blinkAnimation.setStartOffset(20);
        blinkAnimation.setRepeatMode(Animation.REVERSE);
        blinkAnimation.setRepeatCount(Animation.INFINITE);
        tvName.startAnimation(blinkAnimation);
    }
}
