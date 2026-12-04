package com.fntv.app;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import com.fntv.app.api.FnApiManager;
import com.fntv.app.api.model.*;
import com.fntv.app.util.SimpleImageLoader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class HomeActivity extends AppCompatActivity {

    private View panelMovies, panelSettings;
    private LinearLayout moviesContainer;
    private TextView tvMoviesLoading;
    private View btnHomeSearch, btnHomeRefresh, btnHomeAccount, btnHomeSettings;
    private boolean settingsOpen = false;
    private TextView tvSettingUsername, tvSettingServer, tvDecoderValue, tvDanmuUrl;
    private Button btnLogout, btnFeedback, btnExportLog, btnOpenSource;
    private UpdateManager updateManager;
    private RelativeLayout rlDecoderSetting, rlDanmuSetting, rlSeekStep, rlBufferTime,
            rlBackdrop, rlBackdropBlur, rlBackdropRotate, rlBgSource, rlMpUrl,
            rlAutoDetectMp, rlConfigSync;
    private TextView tvSeekStepValue, tvBufferTimeValue, tvBackdropValue,
            tvBackdropBlurValue, tvBackdropRotateValue, tvBgSourceValue, tvMpUrlValue;
    /** 全局海报背景层（设置里可关） */
    private PosterBackdrop posterBackdrop;
    /** 当前主视觉对应的条目，用来在开关切换时重放背景 */
    private PlayListItem lastBackdropItem;
    private static final String PREF_BACKDROP = "bg_poster";
    private static final String PREF_BACKDROP_ROTATE = "bg_poster_rotate";
    private static final String PREF_BACKDROP_BLUR = "bg_poster_blur";
    private static final String PREF_BG_SOURCE = "bg_source";       // fn / mp
    private static final String PREF_MP_URL = "mp_server_url";
    /** MoviePilot 地址只由用户自己填写，默认不预置任何服务器地址 */
    private static final String DEFAULT_MP_URL = "";
    /** 设置页扫码配置用的临时本地服务 */
    private ConfigInputServer configServer;
    /** 设置页「节目单数据源」那一行右侧的当前值 */
    private TextView tvEpgValue;
    /** MoviePilot 登录壁纸（TMDB 原图）地址池 */
    private final java.util.List<String> mpWallpapers = new java.util.ArrayList<>();
    /** 背景轮换候选池（去重、限量），以及当前轮到的位置 */
    private final java.util.List<PlayListItem> backdropPool = new java.util.ArrayList<>();
    private int backdropIndex = 0;
    private final android.os.Handler bgHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable bgTick = new Runnable() {
        @Override public void run() {
            rotateBackdrop();
            scheduleBackdropRotation();
        }
    };

    private final List<MediaDbItem> mediaLibraries = new ArrayList<>();
    /** 媒体库条目数（/mediadb/sum），用于媒体库列表右侧显示数量 */
    private final java.util.Map<String, Integer> libCounts = new java.util.HashMap<>();
    /** 首页分区标题视图，供顶部媒体库标签跳转 */
    private final java.util.Map<String, View> sectionHeaderViews = new java.util.HashMap<>();
    private boolean showingOverview = true;
    private boolean showingEpisodes = false;
    private boolean loadingPreviews = false;
    private boolean overviewLoading = false;
    private LinearLayout libTabRow;
    private HorizontalScrollView libTabScroll;
    private FocusScrollView homeScroll;
    private TextView tvHomeClock;

    // 媒体库浏览排序状态
    private String currentBrowseGuid;
    private String currentBrowseTitle;
    private LinearLayout currentBrowseContainer;
    private TextView currentBrowseLoading;
    private int libSortColumnIndex = 0; // 0=添加日期, 1=发行日期
    private int libSortOrderIndex = 1;  // 0=升序, 1=降序

    private FnApiManager apiManager;
    private String baseUrl = "";
    private SharedPreferences prefs;
    private static final String PREF_DECODER = "decoder_mode";

    private long t0;
    private boolean overviewBuilt = false;
    private long backPressedTime = 0;

    // 横竖屏切换时保存的页面状态
    private String savedBrowseGuid, savedBrowseTitle;
    private List<PlayListItem> savedBrowseList;
    private PlayListItem savedDetailItem;
    private PlayInfoResponse savedDetailInfo;
    private boolean browseFromLibrary;
    private String savedLiveChannelTitle;

    @Override

    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyTopBarLayout();
        if (savedDetailItem != null) {
            buildDetailPage(savedDetailItem, savedDetailInfo);
        } else if (savedBrowseList != null) {
            if (browseFromLibrary) { renderBrowseGrid(savedBrowseList, savedBrowseTitle); } else { renderGridInContainer(savedBrowseList, savedBrowseTitle, moviesContainer); }
        } else {
            loadingPreviews = false;
            overviewBuilt = false;
            showOverview();
            loadAllPreviews();
            loadLiveChannels();
        }
    }

    @Override
    protected void onDestroy() {
        bgHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    protected void onPause() {
        // 退到后台就别再每 15 秒下一张图了
        bgHandler.removeCallbacksAndMessages(null);
        super.onPause();
    }

    @Override

    protected void onCreate(Bundle savedInstanceState) {
        ThemeManager.applySaved(this);
        t0 = System.currentTimeMillis();
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);
        applyEdgeToEdge();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(Color.TRANSPARENT);
            getWindow().setNavigationBarColor(getResources().getColor(R.color.bg_input));
        }

        prefs = getSharedPreferences("fntv_prefs", MODE_PRIVATE);
        apiManager = FnApiManager.getInstance();
        baseUrl = prefs.getString("host", "").replaceAll("/+$", "");
        if (apiManager.getApi() == null && !baseUrl.isEmpty()) {
            apiManager.updateBaseUrl(baseUrl);
        }
        // 切换服务器时清空观看记录
        String lastHost = prefs.getString("last_host", "");
        if (!lastHost.equals(baseUrl) && !lastHost.isEmpty()) {
            prefs.edit().remove("watch_history").putString("last_host", baseUrl).apply();
        } else if (lastHost.isEmpty() && !baseUrl.isEmpty()) {
            prefs.edit().putString("last_host", baseUrl).apply();
        }
        initViews();
        setupSettings();
        setupLogout();
        updateManager.setup();
        setupFeedback();
        setupOpenSource();

        tvMoviesLoading.setVisibility(View.VISIBLE);
        tvMoviesLoading.setText("正在加载媒体库...");
        loadOverview();
    }


    private void initViews() {
        panelMovies = findViewById(R.id.panelMovies);
        panelSettings = findViewById(R.id.panelSettings);
        moviesContainer = findViewById(R.id.moviesGridContainer);
        tvMoviesLoading = findViewById(R.id.tvMoviesLoading);
        tvSettingUsername = findViewById(R.id.tvSettingUsername);
        tvSettingServer = findViewById(R.id.tvSettingServer);
        libTabRow = null;
        libTabScroll = null;
        homeScroll = findViewById(R.id.homeScroll);
        moviesContainer.setClipChildren(false);
        moviesContainer.setClipToPadding(false);
        if (homeScroll != null) homeScroll.setClipChildren(false);
        setupFocusCenter();
        tvHomeClock = findViewById(R.id.tvHomeClock);
        bindTopBar();
        startHomeClock();
        setupPullToRefresh();
        startMemoryLog();
        applyResponsivePaddings();
        tvDecoderValue = findViewById(R.id.tvDecoderValue);
        btnLogout = findViewById(R.id.btnLogout);
        btnExportLog = findViewById(R.id.btnExportLog);
        AppLog.init(this);
        if (btnExportLog != null) btnExportLog.setOnClickListener(v -> showLogDialog());
        Button btnCheckUpdate = findViewById(R.id.btnCheckUpdate);
        updateManager = new UpdateManager(this, btnCheckUpdate, BuildConfig.VERSION_CODE);
        btnFeedback = findViewById(R.id.btnFeedback);
        btnOpenSource = findViewById(R.id.btnOpenSource);

        // 视觉恒为影院深色，不再提供外观切换
        rlDecoderSetting = findViewById(R.id.rlDecoderSetting);
        rlDanmuSetting = findViewById(R.id.rlDanmuSetting);
        rlSeekStep = findViewById(R.id.rlSeekStep);
        tvSeekStepValue = findViewById(R.id.tvSeekStepValue);
        rlBufferTime = findViewById(R.id.rlBufferTime);
        tvBufferTimeValue = findViewById(R.id.tvBufferTimeValue);
        tvDanmuUrl = findViewById(R.id.tvDanmuUrl);
        tvSettingServer.setText(prefs.getString("host", ""));

        rlBackdrop = findViewById(R.id.rlBackdrop);
        tvBackdropValue = findViewById(R.id.tvBackdropValue);
        rlBackdropBlur = findViewById(R.id.rlBackdropBlur);
        tvBackdropBlurValue = findViewById(R.id.tvBackdropBlurValue);
        rlBackdropRotate = findViewById(R.id.rlBackdropRotate);
        tvBackdropRotateValue = findViewById(R.id.tvBackdropRotateValue);
        rlAutoDetectMp = findViewById(R.id.rlAutoDetectMp);
        rlConfigSync = findViewById(R.id.rlConfigSync);
        rlBgSource = findViewById(R.id.rlBgSource);
        tvBgSourceValue = findViewById(R.id.tvBgSourceValue);
        rlMpUrl = findViewById(R.id.rlMpUrl);
        tvMpUrlValue = findViewById(R.id.tvMpUrlValue);
        posterBackdrop = findViewById(R.id.posterBackdrop);
        if (posterBackdrop != null) {
            posterBackdrop.bindClient(apiManager != null ? apiManager.getClient() : null);
            posterBackdrop.setBlurProgress(backdropBlurProgress());
            posterBackdrop.setEnabledState(backdropEnabled());
            posterBackdrop.setVisibility(backdropEnabled() ? View.VISIBLE : View.GONE);
        }
        if (useMoviePilotWallpapers()) loadMoviePilotWallpapers();

        TextView tvVersion = findViewById(R.id.tvVersionName);
        try {
            tvVersion.setText(AppConfig.APP_NAME + " v" + getPackageManager().getPackageInfo(getPackageName(), 0).versionName);
        } catch (Exception ignored) {}
    }


    // ======================== Tab ========================

    @Override

    protected void onResume() {
        super.onResume();
        if (posterBackdrop != null && backdropEnabled()) scheduleBackdropRotation();
        if (savedDetailItem != null) {
            buildDetailPage(savedDetailItem, savedDetailInfo);
        } else if (!mediaLibraries.isEmpty() && overviewBuilt && showingOverview) {
            // 只刷新“继续观看”的进度，不重建整页（否则每张海报都会重新走一遍加载流程）
            loadContinueWatching();
        } else if (!overviewBuilt && showingOverview) {
            loadOverview();
        }
    }




    /** 顶栏：搜索 / 刷新 / 账号 / 设置 */
    private void bindTopBar() {
        btnHomeSearch = findViewById(R.id.btnHomeSearch);
        btnHomeRefresh = findViewById(R.id.btnHomeRefresh);
        btnHomeAccount = findViewById(R.id.btnHomeAccount);
        btnHomeSettings = findViewById(R.id.btnHomeSettings);
        if (btnHomeSearch != null) btnHomeSearch.setOnClickListener(v -> showSearchDialog());
        if (btnHomeRefresh != null) btnHomeRefresh.setOnClickListener(v -> {
            overviewBuilt = false;
            loadOverview();
        });
        if (btnHomeAccount != null) btnHomeAccount.setOnClickListener(v -> showAccountDialog());
        if (btnHomeSettings != null) btnHomeSettings.setOnClickListener(v -> showSettings());
        View back = findViewById(R.id.btnSettingsBack);
        if (back != null) back.setOnClickListener(v -> hideSettings());
        applyTopBarLayout();
    }

    /**
     * 顶栏自适应：竖屏（手机/竖放的平板）宽度紧张，右侧几个按钮会把「设置」挤出屏幕。
     * 处理办法：竖屏收掉字标尺寸和时钟、缩小按钮间距；宽度实在不够时连字标一起隐藏，
     * 保证搜索/刷新/账号/设置四个入口永远完整可见。
     */
    private void applyTopBarLayout() {
        LinearLayout bar = findViewById(R.id.homeTopBar);
        if (bar == null) return;
        boolean portrait = !isLandscape();
        float density = getResources().getDisplayMetrics().density;
        int screenW = getResources().getDisplayMetrics().widthPixels;

        int pad = portrait ? dpToPx(16) : sidePad();
        int gap = dpToPx(portrait ? 8 : 10);
        int btn = dpToPx(44);
        int logoH = dpToPx(portrait ? 26 : 36);
        int logoW = (int) (logoH * 3.55f);      // 字标原图长宽比约 1137:320

        View logo = findViewById(R.id.ivBrandLogo);
        if (logo != null) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) logo.getLayoutParams();
            lp.height = logoH;
            lp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
            logo.setLayoutParams(lp);
            // 竖屏下就算缩到 26dp 也放不下时，直接把字标收起来（品牌色由按钮/内容承载）
            int need = pad * 2 + logoW + btn * 4 + gap * 3;
            logo.setVisibility(portrait && need > screenW ? View.GONE : View.VISIBLE);
        }

        // 竖屏没有横向余量，时钟和分隔线一起收起；手机本身有系统状态栏显示时间
        int auxVis = portrait ? View.GONE : View.VISIBLE;
        View clock = findViewById(R.id.tvHomeClock);
        if (clock != null) clock.setVisibility(auxVis);
        View sep = findViewById(R.id.topBarSep);
        if (sep != null) sep.setVisibility(auxVis);

        bar.setPadding(pad, 0, pad, 0);

        int[] ids = {R.id.btnHomeSearch, R.id.btnHomeRefresh,
                R.id.btnHomeAccount, R.id.btnHomeSettings};
        for (int id : ids) {
            View v = findViewById(id);
            if (v == null) continue;
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp instanceof LinearLayout.LayoutParams) {
                ((LinearLayout.LayoutParams) lp).leftMargin = gap;
                lp.width = btn;
                lp.height = btn;
                v.setLayoutParams(lp);
            }
        }
    }

    /** 二级页面（详情/选集/列表）隐藏顶栏，回到首页再显示 */
    private void showTopBar(boolean show) {
        View bar = findViewById(R.id.homeTopBar);
        if (bar != null) bar.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    /** 二级页左上角的返回键 */
    private View makeBackChip(final Runnable onBack) {
        TextView back = new TextView(this);
        back.setText("‹");
        back.setTextSize(isLandscape() ? 26 : 22);
        back.setTextColor(0xFFFFFFFF);
        back.setGravity(Gravity.CENTER);
        back.setBackgroundResource(R.drawable.bg_top_btn);
        back.setFocusable(true);
        back.setClickable(true);
        back.setOnClickListener(v -> onBack.run());
        return back;
    }

    /** 设置整屏浮层 */
    private void showSettings() {
        if (settingsOpen) return;
        settingsOpen = true;
        if (panelSettings != null) panelSettings.setVisibility(View.VISIBLE);
        if (panelMovies != null) panelMovies.setVisibility(View.INVISIBLE);
        tvSettingServer.setText(prefs.getString("host", ""));
        View back = findViewById(R.id.btnSettingsBack);
        if (back != null) back.requestFocus();
    }

    private void hideSettings() {
        if (!settingsOpen) return;
        settingsOpen = false;
        if (panelSettings != null) panelSettings.setVisibility(View.GONE);
        if (panelMovies != null) panelMovies.setVisibility(View.VISIBLE);
        if (btnHomeSettings != null) btnHomeSettings.requestFocus();
    }

    /** 账号：顶栏只留一个图标，明细都在这一层 */
    private void showAccountDialog() {
        final String user = prefs.getString("user", "");
        final String host = prefs.getString("host", "");
        String hostName = prefs.getString("server_name", "");
        StringBuilder msg = new StringBuilder();
        msg.append("用户名　　").append(user == null || user.trim().isEmpty() ? "未登录" : user.trim()).append('\n');
        msg.append("服务器　　").append(hostName == null || hostName.isEmpty() ? "—" : hostName).append('\n');
        if (host != null && !host.isEmpty()) msg.append("地址　　　").append(host);
        new android.app.AlertDialog.Builder(this)
                .setTitle("账号")
                .setMessage(msg.toString())
                .setPositiveButton("重新登录", (d, w) -> {
                    apiManager.setToken(null);
                    android.content.Intent it = new android.content.Intent(this, MainActivity.class);
                    it.putExtra("skip_auto_login", true);
                    startActivity(it);
                    finish();
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    // ==================== 影视概览 ====================


    private void loadOverview() {
        if (overviewLoading) return;   // onCreate / onResume 同时触发时只发一次
        overviewLoading = true;
        Log.d("Overview", "loadOverview start  t=" + (System.currentTimeMillis() - t0) + "ms");
        showingOverview = true;
        overviewBuilt = false;
        loadingPreviews = false;
        tvMoviesLoading.setVisibility(View.VISIBLE);

        final int[] retryCount = {1};
        apiManager.getApi().getMediaDbList().enqueue(new Callback<ApiResponse<List<MediaDbItem>>>() {
            @Override
            public void onResponse(Call<ApiResponse<List<MediaDbItem>>> call,
                                   Response<ApiResponse<List<MediaDbItem>>> response) {
                String bodyStr = response.body() != null ? "code=" + response.body().code + " msg=" + response.body().msg + " data=" + (response.body().data != null ? response.body().data.size() + "条" : "null") : "nullBody";
                Log.d("Overview", "getMediaDbList resp code=" + response.code() + " " + bodyStr + " t=" + (System.currentTimeMillis() - t0) + "ms");
                if (response.body() != null && response.body().code != 0) {
                    try { Log.w("Overview", "错误响应: " + new com.google.gson.Gson().toJson(response.body())); } catch (Exception ignored) {}
                }
                // Auth Failed 时重试一次
                if (response.body() != null && response.body().code == -2 && retryCount[0] > 0) {
                    retryCount[0]--;
                    Log.d("Overview", "Auth Failed，重试中...");
                    call.clone().enqueue(this);
                    return;
                }
                if (response.isSuccessful() && response.body() != null && response.body().code == 0
                        && response.body().data != null && !response.body().data.isEmpty()) {
                    mediaLibraries.clear();
                    for (MediaDbItem lib : response.body().data) {
                        // fnOS 第三方扩展（如 fnmedia-ext）注入的虚拟媒体库会带
                        // refresh_disabled=true（表示“不要刷新元数据”），但它仍应展示。
                        // 原逻辑把这类库整库丢弃，导致首页/媒体库页看不到任何虚拟库。
                        mediaLibraries.add(lib);
                    }
                    Log.d("Overview", "loaded " + mediaLibraries.size() + " libraries");
                    showOverview();
                    loadAllPreviews();
                    loadContinueWatching();
                    loadLiveChannels();
                } else {
                    tvMoviesLoading.setVisibility(View.GONE);
                }
                overviewLoading = false;
            }
            @Override
            public void onFailure(Call<ApiResponse<List<MediaDbItem>>> call, Throwable t) {
                overviewLoading = false;
                tvMoviesLoading.setVisibility(View.GONE);
                Log.e("Overview", "getMediaDbList onFailure: " + t.getMessage() + " t=" + (System.currentTimeMillis() - t0) + "ms");
            }
        });
    }

    /** 构建概览 */

    private void showOverview() {
        tvMoviesLoading.setVisibility(View.GONE);
        savedDetailItem = null; savedDetailInfo = null; savedBrowseList = null; savedBrowseGuid = null;
        savedLiveChannelTitle = null;
        showingEpisodes = false;
        savedOverviewChildren = null;
        moviesContainer.removeAllViews();
        // 视图被清空，轮播签名一起失效，否则 refreshHero 会因为内容相同而拒绝重建
        heroSignature = null;
        showingOverview = true;
        overviewBuilt = true;
        showTopBar(true);

        // ① 继续播放：横排 16:9 卡片，内容由 loadContinueWatching 填充
        LinearLayout continueWatchingBox = new LinearLayout(this);
        continueWatchingBox.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        continueWatchingBox.setOrientation(LinearLayout.VERTICAL);
        continueWatchingBox.setTag("continue_watching");
        moviesContainer.addView(continueWatchingBox);

        // ② 媒体库封面墙
        if (!mediaLibraries.isEmpty()) moviesContainer.addView(makeLibShelf());

        // ③ 各媒体库：标题 + 分区行
        // 各媒体库：标题 + 预览容器
        java.util.ArrayList<Integer> viewAllIds = new java.util.ArrayList<>();
        for (MediaDbItem lib : mediaLibraries) {
            // 直播库不是普通条目库：内容走 LiveChannel 接口，由「直播频道」分区统一呈现
            if (isLiveLibrary(lib.guid)) continue;
            LinearLayout headerRow = makeLibHeader(lib.guid, lib.title, 0);
            sectionHeaderViews.put(lib.guid, headerRow);
            moviesContainer.addView(headerRow);
            for (int ci = 0; ci < headerRow.getChildCount(); ci++) {
                View child = headerRow.getChildAt(ci);
                if (child instanceof Button && child.isFocusable()) {
                    viewAllIds.add(child.getId());
                }
            }
            // 预览卡片容器（暂空，loadAllPreviews 后填充）
            LinearLayout previewBox = new LinearLayout(this);
            previewBox.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            previewBox.setOrientation(LinearLayout.VERTICAL);
            previewBox.setPadding(6, 0, 6, 0);
            previewBox.setClipChildren(false);
            previewBox.setClipToPadding(false);
            previewBox.setTag("preview_" + lib.guid);
            moviesContainer.addView(previewBox);
            moviesContainer.addView(makeSpacer(16));
        }

        // 继续观看卡片 ↓ 第一个查看全部（在 loadContinueWatching 中设置焦点）

        if (moviesContainer.getChildCount() == 0) {
            TextView e = new TextView(this);
            e.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 120));
            e.setGravity(Gravity.CENTER);
            e.setText("暂无影视内容");
            e.setTextColor(getResources().getColor(R.color.text_hint));
            e.setTextSize(14);
            moviesContainer.addView(e);
        }
        buildLibTabs();

        // 有缓存就先铺上，避免返回首页时整屏空白再一张张长出来
        for (MediaDbItem lib : mediaLibraries) {
            List<PlayListItem> cached = previewCache.get(lib.guid);
            if (cached != null && !cached.isEmpty()) fillPreview(lib.guid, cached);
        }
        overviewAttached = true;
        refreshHero();
        // 没有任何「继续观看」时（首次使用），等预览加载完再把焦点送到第一张海报
        new Handler(Looper.getMainLooper()).postDelayed(this::focusFirstCardIfIdle, 320);
        new Handler(Looper.getMainLooper()).postDelayed(this::focusFirstCardIfIdle, 1800);
    }

    /** 离开首页（进详情/季/直播等）时把首页视图摘下来存着，不销毁 */
    private void detachOverview() {
        if (savedOverviewChildren != null || !overviewAttached) {
            moviesContainer.removeAllViews();
            return;
        }
        savedOverviewChildren = new java.util.ArrayList<>();
        while (moviesContainer.getChildCount() > 0) {
            View v = moviesContainer.getChildAt(0);
            moviesContainer.removeViewAt(0);
            savedOverviewChildren.add(v);
        }
        overviewAttached = false;
    }

    /** 返回首页：优先把之前摘下的视图贴回去（图片、滚动位置都还在） */
    private boolean attachOverview() {
        if (savedOverviewChildren == null) return false;
        moviesContainer.removeAllViews();
        for (View v : savedOverviewChildren) moviesContainer.addView(v);
        savedOverviewChildren = null;
        overviewAttached = true;
        return true;
    }

    /** 从详情页/季页返回首页：用内存里的媒体库与预览缓存立即重建，不重新请求 mediadb/list */
    private void restoreOverview() {
        if (mediaLibraries.isEmpty()) {
            loadOverview();
            return;
        }
        showingOverview = true;
        showingEpisodes = false;
        showTopBar(true);
        savedDetailItem = null; savedDetailInfo = null;
        if (attachOverview()) {
            AppLog.d("Overview", "返回首页：贴回原有视图（不重建，无闪烁）");
            return;
        }
        AppLog.d("Overview", "返回首页：无暂存视图，用缓存重建");
        loadingPreviews = false;
        currentPageRefresh = () -> {
            loadingPreviews = false;
            loadAllPreviews();
            loadContinueWatching();
        };
        showOverview();
        loadAllPreviews();
        loadContinueWatching();
    }

    /** 顶部媒体库标签条：点哪个就滚到对应分区 */
    private void buildLibTabs() {
        if (libTabRow == null) return;
        libTabRow.removeAllViews();
        for (final MediaDbItem lib : mediaLibraries) {
            // 点顶部标签直接进入该媒体库（与分区标题的 › 行为一致）
            libTabRow.addView(makeLibChip(lib.title, () -> browseItems(lib.guid, lib.title)));
        }
    }

    /** 顶部媒体库导航：Netflix 式纯文字，无胶囊无底框，聚焦时变白加粗 */
    private View makeLibChip(String text, final Runnable onClick) {
        TextView tv = new TextView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(38));
        lp.setMargins(0, 0, dpToPx(9), 0);
        tv.setLayoutParams(lp);
        tv.setText(text);
        tv.setTextSize(15);
        tv.setGravity(Gravity.CENTER_VERTICAL);
        tv.setTextColor(0xFFB3B3B3);
        tv.setBackgroundResource(R.drawable.bg_chip);
        tv.setPadding(dpToPx(13), 0, dpToPx(13), 0);
        tv.setClickable(true);
        tv.setFocusable(true);
        tv.setOnClickListener(v -> onClick.run());
        tv.setOnFocusChangeListener((v, f) -> {
            ((TextView) v).setTextColor(f ? 0xFFFFFFFF : 0xFFB3B3B3);
            ((TextView) v).setTypeface(f ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        });
        return tv;
    }

    /** 外层 ScrollView 的下拉手势 → 当前页面刷新（不拦截子 View 的点击与滚动） */
    private void setupPullToRefresh() {
        if (homeScroll == null) return;
        homeScroll.setOnTouchListener(new View.OnTouchListener() {
            private float startY = -1;
            @Override
            public boolean onTouch(View v, android.view.MotionEvent e) {
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        startY = homeScroll.getScrollY() <= 0 ? e.getY() : -1;
                        break;
                    case android.view.MotionEvent.ACTION_MOVE:
                        if (startY > 0 && e.getY() - startY > dpToPx(90)) {
                            startY = -1;
                            triggerPageRefresh();
                        }
                        break;
                    default:
                        startY = -1;
                        break;
                }
                return false;   // 不消费事件，正常滚动/点击不受影响
            }
        });
    }

    private void triggerPageRefresh() {
        if (currentPageRefresh == null) return;
        long now = System.currentTimeMillis();
        if (now - lastPullRefreshMs < 2000) return;
        lastPullRefreshMs = now;
        AppLog.d("Refresh", "下拉触发刷新");
        Toast.makeText(this, "正在刷新…", Toast.LENGTH_SHORT).show();
        currentPageRefresh.run();
    }

    private void startHomeClock() {
        if (tvHomeClock == null) return;
        final Handler h = new Handler(Looper.getMainLooper());
        h.post(new Runnable() {
            @Override public void run() {
                tvHomeClock.setText(new java.text.SimpleDateFormat("HH:mm",
                        java.util.Locale.getDefault()).format(new java.util.Date()));
                h.postDelayed(this, 30000);
            }
        });
    }

    /** 加载各媒体库预览 */

    private void loadAllPreviews() {
        if (loadingPreviews) return;
        loadingPreviews = true;
        // 错开 140ms 逐个发，避免一次性 14 个 item/list 把服务端和日志压满
        int maxLibs = isTvDevice() ? Math.min(8, mediaLibraries.size()) : mediaLibraries.size();
        for (int i = 0; i < maxLibs; i++) {
            final MediaDbItem lib = mediaLibraries.get(i);
            new Handler(Looper.getMainLooper()).postDelayed(() -> requestPreview(lib), i * 140L);
        }
    }

    private void requestPreview(final MediaDbItem lib) {
        {
            final String guid = lib.guid;
            ItemListRequest previewReq = isLiveLibrary(guid)
                    ? ItemListRequest.browseLiveChannels()
                    : ItemListRequest.browseLibrary(guid);
            apiManager.getApi().getItemList(previewReq)
                .enqueue(new Callback<ApiResponse<ItemListResponse>>() {
                @Override
                public void onResponse(Call<ApiResponse<ItemListResponse>> call,
                                       Response<ApiResponse<ItemListResponse>> response) {
                    if (!response.isSuccessful() || response.body() == null || response.body().code != 0
                            || response.body().data == null || response.body().data.list == null) return;
                    if (response.body().data.list.isEmpty()) {
                        // 空媒体库（如小雅系列 0 条）也要保留分组，否则首页只剩标题、看着像"消失"
                        fillPreviewEmpty(guid);
                        return;
                    }
                    // 取前6个填到预览容器
                    List<PlayListItem> items = response.body().data.list;
                    int cap = isTvDevice() ? 12 : 20;
                    if (items.size() > cap) items = items.subList(0, cap);
                    fillPreview(guid, items);
                }
                @Override public void onFailure(Call<ApiResponse<ItemListResponse>> call, Throwable t) {}
            });
        }
    }

    /** 填充预览卡片（先清空再填充，防止重复） */

    /** 空媒体库占位，保证 0 条的库在首页也可见 */
    private void fillPreviewEmpty(String libGuid) {
        for (int i = 0; i < moviesContainer.getChildCount(); i++) {
            View v = moviesContainer.getChildAt(i);
            if (v instanceof LinearLayout && ("preview_" + libGuid).equals(v.getTag())) {
                LinearLayout box = (LinearLayout) v;
                box.removeAllViews();
                TextView t = new TextView(this);
                t.setText("暂无内容");
                t.setTextColor(getResources().getColor(R.color.text_hint));
                t.setTextSize(14);
                t.setPadding(18, 6, 18, 18);
                box.addView(t);
                break;
            }
        }
    }

    private void fillPreview(String libGuid, List<PlayListItem> items) {
        if (items != null && !items.isEmpty()) {
            if (previewCache.size() > 40) previewCache.clear();
            previewCache.put(libGuid, items);
            // 每个库先取两张进背景候选池
            for (int i = 0; i < Math.min(2, items.size()); i++) addToBackdropPool(items.get(i));
            // 首屏还没有背景时，先用这个库的第一张顶上，避免一直是纯黑
            if (lastBackdropItem == null) {
                restartBackdropRotation();
            }
        }
        for (int i = 0; i < moviesContainer.getChildCount(); i++) {
            View v = moviesContainer.getChildAt(i);
            if (v instanceof LinearLayout && ("preview_" + libGuid).equals(v.getTag())) {
                LinearLayout box = (LinearLayout) v;
                box.removeAllViews();
                populateGrid(box, items);
                drawLibCovers(libGuid);
                break;
            }
        }
    }

    /** 构建媒体库标题行（整行可聚焦，点击 = 查看全部） */

    /** 分区标题：Netflix 式 — 左对齐粗体白字 + 右侧「查看全部」，无背景无竖条 */
    /** 分区标题：22sp 粗体白字 + 右侧「查看全部」，与全页左边界对齐 */
    private LinearLayout makeLibHeader(String libGuid, String libTitle, int count) {
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setPadding(sidePad(), dpToPx(isLandscape() ? 26 : 18), sidePad(), dpToPx(2));
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setId(View.generateViewId());
        headerRow.setBackgroundResource(R.drawable.bg_header_row);

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView header = new TextView(this);
        header.setText(libTitle);
        header.setTextColor(getResources().getColor(R.color.text_primary));
        header.setTextSize(sectionTitleSize());
        header.setTypeface(Typeface.DEFAULT_BOLD);
        titleBox.addView(header);

        if (count > 0) {
            TextView sub = new TextView(this);
            sub.setText(count + " 部");
            sub.setTextColor(0xFF8A93A6);
            sub.setTextSize(11);
            sub.setPadding(0, dpToPx(3), 0, 0);
            titleBox.addView(sub);
        }
        headerRow.addView(titleBox);

        // 这里只是分区标签，不再是入口：进库统一走顶部「媒体库」封面墙，
        // 少一个焦点停靠点，也少一处视觉噪音。
        return headerRow;
    }



    private String makePosterUrl(String path) {
        // 电视端也不再压到 300px：1920 屏上主视觉/封面卡一放大就糊
        return makePosterUrl(path, isTvDevice() ? 480 : 420);
    }

    /** 指定宽度的海报地址（飞牛 /v/api/v1/sys/img?w= 会按比例缩放） */
    private String makePosterUrl(String path, int w) {
        if (path == null || path.isEmpty()) {
            Log.d("PosterUrl", "path is null/empty");
            return null;
        }
        String p = path.startsWith("/") ? path : "/" + path;
        String fullUrl = baseUrl + "/v/api/v1/sys/img" + p + "?w=" + w;
        Log.d("PosterUrl", "poster=" + path + " -> " + fullUrl);
        return fullUrl;
    }


    // ==================== 继续观看 ====================


    private void addContinueWatchingApi(LinearLayout cont, List<PlayListItem> items, int viewAllId) {
        if (items == null || items.isEmpty()) {
            cont.setVisibility(View.GONE);
            return;
        }
        cont.removeAllViews();
        cont.setVisibility(View.VISIBLE);

        // 分区标题：Netflix 式粗体白字，无竖条无装饰
        LinearLayout headerBox = new LinearLayout(this);
        headerBox.setOrientation(LinearLayout.HORIZONTAL);
        headerBox.setGravity(Gravity.CENTER_VERTICAL);
        headerBox.setPadding(sidePad(), dpToPx(isLandscape() ? 20 : 14), sidePad(), dpToPx(2));

        TextView h = new TextView(this);
        h.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        h.setText("继续播放");
        h.setTextColor(getResources().getColor(R.color.text_primary));
        h.setTextSize(sectionTitleSize());
        h.setTypeface(Typeface.DEFAULT_BOLD);
        headerBox.addView(h);
        cont.addView(headerBox);

        // 16:9 横版缩略图，电视上一屏 5 部（官方版式）
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int gap = dpToPx(isLandscape() ? 14 : 9);
        int maxCols = isLandscape() ? 5 : 2;
        int cols = Math.max(1, Math.min(maxCols, Math.max(3, items.size())));
        cols = Math.min(cols, maxCols);
        int cardW = (screenW - sidePad() * 2 - gap * (cols - 1)) / cols;
        int posterH = cardW * 9 / 16;

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setClipToPadding(false);
        hsv.setClipChildren(false);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setClipChildren(false);
        int vPad = focusOverflowPad(posterH, 1.06f);
        row.setPadding(sidePad(), vPad, sidePad(), vPad);

        for (PlayListItem item : items) {
            View card = makeContinueCard(item, cardW, posterH, row);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = gap;
            card.setLayoutParams(lp);
            if (viewAllId > 0) card.setNextFocusDownId(viewAllId);
            row.addView(card);
        }

        hsv.addView(row);
        cont.addView(hsv);

        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                loadImagesLazily(hsv, 0);
            }
        });

        cont.addView(makeSpacer(6));
        refreshHero();
    }

    private String formatContinueTitle(PlayListItem item) {
        if (item.tvTitle != null && !item.tvTitle.isEmpty()) {
            StringBuilder sb = new StringBuilder(item.tvTitle);
            if (item.seasonNumber > 0) sb.append(" 第").append(item.seasonNumber).append("季");
            if (item.episodeNumber > 0) sb.append(item.episodeNumber).append("集");
            return sb.toString();
        }
        return item.title != null ? item.title : "";
    }

    /** 继续播放卡：16:9 缩略图 + 底部进度条 + 下方片名/集数（官方版式） */
    private View makeContinueCard(PlayListItem item, int cardW, int posterH, ViewGroup shiftRow) {
        FrameLayout wrap = new FrameLayout(this);
        wrap.setFocusable(true);
        wrap.setClickable(true);
        wrap.setBackgroundResource(R.drawable.bg_media_card);
        wrap.setPadding(dpToPx(4), dpToPx(4), dpToPx(4), dpToPx(5));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        RingFrameLayout thumb = new RingFrameLayout(this);
        card.addView(thumb, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, posterH));

        RoundedImageView poster = new RoundedImageView(this);
        poster.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setCornerRadius(8);
        poster.setBackgroundColor(getResources().getColor(R.color.hero_bg));
        String imgUrl = makePosterUrl(item.poster);
        if (imgUrl != null) poster.setTag(imgUrl);
        thumb.addView(poster);

        // 进度条贴缩略图下沿，细窄一条（官方就是这种极简进度）
        int pct = item.duration > 0
                ? Math.max(0, Math.min(100, (int) (item.ts * 100 / item.duration))) : 0;
        LinearLayout pBar = new LinearLayout(this);
        pBar.setOrientation(LinearLayout.HORIZONTAL);
        pBar.setWeightSum(100);
        pBar.setBackgroundColor(0x40000000);
        if (pct > 0) {
            View f = new View(this);
            f.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, pct));
            f.setBackgroundColor(getResources().getColor(R.color.progress_fill));
            pBar.addView(f);
        }
        if (pct < 100) {
            View r = new View(this);
            r.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 100 - pct));
            pBar.addView(r);
        }
        FrameLayout.LayoutParams pLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(3), Gravity.BOTTOM);
        pLp.leftMargin = dpToPx(2);
        pLp.rightMargin = dpToPx(2);
        pLp.bottomMargin = dpToPx(2);
        thumb.addView(pBar, pLp);

        String mainTitle = item.tvTitle != null && !item.tvTitle.isEmpty() ? item.tvTitle
                : (item.title != null ? item.title : "");

        TextView title = new TextView(this);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.topMargin = dpToPx(9);
        title.setLayoutParams(tLp);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTextSize(13);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(0xFFFFFFFF);
        title.setText(mainTitle);
        card.addView(title);

        TextView sub = new TextView(this);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = dpToPx(2);
        sub.setLayoutParams(sLp);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        sub.setTextSize(11);
        sub.setTextColor(0xFF9AA3B2);
        sub.setText(formatContinueSub(item));
        card.addView(sub);

        // 点击：可播放的条目直接续播，目录/剧集文件夹则进详情页选集
        final PlayListItem fi = item;
        wrap.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean isDir = "Directory".equalsIgnoreCase(fi.type) || "Folder".equalsIgnoreCase(fi.type)
                        || (fi.guid != null && fi.guid.contains("folder"));
                AppLog.d("Continue", "点击继续播放 guid=" + fi.guid + " type=" + fi.type + " 直接播放=" + !isDir);
                if (isDir) {
                    showDetail(fi);
                } else {
                    launchPlayer(fi.guid, fi.title, fi.tvTitle != null ? fi.tvTitle : "",
                            fi.episodeNumber, fi.poster, fi.getCategoryLabel(),
                            fi.ts, fi.duration, fi.parentGuid);
                }
            }
        });

        // 描边只贴画面（跟官方一样），不套整张卡；聚焦时画面轻微推近
        thumb.zoomTarget(poster);
        UiKit.bindCardFocus(wrap, thumb, 1.06f, shiftRow);
        return wrap;
    }

    /** 继续播放卡的副标题：电影 / 第1季 · 第20集 / 已看 25% */
    private String formatContinueSub(PlayListItem item) {
        StringBuilder sb = new StringBuilder();
        String label = item.getCategoryLabel();
        if (item.seasonNumber > 0) sb.append("第").append(item.seasonNumber).append("季");
        if (item.episodeNumber > 0) sb.append(sb.length() > 0 ? " · " : "")
                .append("第").append(item.episodeNumber).append("集");
        if (sb.length() == 0 && label != null && !label.isEmpty()) sb.append(label);
        if (sb.length() == 0) {
            int pct = item.duration > 0 ? (int) Math.min(99, item.ts * 100 / item.duration) : 0;
            if (pct > 0) sb.append("已看 ").append(pct).append("%");
        }
        return sb.toString();
    }

    /** 缓存的「继续观看」列表：页面重建时先渲染，避免刚看完返回时整行消失 */
    private java.util.List<PlayListItem> lastContinueItems = new java.util.ArrayList<>();
    /** 正在请求中的季列表，避免详情页重建时同一个 guid 并发发 5~6 个请求 */
    private final java.util.Set<String> seasonsLoading = new java.util.HashSet<>();
    /** 正在请求中的集列表，避免刷新与自动重试叠在一起重复请求 */
    private final java.util.Set<String> episodesLoading = new java.util.HashSet<>();
    /** 已成功拉到的集列表，再次进入同一季直接复用 */
    private final java.util.Map<String, List<PlayListItem>> episodesCache = new java.util.HashMap<>();
    /** 各媒体库首页预览缓存：从详情页返回时先按缓存重建，避免整页闪一下 */
    private final java.util.Map<String, List<PlayListItem>> previewCache = new java.util.HashMap<>();
    /** 首页视图被「摘下」暂存，返回时直接贴回，避免重建导致闪烁 */
    private java.util.List<View> savedOverviewChildren;
    /** 当前页面的刷新动作（详情/季/首页），由外层 ScrollView 的下拉手势触发 */
    private Runnable currentPageRefresh;
    private long lastPullRefreshMs = 0;
    private boolean overviewAttached = false;
    /** 扩展抓取有延迟，首个请求常常返回空，按这个节奏重试（毫秒） */
    private static final long[] EPISODE_RETRY_DELAYS = {1200, 4000, 8000, 15000};

    /** play/list 里偶尔混进直播频道的观看记录，不能当剧集展示 */
    private boolean isLivePlayRecord(PlayListItem it) {
        if (it == null) return false;
        String t = (it.type == null ? "" : it.type).toLowerCase(java.util.Locale.ROOT);
        if (t.contains("live") || t.contains("channel")) return true;
        String c = it.getCategoryLabel().toLowerCase(java.util.Locale.ROOT);
        if (c.contains("live") || c.contains("iptv") || c.contains("直播")) return true;
        String cat = (it.ancestorCategory == null ? "" : it.ancestorCategory)
                .toLowerCase(java.util.Locale.ROOT);
        if (cat.contains("live") || cat.contains("iptv")) return true;
        String title = (it.title == null ? "" : it.title).trim().toUpperCase(java.util.Locale.ROOT);
        return title.startsWith("FHD") || title.startsWith("4K") || title.startsWith("8K")
                || title.startsWith("UHD") || title.startsWith("高清") || title.startsWith("超清");
    }

    private void loadContinueWatching() {
        loadContinueWatching(0);
    }

    private void loadContinueWatching(final int attempt) {
        apiManager.getApi().getPlayList().enqueue(new Callback<ApiResponse<List<PlayListItem>>>() {
            @Override
            public void onResponse(Call<ApiResponse<List<PlayListItem>>> call,
                                   Response<ApiResponse<List<PlayListItem>>> response) {
                java.util.List<PlayListItem> data = null;
                if (response.isSuccessful() && response.body() != null && response.body().code == 0
                        && response.body().data != null && !response.body().data.isEmpty()) {
                    List<PlayListItem> clean = new ArrayList<>();
                    for (PlayListItem one : response.body().data) {
                        if (!isLivePlayRecord(one)) clean.add(one);
                    }
                    data = clean.isEmpty() ? null : clean;
                }
                AppLog.d("Continue", "play/list 第" + (attempt + 1) + "次返回 "
                        + (data == null ? "0 条" : data.size() + " 条")
                        + "，缓存 " + lastContinueItems.size() + " 条");
                if (data == null) {
                    // 刚播完返回时播放记录可能还没写入服务端：先用缓存渲染，再重试几次
                    renderContinue(lastContinueItems);
                    refreshHero();
                    long[] delays = {1500, 3000, 6000};   // 依次重试，最多 3 次
                    if (attempt < delays.length) {
                        final int next = attempt + 1;
                        new Handler(Looper.getMainLooper())
                                .postDelayed(() -> loadContinueWatching(next), delays[attempt]);
                    }
                    return;
                }
                lastContinueItems = data;
                renderContinue(data);
                refreshHero();
                AppLog.d("Continue", "首条=" + (data.get(0).title == null ? "?" : data.get(0).title));
                // 播放进度上报通常在返回后才写入（日志里 play/list 比 play/record 早 ~150ms），
                // 所以再拉一次，让刚看过的片子排到最前、进度也更新
                if (attempt == 0) {
                    new Handler(Looper.getMainLooper())
                            .postDelayed(() -> loadContinueWatching(1), 2500);
                }
            }

            @Override
            public void onFailure(Call<ApiResponse<List<PlayListItem>>> call, Throwable t) {
                refreshHero();
            }
        });
    }

    /** 观看记录已由顶部两部卡片承担，这里保留空实现以免旧调用出错 */
    private void renderContinue(java.util.List<PlayListItem> items) {
        View box = findChildByTag(moviesContainer, "continue_watching");
        if (!(box instanceof LinearLayout)) return;
        LinearLayout cont = (LinearLayout) box;
        if (items == null || items.isEmpty()) {
            cont.removeAllViews();
            cont.setVisibility(View.GONE);
            return;
        }
        cont.setVisibility(View.VISIBLE);
        addContinueWatchingApi(cont, items, 0);
    }

    /** 首页加载完把焦点送到第一张海报，遥控器不用先往下按一堆方向键 */
    private boolean pendingHomeFocus = true;

    private void focusFirstCardIfIdle() {
        if (!pendingHomeFocus) return;
        View cur = getCurrentFocus();
        boolean onTopBar = cur != null && (cur == btnHomeSearch || cur == btnHomeRefresh
                || cur == btnHomeAccount || cur == btnHomeSettings);
        if (!onTopBar && cur != null) {
            pendingHomeFocus = false;
            return;
        }
        View target = findFirstFocusable(moviesContainer);
        if (target != null) {
            pendingHomeFocus = false;
            target.requestFocus();
        } else if (btnHomeSearch != null) {
            pendingHomeFocus = false;
            btnHomeSearch.requestFocus();
        }
    }

    private View findFirstFocusable(ViewGroup group) {
        if (group == null) return null;
        for (int i = 0; i < group.getChildCount(); i++) {
            View v = group.getChildAt(i);
            if (v.getVisibility() != View.VISIBLE) continue;
            if (v instanceof ViewGroup) {
                View inner = findFirstFocusable((ViewGroup) v);
                if (inner != null) return inner;
            }
            if (v.isFocusable()) return v;
        }
        return null;
    }

    private void setFocusDownInContainer(ViewGroup group, int targetId) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View v = group.getChildAt(i);
            if (v.isFocusable()) {
                v.setNextFocusDownId(targetId);
            }
            if (v instanceof ViewGroup) {
                setFocusDownInContainer((ViewGroup) v, targetId);
            }
        }
    }


    // ==================== 横向滚动卡片 ====================


    /** 是否是电视（TV）设备：电视内存小、网络慢，预览要克制 */
    private boolean isTvDevice() {
        android.app.UiModeManager um = (android.app.UiModeManager)
                getSystemService(android.content.Context.UI_MODE_SERVICE);
        return um != null && um.getCurrentModeType()
                == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION;
    }

    /** 每 30 秒记录一次堆内存，便于排查电视端 OOM 闪退 */
    private void startMemoryLog() {
        final Handler h = new Handler(Looper.getMainLooper());
        h.postDelayed(new Runnable() {
            @Override public void run() {
                Runtime rt = Runtime.getRuntime();
                long used = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
                long max = rt.maxMemory() / (1024 * 1024);
                AppLog.d("Mem", "已用 " + used + "MB / 上限 " + max + "MB，预览缓存 "
                        + previewCache.size() + " 库，集缓存 " + episodesCache.size() + " 季");
                h.postDelayed(this, 30000);
            }
        }, 30000);
    }

    /** 按屏幕方向计算卡片尺寸：海报统一 2:3，横屏按高度收敛，避免整排过高 */
    private int[] computeCardSize() {
        boolean landscape = getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int w = getResources().getDisplayMetrics().widthPixels;
        int h = getResources().getDisplayMetrics().heightPixels;
        int cardW = landscape
                ? (int) Math.min(w * 0.16f, h * 0.28f)
                : (int) (w * 0.29f);
        if (cardW < dpToPx(96)) cardW = dpToPx(96);
        return new int[]{cardW, cardW * 3 / 2};
    }

    /** 横屏时给设置页/媒体库页留白，避免内容被拉得过宽 */
    private void applyResponsivePaddings() {
        boolean landscape = getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        if (!landscape) return;
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int side = Math.max(dpToPx(16), (screenW - dpToPx(780)) / 2);
        View sc = findViewById(R.id.settingsContent);
        if (sc != null) sc.setPadding(side, dpToPx(16), side, dpToPx(16));
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density + 0.5f);
    }

    /**
     * 卡片聚焦放大后上下会溢出自身边界。行里必须留出「溢出量 + 余量」的内边距，
     * 否则父容器（HorizontalScrollView / 分段容器）会把放大后的上下两条边框整条裁掉 ——
     * 这就是之前"只有左右有边框、上下没有"的根因。
     */
    private int focusOverflowPad(int cardH, float scale) {
        return (int) (cardH * (scale - 1f) / 2f) + dpToPx(4);
    }

    /** 每个分区一排海报卡，左右滑动（聚焦会放大，所以上下留出余量） */
    private void populateGrid(LinearLayout cont, List<PlayListItem> items) {
        int[] size = computeCardSize();
        int cardW = size[0];
        int posterH = size[1];
        int gap = dpToPx(10);

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hsv.setLayoutParams(hlp);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setClipToPadding(false);
        hsv.setClipChildren(false);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setClipChildren(false);
        int vPad = focusOverflowPad(posterH, 1.05f);
        row.setPadding(sidePad(), vPad, sidePad(), vPad);

        for (int i = 0; i < items.size(); i++) {
            View card = makeItemCard(items.get(i), cardW, posterH, row);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cardW, posterH);
            lp.rightMargin = gap;
            card.setLayoutParams(lp);
            row.addView(card);
        }

        hsv.addView(row);
        cont.addView(hsv);
        final HorizontalScrollView hsvRef = hsv;
        new Handler(Looper.getMainLooper()).post(() -> loadImagesLazily(hsvRef, 0));
    }

    /**
     * 海报卡片：海报铺满整张卡（不再留一圈灰边），底部渐变遮罩上叠片名，
     * 聚焦时放大 + 描边淡入。这是本次界面重做最核心的一块。
     */
    private View makeItemCard(PlayListItem item, int cardW, int posterH, ViewGroup shiftRow) {
        RingFrameLayout card = new RingFrameLayout(this);
        card.setFocusable(true);
        card.setClickable(true);
        card.setBackgroundResource(R.drawable.bg_media_card);
        card.setClipChildren(false);

        RoundedImageView iv = new RoundedImageView(this);
        FrameLayout.LayoutParams ivLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        iv.setLayoutParams(ivLp);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackgroundColor(getResources().getColor(R.color.hero_bg));
        iv.setCornerRadius(8);
        String imgUrl = makePosterUrl(item.poster);
        if (imgUrl != null) iv.setTag(imgUrl);
        card.addView(iv);

        // 底部渐变 + 片名
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setGravity(Gravity.BOTTOM);
        bottom.setBackgroundResource(R.drawable.bg_poster_scrim);
        bottom.setPadding(dpToPx(9), dpToPx(6), dpToPx(9), dpToPx(9));
        FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(dpToPx(56), posterH * 52 / 100),
                Gravity.BOTTOM);
        card.addView(bottom, bLp);

        TextView title = new TextView(this);
        title.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        title.setTextSize(13);
        title.setTextColor(0xFFFFFFFF);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setLineSpacing(dpToPx(1), 1f);
        title.setText(item.title != null ? item.title : "未知");
        bottom.addView(title);

        String mv = formatVote(item.voteAverage);
        String m = "";
        if (!mv.isEmpty()) m = "★ " + mv;
        if ("TV".equals(item.type)) m = m.isEmpty() ? "剧集" : m + " · 剧集";
        else if ("Movie".equals(item.type)) m = m.isEmpty() ? "电影" : m + " · 电影";
        if (!m.isEmpty()) {
            TextView meta = new TextView(this);
            meta.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            meta.setTextSize(10);
            meta.setTextColor(0xFFB3B3B3);
            meta.setPadding(0, dpToPx(2), 0, 0);
            meta.setSingleLine(true);
            meta.setEllipsize(TextUtils.TruncateAt.END);
            meta.setText(m);
            bottom.addView(meta);
        }

        // 描边由卡片自己画（和海报同一块画布，谁也盖不住，也不会跑偏）
        card.zoomTarget(iv);
        card.setTag(item);
        card.setOnClickListener(v -> onItemClick((PlayListItem) card.getTag()));
        UiKit.bindCardFocus(card, card, 1.05f, shiftRow);
        return card;
    }


    /** 兼容旧调用：按当前屏幕尺寸生成一张卡片 */
    /** 媒体库列表卡：海报 + 评分/4K 角标 + 下方片名与「共N集 · 年份」（官方版式） */
    private View makeBrowseCard(PlayListItem item, int cardW, int posterH, ViewGroup shiftRow) {
        RingFrameLayout wrap = new RingFrameLayout(this);
        wrap.setFocusable(true);
        wrap.setClickable(true);
        wrap.setBackgroundResource(R.drawable.bg_media_card);
        wrap.setClipChildren(false);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout thumb = new FrameLayout(this);
        col.addView(thumb, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, posterH));

        RoundedImageView iv = new RoundedImageView(this);
        iv.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackgroundColor(getResources().getColor(R.color.hero_bg));
        iv.setCornerRadius(8);
        String imgUrl = makePosterUrl(item.poster);
        if (imgUrl != null) iv.setTag(imgUrl);
        thumb.addView(iv);

        // 评分角标（左上）
        String vote = formatVote(item.voteAverage);
        if (!vote.isEmpty()) {
            TextView rate = new TextView(this);
            rate.setText(vote);
            rate.setTextSize(isLandscape() ? 12 : 10);
            rate.setTypeface(Typeface.DEFAULT_BOLD);
            rate.setTextColor(0xFFFFFFFF);
            rate.setBackgroundResource(R.drawable.bg_badge_dark);
            rate.setPadding(dpToPx(6), dpToPx(1), dpToPx(6), dpToPx(2));
            FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.leftMargin = dpToPx(6);
            rlp.topMargin = dpToPx(6);
            thumb.addView(rate, rlp);
        }

        // 4K 角标（右下）
        String res = null;
        if (item.mediaStream != null && item.mediaStream.resolutions != null
                && !item.mediaStream.resolutions.isEmpty()) {
            res = item.mediaStream.resolutions.get(0);
        }
        if (res != null) {
            String tag = res.toUpperCase().contains("2160") || res.toUpperCase().contains("4K") ? "4K"
                    : (res.toUpperCase().contains("1080") ? "1080P" : null);
            if (tag != null) {
                TextView q = new TextView(this);
                q.setText(tag);
                q.setTextSize(isLandscape() ? 10 : 9);
                q.setTypeface(Typeface.DEFAULT_BOLD);
                q.setTextColor(0xFF10131A);
                q.setBackgroundResource(R.drawable.bg_badge_light);
                q.setPadding(dpToPx(5), dpToPx(1), dpToPx(5), dpToPx(1));
                FrameLayout.LayoutParams qlp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                qlp.rightMargin = dpToPx(6);
                qlp.bottomMargin = dpToPx(6);
                qlp.gravity = Gravity.BOTTOM | Gravity.RIGHT;
                thumb.addView(q, qlp);
            }
        }

        TextView title = new TextView(this);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dpToPx(8);
        title.setLayoutParams(tlp);
        title.setText(item.title != null ? item.title : "未知");
        title.setTextSize(isLandscape() ? 13 : 12);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(0xFFFFFFFF);
        title.setSingleLine(true);
        title.setPadding(dpToPx(2), 0, dpToPx(2), 0);
        title.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(title);

        TextView meta = new TextView(this);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = dpToPx(2);
        meta.setLayoutParams(mlp);
        meta.setText(formatBrowseMeta(item));
        meta.setTextSize(isLandscape() ? 11 : 10);
        meta.setTextColor(0xFF8A93A6);
        meta.setSingleLine(true);
        meta.setPadding(dpToPx(2), 0, dpToPx(2), 0);
        meta.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(meta);

        wrap.zoomTarget(iv);
        wrap.setTag(item);
        wrap.setOnClickListener(v -> onItemClick((PlayListItem) wrap.getTag()));
        UiKit.bindCardFocus(wrap, wrap, 1.05f, shiftRow);
        return wrap;
    }

    /** 「共 60 集 · 2026」这种副标题 */
    private String formatBrowseMeta(PlayListItem item) {
        StringBuilder sb = new StringBuilder();
        int eps = item.localNumberOfEpisodes > 0 ? item.localNumberOfEpisodes : item.numberOfEpisodes;
        if (eps > 0) sb.append("共 ").append(eps).append(" 集");
        else if ("Movie".equals(item.type)) sb.append("电影");
        else if (item.getCategoryLabel() != null) sb.append(item.getCategoryLabel());
        String date = item.airDate;
        if (date != null && date.length() >= 4) {
            sb.append(sb.length() > 0 ? " · " : "").append(date.substring(0, 4));
        }
        return sb.toString();
    }

    private View makeItemCard(PlayListItem item) {
        int[] size = computeCardSize();
        return makeItemCard(item, size[0], size[1], null);
    }

    private void onItemClick(PlayListItem item) {
        showDetail(item);  // 全部走 getPlayInfo
    }



    // ==================== 布局度量（统一节奏） ====================

    /** 直播类的虚拟媒体库：内容不是 Movie/TV，而是 LiveChannel，必须走直播接口 */
    private MediaDbItem findLib(String guid) {
        if (guid == null) return null;
        for (MediaDbItem l : mediaLibraries) {
            if (l != null && guid.equals(l.guid)) return l;
        }
        return null;
    }

    private boolean isLiveLibrary(String guid) {
        MediaDbItem l = findLib(guid);
        if (l == null) return false;
        String cat = l.category != null ? l.category.toUpperCase() : "";
        String title = l.title != null ? l.title : "";
        return cat.contains("IPTV") || cat.contains("LIVE") || title.contains("直播");
    }

    private boolean isLandscape() {
        // 电视 / 盒子的 Configuration.orientation 常常报成 portrait（没有重力传感器），
        // 按实际像素判定才不会把整页按竖屏排版
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        return dm.widthPixels >= dm.heightPixels;
    }

    /** 全页统一左右留白：电视给 40dp，手机上 18dp */
    private int sidePad() {
        // 电视普遍有 2%~3% 过扫描（画面边缘被物理裁掉），左右留够才不会被吃掉
        return isLandscape() ? dpToPx(48) : dpToPx(20);
    }

    private int sectionTitleSize() {
        return isLandscape() ? 22 : 19;
    }

    // ==================== 媒体库（封面卡） ====================

    private final java.util.Map<String, java.util.List<FrameLayout>> libCoverViews
            = new java.util.HashMap<>();
    private final java.util.Set<String> libCoverLoading = new java.util.HashSet<>();

    /** 首页顶部的「媒体库」封面墙 */
    private View makeLibShelf() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(sidePad(), dpToPx(isLandscape() ? 22 : 16), sidePad(), 0);

        TextView h = new TextView(this);
        h.setText("媒体库");
        h.setTextColor(0xFFFFFFFF);
        h.setTextSize(sectionTitleSize());
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        header.addView(h);

        box.addView(header);

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setClipToPadding(false);
        hsv.setClipChildren(false);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setClipChildren(false);

        int screenW = getResources().getDisplayMetrics().widthPixels;
        int gap = dpToPx(isLandscape() ? 18 : 12);
        int cardW = isLandscape()
                ? (screenW - sidePad() * 2 - gap * 3) / 4
                : (int) (screenW * 0.46f);
        int coverHRow = isLandscape()
                ? Math.max(dpToPx(96), (int) (cardW * 0.56f))
                : Math.max(dpToPx(84), (int) (cardW * 0.62f));
        int libVPad = focusOverflowPad(coverHRow, 1.03f);
        row.setPadding(sidePad(), libVPad, sidePad(), libVPad);
        for (MediaDbItem lib : mediaLibraries) {
            View card = makeLibraryCoverCard(lib, cardW, true, row);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cardW,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = gap;
            card.setLayoutParams(lp);
            row.addView(card);
        }
        hsv.addView(row);
        box.addView(hsv);
        return box;
    }


    /** 媒体库封面卡：2 张海报拼贴 + 大写首字水印，下方挂库名与数量 */
    private View makeLibraryCoverCard(final MediaDbItem lib, int cardW, final boolean fromHome,
                                      ViewGroup shiftRow) {
        RingFrameLayout card = new RingFrameLayout(this);
        card.setFocusable(true);
        card.setClickable(true);
        card.setBackgroundResource(R.drawable.bg_lib_cover);
        card.setPadding(dpToPx(3), dpToPx(3), dpToPx(3), dpToPx(3));

        int chipsH = dpToPx(isLandscape() ? 40 : 34);
        int coverH = isLandscape()
                ? Math.max(dpToPx(96), (int) (cardW * 0.56f))
                : Math.max(dpToPx(84), (int) (cardW * 0.62f));
        card.setLayoutParams(new LinearLayout.LayoutParams(
                cardW, coverH + chipsH + dpToPx(2)));

        FrameLayout cover = new FrameLayout(this);
        card.addView(cover, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, coverH, Gravity.TOP));
        registerCover(lib, cover);

        TextView chip = new TextView(this);
        chip.setText(lib.title != null ? lib.title : "");
        chip.setTextSize(isLandscape() ? 14 : 13);
        chip.setTypeface(Typeface.DEFAULT_BOLD);
        chip.setTextColor(0xFFFFFFFF);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setBackgroundResource(R.drawable.bg_lib_chip);
        card.addView(chip, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, chipsH, Gravity.BOTTOM));

        card.setTag(lib);
        card.setOnClickListener(v -> {
            MediaDbItem m = (MediaDbItem) card.getTag();
            AppLog.d("Lib", "打开媒体库：" + m.title + " live=" + isLiveLibrary(m.guid));
            if (isLiveLibrary(m.guid)) {
                browseLiveChannels();
            } else {
                browseItems(m.guid, m.title);
            }
        });
        // 描边套整张卡（封面 + 库名条），由卡片自己绘制，异步补进来的封面盖不住
        UiKit.bindCardFocus(card, card, 1.03f, shiftRow);
        return card;
    }


    private void registerCover(MediaDbItem lib, FrameLayout cover) {
        if (lib == null || lib.guid == null || cover == null) return;
        java.util.List<FrameLayout> list = libCoverViews.get(lib.guid);
        if (list == null) {
            list = new ArrayList<>();
            libCoverViews.put(lib.guid, list);
        }
        list.add(cover);
        while (list.size() > 8) list.remove(0);
        drawLibCovers(lib.guid);
        List<PlayListItem> items = previewCache.get(lib.guid);
        if (items == null || items.isEmpty()) fetchLibCoverOnce(lib);
    }

    private void drawLibCovers(String guid) {
        java.util.List<FrameLayout> covers = libCoverViews.get(guid);
        if (covers == null || covers.isEmpty()) return;
        List<PlayListItem> items = previewCache.get(guid);
        for (FrameLayout c : covers) drawLibCover(c, items);
    }

    /** 画一张封面：有海报就拼贴，没有就占位 */
    private void drawLibCover(FrameLayout cover, List<PlayListItem> items) {
        for (int i = cover.getChildCount() - 1; i >= 0; i--) {
            View c = cover.getChildAt(i);
            if ("cc".equals(c.getTag())) cover.removeViewAt(i);
        }
        List<String> urls = new ArrayList<>();
        if (items != null) {
            for (PlayListItem it : items) {
                if (it != null && it.poster != null && !it.poster.isEmpty()) {
                    String u = makePosterUrl(it.poster);
                    if (u != null) urls.add(u);
                    if (urls.size() >= 2) break;
                }
            }
        }
        if (urls.isEmpty()) {
            TextView ph = new TextView(this);
            ph.setTag("cc");
            ph.setText("暂无封面");
            ph.setTextSize(11);
            ph.setTextColor(0xFF4D4D4D);
            ph.setGravity(Gravity.CENTER);
            cover.addView(ph, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            return;
        }

        LinearLayout strip = new LinearLayout(this);
        strip.setTag("cc");
        strip.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < urls.size(); i++) {
            RoundedImageView iv = new RoundedImageView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i == 0 && urls.size() > 1) lp.rightMargin = dpToPx(2);
            iv.setLayoutParams(lp);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setCornerRadius(6);
            iv.setBackgroundColor(getResources().getColor(R.color.hero_bg));
            iv.setTag(urls.get(i));
            strip.addView(iv);
        }
        cover.addView(strip, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // 拼贴是异步补进来的，这里顺手登记给卡片，聚焦时也能跟着推近
        if (cover.getParent() instanceof RingFrameLayout) {
            RingFrameLayout ring = (RingFrameLayout) cover.getParent();
            for (int i = 0; i < strip.getChildCount(); i++) {
                View c = strip.getChildAt(i);
                if (c instanceof RoundedImageView) ring.zoomTarget((RoundedImageView) c);
            }
        }
        final FrameLayout cov = cover;
        new Handler(Looper.getMainLooper()).post(() -> loadImagesLazily(cov, 0));
    }

    /** 缓存里没有该库的条目时，补拉 6 条只为取封面 */
    private void fetchLibCoverOnce(final MediaDbItem lib) {
        if (lib == null || lib.guid == null) return;
        if (!libCoverLoading.add(lib.guid)) return;
        ItemListRequest req = isLiveLibrary(lib.guid)
                ? ItemListRequest.browseLiveChannels()
                : new ItemListRequest(lib.guid,
                        Arrays.asList("Movie", "TV", "Directory", "Video"),
                        true, "create_time", "DESC", 6);
        apiManager.getApi().getItemList(req).enqueue(new Callback<ApiResponse<ItemListResponse>>() {
            @Override
            public void onResponse(Call<ApiResponse<ItemListResponse>> call,
                                   Response<ApiResponse<ItemListResponse>> response) {
                libCoverLoading.remove(lib.guid);
                if (response.isSuccessful() && response.body() != null
                        && response.body().code == 0 && response.body().data != null
                        && response.body().data.list != null
                        && !response.body().data.list.isEmpty()) {
                    previewCache.put(lib.guid, response.body().data.list);
                    drawLibCovers(lib.guid);
                }
            }
            @Override
            public void onFailure(Call<ApiResponse<ItemListResponse>> call, Throwable t) {
                libCoverLoading.remove(lib.guid);
            }
        });
    }

    // ==================== 主视觉（Hero Banner） ====================

    private static final String HERO_SLOT_TAG = "hero_slot";
    private static final long HERO_INTERVAL_MS = 11000L;
    private String heroSignature;

    /** 往槽位里填轮播；内容没变就不重建，避免重复下载图片 */
    private void refreshHero() {
        try {
            View slot = findChildByTag(moviesContainer, HERO_SLOT_TAG);
            if (!(slot instanceof FrameLayout)) return;
            List<PlayListItem> cands = heroCandidates(6);
            if (cands.isEmpty()) return;
            StringBuilder sig = new StringBuilder();
            for (PlayListItem it : cands) sig.append(it.guid).append('|');
            if (sig.toString().equals(heroSignature)) return;
            FrameLayout heroSlot = (FrameLayout) slot;
            heroSlot.removeAllViews();
            View carousel = buildHeroCarousel(cands);
            heroSlot.addView(carousel);
            // 主视觉图片一次并行预加载：逐张 35ms 排队会让翻页时先空一块
            preloadHeroImages((ViewGroup) carousel);
            heroSignature = sig.toString();
            AppLog.d("Hero", "主视觉轮播已更新，共 " + cands.size() + " 张");
        } catch (Throwable t) {
            AppLog.e("Hero", "主视觉构建失败", t);
        }
    }

    private View findChildByTag(ViewGroup parent, String tag) {
        if (parent == null || tag == null) return null;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View v = parent.getChildAt(i);
            if (tag.equals(v.getTag())) return v;
        }
        return null;
    }

    /** 轮播候选：继续观看优先，再用各媒体库第一部补齐，按 guid 去重 */
    private List<PlayListItem> heroCandidates(int max) {
        List<PlayListItem> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (PlayListItem it : lastContinueItems) {
            if (it == null || it.poster == null || it.poster.isEmpty()) continue;
            if (it.guid != null && seen.add(it.guid)) out.add(it);
            if (out.size() >= max) return out;
        }
        for (MediaDbItem lib : mediaLibraries) {
            List<PlayListItem> c = previewCache.get(lib.guid);
            if (c == null || c.isEmpty()) continue;
            for (PlayListItem it : c) {
                if (it == null || it.poster == null || it.poster.isEmpty()) continue;
                if (it.guid != null && seen.add(it.guid)) { out.add(it); break; }
            }
            if (out.size() >= max) return out;
        }
        return out;
    }

    /** 主视觉里的图片一次性并行下载，不等懒加载队列 */
    private void preloadHeroImages(ViewGroup root) {
        List<ImageView> targets = new ArrayList<>();
        collectImageViews(root, targets);
        for (ImageView iv : targets) {
            Object tag = iv.getTag();
            if (tag instanceof String && ((String) tag).startsWith("http")) {
                SimpleImageLoader.load((String) tag, iv, apiManager.getClient());
            }
        }
    }

    private String heroEyebrow(PlayListItem item) {
        if (item.ts > 0 && item.duration > 0) return "继续观看";
        if ("TV".equals(item.type)) return "剧集";
        if ("Movie".equals(item.type)) return "电影";
        if (item.ancestorName != null && !item.ancestorName.isEmpty()) return item.ancestorName;
        return "推荐";
    }

    /** 评分统一保留一位小数：6.333253261743451 → 6.3（接口给的是一长串 double） */
    private String formatVote(String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        if (t.isEmpty()) return "";
        try {
            double v = Double.parseDouble(t);
            if (v <= 0) return "";
            return String.format(java.util.Locale.US, "%.1f", v);
        } catch (NumberFormatException e) {
            return "";
        }
    }

    private String heroMeta(PlayListItem item) {
        StringBuilder sb = new StringBuilder();
        String mv = formatVote(item.voteAverage);
        if (!mv.isEmpty()) sb.append("★ ").append(mv);
        if ("TV".equals(item.type)) sb.append(sb.length() > 0 ? "   ·   剧集" : "剧集");
        else if ("Movie".equals(item.type)) sb.append(sb.length() > 0 ? "   ·   电影" : "电影");
        if (item.seasonNumber > 0) sb.append("   ·   S").append(item.seasonNumber);
        if (item.episodeNumber > 0) sb.append("   ·   第").append(item.episodeNumber).append("集");
        if (item.ts > 0 && item.duration > 0) {
            int pct = (int) Math.min(99, item.ts * 100 / item.duration);
            sb.append("   ·   已看 ").append(pct).append("%");
        }
        return sb.toString();
    }

    /** 可横向滑动的大海报轮播：每页 = 2:3 原始海报 + 右侧信息，海报不拉伸所以是清晰的 */
    /** 给控件焦点，但把外层滚动位置按回去，避免页面跟着上下跳 */
    // ============ 全局焦点居中：焦点落在哪个卡片，就平滑滚到屏幕垂直中央 ============
    // 滚动完全由这里驱动：FocusScrollView 已关掉系统自带的焦点自动滚动，
    // 避免两套滚动抢同一个 scrollY 造成顿挫。
    private static final int SCROLL_MIN_MS = 130;
    private static final int SCROLL_MAX_MS = 290;

    private android.animation.ValueAnimator focusScrollAnim;
    private View pendingFocusView;

    /** 只处理最后一次焦点变化：连按时中间态直接丢弃，避免动画被反复打断 */
    private final Runnable focusCenterTask = new Runnable() {
        @Override
        public void run() {
            final View v = pendingFocusView;
            pendingFocusView = null;
            if (v != null) centerFocusedView(v);
        }
    };

    private void setupFocusCenter() {
        final View decor = getWindow().getDecorView();
        decor.getViewTreeObserver().addOnGlobalFocusChangeListener((oldFocus, newFocus) -> {
            if (newFocus == null) return;
            pendingFocusView = newFocus;
            decor.removeCallbacks(focusCenterTask);
            // 布局在焦点事件里还没结算完，排到下一帧再量位置
            decor.postOnAnimation(focusCenterTask);
        });
    }

    /** 判断 v 是否在首页滚动容器里（顶部工具按钮/底部 Tab/其它面板不参与居中） */
    private boolean isInHomeScroll(View v) {
        if (homeScroll == null || v == null) return false;
        android.view.ViewParent p = v.getParent();
        while (p != null) {
            if (p == homeScroll) return true;
            p = p.getParent();
        }
        return false;
    }

    private void centerFocusedView(final View v) {
        if (!isInHomeScroll(v)) return;
        if (!v.isAttachedToWindow()) return;

        final int vh = v.getHeight();
        final int viewport = homeScroll.getHeight();
        if (vh <= 0 || viewport <= 0) return;

        int[] loc = new int[2];
        v.getLocationInWindow(loc);
        int[] sLoc = new int[2];
        homeScroll.getLocationInWindow(sLoc);
        int vTopInContent = loc[1] - sLoc[1] + homeScroll.getScrollY();

        int target = vTopInContent - (viewport - vh) / 2;

        View child = homeScroll.getChildAt(0);
        int max = child != null ? Math.max(0, child.getHeight() - viewport) : 0;
        if (target < 0) target = 0;
        if (target > max) target = max;

        final int from = homeScroll.getScrollY();
        final int delta = target - from;
        if (Math.abs(delta) < 2) return;

        // 时长跟距离走：挪一两格够快才跟手，跨半屏才用满时长，避免"慢慢追"的黏滞感
        float ratio = Math.min(1f, Math.abs(delta) / (float) Math.max(1, viewport));
        int dur = (int) (SCROLL_MIN_MS + ratio * (SCROLL_MAX_MS - SCROLL_MIN_MS));

        if (focusScrollAnim != null) {
            focusScrollAnim.cancel();
            focusScrollAnim = null;
        }
        focusScrollAnim = android.animation.ValueAnimator.ofInt(from, target);
        focusScrollAnim.setDuration(dur);
        // 缓出：起手跟得快，收尾软着落，视觉上是"滑"而不是"挪"
        focusScrollAnim.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
        focusScrollAnim.addUpdateListener(a ->
                homeScroll.scrollTo(homeScroll.getScrollX(), (Integer) a.getAnimatedValue()));
        focusScrollAnim.start();
    }

    /** 只负责把焦点给过去；滚动统一由全局焦点监听处理，避免同一帧重复起动画 */
    private void focusKeepScroll(final View target) {
        if (target == null) return;
        target.requestFocus();
    }


    private View buildHeroCarousel(final List<PlayListItem> items) {
        final int pageW = getResources().getDisplayMetrics().widthPixels;
        int hPix = getResources().getDisplayMetrics().heightPixels;

        final int perPage = isLandscape() ? 2 : 1;
        final int gap = dpToPx(16);
        // 固定两格：左右留白 + 中间间隙都算进去，绝不露出第三张
        final int side = sidePad();
        int usable = pageW - side * 2 - gap - dpToPx(8);
        final int slideW = perPage == 2 ? usable / 2 : Math.max(dpToPx(240), usable);

        int infoMinW = dpToPx(perPage == 2 ? 200 : 210);
        int infoGap = dpToPx(perPage == 2 ? 20 : 18);
        int wanted = (int) Math.min(slideW * 0.42f, dpToPx(320));
        int posterW = Math.min(wanted, slideW - infoGap - infoMinW);
        if (posterW < dpToPx(88)) posterW = dpToPx(88);
        int posterH = posterW * 3 / 2;
        int maxPosterH = (int) (hPix * (isLandscape() ? 0.55f : 0.40f));
        if (posterH > maxPosterH) {
            posterH = maxPosterH;
            posterW = posterH * 2 / 3;
        }
        final int heroH = posterH + dpToPx(20);
        final int fpw = posterW;
        final int fph = posterH;

        final FrameLayout wrap = new FrameLayout(this);
        wrap.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, heroH + dpToPx(10)));
        wrap.setClipChildren(true);
        wrap.setClipToPadding(true);

        final LinearLayout cells = new LinearLayout(this);
        cells.setOrientation(LinearLayout.HORIZONTAL);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, heroH);
        clp.leftMargin = side;
        clp.topMargin = dpToPx(5);
        cells.setLayoutParams(clp);
        wrap.addView(cells);

        final List<View> dots = new ArrayList<>();
        if (items.size() > perPage) {
            LinearLayout dotRow = new LinearLayout(this);
            dotRow.setOrientation(LinearLayout.HORIZONTAL);
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.RIGHT);
            dlp.rightMargin = side;
            dlp.bottomMargin = dpToPx(16);
            int dotCount = items.size() - perPage + 1;
            for (int i = 0; i < dotCount; i++) {
                View dot = new View(this);
                LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(
                        dpToPx(6), dpToPx(6));
                dp.leftMargin = dpToPx(6);
                dot.setLayoutParams(dp);
                dot.setBackgroundResource(R.drawable.bg_hero_dot);
                dot.setAlpha(i == 0 ? 1f : 0.3f);
                dotRow.addView(dot);
                dots.add(dot);
            }
            wrap.addView(dotRow, dlp);
        }

        final int[] start = {0};
        final View[][] plays = new View[1][2];

        final Runnable[] renderRef = new Runnable[1];
        renderRef[0] = new Runnable() {
            @Override
            public void run() {
                cells.removeAllViews();
                for (int i = 0; i < perPage && start[0] + i < items.size(); i++) {
                    final int idx = start[0] + i;
                    final View[] holder = new View[1];
                    android.view.View.OnFocusChangeListener onFocus = (v, f) -> {
                        if (holder[0] != null) {
                            holder[0].animate()
                                    .scaleX(f ? 1.025f : 1f)
                                    .scaleY(f ? 1.025f : 1f)
                                    .setDuration(160).start();
                            holder[0].setElevation(f ? dpToPx(2) : 0);
                        }
                        for (int k = 0; k < dots.size(); k++) {
                            dots.get(k).setAlpha(k == start[0] ? 1f : 0.3f);
                        }
                    };
                    View slide = buildHeroSlide(items.get(idx), slideW, heroH,
                            fpw, fph, perPage == 2, onFocus);
                    holder[0] = slide;
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(slideW, heroH);
                    if (i > 0) lp.leftMargin = gap;
                    cells.addView(slide, lp);
                    // 平移后会重建格子：新卡片必须重新触发海报加载，否则是空灰块
                    preloadHeroImages((ViewGroup) slide);

                    View play = slide.findViewWithTag("hero_play");
                    plays[0][i] = play;
                    if (play != null) {
                        if (play.getId() <= 0) play.setId(View.generateViewId());
                        final int slot = i;
                        play.setOnKeyListener((v, keyCode, event) -> {
                            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                            int move = 0;
                            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && slot == perPage - 1) move = 1;
                            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && slot == 0) move = -1;
                            if (move == 0) return false;
                            final int next = start[0] + move;
                            if (next < 0 || next + perPage > items.size()) return true;
                            final int dir = move;
                            final float dist = (slideW + gap) * (dir > 0 ? -1f : 1f);
                            cells.animate().translationX(dist).alpha(0.25f).setDuration(180)
                                    .withEndAction(() -> {
                                        start[0] = next;
                                        renderRef[0].run();
                                        cells.setTranslationX(-dist);
                                        cells.setAlpha(0.25f);
                                        cells.animate().translationX(0).alpha(1f)
                                                .setDuration(220)
                                                .withEndAction(() -> {
                                                    View target = dir > 0
                                                            ? plays[0][perPage - 1] : plays[0][0];
                                                    if (target != null) focusKeepScroll(target);
                                                }).start();
                                    }).start();
                            return true;
                        });
                    }
                }
                if (plays[0][0] != null) {
                    plays[0][0].setNextFocusRightId(plays[0][1] != null
                            ? plays[0][1].getId() : plays[0][0].getId());
                    // 左边界：按左键留在原地，不让焦点跑到顶部搜索
                    plays[0][0].setNextFocusLeftId(plays[0][0].getId());
                }
                if (plays[0][perPage - 1] != null) {
                    plays[0][perPage - 1].setNextFocusLeftId(perPage == 2 && plays[0][0] != null
                            ? plays[0][0].getId() : plays[0][perPage - 1].getId());
                    // 右边界：按右键留在原地，不跑到页码/底部 tab
                    plays[0][perPage - 1].setNextFocusRightId(plays[0][perPage - 1].getId());
                }
                // 主视觉的条目也进背景候选池；池子空了就立刻起一轮
                for (PlayListItem it : items) addToBackdropPool(it);
                if (lastBackdropItem == null) restartBackdropRotation();
            }
        };
        renderRef[0].run();

        return wrap;
    }

    /** 归一化名称，用于把「集」匹配到「剧」 */
    private String plainName(String raw) {
        if (raw == null) return null;
        String v = raw.replaceAll("[\\s·:：\\-—()（）]", "")
                .toLowerCase(java.util.Locale.ROOT);
        return v.isEmpty() ? null : v;
    }

    /**
     * 观看记录里的条目常常是「某一集」，poster 就是那一集的截图。
     * 这里按 parentGuid / tvTitle / parentTitle 去媒体库预览里找整部剧，用它的正式海报。
     */
    private PlayListItem heroSource(PlayListItem item) {
        if (item == null) return null;
        String parentGuid = item.parentGuid;
        String tv = plainName(item.tvTitle);
        String pt = plainName(item.parentTitle);
        String title = plainName(item.title);

        for (List<PlayListItem> c : previewCache.values()) {
            if (c == null) continue;
            for (PlayListItem p : c) {
                if (p == null || p.poster == null || p.poster.isEmpty()) continue;
                String pn = plainName(p.title);
                if (parentGuid != null && parentGuid.equals(p.guid)) return p;
                if (tv != null && tv.equals(pn)) return p;
                if (pt != null && pt.equals(pn)) return p;
                if (item.guid != null && item.guid.equals(p.guid)) return p;
                if (title != null && title.equals(pn)) return p;
            }
        }
        return item;
    }

    private String heroPosterPath(PlayListItem item) {
        PlayListItem src = heroSource(item);
        return src != null ? src.poster : null;
    }

    private String heroOverview(PlayListItem item) {
        PlayListItem src = heroSource(item);
        if (src != null && src.overview != null && !src.overview.trim().isEmpty()) {
            return src.overview.trim();
        }
        if (item != null && item.overview != null && !item.overview.trim().isEmpty()) {
            return item.overview.trim();
        }
        return null;
    }

    private View buildHeroSlide(final PlayListItem item, int slideW, int heroH,
                                int posterW, int posterH, final boolean compact,
                                final android.view.View.OnFocusChangeListener focusExtra) {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.HORIZONTAL);
        page.setGravity(Gravity.CENTER_VERTICAL);
        page.setPadding(compact ? 0 : sidePad(), dpToPx(10), compact ? 0 : sidePad(), dpToPx(10));

        RoundedImageView poster = new RoundedImageView(this);
        poster.setLayoutParams(new LinearLayout.LayoutParams(posterW, posterH));
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setCornerRadius(8);
        poster.setBackgroundColor(getResources().getColor(R.color.hero_bg));
        String url = makePosterUrl(heroPosterPath(item), isLandscape() ? 1280 : 720);
        if (url != null) poster.setTag(url);
        page.addView(poster);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.leftMargin = dpToPx(compact ? 18 : (isLandscape() ? 34 : 18));
        info.setLayoutParams(ilp);
        page.addView(info);

        TextView eyebrow = new TextView(this);
        eyebrow.setText(heroEyebrow(item));
        eyebrow.setTextColor(getResources().getColor(R.color.colorAccent));
        eyebrow.setTextSize(compact ? 12 : (isLandscape() ? 13 : 11));
        eyebrow.setTypeface(Typeface.DEFAULT_BOLD);
        info.addView(eyebrow);

        TextView title = new TextView(this);
        title.setText(item.title != null ? item.title : "");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(compact ? 22 : (isLandscape() ? 30 : 20));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dpToPx(6);
        info.addView(title, tlp);

        TextView meta = new TextView(this);
        meta.setText(heroMeta(item));
        meta.setTextColor(0xFF9AA3B6);
        meta.setTextSize(compact ? 12 : (isLandscape() ? 14 : 12));
        meta.setPadding(0, dpToPx(6), 0, 0);
        info.addView(meta);

        // 标题下显示简介：先用缓存里的，再用 play/info 补一次
        final TextView ov = new TextView(this);
        ov.setTextSize(compact ? 12 : 13);
        ov.setTextColor(0xFF9AA3B6);
        ov.setMaxLines(compact ? 2 : 3);
        ov.setEllipsize(TextUtils.TruncateAt.END);
        ov.setLineSpacing(dpToPx(3), 1.1f);
        LinearLayout.LayoutParams ovLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ovLp.topMargin = dpToPx(8);
        info.addView(ov, ovLp);
        String cachedOv = heroOverview(item);
        if (cachedOv != null && !cachedOv.isEmpty()) ov.setText(cachedOv);
        if ((cachedOv == null || cachedOv.isEmpty()) && item.guid != null) {
            java.util.Map<String, String> ovBody = new java.util.HashMap<>();
            ovBody.put("item_guid", item.guid);
            apiManager.getApi().getPlayInfo(ovBody).enqueue(new Callback<ApiResponse<PlayInfoResponse>>() {
                @Override
                public void onResponse(Call<ApiResponse<PlayInfoResponse>> call,
                                       Response<ApiResponse<PlayInfoResponse>> response) {
                    if (!response.isSuccessful() || response.body() == null
                            || response.body().data == null || response.body().data.item == null) return;
                    String text = response.body().data.item.overview;
                    if (text != null && !text.trim().isEmpty()) ov.setText(text.trim());
                }
                @Override
                public void onFailure(Call<ApiResponse<PlayInfoResponse>> call, Throwable t) {
                }
            });
        }

        final boolean isDir = "Directory".equalsIgnoreCase(item.type) || "Folder".equalsIgnoreCase(item.type)
                || (item.guid != null && item.guid.contains("folder"));

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dpToPx(compact ? 14 : 20);
        info.addView(btns, blp);

        int btnH = dpToPx(compact ? 42 : (isLandscape() ? 48 : 42));
        TextView play = new TextView(this);
        play.setText(isDir ? "▶   进入" : "▶   播放");
        play.setTextSize(compact ? 14 : (isLandscape() ? 16 : 14));
        play.setTypeface(Typeface.DEFAULT_BOLD);
        play.setTextColor(0xFF000000);
        play.setGravity(Gravity.CENTER);
        play.setBackgroundResource(R.drawable.btn_hero_primary);
        play.setSingleLine(true);
        int btnPad = dpToPx(compact ? 22 : (isLandscape() ? 34 : 18));
        play.setPadding(btnPad, 0, btnPad, 0);
        play.setFocusable(true);
        play.setClickable(true);
        play.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, btnH));
        play.setOnClickListener(v -> {
            if (isDir) {
                showDetail(item);
            } else {
                launchPlayer(item.guid, item.title, item.tvTitle != null ? item.tvTitle : "",
                        item.episodeNumber, item.poster, item.getCategoryLabel(),
                        item.ts, item.duration, item.parentGuid);
            }
        });
        play.setTag("hero_play");
        play.setOnFocusChangeListener((v, f) -> {
            v.animate().scaleX(f ? 1.04f : 1f).scaleY(f ? 1.04f : 1f)
                    .setDuration(f ? 150 : 180)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .start();
            if (focusExtra != null) focusExtra.onFocusChange(v, f);
        });
        btns.addView(play);
        // 观看记录只保留播放键，不再放「更多信息」

        return page;
    }

    /** 设置页新增一行：节目单 + 台标的数据源（默认 112114 公共 EPG） */
    private void addEpgSourceRow() {
        if (rlDanmuSetting == null) return;
        if (!(rlDanmuSetting.getParent() instanceof ViewGroup)) return;
        final ViewGroup parent = (ViewGroup) rlDanmuSetting.getParent();

        RelativeLayout row = new RelativeLayout(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(52));
        lp.topMargin = dpToPx(8);
        row.setLayoutParams(lp);
        row.setBackgroundResource(R.drawable.bg_row_focus);
        row.setFocusable(true);
        row.setPadding(dpToPx(12), 0, dpToPx(12), 0);

        TextView label = new TextView(this);
        RelativeLayout.LayoutParams lLp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lLp.addRule(RelativeLayout.CENTER_VERTICAL);
        label.setLayoutParams(lLp);
        label.setText("节目单数据源");
        label.setTextColor(getResources().getColor(R.color.text_primary));
        label.setTextSize(13);
        row.addView(label);

        final TextView value = new TextView(this);
        tvEpgValue = value;
        RelativeLayout.LayoutParams vLp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vLp.addRule(RelativeLayout.CENTER_VERTICAL);
        vLp.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
        value.setLayoutParams(vLp);
        value.setMaxWidth(dpToPx(170));
        value.setSingleLine(true);
        value.setEllipsize(TextUtils.TruncateAt.END);
        value.setTextColor(getResources().getColor(R.color.colorAccent));
        value.setTextSize(12);
        value.setText(shortHost(EpgService.baseUrl(this)));
        row.addView(value);

        row.setOnClickListener(v -> {
            android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this);
            b.setTitle("节目单 / 台标数据源");
            final android.widget.EditText input = new android.widget.EditText(this);
            input.setText(EpgService.baseUrl(this));
            input.setSelection(input.getText().length());
            b.setView(input);
            b.setPositiveButton("保存", (dialog, which) -> {
                String val = input.getText().toString().trim();
                if (!val.isEmpty()) {
                    if (!val.startsWith("http")) val = "http://" + val;
                    EpgService.setBaseUrl(this, val);
                    value.setText(shortHost(EpgService.baseUrl(this)));
                    Toast.makeText(this, "已保存，重新进入直播页生效", Toast.LENGTH_SHORT).show();
                }
            });
            b.setNeutralButton("恢复默认", (dialog, which) -> {
                EpgService.setBaseUrl(this, null);
                value.setText(shortHost(EpgService.baseUrl(this)));
                Toast.makeText(this, "已恢复默认", Toast.LENGTH_SHORT).show();
            });
            b.setNegativeButton("取消", null);
            b.show();
        });
        parent.addView(row);
    }

    private String shortHost(String url) {
        String s = url.replaceAll("^https?://", "");
        s = s.replaceAll("/.*$", "");
        return s;
    }

    // ==================== 查看全部 ====================


    private void browseItems(String ancestorGuid, String title) {
        if (isLiveLibrary(ancestorGuid)) {
            browseLiveChannels();
            return;
        }
        browseItemsInContainer(ancestorGuid, title, moviesContainer, tvMoviesLoading);
    }

    private void browseItemsInContainer(String ancestorGuid, String title,
                                        LinearLayout container, TextView loadingView) {
        Log.d("Overview", "browseItems: guid=" + ancestorGuid + " title=" + title);
        if (isLiveLibrary(ancestorGuid)) {
            browseLiveChannels();
            return;
        }
        savedDetailItem = null; savedDetailInfo = null;
        showingEpisodes = false;
        savedBrowseGuid = ancestorGuid; savedBrowseTitle = title;
        browseFromLibrary = false;
        if (container == moviesContainer) {
            showingOverview = false;
            showTopBar(false);
        }

        // 存储当前浏览上下文，排序变化时用于重新加载
        currentBrowseGuid = ancestorGuid;
        currentBrowseTitle = title;
        currentBrowseContainer = container;
        currentBrowseLoading = loadingView;

        currentPageRefresh = null;
        if (container == moviesContainer) detachOverview(); else container.removeAllViews();
        if (loadingView != null) loadingView.setVisibility(View.VISIBLE);

        String sortColumn = libSortColumnIndex == 0 ? "create_time" : "release_date";
        String sortType = libSortOrderIndex == 0 ? "ASC" : "DESC";
        ItemListRequest request = new ItemListRequest(ancestorGuid,
                Arrays.asList("Movie", "TV", "Directory", "Video"),
                true, sortColumn, sortType, 10000);
        apiManager.getApi().getItemList(request)
                .enqueue(new Callback<ApiResponse<ItemListResponse>>() {
            @Override
            public void onResponse(Call<ApiResponse<ItemListResponse>> call,
                                   Response<ApiResponse<ItemListResponse>> response) {
                if (loadingView != null) loadingView.setVisibility(View.GONE);
                Log.d("Overview", "browseItems response code=" + response.code());

                if (response.isSuccessful() && response.body() != null && response.body().code == 0
                        && response.body().data != null && response.body().data.list != null
                        && !response.body().data.list.isEmpty()) {
                    List<PlayListItem> list = response.body().data.list;
                    savedBrowseList = list;
                    int total = response.body().data.total;
                    Log.d("Overview", "browseItems: got " + list.size() + " items, total=" + total);

                    // 整段渲染做兜底：即使某张卡片数据异常也只显示错误提示，不再闪退
                    try {
                        browseRenderCursor = 0;
                        browseRenderList = list;
                        renderBrowsePage(container, list, total, title);
                    } catch (Throwable t) {
                        AppLog.e("Browse", "列表渲染失败 items=" + list.size(), t);
                        showBrowseError(container, t);
                    }
                } else {
                    TextView e = new TextView(HomeActivity.this);
                    e.setLayoutParams(new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, 120));
                    e.setGravity(Gravity.CENTER);
                    e.setText("暂无内容");
                    e.setTextColor(getResources().getColor(R.color.text_hint));
                    e.setTextSize(14);
                    container.addView(e);
                }
            }
            @Override
            public void onFailure(Call<ApiResponse<ItemListResponse>> call, Throwable t) {
                if (loadingView != null) loadingView.setVisibility(View.GONE);
                AppLog.e("Browse", "列表请求失败 title=" + title, t);
                showBrowseError(container, t);
            }
        });
    }

    /** 浏览页的一列数：布局按钮在 4 / 6 / 8 之间循环 */
    private int browseCols = 6;

    /** 浏览页整体渲染：官方式头部（媒体库｜库名 共N项 + 右侧排序/布局）*/
    private void renderBrowsePage(final LinearLayout container, final List<PlayListItem> list,
                                  final int total, final String title) {
        container.removeAllViews();
        container.addView(makeBrowseHeader(title, total, container));
        browseRenderCursor = 0;
        browseRenderList = list;
        appendBrowseRows(container, list, total);
    }

    private View makeBrowseHeader(final String title, final int total, final LinearLayout container) {
        LinearLayout bar = new LinearLayout(this);
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(sidePad(), dpToPx(isLandscape() ? 22 : 14), sidePad(), dpToPx(10));

        View back = makeBackChip(this::restoreOverview);
        LinearLayout.LayoutParams bcLp = new LinearLayout.LayoutParams(dpToPx(40), dpToPx(40));
        bcLp.rightMargin = dpToPx(14);
        bar.addView(back, bcLp);

        TextView crumb = new TextView(this);
        crumb.setText("媒体库｜");
        crumb.setTextColor(0xFF8A93A6);
        crumb.setTextSize(isLandscape() ? 15 : 13);
        bar.addView(crumb);

        TextView name = new TextView(this);
        name.setText(title == null ? "" : title);
        name.setTextColor(0xFFFFFFFF);
        name.setTextSize(isLandscape() ? 20 : 17);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(name);

        TextView cnt = new TextView(this);
        cnt.setText("  共 " + total + " 项");
        cnt.setTextColor(0xFF8A93A6);
        cnt.setTextSize(isLandscape() ? 14 : 12);
        bar.addView(cnt);

        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1));
        bar.addView(gap);

        // 排序
        final TextView sort = chip("⇅ " + (libSortColumnIndex == 0 ? "按添加日期" : "按发行日期"));
        sort.setOnClickListener(v -> {
            final String[] labels = {"添加日期 降序", "添加日期 升序", "发行日期 降序", "发行日期 升序"};
            int cur = libSortColumnIndex * 2 + libSortOrderIndex;
            new android.app.AlertDialog.Builder(this)
                    .setTitle("排序")
                    .setSingleChoiceItems(labels, cur, (d, which) -> {
                        libSortColumnIndex = which / 2;
                        libSortOrderIndex = which % 2;
                        sort.setText("⇅ " + (libSortColumnIndex == 0 ? "按添加日期" : "按发行日期"));
                        d.dismiss();
                        reFetchLibraryItems();
                    })
                    .setNegativeButton("取消", null)
                    .show();
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(isLandscape() ? 36 : 32));
        slp.leftMargin = dpToPx(10);
        sort.setLayoutParams(slp);
        bar.addView(sort);

        // 布局：4 / 6 / 8 列循环
        final TextView layout = chip("▦ " + browseCols + " 列");
        layout.setOnClickListener(v -> {
            browseCols = browseCols == 4 ? 6 : (browseCols == 6 ? 8 : 4);
            layout.setText("▦ " + browseCols + " 列");
            if (browseRenderList != null) {
                renderBrowsePage(container, browseRenderList, browseRenderList.size(), title);
            }
        });
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(isLandscape() ? 36 : 32));
        llp.leftMargin = dpToPx(10);
        layout.setLayoutParams(llp);
        bar.addView(layout);
        return bar;
    }

    /** 顶栏/头部的小胶囊按钮 */
    private TextView chip(String text) {
        return chip(text, 0xFFD6D9DF);
    }

    /**
     * 小胶囊按钮。restingColor 是不聚焦时的字色（选中态传品牌蓝），
     * 聚焦时底色变品牌蓝、字变白，避免白底白字。
     */
    private TextView chip(String text, int restingColor) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(isLandscape() ? 14 : 12);
        t.setTag(restingColor);
        t.setTextColor(restingColor);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(dpToPx(14), 0, dpToPx(14), 0);
        t.setMinWidth(dpToPx(60));
        t.setBackgroundResource(R.drawable.bg_action_chip);
        t.setFocusable(true);
        t.setClickable(true);
        t.setOnFocusChangeListener((v, f) -> {
            Object tag = v.getTag();
            int rest = tag instanceof Integer ? (Integer) tag : 0xFFD6D9DF;
            ((TextView) v).setTextColor(f ? 0xFFFFFFFF : rest);
            v.animate().scaleX(f ? 1.04f : 1f).scaleY(f ? 1.04f : 1f).setDuration(120).start();
        });
        return t;
    }

    /** 改胶囊「选中」字色（标签存在 tag 里，失焦后也能恢复正确颜色） */
    private void setChipRestColor(TextView c, int color) {
        c.setTag(color);
        if (!c.isFocused()) c.setTextColor(color);
    }

    // 列表分段渲染游标：一次只铺 BROWSE_PAGE 项，避免整库几千条一次性建成视图
    private static final int BROWSE_PAGE = 60;
    private int browseRenderCursor = 0;
    private List<PlayListItem> browseRenderList;

    /**
     * 分段追加列表行。库很大时（电视剧动辄上千集）一次性创建全部卡片会瞬间吃满内存导致直接闪退，
     * 所以每屏先铺 60 项，剩余给「加载更多」按钮。
     */
    private void appendBrowseRows(LinearLayout container, List<PlayListItem> list, int total) {
        float density = getResources().getDisplayMetrics().density;
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int sidePad = dpToPx(12);
        int cols = Math.max(3, Math.min(8, browseCols));
        int gap = dpToPx(6);
        int cardW = (screenW - sidePad * 2 - gap * 2 * cols) / cols;
        if (cardW < dpToPx(72)) cardW = dpToPx(72);
        int posterH = cardW * 3 / 2;

        // 已铺出来的图片数量，用于「加载更多」时只接着加载新增的，不重复扫全量
        List<ImageView> already = new ArrayList<>();
        collectImageViews(container, already);
        final int imgOffset = already.size();

        int end = Math.min(list.size(), browseRenderCursor + BROWSE_PAGE);
        for (int idx = browseRenderCursor; idx < end; idx += cols) {
            LinearLayout row = new LinearLayout(this);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setClipChildren(false);
            int vPad = focusOverflowPad(posterH + dpToPx(46), 1.05f);
            row.setPadding(0, vPad, 0, vPad);
            int inRow = Math.min(cols, end - idx);
            for (int c = 0; c < cols && idx + c < end; c++) {
                View card = makeBrowseCard(list.get(idx + c), cardW, posterH, row);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
                lp.leftMargin = gap;
                lp.rightMargin = gap;
                card.setLayoutParams(lp);
                row.addView(card);
            }
            for (int e = inRow; e < cols; e++) {
                View spacer = new View(this);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, 1, 1);
                slp.leftMargin = gap;
                slp.rightMargin = gap;
                spacer.setLayoutParams(slp);
                row.addView(spacer);
            }
            container.addView(row);
            container.addView(makeSpacer(10));
        }
        browseRenderCursor = end;

        // 旧的分页按钮先摘掉，避免重复
        for (int i = container.getChildCount() - 1; i >= 0; i--) {
            View v = container.getChildAt(i);
            if ("browse_more".equals(v.getTag())) container.removeViewAt(i);
        }
        if (browseRenderCursor < list.size()) {
            final int remain = list.size() - browseRenderCursor;
            TextView more = new TextView(this);
            more.setTag("browse_more");
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(46));
            mlp.setMargins(dpToPx(16), dpToPx(4), dpToPx(16), dpToPx(18));
            more.setLayoutParams(mlp);
            more.setText("加载更多（还有 " + remain + " 项）");
            more.setTextSize(15);
            more.setGravity(Gravity.CENTER);
            more.setPadding(dpToPx(22), 0, dpToPx(22), 0);
            more.setTextColor(getResources().getColor(R.color.text_primary));
            more.setBackgroundResource(R.drawable.bg_action_chip);
            more.setFocusable(true);
            more.setClickable(true);
            more.setOnClickListener(v -> {
                v.setEnabled(false);
                try {
                    appendBrowseRows(container, list, total);
                } catch (Throwable t) {
                    AppLog.e("Browse", "加载更多失败", t);
                    showBrowseError(container, t);
                }
            });
            container.addView(more);
        }
        final LinearLayout cRef = container;
        new Handler(Looper.getMainLooper()).post(() -> loadImagesLazily(cRef, imgOffset));
    }

    /** 渲染异常时把原因直接显示出来（也写进日志），方便一步定位，不再静默闪退 */
    private void showBrowseError(LinearLayout container, Throwable t) {
        try {
            container.removeAllViews();
            TextView e = new TextView(this);
            e.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            e.setPadding(dpToPx(18), dpToPx(20), dpToPx(18), dpToPx(20));
            e.setText("列表加载出错：\n" + t + "\n\n（详情已写入日志，可在 设置 → 导出日志 里取）");
            e.setTextSize(13);
            e.setTextColor(0xFFFF8A80);
            container.addView(e);
        } catch (Throwable ignored) {
        }
    }

    /** 从缓存数据重绘浏览网格（横竖屏切换时调用） */

    private void renderBrowseGrid(List<PlayListItem> list, String title) {
        renderGridInContainer(list, title, moviesContainer);
    }

    /** 在指定容器中绘制缓存网格 */

    private void renderGridInContainer(List<PlayListItem> list, String title, LinearLayout container) {
        container.removeAllViews();
        int total = list.size();

        TextView h = new TextView(this);
        h.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        h.setPadding(dpToPx(18), dpToPx(14), dpToPx(18), dpToPx(6));
        h.setText(title + "  ·  " + total + " 项");
        h.setTextColor(getResources().getColor(R.color.text_primary));
        h.setTextSize(18);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        container.addView(h);

        float density = getResources().getDisplayMetrics().density;
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int gap = dpToPx(12);
        int cols = Math.max(3, Math.min(8, (int) (screenW / (150 * density))));
        int cardW = (screenW - dpToPx(36) - gap * (cols - 1)) / cols;
        int posterH = cardW * 3 / 2;

        for (int idx = 0; idx < list.size(); idx += cols) {
            LinearLayout row = new LinearLayout(this);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setClipChildren(false);
            int vPad = focusOverflowPad(posterH + dpToPx(46), 1.05f);
            row.setPadding(dpToPx(4), vPad, dpToPx(4), vPad);
            int inRow = Math.min(cols, list.size() - idx);
            for (int c = 0; c < cols && idx + c < list.size(); c++) {
                PlayListItem pli = list.get(idx + c);
                View card = makeItemCard(pli, cardW, posterH, row);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cardW, posterH);
                lp.rightMargin = gap;
                card.setLayoutParams(lp);
                row.addView(card);
            }
            for (int e = inRow; e < cols; e++) {
                View spacer = new View(this);
                spacer.setLayoutParams(new LinearLayout.LayoutParams(
                        0, posterH, 1));
                row.addView(spacer);
            }
            container.addView(row);
            container.addView(makeSpacer(6));
        }
        new Handler(Looper.getMainLooper()).post(() -> loadImagesLazily(container, 0));
    }

    // ==================== 媒体库排序筛选 ====================

    /** 使用当前排序重新加载媒体库内容 */
    private void reFetchLibraryItems() {
        if (currentBrowseGuid == null || currentBrowseContainer == null) return;
        browseItemsInContainer(currentBrowseGuid, currentBrowseTitle,
                currentBrowseContainer, currentBrowseLoading);
    }

    /** 构建排序筛选栏 */
    private LinearLayout makeLibSortFilterBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundResource(R.drawable.bg_input);
        bar.setPadding(16, 18, 16, 18);

        // 排序方式标签
        TextView sortLabel = new TextView(this);
        sortLabel.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sortLabel.setGravity(Gravity.CENTER_VERTICAL);
        sortLabel.setText("排序方式: ");
        sortLabel.setTextColor(getResources().getColor(R.color.text_secondary));
        sortLabel.setTextSize(13);
        bar.addView(sortLabel);

        // 排序列选择按钮
        Button sortColumnBtn = new Button(this);
        sortColumnBtn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, 78));
        sortColumnBtn.setBackgroundResource(R.drawable.bg_btn_primary);
        String[] colLabels = {"添加日期", "发行日期"};
        sortColumnBtn.setText(colLabels[libSortColumnIndex] + " ▾");
        sortColumnBtn.setTextColor(getResources().getColor(R.color.text_primary));
        sortColumnBtn.setTextSize(12);
        sortColumnBtn.setFocusable(true);
        sortColumnBtn.setPadding(14, 0, 14, 0);
        sortColumnBtn.setOnFocusChangeListener((v, hasFocus) -> {
            v.animate().scaleX(hasFocus ? 1.06f : 1.0f).scaleY(hasFocus ? 1.06f : 1.0f)
                    .setDuration(hasFocus ? 150 : 180)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .start();
        });
        final Button colBtnRef = sortColumnBtn;
        sortColumnBtn.setOnClickListener(v ->
                new android.app.AlertDialog.Builder(this)
                        .setTitle("排序方式")
                        .setSingleChoiceItems(colLabels, libSortColumnIndex,
                                (dialog, which) -> {
                                    libSortColumnIndex = which;
                                    colBtnRef.setText(colLabels[which] + " ▾");
                                    dialog.dismiss();
                                    reFetchLibraryItems();
                                })
                        .setNegativeButton("取消", null)
                        .show()
        );
        bar.addView(sortColumnBtn);

        // 弹性间隔
        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        bar.addView(spacer);

        // 顺序标签
        TextView orderLabel = new TextView(this);
        orderLabel.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        orderLabel.setGravity(Gravity.CENTER_VERTICAL);
        orderLabel.setText("顺序: ");
        orderLabel.setTextColor(getResources().getColor(R.color.text_secondary));
        orderLabel.setTextSize(13);
        bar.addView(orderLabel);

        // 排序顺序选择按钮
        Button sortOrderBtn = new Button(this);
        sortOrderBtn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, 78));
        sortOrderBtn.setBackgroundResource(R.drawable.bg_btn_primary);
        String[] orderLabels = {"升序", "降序"};
        sortOrderBtn.setText(orderLabels[libSortOrderIndex] + " ▾");
        sortOrderBtn.setTextColor(getResources().getColor(R.color.text_primary));
        sortOrderBtn.setTextSize(12);
        sortOrderBtn.setFocusable(true);
        sortOrderBtn.setPadding(14, 0, 14, 0);
        sortOrderBtn.setOnFocusChangeListener((v, hasFocus) -> {
            v.animate().scaleX(hasFocus ? 1.06f : 1.0f).scaleY(hasFocus ? 1.06f : 1.0f)
                    .setDuration(hasFocus ? 150 : 180)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .start();
        });
        final Button orderBtnRef = sortOrderBtn;
        sortOrderBtn.setOnClickListener(v ->
                new android.app.AlertDialog.Builder(this)
                        .setTitle("排序顺序")
                        .setSingleChoiceItems(orderLabels, libSortOrderIndex,
                                (dialog, which) -> {
                                    libSortOrderIndex = which;
                                    orderBtnRef.setText(orderLabels[which] + " ▾");
                                    dialog.dismiss();
                                    reFetchLibraryItems();
                                })
                        .setNegativeButton("取消", null)
                        .show()
        );
        bar.addView(sortOrderBtn);

        return bar;
    }

    /** 启动播放器 */
    private void launchPlayer(String guid, String title, String tvTitle, int epNum,
                              String poster, String cat, long ts, long dur) {
        launchPlayer(guid, title, tvTitle, epNum, poster, cat, ts, dur, null);
    }

    private void launchPlayer(String guid, String title, String tvTitle, int epNum,
                              String poster, String cat, long ts, long dur, String parentGuid) {
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.putExtra("guid", guid);
        intent.putExtra("title", title);
        intent.putExtra("tv_title", tvTitle);
        intent.putExtra("episode_number", epNum);
        intent.putExtra("poster", poster);
        intent.putExtra("category", cat);
        intent.putExtra("ts", ts);
        intent.putExtra("duration", dur);
        if (parentGuid != null) intent.putExtra("parent_guid", parentGuid);
        startActivity(intent);
    }


    // ==================== 详情页（getPlayInfo → 按类型展示） ====================


    private void showDetail(PlayListItem item) {
        savedBrowseList = null; savedBrowseGuid = null;
        showingOverview = false;
        showingEpisodes = false;
        detachOverview();
        tvMoviesLoading.setVisibility(View.VISIBLE);
        tvMoviesLoading.setText("加载中...");
        currentPageRefresh = () -> showDetail(item);

        Map<String, String> body = new HashMap<>();
        body.put("item_guid", item.guid);
        apiManager.getApi().getPlayInfo(body).enqueue(new Callback<ApiResponse<PlayInfoResponse>>() {
            @Override
            public void onResponse(Call<ApiResponse<PlayInfoResponse>> call,
                                   Response<ApiResponse<PlayInfoResponse>> response) {
                tvMoviesLoading.setVisibility(View.GONE);
                if (!response.isSuccessful() || response.body() == null || response.body().code != 0
                        || response.body().data == null) {
                    Toast.makeText(HomeActivity.this, "获取详情失败", Toast.LENGTH_SHORT).show();
                    return;
                }
                buildDetailPage(item, response.body().data);
            }
            @Override
            public void onFailure(Call<ApiResponse<PlayInfoResponse>> call, Throwable t) {
                tvMoviesLoading.setVisibility(View.GONE);
                Toast.makeText(HomeActivity.this, "网络错误: " + t.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }

    /** 构建详情页（自动适应横竖屏） */

    private void buildDetailPage(PlayListItem item, PlayInfoResponse info) {
        detachOverview();
        pendingHomeFocus = false;
        savedDetailItem = item; savedDetailInfo = info;

        final boolean land = isLandscape();

        String epTitle = info.item != null && info.item.title != null ? info.item.title : item.title;
        String series = info.item != null && info.item.tvTitle != null ? info.item.tvTitle : "";
        int epNum = info.item != null ? info.item.episodeNumber : 0;

        String backdropPath = info.getBackdropPath();
        if (backdropPath == null || backdropPath.isEmpty()) backdropPath = heroPosterPath(item);
        if (backdropPath == null) backdropPath = item.poster;
        String bgUrl = makePosterUrl(backdropPath, 1280);

        int screenW = getResources().getDisplayMetrics().widthPixels;
        int screenH = getResources().getDisplayMetrics().heightPixels;
        int heroH = land ? (int) (screenH * 0.86f) : (int) (screenW * 1.02f);

        // 播放进度
        final long pTs = info.ts > 0 ? info.ts : (item.ts > 0 ? item.ts : 0);
        long rawDur = info.item != null && info.item.duration > 0 ? info.item.duration : 0;
        if (rawDur <= 0 && info.item != null && info.item.runtime > 0) rawDur = info.item.runtime * 60L;
        if (rawDur <= 0) rawDur = item.duration;
        final long pDur = rawDur;

        // 主视觉：满宽背景大图 + 底部渐黑遮罩 + 信息压在图上（官方版式）
        showTopBar(false);

        FrameLayout hero = new FrameLayout(this);
        hero.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, heroH));

        ImageView bg = new ImageView(this);
        bg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        hero.addView(bg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (bgUrl != null) {
            bg.setTag(bgUrl);
            SimpleImageLoader.load(bgUrl, bg, apiManager.getClient());
        } else {
            bg.setBackgroundColor(0xFF0E1118);
        }

        View scrim = new View(this);
        scrim.setBackgroundResource(R.drawable.bg_detail_scrim);
        hero.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View scrimL = new View(this);
        scrimL.setBackgroundResource(R.drawable.bg_detail_scrim_left);
        hero.addView(scrimL, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 左上返回
        View back = makeBackChip(this::restoreOverview);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                dpToPx(44), dpToPx(44), Gravity.TOP | Gravity.LEFT);
        blp.leftMargin = dpToPx(24);
        blp.topMargin = dpToPx(18);
        hero.addView(back, blp);

        LinearLayout infoBox = new LinearLayout(this);
        infoBox.setOrientation(LinearLayout.VERTICAL);
        int infoW = land ? Math.min((int) (screenW * 0.46f), dpToPx(620))
                : ViewGroup.LayoutParams.MATCH_PARENT;
        FrameLayout.LayoutParams ibLp = new FrameLayout.LayoutParams(
                infoW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT);
        ibLp.topMargin = (int) (heroH * (land ? 0.15f : 0.38f));
        hero.addView(infoBox, ibLp);

        String posterUrl = makePosterUrl(heroPosterPath(item), 480);
        String logoPath = info.item != null
                ? (info.item.logo != null && !info.item.logo.isEmpty() ? info.item.logo : info.item.clearLogo)
                : null;
        String logoUrl = makePosterUrl(logoPath, 640);

        detailPosterUrl = posterUrl;

        // 选集区：先建好但收起。只有先聚焦/选中「继续播放」这一块，下面的选集与集卡片才展开
        final LinearLayout epSection = new LinearLayout(this);
        epSection.setOrientation(LinearLayout.VERTICAL);
        epSection.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        epSection.setPadding(sidePad(), dpToPx(6), sidePad(), dpToPx(28));
        epSection.setVisibility(View.GONE);
        detailEpSection = epSection;

        final Button playBtn = buildDetailInfo(infoBox, item, info, epTitle, series, epNum, pTs, pDur,
                posterUrl, logoUrl);
        moviesContainer.addView(hero);

        playBtn.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) revealEpisodeSection(false);
        });

        if (item.guid != null && !item.guid.isEmpty()) {
            moviesContainer.addView(epSection);
            // 手机/平板是触摸模式，按钮拿不到焦点，不能靠「聚焦播放键」才展开选集；
            // 移动端直接显示，TV 端仍保持先选中播放键再展开的逻辑。
            if (!isTvDevice()) {
                epSection.setVisibility(View.VISIBLE);
            }

            String altGuid = null;
            if (info.parentGuid != null && !info.parentGuid.isEmpty()
                    && !info.parentGuid.equals(item.guid)) {
                altGuid = info.parentGuid;
            }
            AppLog.d("Detail", "详情 item.guid=" + item.guid + " type=" + info.type
                    + " parentGuid=" + (info.parentGuid == null ? "null" : info.parentGuid));
            loadSeasons(epSection, item.guid, item, playBtn, pTs, altGuid);
        }

        // 进页面先把焦点交给第一处（继续播放），选集随即展开
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (playBtn.isAttachedToWindow()) playBtn.requestFocus();
        }, 140);
    }

    /** 展开选集区；focusEpisodes 为 true 时顺便把焦点送进选集第一项 */
    private void revealEpisodeSection(boolean focusEpisodes) {
        View section = detailEpSection;
        if (section == null) return;
        if (section.getVisibility() != View.VISIBLE) {
            section.setVisibility(View.VISIBLE);
            section.setAlpha(0f);
            section.setTranslationY(dpToPx(18));
            section.animate().alpha(1f).translationY(0f).setDuration(240).start();
        }
        if (!focusEpisodes) return;
        View target = null;
        if (detailJumpRow != null && detailJumpRow.getChildCount() > 0) {
            target = findFirstFocusable(detailJumpRow);
        }
        if (target == null && detailEpGrid != null) {
            target = findFirstFocusable(detailEpGrid);
        }
        if (target != null) target.requestFocus();
    }

    /** 详情页信息区：标题 / 元信息 / 简介 / 播放按钮与次级操作 */
    private Button buildDetailInfo(LinearLayout info, PlayListItem item, PlayInfoResponse infoRes,
                                   String epTitle, String series, int epNum, long pTs, long pDur,
                                   String posterUrl, String logoUrl) {
        int pad = sidePad();
        info.setPadding(pad, dpToPx(10), pad, dpToPx(18));

        String titleText = epTitle == null ? "" : epTitle;
        if (!series.isEmpty()) titleText = series;

        // 有标题艺术字就用它（官方就是这种手写体 logo），没有退回文字标题
        if (logoUrl != null) {
            ImageView logo = new ImageView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(isLandscape() ? 84 : 62));
            logo.setLayoutParams(lp);
            logo.setAdjustViewBounds(true);
            logo.setScaleType(ImageView.ScaleType.FIT_START);
            logo.setTag(logoUrl);
            SimpleImageLoader.load(logoUrl, logo, apiManager.getClient());
            info.addView(logo);
        } else {
            TextView title = new TextView(this);
            title.setText(titleText);
            title.setTextColor(0xFFFFFFFF);
            title.setTextSize(isLandscape() ? 36 : 27);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setShadowLayer(dpToPx(8), 0, dpToPx(2), 0xAA000000);
            info.addView(title);
        }

        // 元信息：年份 / 类型 / 分辨率 / 评分
        StringBuilder metaSb = new StringBuilder();
        String date = infoRes.item != null ? infoRes.item.airDate : null;
        if (date != null && date.length() >= 4) metaSb.append(date.substring(0, 4)).append("  /  ");
        String typeStr = infoRes.type != null ? infoRes.type : item.type;
        String typeLabel = "Episode".equals(typeStr) || "TV".equals(typeStr) ? "电视剧" : "电影";
        metaSb.append(typeLabel);
        if (infoRes.item != null && infoRes.item.mediaStream != null
                && infoRes.item.mediaStream.resolutions != null
                && !infoRes.item.mediaStream.resolutions.isEmpty()) {
            metaSb.append("  /  ").append(infoRes.item.mediaStream.resolutions.get(0));
        }
        String vote = formatVote(item.voteAverage);
        if (!vote.isEmpty()) {
            metaSb.append("  /  ").append(vote).append(" 分");
        }

        TextView meta = new TextView(this);
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mLp.topMargin = dpToPx(10);
        meta.setLayoutParams(mLp);
        meta.setText(metaSb.toString());
        meta.setTextColor(0xFFD3D8E0);
        meta.setTextSize(isLandscape() ? 15 : 13);
        info.addView(meta);

        // 简介（最多 3 行）
        String overview = infoRes.item != null && infoRes.item.overview != null
                ? infoRes.item.overview : item.overview;
        if (overview != null && !overview.isEmpty()) {
            TextView ov = new TextView(this);
            LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            oLp.topMargin = dpToPx(10);
            oLp.rightMargin = dpToPx(isLandscape() ? 40 : 0);
            ov.setLayoutParams(oLp);
            ov.setText(overview);
            ov.setTextColor(0xFFB9C0CB);
            ov.setTextSize(isLandscape() ? 14 : 13);
            ov.setLineSpacing(dpToPx(4), 1.1f);
            ov.setMaxLines(3);
            ov.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(ov);
        }

        // 操作行：播放胶囊 + 搜索
        LinearLayout row = new LinearLayout(this);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.topMargin = dpToPx(18);
        row.setLayoutParams(rLp);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        Button playBtn = new Button(this);
        int ph = dpToPx(isLandscape() ? 52 : 46);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ph);
        pLp.rightMargin = dpToPx(12);
        playBtn.setLayoutParams(pLp);
        playBtn.setBackgroundResource(R.drawable.bg_play_pill);
        playBtn.setPadding(dpToPx(26), 0, dpToPx(26), 0);
        playBtn.setGravity(Gravity.CENTER);
        playBtn.setSingleLine(true);
        playBtn.setEllipsize(TextUtils.TruncateAt.END);
        playBtn.setTextSize(isLandscape() ? 16 : 15);
        playBtn.setTextColor(0xFF10131A);
        playBtn.setTypeface(Typeface.DEFAULT_BOLD);
        if (pTs > 0) {
            playBtn.setText("▶  继续播放  " + shortDur(pTs) + " / " + shortDur(pDur));
        } else if (epNum > 0) {
            playBtn.setText("▶  第 " + epNum + " 集");
        } else {
            playBtn.setText("▶  播放");
        }
        final String pGuid = item.guid;
        final String pTitle = item.title;
        final String pTV = infoRes.item != null && infoRes.item.tvTitle != null ? infoRes.item.tvTitle : "";
        final String pPoster = item.poster;
        final String pCat = item.getCategoryLabel();
        final int pEp = item.episodeNumber;
        final String pParentGuid = infoRes.parentGuid != null && !infoRes.parentGuid.isEmpty()
                ? infoRes.parentGuid : item.parentGuid;
        playBtn.setOnClickListener(v -> {
            Object tag = playBtn.getTag();
            long finalDur = tag instanceof Long ? (Long) tag : pDur;
            launchPlayer(pGuid, pTitle, pTV, pEp, pPoster, pCat, pTs, finalDur, pParentGuid);
        });
        row.addView(playBtn);

        // 搜索：用片名再搜一次，方便找同名 / 相关条目
        TextView btnSearch = new TextView(this);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ph, ph);
        btnSearch.setLayoutParams(sLp);
        btnSearch.setBackgroundResource(R.drawable.bg_top_btn);
        btnSearch.setGravity(Gravity.CENTER);
        btnSearch.setFocusable(true);
        btnSearch.setClickable(true);
        btnSearch.setText("🔍");
        btnSearch.setTextSize(isLandscape() ? 16 : 14);
        final String searchFor = titleText;
        btnSearch.setOnClickListener(v -> performSearch(searchFor));
        row.addView(btnSearch);

        info.addView(row);

        // 左下角小海报 + 「共 N 季 / 全 N 集」（官方详情页就是这个位置）
        LinearLayout pRow = new LinearLayout(this);
        LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        prLp.topMargin = dpToPx(20);
        pRow.setLayoutParams(prLp);
        pRow.setOrientation(LinearLayout.HORIZONTAL);
        pRow.setGravity(Gravity.CENTER_VERTICAL);

        int pw = dpToPx(isLandscape() ? 84 : 72);
        RingFrameLayout pWrap = new RingFrameLayout(this);
        LinearLayout.LayoutParams pwLp = new LinearLayout.LayoutParams(pw, pw * 3 / 2);
        pwLp.rightMargin = dpToPx(14);
        pWrap.setLayoutParams(pwLp);
        pWrap.setFocusable(true);
        pWrap.setClickable(true);

        RoundedImageView pv = new RoundedImageView(this);
        pv.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        pv.setCornerRadius(8);
        pv.setBackgroundColor(0xFF12151C);
        if (posterUrl != null) {
            pv.setTag(posterUrl);
            SimpleImageLoader.load(posterUrl, pv, apiManager.getClient());
        }
        pWrap.addView(pv);

        String voteTxt = formatVote(item.voteAverage);
        if (!voteTxt.isEmpty()) {
            TextView rb = new TextView(this);
            rb.setText(voteTxt);
            rb.setTextSize(10);
            rb.setTypeface(Typeface.DEFAULT_BOLD);
            rb.setTextColor(0xFFFFFFFF);
            rb.setBackgroundResource(R.drawable.bg_badge_dark);
            rb.setPadding(dpToPx(5), dpToPx(1), dpToPx(5), dpToPx(1));
            FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.leftMargin = dpToPx(5);
            rlp.topMargin = dpToPx(5);
            pWrap.addView(rb, rlp);
        }
        pWrap.setOnClickListener(v -> revealEpisodeSection(true));

        pRow.addView(pWrap);

        TextView seasonInfo = new TextView(this);
        StringBuilder si = new StringBuilder();
        int sc = infoRes.item != null ? infoRes.item.numberOfSeasons : 0;
        int epc = infoRes.item != null ? infoRes.item.numberOfEpisodes : 0;
        if (sc > 0) si.append("共 ").append(sc).append(" 季");
        else if (epc > 0) si.append("全 ").append(epc).append(" 集");
        seasonInfo.setText(si.toString());
        seasonInfo.setTextColor(0xFFC9CEDA);
        seasonInfo.setTextSize(isLandscape() ? 15 : 13);

        LinearLayout seasonCol = new LinearLayout(this);
        seasonCol.setOrientation(LinearLayout.VERTICAL);
        seasonCol.addView(seasonInfo);

        TextView seasonHint = new TextView(this);
        seasonHint.setText("选集 ›");
        seasonHint.setTextColor(0xFF4FB2F7);
        seasonHint.setTextSize(isLandscape() ? 14 : 12);
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        shLp.topMargin = dpToPx(6);
        seasonHint.setLayoutParams(shLp);
        seasonCol.addView(seasonHint);

        pRow.addView(seasonCol);
        pWrap.zoomTarget(pv);
        UiKit.bindCardFocus(pWrap, pWrap, 1.06f);

        info.addView(pRow);
        return playBtn;
    }


    /** 详情页选集区：标题 + 季胶囊 + 每 20 集一档的跳转框 + 集网格 */
    private void loadSeasons(final LinearLayout section, final String itemGuid, final PlayListItem item,
                             final Button playBtn, final long pTs, final String altGuid) {
        if (seasonsLoading.contains(itemGuid)) return;
        seasonsLoading.add(itemGuid);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setPadding(0, dpToPx(16), 0, dpToPx(10));

        TextView secTitle = new TextView(this);
        secTitle.setText("选集");
        secTitle.setTextColor(0xFFFFFFFF);
        secTitle.setTextSize(isLandscape() ? 20 : 17);
        secTitle.setTypeface(Typeface.DEFAULT_BOLD);
        titleRow.addView(secTitle);

        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1));
        titleRow.addView(gap);

        final TextView cnt = new TextView(this);
        cnt.setTextColor(0xFF8A93A6);
        cnt.setTextSize(isLandscape() ? 14 : 12);
        titleRow.addView(cnt);
        detailEpCount = cnt;

        final LinearLayout seasonRow = new LinearLayout(this);
        seasonRow.setOrientation(LinearLayout.HORIZONTAL);
        seasonRow.setPadding(0, 0, 0, dpToPx(10));
        seasonRow.setVisibility(View.GONE);

        final LinearLayout jumpRow = new LinearLayout(this);
        jumpRow.setOrientation(LinearLayout.VERTICAL);
        jumpRow.setPadding(0, 0, 0, dpToPx(14));
        jumpRow.setVisibility(View.GONE);
        detailJumpRow = jumpRow;

        final LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        detailEpGrid = grid;

        section.addView(titleRow);
        section.addView(seasonRow);
        section.addView(jumpRow);
        section.addView(grid);

        apiManager.getApi().getSeasonList(itemGuid).enqueue(new Callback<ApiResponse<List<PlayListItem>>>() {
            @Override
            public void onResponse(Call<ApiResponse<List<PlayListItem>>> call,
                                   Response<ApiResponse<List<PlayListItem>>> response) {
                seasonsLoading.remove(itemGuid);
                boolean ok = response.isSuccessful() && response.body() != null && response.body().code == 0
                        && response.body().data != null && !response.body().data.isEmpty();
                if (!ok) {
                    AppLog.d("Seasons", "season/list(" + itemGuid + ") 为空，直接列集");
                    loadEpisodesWithFallback(grid, itemGuid, altGuid, item);
                    return;
                }
                List<PlayListItem> seasons = response.body().data;
                AppLog.d("Seasons", "season/list(" + itemGuid + ") → " + seasons.size() + " 季");

                if (seasons.size() > 1) {
                    seasonRow.setVisibility(View.VISIBLE);
                    final java.util.List<TextView> chips = new ArrayList<>();
                    for (int i = 0; i < seasons.size(); i++) {
                        final PlayListItem season = seasons.get(i);
                        int sn = season.seasonNumber > 0 ? season.seasonNumber : (i + 1);
                        final TextView c = chip("第 " + sn + " 季",
                                i == 0 ? 0xFF4FB2F7 : 0xFFD6D9DF);
                        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(38));
                        clp.rightMargin = dpToPx(10);
                        c.setLayoutParams(clp);
                        chips.add(c);
                        c.setOnClickListener(v -> {
                            for (TextView o : chips) setChipRestColor(o, 0xFFD6D9DF);
                            setChipRestColor(c, 0xFF4FB2F7);
                            loadEpisodesWithFallback(grid, season.guid, item.guid, item);
                        });
                        seasonRow.addView(c);
                    }
                }
                loadEpisodesWithFallback(grid, seasons.get(0).guid, item.guid, item);
            }

            @Override
            public void onFailure(Call<ApiResponse<List<PlayListItem>>> call, Throwable t) {
                seasonsLoading.remove(itemGuid);
                AppLog.e("Seasons", "season/list(" + itemGuid + ") 失败: " + t.getMessage());
                loadEpisodesWithFallback(grid, itemGuid, altGuid, item);
            }
        });
    }

    /** 依次用几个候选 guid 去拉集列表，第一个有数据的就渲染（扩展里 guid 层级不统一） */
    private void loadEpisodesWithFallback(final LinearLayout host, final String seasonGuid,
                                          final String folderGuid, final PlayListItem item) {
        final java.util.LinkedHashSet<String> set = new java.util.LinkedHashSet<>();
        if (seasonGuid != null && !seasonGuid.isEmpty()) set.add(seasonGuid);
        if (folderGuid != null && !folderGuid.isEmpty()) set.add(folderGuid);
        if (item != null && item.guid != null && !item.guid.isEmpty()) set.add(item.guid);
        if (item != null && item.parentGuid != null && !item.parentGuid.isEmpty()) set.add(item.parentGuid);

        final java.util.List<String> guids = new ArrayList<>(set);
        host.removeAllViews();
        if (detailJumpRow != null) detailJumpRow.setVisibility(View.GONE);
        showEpisodesLoading(host);
        tryLoadEpisodes(host, guids, 0, item);
    }

    private void tryLoadEpisodes(final LinearLayout host, final java.util.List<String> guids,
                                 final int idx, final PlayListItem item) {
        if (idx >= guids.size()) {
            host.removeAllViews();
            TextView empty = new TextView(this);
            empty.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(90)));
            empty.setGravity(Gravity.CENTER);
            empty.setText("这个媒体库没有返回剧集列表");
            empty.setTextColor(getResources().getColor(R.color.text_hint));
            empty.setTextSize(13);
            host.addView(empty);
            AppLog.d("Episodes", "所有候选 guid 都没有集：" + guids);
            return;
        }
        final String guid = guids.get(idx);
        List<PlayListItem> cached = episodesCache.get(guid);
        if (cached != null && !cached.isEmpty()) {
            host.removeAllViews();
            showEpisodeRange(host, cached, item);
            return;
        }
        apiManager.getApi().getEpisodeList(guid).enqueue(new Callback<ApiResponse<List<PlayListItem>>>() {
            @Override
            public void onResponse(Call<ApiResponse<List<PlayListItem>>> call,
                                   Response<ApiResponse<List<PlayListItem>>> response) {
                boolean ok = response.isSuccessful() && response.body() != null && response.body().code == 0
                        && response.body().data != null && !response.body().data.isEmpty();
                AppLog.d("Episodes", "episode/list(" + guid + ") → " + (ok ? response.body().data.size() + " 集" : "空"));
                if (ok) {
                    episodesCache.put(guid, response.body().data);
                    host.removeAllViews();
                    showEpisodeRange(host, response.body().data, item);
                } else {
                    tryLoadEpisodes(host, guids, idx + 1, item);
                }
            }

            @Override
            public void onFailure(Call<ApiResponse<List<PlayListItem>>> call, Throwable t) {
                AppLog.e("Episodes", "episode/list(" + guid + ") 失败: " + t.getMessage());
                tryLoadEpisodes(host, guids, idx + 1, item);
            }
        });
    }

    /** 选集网格分页游标 */
    private boolean suppressEpisodeFocus = false;
    /** 每档 20 集，方便遥控器快速跳转 */
    private static final int EPISODE_PAGE = 20;
    /** 详情页的选集区：默认收起，聚焦「继续播放」后才展开 */
    private View detailEpSection;
    private LinearLayout detailEpGrid;
    private LinearLayout detailJumpRow;
    private TextView detailEpCount;
    /** 集没有截图时用来兜底的剧海报 */
    private String detailPosterUrl;

    private void showEpisodesLoading(LinearLayout page) {
        TextView t = new TextView(this);
        t.setTag("episodes_loading");
        t.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(90)));
        t.setGravity(Gravity.CENTER);
        t.setText("正在读取剧集…");
        t.setTextColor(getResources().getColor(R.color.text_hint));
        t.setTextSize(13);
        page.addView(t);
    }

    private void hideEpisodesLoading(LinearLayout page) {
        for (int i = page.getChildCount() - 1; i >= 0; i--) {
            if ("episodes_loading".equals(page.getChildAt(i).getTag())) page.removeViewAt(i);
        }
    }

    /** 选集区就绪：按 20 集一档铺跳转框，并直接落在「正在看」的那一档 */
    private void showEpisodeRange(final LinearLayout grid, final List<PlayListItem> eps,
                                  final PlayListItem series) {
        if (detailEpCount != null) detailEpCount.setText("共 " + eps.size() + " 集");
        int page = 0;
        if (series != null && series.guid != null) {
            for (int i = 0; i < eps.size(); i++) {
                if (series.guid.equals(eps.get(i).guid)) { page = i / EPISODE_PAGE; break; }
            }
        }
        boolean multi = eps.size() > EPISODE_PAGE;
        if (detailJumpRow != null) {
            detailJumpRow.setVisibility(multi ? View.VISIBLE : View.GONE);
            if (multi) buildJumpChips(detailJumpRow, grid, eps, series, page);
        }
        renderEpisodePage(grid, eps, page, series);
    }

    /** 每 20 集一个跳转框：1-20 / 21-40 …，一排最多 8 个，多了折到下一排 */
    private void buildJumpChips(final LinearLayout jumpRow, final LinearLayout grid,
                                final List<PlayListItem> eps, final PlayListItem series,
                                final int activePage) {
        jumpRow.removeAllViews();
        int pages = (eps.size() + EPISODE_PAGE - 1) / EPISODE_PAGE;
        int perRow = isLandscape() ? 8 : 4;
        int chipW = dpToPx(isLandscape() ? 96 : 78);
        int rowGap = dpToPx(isLandscape() ? 10 : 8);

        LinearLayout row = null;
        for (int p = 0; p < pages; p++) {
            final int page = p;
            if (p % perRow == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (p > 0) rlp.topMargin = rowGap;
                row.setLayoutParams(rlp);
                jumpRow.addView(row);
            }
            int fromNo = p * EPISODE_PAGE + 1;
            int toNo = Math.min(eps.size(), (p + 1) * EPISODE_PAGE);
            TextView c = chip(fromNo + "-" + toNo,
                    page == activePage ? 0xFF4FB2F7 : 0xFFD6D9DF);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(chipW, dpToPx(38));
            clp.rightMargin = dpToPx(10);
            c.setLayoutParams(clp);
            c.setOnClickListener(v -> {
                buildJumpChips(jumpRow, grid, eps, series, page);
                renderEpisodePage(grid, eps, page, series);
                View first = findFirstFocusable(jumpRow);
                if (first != null) first.requestFocus();
            });
            if (row != null) row.addView(c);
        }
    }

    /** 渲染某一档的集卡片：三列 16:9，缩略图 + 集号/片名/时长 */
    private void renderEpisodePage(final LinearLayout grid, final List<PlayListItem> eps,
                                   final int page, final PlayListItem series) {
        grid.removeAllViews();
        int from = page * EPISODE_PAGE;
        int to = Math.min(from + EPISODE_PAGE, eps.size());
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int cols = isLandscape() ? 3 : 2;
        int gap = dpToPx(isLandscape() ? 16 : 10);
        int cardW = (screenW - sidePad() * 2 - gap * (cols - 1)) / cols;
        int thumbH = cardW * 9 / 16;

        for (int i = from; i < to; i += cols) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setPadding(0, 0, 0, dpToPx(isLandscape() ? 18 : 10));
            int inRow = Math.min(cols, to - i);
            for (int c = 0; c < cols; c++) {
                if (c < inRow) {
                    PlayListItem ep = eps.get(i + c);
                    View card = makeEpisodeCard(ep, series != null && ep.guid != null
                            && ep.guid.equals(series.guid), cardW, thumbH, row);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.rightMargin = gap;
                    card.setLayoutParams(lp);
                    row.addView(card);
                } else {
                    View sp = new View(this);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1);
                    lp.rightMargin = gap;
                    sp.setLayoutParams(lp);
                    row.addView(sp);
                }
            }
            grid.addView(row);
        }
        new Handler(Looper.getMainLooper()).post(() -> loadImagesLazily(grid, 0));
    }

    /** 剧集列表渲染后滚到并聚焦当前在看的那一集 */
    private void focusCurrentEpisode(final ViewGroup container, final String currentGuid) {
        if (container == null || currentGuid == null || currentGuid.isEmpty()) return;
        container.post(new Runnable() {
            @Override
            public void run() {
                View target = findViewByTag(container, "ep_" + currentGuid);
                if (target == null) return;
                int y = target.getTop() + container.getTop() - dpToPx(96);
                if (y < 0) y = 0;
                android.view.ViewParent p = container.getParent();
                while (p != null) {
                    if (p instanceof androidx.core.widget.NestedScrollView) {
                        ((androidx.core.widget.NestedScrollView) p).smoothScrollTo(0, y);
                        break;
                    }
                    if (p instanceof ScrollView) {
                        ((ScrollView) p).smoothScrollTo(0, y);
                        break;
                    }
                    p = p.getParent();
                }
                target.requestFocus();
            }
        });
    }

    /** 按 tag 递归找视图 */
    private View findViewByTag(ViewGroup parent, String tag) {
        if (parent == null) return null;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View v = parent.getChildAt(i);
            if (tag.equals(v.getTag())) return v;
            if (v instanceof ViewGroup) {
                View inner = findViewByTag((ViewGroup) v, tag);
                if (inner != null) return inner;
            }
        }
        return null;
    }

    /** 把秒数压成 37:07，详情页按钮放得下 */
    private String shortDur(long sec) {
        if (sec <= 0) return "0:00";
        long m = sec / 60;
        long ss = sec % 60;
        return m + ":" + (ss < 10 ? "0" : "") + ss;
    }

    /** 选集卡：16:9 缩略图 + 角标 + 片名 + 简介/时长（官方版式） */
    private View makeEpisodeCard(PlayListItem ep, boolean isCurrent, int cardW, int thumbH,
                                 ViewGroup shiftRow) {
        FrameLayout wrap = new FrameLayout(this);
        wrap.setFocusable(true);
        wrap.setClickable(true);
        wrap.setBackgroundResource(R.drawable.bg_media_card);
        wrap.setPadding(dpToPx(3), dpToPx(3), dpToPx(3), dpToPx(4));
        wrap.setTag("ep_" + (ep.guid == null ? "" : ep.guid));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        RingFrameLayout thumb = new RingFrameLayout(this);
        col.addView(thumb, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, thumbH));

        RoundedImageView iv = new RoundedImageView(this);
        iv.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackgroundColor(getResources().getColor(R.color.hero_bg));
        iv.setCornerRadius(8);
        String url = makePosterUrl(ep.poster, 480);
        boolean fallback = false;
        if (url == null) {
            // 集没有自己的截图：用这部剧的海报兜底，否则整张卡是黑的
            url = detailPosterUrl;
            fallback = true;
        }
        if (url != null) iv.setTag(url);
        thumb.addView(iv);

        if (fallback) {
            View dim = new View(this);
            dim.setBackgroundColor(0x73000000);
            thumb.addView(dim, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            if (ep.episodeNumber > 0) {
                TextView num = new TextView(this);
                num.setText(String.valueOf(ep.episodeNumber));
                num.setTextSize(isLandscape() ? 32 : 24);
                num.setTypeface(Typeface.DEFAULT_BOLD);
                num.setTextColor(0xE6FFFFFF);
                num.setGravity(Gravity.CENTER);
                num.setShadowLayer(dpToPx(6), 0, dpToPx(1), 0x99000000);
                thumb.addView(num, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
        }

        // 当前集：描边高亮
        if (isCurrent) {
            View hl = new View(this);
            hl.setBackgroundResource(R.drawable.bg_ep_current_ring);
            hl.setAlpha(0.85f);
            thumb.addView(hl, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        // 4K 角标
        String res = null;
        if (ep.mediaStream != null && ep.mediaStream.resolutions != null
                && !ep.mediaStream.resolutions.isEmpty()) res = ep.mediaStream.resolutions.get(0);
        if (res != null && (res.toUpperCase().contains("4K") || res.toUpperCase().contains("2160"))) {
            TextView q = new TextView(this);
            q.setText("4K");
            q.setTextSize(9);
            q.setTypeface(Typeface.DEFAULT_BOLD);
            q.setTextColor(0xFF10131A);
            q.setBackgroundResource(R.drawable.bg_badge_light);
            q.setPadding(dpToPx(5), dpToPx(1), dpToPx(5), dpToPx(1));
            FrameLayout.LayoutParams qlp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            qlp.rightMargin = dpToPx(6);
            qlp.bottomMargin = dpToPx(6);
            qlp.gravity = Gravity.BOTTOM | Gravity.RIGHT;
            thumb.addView(q, qlp);
        }

        // 已看进度
        if (ep.ts > 0 && ep.duration > 0) {
            int pct = (int) Math.max(0, Math.min(100, ep.ts * 100 / ep.duration));
            View line = new View(this);
            android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
            gd.setColor(getResources().getColor(R.color.progress_fill));
            line.setBackgroundDrawable(gd);
            FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(
                    Math.max(dpToPx(2), cardW * pct / 100), dpToPx(3), Gravity.BOTTOM | Gravity.LEFT);
            llp.leftMargin = dpToPx(2);
            llp.bottomMargin = dpToPx(2);
            thumb.addView(line, llp);
        }

        TextView title = new TextView(this);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dpToPx(8);
        title.setLayoutParams(tlp);
        StringBuilder tt = new StringBuilder();
        if (ep.episodeNumber > 0) tt.append(ep.episodeNumber).append(". ");
        tt.append(ep.title != null ? ep.title : "未知");
        title.setText(tt.toString());
        title.setTextSize(isLandscape() ? 13 : 12);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(isCurrent ? 0xFFFF6B72 : 0xFFFFFFFF);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(title);

        TextView desc = new TextView(this);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dpToPx(2);
        desc.setLayoutParams(dlp);
        StringBuilder dBuf = new StringBuilder();
        if (ep.duration > 0) dBuf.append(formatDuration(ep.duration));
        if (ep.overview != null && !ep.overview.isEmpty()) {
            if (dBuf.length() > 0) dBuf.append("  ·  ");
            dBuf.append(ep.overview);
        }
        desc.setText(dBuf.toString());
        desc.setTextSize(isLandscape() ? 11 : 10);
        desc.setTextColor(0xFF8A93A6);
        desc.setSingleLine(true);
        desc.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(desc);


        final String eg = ep.guid;
        final String et = ep.title;
        final String eTV = ep.tvTitle != null ? ep.tvTitle : "";
        final int eEp = ep.episodeNumber;
        final String epPo = ep.poster;
        final String epCa = ep.getCategoryLabel();
        final long epTs = ep.ts > 0 ? ep.ts : 0;
        final long epDu = ep.duration;
        final String epPG = ep.parentGuid;
        wrap.setOnClickListener(v -> launchPlayer(eg, et, eTV, eEp, epPo, epCa, epTs, epDu, epPG));
        thumb.zoomTarget(iv);
        UiKit.bindCardFocus(wrap, thumb, 1.04f, shiftRow);
        return wrap;
    }

    private View makeEpisodeItem(PlayListItem ep, boolean isCurrent) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setBackgroundResource(R.drawable.bg_row_focus);
        card.setFocusable(true);
        card.setPadding(dpToPx(14), dpToPx(10), dpToPx(14), dpToPx(10));
        card.setMinimumHeight(dpToPx(isLandscape() ? 58 : 50));
        card.setTag("ep_" + (ep.guid == null ? "" : ep.guid));

        final String eg = ep.guid;
        final String et = ep.title;
        final String eTV = ep.tvTitle != null ? ep.tvTitle : "";
        final int eEp = ep.episodeNumber;
        final String epPo = ep.poster;
        final String epCa = ep.getCategoryLabel();
        final long epTs = ep.ts > 0 ? ep.ts : 0;
        final long epDu = ep.duration;
        final String epPG = ep.parentGuid;

        card.setOnClickListener(v -> launchPlayer(eg, et, eTV, eEp, epPo, epCa, epTs, epDu, epPG));

        TextView epNum = new TextView(this);
        LinearLayout.LayoutParams epLp = new LinearLayout.LayoutParams(
                dpToPx(isLandscape() ? 100 : 72), ViewGroup.LayoutParams.WRAP_CONTENT);
        epLp.gravity = Gravity.CENTER_VERTICAL;
        epNum.setLayoutParams(epLp);
        epNum.setTextSize(isLandscape() ? 15 : 13);
        epNum.setTextColor(isCurrent ? 0xFFE50914 : 0xFF8A8F96);
        epNum.setTypeface(Typeface.DEFAULT_BOLD);
        epNum.setText("EP" + (ep.episodeNumber > 0 ? ep.episodeNumber : "?"));
        card.addView(epNum);

        TextView epTitle = new TextView(this);
        epTitle.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        epTitle.setTextSize(isLandscape() ? 15 : 13);
        epTitle.setTextColor(isCurrent ? 0xFFFFFFFF : 0xFFD8DBDF);
        epTitle.setSingleLine(true);
        epTitle.setEllipsize(TextUtils.TruncateAt.END);
        StringBuilder titleText = new StringBuilder();
        titleText.append(ep.title != null ? ep.title : "未知");
        if (ep.duration > 0) titleText.append("   ").append(formatDuration(ep.duration));
        if (ep.watched == 1) titleText.append("   已看");
        epTitle.setText(titleText.toString());
        card.addView(epTitle);

        TextView action = new TextView(this);
        action.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        action.setGravity(Gravity.CENTER_VERTICAL);
        action.setTextSize(isLandscape() ? 13 : 12);
        action.setTextColor(isCurrent ? 0xFFE50914 : 0xFF8A8F96);
        action.setText(isCurrent ? "正在看" : "▶ 播放");
        action.setPadding(dpToPx(14), 0, 0, 0);
        card.addView(action);

        card.setOnFocusChangeListener((v, f) -> {
            action.setTextColor(f ? 0xFFFFFFFF : (isCurrent ? 0xFFE50914 : 0xFF8A8F96));
        });
        return card;
    }


    // ==================== 搜索 ====================


    /** 顶栏搜索：弹窗输入片名，结果直接铺成一页海报墙 */
    private void showSearchDialog() {
        final android.view.View v = android.view.LayoutInflater.from(this)
                .inflate(R.layout.dialog_search, null);
        final android.widget.EditText input = v.findViewById(R.id.etSearchInput);
        final android.app.Dialog dlg = new android.app.Dialog(this, R.style.DarkDialog);
        dlg.setContentView(v);
        android.view.Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
            w.setLayout(Math.min((int) (getResources().getDisplayMetrics().widthPixels * 0.9), dpToPx(720)),
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        final Runnable doSearch = () -> {
            String q = input.getText().toString().trim();
            if (q.isEmpty()) return;
            dlg.dismiss();
            performSearch(q);
        };
        v.findViewById(R.id.btnSearchCancel).setOnClickListener(x -> dlg.dismiss());
        v.findViewById(R.id.btnSearchGo).setOnClickListener(x -> doSearch.run());
        input.setOnEditorActionListener((tv, actionId, ev) -> {
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
                    || actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                doSearch.run();
                return true;
            }
            return false;
        });
        dlg.setOnShowListener(d -> {
            input.requestFocus();
            android.view.inputmethod.InputMethodManager im =
                    (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (im != null) im.showSoftInput(input, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
        });
        dlg.show();
    }

    private void performSearch(final String query) {
        if (query == null || query.isEmpty()) return;
        savedDetailItem = null; savedDetailInfo = null;
        savedBrowseList = null; savedBrowseGuid = null;
        showingEpisodes = false;
        showingOverview = false;
        detachOverview();
        moviesContainer.removeAllViews();

        final TextView loading = new TextView(this);
        loading.setText("正在搜索「" + query + "」…");
        loading.setTextColor(getResources().getColor(R.color.text_hint));
        loading.setTextSize(14);
        loading.setPadding(sidePad(), dpToPx(20), sidePad(), dpToPx(20));
        moviesContainer.addView(loading);

        SearchHelper.search(apiManager, query, new SearchHelper.SearchCallback() {
            @Override
            public void onResults(List<PlayListItem> results) {
                showSearchResultsPage(query, results);
            }

            @Override
            public void onEmpty() {
                showSearchResultsPage(query, new ArrayList<PlayListItem>());
            }

            @Override
            public void onError(String msg) {
                moviesContainer.removeAllViews();
                TextView e = new TextView(HomeActivity.this);
                e.setPadding(sidePad(), dpToPx(20), sidePad(), dpToPx(20));
                e.setText("搜索失败：" + msg);
                e.setTextColor(0xFFFF8A80);
                e.setTextSize(14);
                moviesContainer.addView(e);
            }
        });
    }

    private void showSearchResultsPage(String query, List<PlayListItem> results) {
        moviesContainer.removeAllViews();

        TextView head = new TextView(this);
        head.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        head.setPadding(sidePad(), dpToPx(14), sidePad(), dpToPx(8));
        head.setText("「" + query + "」  ·  " + (results == null ? 0 : results.size()) + " 个结果");
        head.setTextColor(getResources().getColor(R.color.text_primary));
        head.setTextSize(17);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        moviesContainer.addView(head);

        if (results == null || results.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(140)));
            empty.setGravity(Gravity.CENTER);
            empty.setText("没有找到相关内容，换个关键词试试");
            empty.setTextColor(getResources().getColor(R.color.text_hint));
            empty.setTextSize(14);
            moviesContainer.addView(empty);
            return;
        }
        browseRenderCursor = 0;
        browseRenderList = results;
        try {
            appendBrowseRows(moviesContainer, results, results.size());
        } catch (Throwable t) {
            AppLog.e("Browse", "搜索结果渲染失败", t);
            showBrowseError(moviesContainer, t);
        }
    }

    private void hideKeyboard() {
        View f = getCurrentFocus();
        if (f == null) return;
        android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(f.getWindowToken(), 0);
    }


    /** 拉取媒体库条目数并刷新列表右侧数字 */
    private void loadLibCounts(final List<MediaDbItem> libs) {
        apiManager.getApi().getMediaDbSum().enqueue(new Callback<ApiResponse<Map<String, Integer>>>() {
            @Override
            public void onResponse(Call<ApiResponse<Map<String, Integer>>> call,
                                   Response<ApiResponse<Map<String, Integer>>> response) {
                if (!response.isSuccessful() || response.body() == null
                        || response.body().data == null) return;
                libCounts.clear();
                libCounts.putAll(response.body().data);
            }
            @Override public void onFailure(Call<ApiResponse<Map<String, Integer>>> call, Throwable t) {}
        });
    }

    // ==================== 设置 ====================


    /** 日志对话框：可直接查看，也可分享日志文件。 */
    private void showLogDialog() {
        final android.widget.ScrollView sv = new android.widget.ScrollView(this);
        final TextView tv = new TextView(this);
        tv.setText(AppLog.dump());
        tv.setTextSize(11);
        tv.setTextIsSelectable(true);
        tv.setTypeface(android.graphics.Typeface.MONOSPACE);
        tv.setTextColor(getResources().getColor(R.color.text_primary));
        tv.setPadding(18, 14, 18, 14);
        sv.addView(tv);
        new android.app.AlertDialog.Builder(this)
                .setTitle("运行日志")
                .setView(sv)
                .setPositiveButton("分享日志文件", (d, w) -> shareLog())
                .setNegativeButton("关闭", null)
                .show();
    }

    private void shareLog() {
        try {
            java.io.File f = AppLog.file();
            if (f == null || !f.exists()) {
                Toast.makeText(this, "暂无日志文件，请先复现一次问题", Toast.LENGTH_LONG).show();
                return;
            }
            android.net.Uri uri = androidx.core.content.FileProvider.getUriForFile(
                    this, getPackageName() + ".fileprovider", f);
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_STREAM, uri);
            i.putExtra(Intent.EXTRA_SUBJECT, "FNTV 运行日志");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "分享日志"));
        } catch (Throwable t) {
            Toast.makeText(this, "导出失败: " + t, Toast.LENGTH_LONG).show();
        }
    }

    // ==================== 全局海报背景 ====================

    /** 设置里的开关状态，默认开启 */
    private boolean backdropEnabled() {
        return !"0".equals(prefs.getString(PREF_BACKDROP, "1"));
    }

    /** 虚化强度 0~100（0 不虚化，100 最柔），默认 18 */
    private int backdropBlurProgress() {
        try {
            return Math.max(0, Math.min(100, Integer.parseInt(prefs.getString(PREF_BACKDROP_BLUR, "18"))));
        } catch (Exception e) {
            return 18;
        }
    }

    private String blurLabel() {
        int p = backdropBlurProgress();
        if (p <= 4) return "关闭";
        if (p <= 30) return "轻 · " + p + "%";
        if (p <= 65) return "中 · " + p + "%";
        return "强 · " + p + "%";
    }

    /** 拖动结束后再重算背景，避免每一格都跑一次模糊 */
    private final Runnable blurApply = new Runnable() {
        @Override
        public void run() {
            if (posterBackdrop != null) posterBackdrop.setBlurProgress(backdropBlurProgress());
        }
    };

    /** 背景虚化：进度条连续调节 */
    private void showBlurDialog() {
        final int pad = dpToPx(20);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, dpToPx(8), pad, dpToPx(4));

        final TextView value = new TextView(this);
        value.setTextSize(14);
        value.setTextColor(0xFF4FB2F7);
        value.setText("当前：" + blurLabel());
        box.addView(value);

        final SeekBar bar = new SeekBar(this);
        bar.setMax(100);
        bar.setProgress(backdropBlurProgress());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dpToPx(12);
        box.addView(bar, lp);

        TextView hint = new TextView(this);
        hint.setTextSize(12);
        hint.setTextColor(0xFF8A93A6);
        hint.setText("向左更清晰，向右更柔和；只影响背景，卡片和文字不受影响。\n遥控器选中后按左右键也可以微调。");
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dpToPx(6);
        box.addView(hint, hp);

        final android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(this)
                .setTitle("背景虚化")
                .setView(box)
                .setPositiveButton("完成", null)
                .setNeutralButton("恢复默认", null)
                .create();

        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                prefs.edit().putString(PREF_BACKDROP_BLUR, String.valueOf(progress)).apply();
                value.setText("当前：" + blurLabel());
                if (tvBackdropBlurValue != null) tvBackdropBlurValue.setText(blurLabel());
                bgHandler.removeCallbacks(blurApply);
                bgHandler.postDelayed(blurApply, 120);
            }

            @Override public void onStartTrackingTouch(SeekBar sb) { }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                bgHandler.removeCallbacks(blurApply);
                blurApply.run();
            }
        });

        dlg.setOnShowListener(d -> {
            dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                bgHandler.removeCallbacks(blurApply);
                blurApply.run();
                dlg.dismiss();
            });
            dlg.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                prefs.edit().putString(PREF_BACKDROP_BLUR, "18").apply();
                bar.setProgress(18);
                value.setText("当前：" + blurLabel());
                if (tvBackdropBlurValue != null) tvBackdropBlurValue.setText(blurLabel());
                bgHandler.removeCallbacks(blurApply);
                blurApply.run();
            });
        });
        dlg.show();
    }

    private String rotateLabel() {
        int sec = backdropRotateSeconds();
        if (sec <= 0) return "不轮换";
        return sec == 15 ? "15 秒（默认）" : sec + " 秒";
    }

    private void showRotateDialog() {
        final int[] values = {10, 15, 30, 60, 0};
        final String[] labels = {"10 秒", "15 秒（默认）", "30 秒", "60 秒", "不轮换"};
        int cur = 1;
        for (int i = 0; i < values.length; i++) {
            if (values[i] == backdropRotateSeconds()) cur = i;
        }
        new android.app.AlertDialog.Builder(this)
                .setTitle("海报轮换间隔")
                .setSingleChoiceItems(labels, cur, (d, which) -> {
                    prefs.edit().putString(PREF_BACKDROP_ROTATE, String.valueOf(values[which])).apply();
                    if (tvBackdropRotateValue != null) tvBackdropRotateValue.setText(rotateLabel());
                    backdropIndex = 0;
                    restartBackdropRotation();
                    d.dismiss();
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    // ==================== 海报来源：fnOS 影视库 / MoviePilot 壁纸 ====================

    private boolean useMoviePilotWallpapers() {
        return "mp".equals(prefs.getString(PREF_BG_SOURCE, "fn"));
    }

    private String mpBaseUrl() {
        String u = prefs.getString(PREF_MP_URL, DEFAULT_MP_URL);
        if (u == null) return "";
        u = u.trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    private String bgSourceLabel() {
        return useMoviePilotWallpapers() && !mpBaseUrl().isEmpty()
                ? "MoviePilot 壁纸" : "fnOS 影视库";
    }

    /** 从已保存的 fnOS 主机推导候选地址，探测 MoviePilot 全屏海报墙插件 */
    private void autoDetectMoviePilot() {
        final android.app.ProgressDialog pd = new android.app.ProgressDialog(this);
        pd.setMessage("正在扫描本机 / 同网段的 MoviePilot…");
        pd.setCancelable(false);
        pd.show();
        new Thread(() -> {
            final java.util.List<String> found = new java.util.ArrayList<>();
            try {
                String host = prefs.getString("host", "");
                if (host != null) {
                    host = host.replaceFirst("^https?://", "");
                    int slash = host.indexOf('/');
                    if (slash > 0) host = host.substring(0, slash);
                }
                java.util.List<String> candidates = new java.util.ArrayList<>();
                if (host != null && !host.isEmpty()) {
                    String bare = host.contains(":") ? host.substring(0, host.indexOf(':')) : host;
                    int[] ports = {3000, 3001, 5000, 8080};
                    for (int p : ports) candidates.add("http://" + bare + ":" + p);
                    candidates.add("http://" + bare);
                    if (!candidates.contains("http://" + host)) candidates.add("http://" + host);
                }
                okhttp3.OkHttpClient probe = (apiManager != null ? apiManager.getClient()
                        : new okhttp3.OkHttpClient()).newBuilder()
                        .connectTimeout(1500, java.util.concurrent.TimeUnit.MILLISECONDS)
                        .readTimeout(1500, java.util.concurrent.TimeUnit.MILLISECONDS).build();
                for (String base : candidates) {
                    okhttp3.Request req = new okhttp3.Request.Builder()
                            .url(base + "/api/v1/plugin/FullScreenPosterWall/public-data").build();
                    try {
                        okhttp3.Response r = probe.newCall(req).execute();
                        try {
                            if (r.isSuccessful() && r.body() != null) {
                                String body = r.body().string();
                                if (!parsePluginWallData(body, base).isEmpty()
                                        && !found.contains(base)) found.add(base);
                            }
                        } finally {
                            r.close();
                        }
                    } catch (Throwable ignored) {
                    }
                }
            } catch (Throwable t) {
                Log.w("BgSource", "自动检测失败: " + t);
            }
            runOnUiThread(() -> {
                pd.dismiss();
                if (found.isEmpty()) {
                    new android.app.AlertDialog.Builder(HomeActivity.this)
                            .setTitle("自动检测")
                            .setMessage("没有在常见端口找到 MoviePilot 海报墙。\n可以使用「配置同步」用手机扫码填写地址。")
                            .setPositiveButton("知道了", null)
                            .show();
                    return;
                }
                final String[] arr = found.toArray(new String[0]);
                new android.app.AlertDialog.Builder(HomeActivity.this)
                        .setTitle("找到 " + arr.length + " 个 MoviePilot")
                        .setSingleChoiceItems(arr, 0, (d, which) -> {
                            prefs.edit().putString(PREF_MP_URL, arr[which])
                                    .putString(PREF_BG_SOURCE, "mp").apply();
                            if (tvMpUrlValue != null) tvMpUrlValue.setText(arr[which]);
                            if (tvBgSourceValue != null) tvBgSourceValue.setText(bgSourceLabel());
                            loadMoviePilotWallpapers();
                            d.dismiss();
                        })
                        .setNegativeButton("取消", null)
                        .show();
            });
        }).start();
    }

    /** 电视显示二维码，手机扫码后在网页里填写三个地址并发送回来 */
    private void showConfigSyncDialog() {
        final java.util.Map<String, String> defaults = new java.util.LinkedHashMap<>();
        defaults.put("mp_url", mpBaseUrl());
        defaults.put("epg", EpgService.baseUrl(this));
        defaults.put("danmu", prefs.getString("danmu_url", ""));

        final android.app.AlertDialog[] holder = new android.app.AlertDialog[1];
        configServer = new ConfigInputServer();
        int port = configServer.start(defaults, values -> {
            if (values == null) return;
            String mp = trimToNull(values.get("mp_url"));
            String epg = trimToNull(values.get("epg"));
            String danmu = trimToNull(values.get("danmu"));
            if (epg != null && !epg.startsWith("http")) epg = "http://" + epg;
            final String epgFinal = epg;
            android.content.SharedPreferences.Editor ed = prefs.edit();
            if (mp != null) ed.putString(PREF_MP_URL, mp);
            if (danmu != null) ed.putString("danmu_url", danmu);
            ed.apply();
            if (epgFinal != null) EpgService.setBaseUrl(this, epgFinal);
            runOnUiThread(() -> {
                if (tvMpUrlValue != null) tvMpUrlValue.setText(mpBaseUrl().isEmpty() ? "未设置" : mpBaseUrl());
                if (tvBgSourceValue != null) tvBgSourceValue.setText(bgSourceLabel());
                if (tvEpgValue != null) tvEpgValue.setText(shortHost(EpgService.baseUrl(this)));
                if (tvDanmuUrl != null) tvDanmuUrl.setText(prefs.getString("danmu_url", ""));
                Toast.makeText(this, "配置已接收", Toast.LENGTH_SHORT).show();
                if (mp != null && useMoviePilotWallpapers()) loadMoviePilotWallpapers();
                if (holder[0] != null && holder[0].isShowing()) holder[0].dismiss();
            });
        });
        String url = configServer.buildUrl();
        if (port < 0 || url == null) {
            configServer.stop();
            configServer = null;
            Toast.makeText(this, "无法启动配置服务（检查局域网连接）", Toast.LENGTH_LONG).show();
            return;
        }

        android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        int side = dpToPx(20);
        box.setPadding(side, dpToPx(8), side, dpToPx(8));
        android.widget.ImageView qr = new android.widget.ImageView(this);
        int sz = dpToPx(240);
        qr.setImageBitmap(QrCodeUtil.encode(url, sz, 0xFF000000, 0xFFFFFFFF));
        box.addView(qr);
        android.widget.TextView tip = new android.widget.TextView(this);
        tip.setText("用手机扫码，在网页里填写地址后点「发送到电视」。\n地址：" + url);
        tip.setTextSize(13);
        tip.setTextColor(0xFFAAB4C4);
        tip.setGravity(android.view.Gravity.CENTER);
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dpToPx(10);
        box.addView(tip, lp);

        holder[0] = new android.app.AlertDialog.Builder(this)
                .setTitle("配置同步 · 接收")
                .setView(box)
                .setPositiveButton("关闭", null)
                .create();
        holder[0].setOnDismissListener(d -> {
            if (configServer != null) {
                configServer.stop();
                configServer = null;
            }
        });
        holder[0].show();
    }

    private static String trimToNull(String s) {
        if (s == null) return null;
        s = s.trim();
        return s.isEmpty() ? null : s;
    }

    private void showBgSourceDialog() {
        final String[] labels = {"fnOS 影视库（默认）", "MoviePilot 全屏海报墙（TMDB 原图）"};
        int cur = useMoviePilotWallpapers() ? 1 : 0;
        new android.app.AlertDialog.Builder(this)
                .setTitle("海报背景来源")
                .setSingleChoiceItems(labels, cur, (d, which) -> {
                    prefs.edit().putString(PREF_BG_SOURCE, which == 1 ? "mp" : "fn").apply();
                    if (tvBgSourceValue != null) tvBgSourceValue.setText(bgSourceLabel());
                    if (which == 1 && mpBaseUrl().isEmpty()) {
                        d.dismiss();
                        showMpUrlDialog();
                        return;
                    }
                    if (which == 1) loadMoviePilotWallpapers();
                    else {
                        mpWallpapers.clear();
                        backdropIndex = 0;
                        restartBackdropRotation();
                    }
                    d.dismiss();
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    private void showMpUrlDialog() {
        final EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setHint("http://192.168.x.x:3000");
        et.setText(mpBaseUrl());
        et.setInputType(android.text.InputType.TYPE_TEXT_VARIATION_URI);
        int pad = dpToPx(16);
        et.setPadding(pad, dpToPx(8), pad, dpToPx(8));
        new android.app.AlertDialog.Builder(this)
                .setTitle("MoviePilot 地址")
                .setMessage("填 MoviePilot 的访问地址（含端口，不要带 /）。\n优先读取「全屏海报墙」插件的 TMDB 背景大图，失败时退回登录壁纸；无需账号密码。")
                .setView(et)
                .setPositiveButton("保存", (d, which) -> {
                    String u = et.getText().toString().trim();
                    while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
                    prefs.edit().putString(PREF_MP_URL, u).apply();
                    if (tvMpUrlValue != null) tvMpUrlValue.setText(u.isEmpty() ? "未设置" : u);
                    if (tvBgSourceValue != null) tvBgSourceValue.setText(bgSourceLabel());
                    if (u.isEmpty()) {
                        // 没填地址就回到影视库，避免留一个不可用的来源
                        prefs.edit().putString(PREF_BG_SOURCE, "fn").apply();
                        if (tvBgSourceValue != null) tvBgSourceValue.setText(bgSourceLabel());
                    } else {
                        loadMoviePilotWallpapers();
                    }
                })
                .setNegativeButton("取消", (d, which) -> {
                    if (mpBaseUrl().isEmpty()) {
                        prefs.edit().putString(PREF_BG_SOURCE, "fn").apply();
                        if (tvBgSourceValue != null) tvBgSourceValue.setText(bgSourceLabel());
                    }
                })
                .show();
    }

    /**
     * 解析「全屏海报墙」公开数据接口：
     * {"config":{"image_type":"backdrop"}, "items":[{"backdrop_path":"/api/v1/plugin/.../img?url=..."}]}
     * 按 config.image_type 取图（通常 backdrop = TMDB 1920x1080 原图）。
     */
    private java.util.List<String> parsePluginWallData(String body, String base) {
        java.util.List<String> out = new java.util.ArrayList<>();
        try {
            org.json.JSONObject jo = new org.json.JSONObject(body);
            String type = "backdrop";
            org.json.JSONObject cfg = jo.optJSONObject("config");
            if (cfg != null) {
                String t = cfg.optString("image_type", "");
                if ("poster".equals(t) || "logo".equals(t) || "backdrop".equals(t)) type = t;
            }
            org.json.JSONArray items = jo.optJSONArray("items");
            if (items == null) return out;
            for (int i = 0; i < items.length() && out.size() < 30; i++) {
                org.json.JSONObject it = items.optJSONObject(i);
                if (it == null) continue;
                String path = null;
                if ("poster".equals(type)) path = it.optString("poster_path", null);
                if (path == null || path.isEmpty()) path = it.optString("backdrop_path", null);
                if (path == null || path.isEmpty()) path = it.optString("poster_path", null);
                if (path == null || path.trim().isEmpty()) continue;
                path = path.trim();
                if (path.startsWith("/")) path = base + path;
                if (path.startsWith("http://") || path.startsWith("https://") && !out.contains(path)) {
                    if (!out.contains(path)) out.add(path);
                }
            }
        } catch (Throwable t) {
            Log.w("BgSource", "public-data 解析失败: " + t);
        }
        return out;
    }

    /**
     * 从插件页（HTML）或接口（JSON）里抠出图片地址。插件页是给浏览器直接打开的全屏页，
     * 返回的是 HTML，所以两种格式都兼容；地址支持绝对路径和以 / 开头的站内路径。
     */
    private java.util.List<String> parseWallpaperUrls(String body, String base) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (body == null || body.isEmpty()) return out;
        java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();

        // 1) JSON：data / wallpapers / images 数组，元素可能是字符串或含 url/image/path 的对象
        try {
            org.json.JSONObject jo = new org.json.JSONObject(body);
            org.json.JSONArray arr = jo.optJSONArray("data");
            if (arr == null) arr = jo.optJSONArray("wallpapers");
            if (arr == null) arr = jo.optJSONArray("images");
            if (arr == null && jo.has("url")) arr = new org.json.JSONArray().put(jo);
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    Object o = arr.opt(i);
                    String u = null;
                    if (o instanceof String) u = (String) o;
                    else if (o instanceof org.json.JSONObject) {
                        org.json.JSONObject item = (org.json.JSONObject) o;
                        u = item.optString("url", null);
                        if (u == null || u.isEmpty()) u = item.optString("image", null);
                        if (u == null || u.isEmpty()) u = item.optString("backdrop", null);
                        if (u == null || u.isEmpty()) u = item.optString("path", null);
                    }
                    if (u != null && !u.trim().isEmpty()) seen.add(u.trim());
                }
            }
        } catch (Throwable ignored) {
            // 不是 JSON，走 HTML 解析
        }

        // 2) HTML：图片链接 / background-image / srcset 等
        if (seen.isEmpty()) {
            java.util.regex.Pattern p = java.util.regex.Pattern.compile(
                    "(?:https?:)?//[^ \"'<>]+?[.](?:jpg|jpeg|png|webp)(?:[?][^ \"'<>]*)?",
                    java.util.regex.Pattern.CASE_INSENSITIVE);
            java.util.regex.Matcher m = p.matcher(body);
            while (m.find() && seen.size() < 60) seen.add(m.group());
            java.util.regex.Pattern p2 = java.util.regex.Pattern.compile(
                    "/api/v1/(?:system/img|plugin/[^ \"'`<>]+)[^ \"'`<>]*",
                    java.util.regex.Pattern.CASE_INSENSITIVE);
            m = p2.matcher(body);
            while (m.find() && seen.size() < 60) seen.add(m.group());
        }

        java.util.List<String> preferred = new java.util.ArrayList<>();
        java.util.List<String> others = new java.util.ArrayList<>();
        for (String u : seen) {
            if (u.startsWith("//")) u = "http:" + u;
            else if (u.startsWith("/")) u = base + u;
            else if (!u.startsWith("http://") && !u.startsWith("https://")) continue;
            String low = u.toLowerCase(java.util.Locale.US);
            // 图标 / 小缩略图跳过，避免又拿回 500px 的糊图
            if (low.contains("w500") || low.contains("w300") || low.contains("w780")
                    || low.contains("logo") || low.contains("avatar") || low.contains("favicon")
                    || low.contains("icon")) continue;
            if (low.contains("image.tmdb.org") || low.contains("backdrop")
                    || low.contains("/api/v1/system/img") || low.contains("wallpaper")) {
                if (!preferred.contains(u)) preferred.add(u);
            } else if (!others.contains(u)) {
                others.add(u);
            }
        }
        out.addAll(preferred);
        for (String u : others) {
            if (out.size() >= 30) break;
            out.add(u);
        }
        if (out.size() > 30) return new java.util.ArrayList<>(out.subList(0, 30));
        return out;
    }

    /**
     * MoviePilot 登录页壁纸接口：GET /api/v1/login/wallpapers?count=50
     * 返回 data: [图片地址...]，无需 token。取到后作为背景轮换池（TMDB 原图）。
     */
    private void loadMoviePilotWallpapers() {
        final String base = mpBaseUrl();
        if (base.isEmpty()) return;
        // 优先用插件公开数据接口（TMDB 原图地址），再退回展示页 / 登录壁纸接口
        final String[] urls = {
                base + "/api/v1/plugin/FullScreenPosterWall/public-data",
                base + "/api/v1/plugin/FullScreenPosterWall/lan-wall",
                base + "/api/v1/plugin/FullScreenPosterWall/lam-wall",
                base + "/api/v1/login/wallpapers?count=50"
        };
        okhttp3.OkHttpClient c = apiManager != null ? apiManager.getClient() : new okhttp3.OkHttpClient();
        final java.util.List<String> got = new java.util.ArrayList<>();
        c.newCall(new okhttp3.Request.Builder().url(urls[0]).build()).enqueue(new okhttp3.Callback() {
            @Override
            public void onResponse(okhttp3.Call call, okhttp3.Response response) {
                try {
                    if (response.isSuccessful() && response.body() != null) {
                        got.addAll(parsePluginWallData(response.body().string(), base));
                    }
                } catch (Throwable t) {
                    Log.w("BgSource", "海报墙数据接口失败: " + t);
                } finally {
                    response.close();
                }
                for (int i = 1; i < urls.length && got.isEmpty(); i++) {
                    try {
                        okhttp3.Response r = c.newCall(new okhttp3.Request.Builder()
                                .url(urls[i]).build()).execute();
                        try {
                            if (r.isSuccessful() && r.body() != null) {
                                got.addAll(parseWallpaperUrls(r.body().string(), base));
                            }
                        } finally {
                            r.close();
                        }
                    } catch (Throwable t) {
                        Log.w("BgSource", "壁纸来源 " + i + " 失败: " + t);
                    }
                }
                mpWallpapers.clear();
                mpWallpapers.addAll(got);
                runOnUiThread(() -> {
                    if (!useMoviePilotWallpapers()) return;
                    if (got.isEmpty()) {
                        Toast.makeText(HomeActivity.this, "MoviePilot 壁纸不可用，暂用影视库海报", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(HomeActivity.this, "已载入 " + got.size() + " 张 MoviePilot 高清壁纸", Toast.LENGTH_SHORT).show();
                        backdropIndex = 0;
                        restartBackdropRotation();
                    }
                });
            }

            @Override
            public void onFailure(okhttp3.Call call, java.io.IOException e) {
                runOnUiThread(() -> Toast.makeText(HomeActivity.this,
                        "连不上 MoviePilot，暂用影视库海报", Toast.LENGTH_SHORT).show());
            }
        });
    }

    /** 轮换间隔（秒），0 = 不轮换，默认 15 秒 */
    private int backdropRotateSeconds() {
        try {
            return Integer.parseInt(prefs.getString(PREF_BACKDROP_ROTATE, "15"));
        } catch (Exception e) {
            return 15;
        }
    }

    /** 往候选池里加一条（按 guid 去重，最多 12 条，够轮换一轮） */
    private void addToBackdropPool(PlayListItem item) {
        if (item == null || item.guid == null) return;
        if (backdropPool.size() >= 12) return;
        for (PlayListItem p : backdropPool) {
            if (item.guid.equals(p.guid)) return;
        }
        backdropPool.add(item);
    }

    /** 切下一张背景 */
    private void rotateBackdrop() {
        if (!backdropEnabled()) return;
        if (useMoviePilotWallpapers() && !mpWallpapers.isEmpty()) {
            posterBackdrop.showPoster(mpWallpapers.get(backdropIndex % mpWallpapers.size()));
            backdropIndex++;
            return;
        }
        if (backdropPool.isEmpty()) return;
        PlayListItem item = backdropPool.get(backdropIndex % backdropPool.size());
        backdropIndex++;
        applyBackdropFor(item);
    }

    private void scheduleBackdropRotation() {
        bgHandler.removeCallbacks(bgTick);
        int sec = backdropRotateSeconds();
        if (!backdropEnabled() || sec <= 0) return;
        bgHandler.postDelayed(bgTick, sec * 1000L);
    }

    /** 重新开始轮换：立刻换一张，然后按设置的间隔继续 */
    private void restartBackdropRotation() {
        bgHandler.removeCallbacks(bgTick);
        if (!backdropEnabled()) return;
        if (!backdropPool.isEmpty()) rotateBackdrop();
        scheduleBackdropRotation();
    }

    /** 接口给的 16:9 背景大图路径（媒体库元数据里就有，有则优先用，构图比竖版海报好得多） */
    private final java.util.Map<String, String> backdropPathCache = new java.util.HashMap<>();
    private final java.util.Set<String> backdropPathLoading = new java.util.HashSet<>();

    /** 把当前主视觉的图交给背景层（同图会自己跳过） */
    private void applyBackdropFor(PlayListItem item) {
        if (item == null) return;
        if (useMoviePilotWallpapers() && !mpWallpapers.isEmpty()) return;
        lastBackdropItem = item;
        if (posterBackdrop == null || !backdropEnabled()) return;

        String path = item.guid == null ? null : backdropPathCache.get(item.guid);
        if (path == null && item.guid != null) {
            requestBackdropPath(item);          // 异步补一张横版背景，先用海报顶上
            path = heroPosterPath(item);
            String posterUrl = makePosterUrl(path, 1280);
            if (posterUrl != null) posterBackdrop.showPoster(posterUrl);
            return;
        }
        String url = makePosterUrl(path, 1920);
        if (url != null) posterBackdrop.showPoster(url);
    }

    /** 详情接口里带 backdrops（16:9 背景大图），每个条目只问一次 */
    private void requestBackdropPath(final PlayListItem item) {
        if (item == null || item.guid == null) return;
        if (!backdropPathLoading.add(item.guid)) return;
        java.util.Map<String, String> body = new java.util.HashMap<>();
        body.put("item_guid", item.guid);
        apiManager.getApi().getPlayInfo(body).enqueue(new Callback<ApiResponse<PlayInfoResponse>>() {
            @Override
            public void onResponse(Call<ApiResponse<PlayInfoResponse>> call,
                                   Response<ApiResponse<PlayInfoResponse>> response) {
                backdropPathLoading.remove(item.guid);
                try {
                    if (!response.isSuccessful() || response.body() == null
                            || response.body().data == null || response.body().data.item == null) return;
                    String bd = response.body().data.item.backdrops;
                    if (bd == null || bd.trim().isEmpty()) return;
                    backdropPathCache.put(item.guid, bd.trim());
                    // 还是当前主视觉就立刻换上横版背景
                    if (lastBackdropItem != null && item.guid.equals(lastBackdropItem.guid)) {
                        String url = makePosterUrl(bd.trim(), 1920);
                        if (url != null && posterBackdrop != null) posterBackdrop.showPoster(url);
                    }
                } catch (Throwable ignored) {
                }
            }
            @Override
            public void onFailure(Call<ApiResponse<PlayInfoResponse>> call, Throwable t) {
                backdropPathLoading.remove(item.guid);
            }
        });
    }

    private void toggleBackdrop() {
        boolean on = !backdropEnabled();
        prefs.edit().putString(PREF_BACKDROP, on ? "1" : "0").apply();
        tvBackdropValue.setText(on ? "开启" : "关闭");
        if (posterBackdrop != null) {
            posterBackdrop.setEnabledState(on);
            posterBackdrop.setVisibility(on ? View.VISIBLE : View.GONE);
        }
        if (on) {
            backdropIndex = 0;
            restartBackdropRotation();   // 立刻补一张，然后按间隔继续
        } else {
            bgHandler.removeCallbacks(bgTick);
        }
        Toast.makeText(this, on ? "海报背景：开启" : "海报背景：关闭", Toast.LENGTH_SHORT).show();
    }

    private void setupSettings() {
        tvSettingUsername.setText("用户名: " + prefs.getString("user", ""));
        String d = prefs.getString(PREF_DECODER, "hardware");
        tvDecoderValue.setText("hardware".equals(d) ? "硬解" : "软解");
        rlDecoderSetting.setOnClickListener(v -> toggleDecoder());

        // 外观：海报背景开关 + 轮换间隔
        if (tvBackdropValue != null) tvBackdropValue.setText(backdropEnabled() ? "开启" : "关闭");
        if (rlBackdrop != null) rlBackdrop.setOnClickListener(v -> toggleBackdrop());
        if (tvBackdropBlurValue != null) tvBackdropBlurValue.setText(blurLabel());
        if (rlBackdropBlur != null) rlBackdropBlur.setOnClickListener(v -> showBlurDialog());
        if (tvBackdropRotateValue != null) tvBackdropRotateValue.setText(rotateLabel());
        if (rlBackdropRotate != null) rlBackdropRotate.setOnClickListener(v -> showRotateDialog());
        if (tvBgSourceValue != null) tvBgSourceValue.setText(bgSourceLabel());
        if (rlBgSource != null) rlBgSource.setOnClickListener(v -> showBgSourceDialog());
        if (rlAutoDetectMp != null) rlAutoDetectMp.setOnClickListener(v -> autoDetectMoviePilot());
        if (rlConfigSync != null) rlConfigSync.setOnClickListener(v -> showConfigSyncDialog());
        if (tvMpUrlValue != null) tvMpUrlValue.setText(mpBaseUrl().isEmpty() ? "未设置" : mpBaseUrl());
        if (rlMpUrl != null) rlMpUrl.setOnClickListener(v -> showMpUrlDialog());

        // 弹幕服务器
        String danmuUrl = prefs.getString("danmu_url", "");
        if (danmuUrl.isEmpty()) {
            String host = prefs.getString("host", "");
            host = host.replaceAll("^https?://", "").replaceAll("/.*$", "").replaceAll(":\\d+$", "");
            danmuUrl = "http://" + host + ":9321";
        }
        tvDanmuUrl.setText(danmuUrl);
        rlDanmuSetting.setOnClickListener(v -> {
            android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this);
            b.setTitle("弹幕服务器地址");
            final android.widget.EditText input = new android.widget.EditText(this);
            input.setText(tvDanmuUrl.getText());
            input.setSelection(input.getText().length());
            b.setView(input);
            b.setPositiveButton("保存", (dialog, which) -> {
                String val = input.getText().toString().trim();
                if (!val.isEmpty()) {
                    prefs.edit().putString("danmu_url", val).apply();
                    tvDanmuUrl.setText(val);
                }
            });
            b.setNegativeButton("重置", (dialog, which) -> {
                prefs.edit().remove("danmu_url").apply();
                String host = prefs.getString("host", "");
                host = host.replaceAll("^https?://", "").replaceAll("/.*$", "").replaceAll(":\\d+$", "");
                tvDanmuUrl.setText("http://" + host + ":9321");
            });
            b.show();
        });

        // 节目单 / 台标数据源
        addEpgSourceRow();

        // 快进退步长
        final int[] savedStep = {prefs.getInt("seek_step", 10)};
        tvSeekStepValue.setText(savedStep[0] + "s");
        rlSeekStep.setOnClickListener(v -> {
            android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this);
            b.setTitle("快进退步长（秒）");
            final android.widget.EditText input = new android.widget.EditText(this);
            input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            input.setText(String.valueOf(savedStep[0]));
            input.setSelection(input.getText().length());
            b.setView(input);
            b.setPositiveButton("保存", (dialog, which) -> {
                try {
                    int val = Integer.parseInt(input.getText().toString().trim());
                    if (val < 1) val = 1;
                    if (val > 300) val = 300;
                    prefs.edit().putInt("seek_step", val).apply();
                    tvSeekStepValue.setText(val + "s");
                    savedStep[0] = val;
                } catch (Exception ignored) {}
            });
            b.setNegativeButton("取消", null);
            b.show();
        });

        // 缓冲时间
        final int[] savedBuffer = {prefs.getInt("buffer_time", 30)};
        tvBufferTimeValue.setText(savedBuffer[0] + "s");
        rlBufferTime.setOnClickListener(v -> {
            android.app.AlertDialog.Builder b2 = new android.app.AlertDialog.Builder(this);
            b2.setTitle("缓冲时间（秒）");
            final android.widget.EditText input2 = new android.widget.EditText(this);
            input2.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            input2.setText(String.valueOf(savedBuffer[0]));
            input2.setSelection(input2.getText().length());
            b2.setView(input2);
            b2.setPositiveButton("保存", (dialog, which) -> {
                try {
                    int val = Integer.parseInt(input2.getText().toString().trim());
                    if (val < 5) val = 5;
                    if (val > 300) val = 300;
                    prefs.edit().putInt("buffer_time", val).apply();
                    tvBufferTimeValue.setText(val + "s");
                    savedBuffer[0] = val;
                } catch (Exception ignored) {}
            });
            b2.setNegativeButton("取消", null);
            b2.show();
        });

        apiManager.getApi().getUserInfo().enqueue(new Callback<ApiResponse<UserInfoResponse>>() {
            @Override
            public void onResponse(Call<ApiResponse<UserInfoResponse>> call,
                                   Response<ApiResponse<UserInfoResponse>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().code == 0
                        && response.body().data != null) {
                    tvSettingUsername.setText("用户名: " + response.body().data.getDisplayName());
                }
            }
            @Override public void onFailure(Call<ApiResponse<UserInfoResponse>> call, Throwable t) {}
        });
    }


    private void toggleDecoder() {
        String cur = prefs.getString(PREF_DECODER, "hardware");
        if ("hardware".equals(cur)) {
            prefs.edit().putString(PREF_DECODER, "software").apply();
            tvDecoderValue.setText("软解");
            Toast.makeText(this, "解码: 软解 (CPU)", Toast.LENGTH_SHORT).show();
        } else {
            prefs.edit().putString(PREF_DECODER, "hardware").apply();
            tvDecoderValue.setText("硬解");
            Toast.makeText(this, "解码: 硬解 (GPU)", Toast.LENGTH_SHORT).show();
        }
    }


    // ==================== 问题反馈 ====================


    private void setupFeedback() {
        btnFeedback.setOnClickListener(v -> {
            if (!AppConfig.hasRepo()) {
                new android.app.AlertDialog.Builder(this)
                        .setTitle("问题反馈")
                        .setMessage("这个版本还没有配置反馈仓库。\n\n"
                                + "可以先在「设置 → 导出日志」导出 fntv.log，"
                                + "把日志和问题描述一起发给开发者。")
                        .setPositiveButton("分享日志", (d, w) -> shareLog())
                        .setNegativeButton("关闭", null)
                        .show();
                return;
            }
            final String url = AppConfig.issuesUrl();
            new android.app.AlertDialog.Builder(this)
                    .setTitle("问题反馈")
                    .setMessage("反馈问题 / 提建议请到本仓库的 GitHub Issues：\n" + url
                            + "\n\n建议先在「设置 → 导出日志」导出 fntv.log 一起附上。")
                    .setPositiveButton("打开", (dialog, which) -> {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)));
                        } catch (Exception ignored) {
                        }
                    })
                    .setNeutralButton("复制链接", (dialog, which) -> {
                        android.content.ClipboardManager cm = (android.content.ClipboardManager)
                                getSystemService(CLIPBOARD_SERVICE);
                        cm.setText(url);
                        Toast.makeText(this, "链接已复制", Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton("关闭", null)
                    .show();
        });
    }


    // ==================== 开源许可 ====================


    private void setupOpenSource() {
        if (btnOpenSource == null) return;
        btnOpenSource.setOnClickListener(v -> showOpenSourceDialog());
    }

    private void showOpenSourceDialog() {
        String ver = "";
        try {
            ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        String msg = AppConfig.APP_NAME + " v" + ver + "\n\n"
                + "本程序是自由软件，依据 GNU 通用公共许可证第 3 版（GPL-3.0）发布："
                + "可自由使用、修改与再分发，再分发时须沿用同一许可证并保留版权声明。"
                + "完整条款随安装包提供，可点「许可证全文」查看。\n\n"
                + "上游项目（均为 GPL-3.0）\n"
                + "· tianlmm/fnos_tv_danmu\n"
                + "· rgcaafe/fnos_tv_danmu\n"
                + "本项目在上游基础上二次开发，原始版权归原作者所有。\n\n"
                + "第三方组件\n"
                + "· ExoPlayer 2.18.7 — Apache-2.0\n"
                + "· Jellyfin ExoPlayer FFmpeg 扩展 — LGPL-2.1\n"
                + "· ZXing 3.5.3 — Apache-2.0\n"
                + "· AndroidX / Material — Apache-2.0\n"
                + "· Retrofit / OkHttp / Gson — Apache-2.0\n\n"
                + "本程序为第三方客户端，与飞牛官方无关，"
                + "不提供、不存储、不分发任何影视内容。\n\n"
                + "源码与修改记录：" + AppConfig.repoUrl();
        new android.app.AlertDialog.Builder(this)
                .setTitle("开源许可")
                .setMessage(msg)
                .setPositiveButton("查看源码", (d, w) -> openUrl(AppConfig.repoUrl()))
                .setNeutralButton("许可证全文", (d, w) -> showLicenseText())
                .setNegativeButton("关闭", null)
                .show();
    }

    /** 展示随包分发的 NOTICE + GPL-3.0 全文（assets 内，保证离线可读） */
    private void showLicenseText() {
        String text = readAsset("NOTICE.txt") + "\n\n"
                + "────────────────────────────────────────\n\n"
                + readAsset("LICENSE.txt");
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(11);
        tv.setTextColor(getResources().getColor(R.color.text_secondary));
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        tv.setPadding(pad, pad, pad, pad);
        ScrollView sv = new ScrollView(this);
        // 电视端：让滚动容器自己拿焦点，遥控器上下键才能翻页
        sv.setFocusable(true);
        sv.setFocusableInTouchMode(false);
        sv.addView(tv, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new android.app.AlertDialog.Builder(this)
                .setTitle("许可证全文")
                .setView(sv)
                .setPositiveButton("关闭", null)
                .show();
    }

    private String readAsset(String name) {
        java.io.InputStream in = null;
        try {
            in = getAssets().open(name);
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), "UTF-8");
        } catch (Exception e) {
            return "（读取 " + name + " 失败）";
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignored) {}
        }
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "没有可打开链接的应用", Toast.LENGTH_SHORT).show();
        }
    }


    // ==================== 登出 ====================


    private void setupLogout() {
        btnLogout.setOnClickListener(v -> logout());
    }


    private void logout() {
        apiManager.setToken(null);
        Toast.makeText(this, "已退出", Toast.LENGTH_SHORT).show();
        Intent intent = new Intent(this, MainActivity.class);
        intent.putExtra("skip_auto_login", true);
        startActivity(intent);
        finish();
    }


    // ==================== 工具 ====================


    private void clearContainer(LinearLayout c, TextView l, TextView e) {
        l.setVisibility(View.GONE);
        e.setVisibility(View.GONE);
        for (int i = c.getChildCount() - 1; i >= 0; i--) {
            View v = c.getChildAt(i);
            if (v != l && v != e) c.removeView(v);
        }
    }


    private View makeSpacer(int h) {
        View v = new View(HomeActivity.this);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, h));
        return v;
    }


    private String formatDuration(long sec) {
        if (sec <= 0) return "";
        long s = sec % 60;
        long m = (sec / 60) % 60;
        long h = sec / 3600;
        if (h > 0) return h + "h" + m + "m" + s + "s";
        return m + "分" + s + "秒";
    }

    /** 逐张加载图片 */

    private void loadImagesLazily(ViewGroup container, int index) {
        List<ImageView> targets = new ArrayList<>();
        collectImageViews(container, targets);
        if (targets.isEmpty() || index >= targets.size()) return;

        ImageView iv = targets.get(index);
        Object tag = iv.getTag();
        if (tag instanceof String) {
            String url = (String) tag;
            if (url.startsWith("http")) {
                SimpleImageLoader.load(url, iv, apiManager.getClient());
            }
        }
        final int next = index + 1;
        if (next < targets.size()) {
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override
                public void run() { loadImagesLazily(container, next); }
            }, 35);
        }
    }


    private void collectImageViews(ViewGroup parent, List<ImageView> out) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child instanceof ImageView) {
                out.add((ImageView) child);
            } else if (child instanceof ViewGroup) {
                collectImageViews((ViewGroup) child, out);
            }
        }
    }


    // ==================== 直播频道 ====================


    /** 加载直播频道（total>0 则显示预览区） */
    private void loadLiveChannels() {
        try {
            ItemListRequest liveReq = ItemListRequest.browseLiveChannels();
            Log.d("LiveChannel", "请求体: " + new com.google.gson.Gson().toJson(liveReq));
            Log.d("LiveChannel", "loadLiveChannels 开始请求...");
            apiManager.getApi().getItemList(liveReq).enqueue(new Callback<ApiResponse<ItemListResponse>>() {
                @Override
                public void onResponse(Call<ApiResponse<ItemListResponse>> call,
                                       Response<ApiResponse<ItemListResponse>> response) {
                    try {
                        Log.d("LiveChannel", "响应 code=" + response.code()
                                + " isSuccessful=" + response.isSuccessful());
                        // 打印请求信息
                        okhttp3.Request req = call.request();
                        Log.d("LiveChannel", "请求URL: " + req.url());
                        Log.d("LiveChannel", "请求Method: " + req.method());
                        Log.d("LiveChannel", "请求Headers:");
                        for (int i = 0; i < req.headers().size(); i++) {
                            Log.d("LiveChannel", "  " + req.headers().name(i) + ": " + req.headers().value(i));
                        }
                        if (response.body() != null) {
                            Log.d("LiveChannel", "body code=" + response.body().code
                                    + " msg=" + response.body().msg
                                    + " data=" + new com.google.gson.Gson().toJson(response.body()));
                        } else {
                            Log.w("LiveChannel", "body=null");
                        }
                        if (!response.isSuccessful() || response.body() == null || response.body().code != 0
                                || response.body().data == null || response.body().data.list == null
                                || response.body().data.list.isEmpty()) return;
                        List<PlayListItem> items = response.body().data.list;
                        int total = response.body().data.total;
                        Log.d("LiveChannel", "直播频道: total=" + total + " items=" + items.size());
                        if (total > 0) {
                            List<PlayListItem> preview = items.size() > 20 ? items.subList(0, 20) : items;
                            fillLiveChannelPreview(preview, total);
                        }
                    } catch (Exception e) {
                        Log.e("LiveChannel", "onResponse 异常", e);
                    }
                }
                @Override
                public void onFailure(Call<ApiResponse<ItemListResponse>> call, Throwable t) {
                    Log.e("LiveChannel", "请求失败: " + t.getMessage(), t);
                }
            });
        } catch (Exception e) {
            Log.e("LiveChannel", "loadLiveChannels 异常", e);
        }
    }

    /** 填充直播频道预览区（先移除旧的再添加） */
    private void fillLiveChannelPreview(List<PlayListItem> items, int total) {
        // 移除已有的直播频道区域
        for (int i = moviesContainer.getChildCount() - 1; i >= 0; i--) {
            View v = moviesContainer.getChildAt(i);
            if (v instanceof LinearLayout && "live_channel".equals(v.getTag())) {
                moviesContainer.removeView(v);
            }
        }

        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setTag("live_channel");
        section.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ── 标题行 ──
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setPadding(sidePad(), dpToPx(isLandscape() ? 26 : 18), sidePad(), dpToPx(6));
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setMinimumHeight(dpToPx(44));
        headerRow.setId(View.generateViewId());

        TextView header = new TextView(this);
        header.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        header.setText("直播频道");
        header.setTextColor(getResources().getColor(R.color.text_primary));
        header.setTextSize(sectionTitleSize());
        header.setTypeface(Typeface.DEFAULT_BOLD);
        headerRow.addView(header);

        Button viewAll = new Button(this);
        viewAll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(38)));
        viewAll.setBackgroundResource(R.drawable.bg_action_chip);
        viewAll.setText("全部频道 ›");
        viewAll.setTextColor(getResources().getColor(R.color.text_secondary));
        viewAll.setTextSize(14);
        viewAll.setFocusable(true);
        viewAll.setId(View.generateViewId());
        viewAll.setPadding(dpToPx(18), 0, dpToPx(18), 0);
        viewAll.setOnClickListener(v -> browseLiveChannels());
        viewAll.setOnFocusChangeListener((v, hasFocus) -> {
            viewAll.setTextColor(hasFocus ? 0xFF000000 : getResources().getColor(R.color.text_secondary));
        });
        headerRow.addView(viewAll);
        section.addView(headerRow);

        // ── 横向滚动卡片预览（和其他媒体库预览一致的高度）──
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        hsv.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
        hsv.setClipToPadding(false);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(sidePad() - dpToPx(6), dpToPx(6), sidePad(), dpToPx(16));

        // 焦点链：卡片 ↑ 到查看全部按钮，↓ 到底部菜单栏
        int liveCardW = isLandscape()
                ? (int) Math.min(dpToPx(300), getResources().getDisplayMetrics().widthPixels * 0.19f)
                : dpToPx(168);
        for (int i = 0; i < items.size(); i++) {
            View card = makeLiveChannelCard(items.get(i), liveCardW);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    liveCardW, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dpToPx(14);
            card.setLayoutParams(lp);
            card.setNextFocusUpId(viewAll.getId());
            card.setNextFocusDownId(panelMovies.getId());
            row.addView(card);
        }

        hsv.addView(row);
        section.addView(hsv);
        section.addView(makeSpacer(16));

        // 插入到 moviesContainer
        moviesContainer.addView(section);
    }

    /** 直播频道卡片（和其他卡片样式一致，图片区域空白） */
    // ==================== 直播频道（台标 + 节目单） ====================

    /**
     * 频道卡：台标 + 频道名 + 正在播 + 进度 + 下一档。
     * 台标和节目单来自 EpgService（飞牛接口本身不提供），取不到就退化成文字徽标。
     * 长按 OK 打开全天节目单。
     */
    private View makeLiveChannelCard(PlayListItem item, int cardW) {
        final String rawName = item.title != null && !item.title.isEmpty() ? item.title : "未知频道";
        final boolean tv = isLandscape();

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_media_card);
        card.setFocusable(true);
        card.setClipChildren(false);
        card.setTag(item);

        // ── 台标区 ──
        FrameLayout box = new FrameLayout(this);
        int boxH = Math.max(dpToPx(tv ? 92 : 62), Math.round(cardW * 0.56f));
        box.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, boxH));
        android.graphics.drawable.GradientDrawable boxBg = new android.graphics.drawable.GradientDrawable();
        boxBg.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        boxBg.setColor(0xFF101114);
        boxBg.setCornerRadius(dpToPx(6));
        box.setBackground(boxBg);
        card.addView(box);

        // 台标取不到时的文字兜底
        final TextView badge = new TextView(this);
        badge.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        String core = EpgService.normalize(rawName);
        if (core.isEmpty()) core = rawName;
        if (core.length() > 4) core = core.substring(0, 4);
        badge.setText(core);
        badge.setTextColor(0xFF6A7078);
        badge.setTextSize(tv ? 19 : 14);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(badge);

        final ImageView logo = new ImageView(this);
        int pad = Math.round(cardW * 0.15f);
        FrameLayout.LayoutParams logoLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        logoLp.setMargins(pad, pad, pad, pad);
        logo.setLayoutParams(logoLp);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setVisibility(View.INVISIBLE);
        box.addView(logo);

        // ── 频道名 ──
        final TextView name = new TextView(this);
        name.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        name.setMarqueeRepeatLimit(-1);
        name.setTextSize(tv ? 15 : 13);
        name.setTextColor(getResources().getColor(R.color.text_primary));
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setPadding(0, dpToPx(6), 0, 0);
        name.setText(rawName);
        card.addView(name);

        // ── 正在播 ──
        final TextView nowTv = new TextView(this);
        nowTv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        nowTv.setSingleLine(true);
        nowTv.setEllipsize(TextUtils.TruncateAt.END);
        nowTv.setTextSize(tv ? 12 : 11);
        nowTv.setTextColor(0xFF9AA0A6);
        nowTv.setPadding(0, dpToPx(2), 0, 0);
        nowTv.setText("节目单加载中…");
        card.addView(nowTv);

        // ── 进度条 ──
        final LinearLayout pbar = new LinearLayout(this);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(3));
        pLp.topMargin = dpToPx(5);
        pbar.setLayoutParams(pLp);
        pbar.setOrientation(LinearLayout.HORIZONTAL);
        pbar.setWeightSum(100);
        pbar.setBackgroundColor(0xFF2A2C30);
        card.addView(pbar);

        // ── 下一档 ──
        final TextView nextTv = new TextView(this);
        nextTv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        nextTv.setSingleLine(true);
        nextTv.setEllipsize(TextUtils.TruncateAt.END);
        nextTv.setTextSize(tv ? 11 : 10);
        nextTv.setTextColor(0xFF5F646B);
        nextTv.setPadding(0, dpToPx(4), 0, 0);
        nextTv.setText(" ");
        card.addView(nextTv);

        // 台标
        EpgService.loadLogo(this, rawName, new EpgService.LogoCallback() {
            @Override
            public void onLogo(android.graphics.Bitmap bmp) {
                if (bmp == null) return;
                logo.setImageBitmap(bmp);
                logo.setVisibility(View.VISIBLE);
                badge.setVisibility(View.GONE);
            }
        });

        // 节目单
        EpgService.loadToday(this, rawName, new EpgService.Callback() {
            @Override
            public void onResult(EpgService.Day day) {
                if (card.getParent() == null) return;
                if (day == null || day.programs.isEmpty()) {
                    nowTv.setText("没有取到节目单");
                    nextTv.setText(" ");
                    return;
                }
                EpgService.Program now = EpgService.now(day);
                EpgService.Program next = EpgService.next(day);
                if (now != null) {
                    nowTv.setText(now.start + "  " + now.title);
                    int pct = EpgService.progressPercent(now);
                    pbar.removeAllViews();
                    if (pct > 0) {
                        View f = new View(HomeActivity.this);
                        f.setLayoutParams(new LinearLayout.LayoutParams(
                                0, ViewGroup.LayoutParams.MATCH_PARENT, pct));
                        f.setBackgroundColor(0xFFE50914);
                        pbar.addView(f);
                    }
                    if (pct < 100) {
                        View r = new View(HomeActivity.this);
                        r.setLayoutParams(new LinearLayout.LayoutParams(
                                0, ViewGroup.LayoutParams.MATCH_PARENT, 100 - pct));
                        r.setBackgroundColor(0x00000000);
                        pbar.addView(r);
                    }
                } else {
                    nowTv.setText("今日节目已结束");
                }
                if (next != null) {
                    nextTv.setText("下一档  " + next.start + "  " + next.title);
                }
            }
        });

        card.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean f) {
                v.animate().scaleX(f ? 1.05f : 1f).scaleY(f ? 1.05f : 1f).setDuration(140).start();
                name.setSelected(f);
            }
        });

        card.setOnClickListener(v -> {
            PlayListItem it = (PlayListItem) card.getTag();
            launchPlayer(it.guid, it.title, "", 0, null, "LiveChannel", 0, 0, it.parentGuid);
        });
        card.setLongClickable(true);
        card.setOnLongClickListener(v -> {
            showChannelEpg((PlayListItem) card.getTag());
            return true;
        });
        return card;
    }

    /** 兼容旧调用 */
    private View makeLiveChannelCard(PlayListItem item) {
        return makeLiveChannelCard(item, isLandscape() ? dpToPx(240) : dpToPx(170));
    }

    /** 全天节目单弹窗：正在播高亮并自动定位，遥控器可上下走 */
    private void showChannelEpg(final PlayListItem item) {
        final String rawName = item.title != null && !item.title.isEmpty() ? item.title : "直播频道";
        final String name = EpgService.normalize(rawName);

        final android.app.Dialog dlg = new android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);
        root.setPadding(sidePad(), dpToPx(26), sidePad(), dpToPx(20));

        TextView title = new TextView(this);
        title.setText(name);
        title.setTextSize(sectionTitleSize() + 6);
        title.setTextColor(0xFFFFFFFF);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText(EpgService.todayLabel() + "  ·  节目单");
        sub.setTextSize(isLandscape() ? 14 : 12);
        sub.setTextColor(0xFF8A8F96);
        sub.setPadding(0, dpToPx(4), 0, dpToPx(14));
        root.addView(sub);

        Button play = new Button(this);
        LinearLayout.LayoutParams playLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(48));
        playLp.bottomMargin = dpToPx(14);
        play.setLayoutParams(playLp);
        android.graphics.drawable.GradientDrawable btnBg = new android.graphics.drawable.GradientDrawable();
        btnBg.setColor(0xFFFFFFFF);
        btnBg.setCornerRadius(dpToPx(4));
        play.setBackground(btnBg);
        play.setText("▶  观看直播");
        play.setTextColor(0xFF000000);
        play.setTextSize(isLandscape() ? 16 : 14);
        play.setFocusable(true);
        play.setPadding(dpToPx(26), 0, dpToPx(26), 0);
        play.setOnClickListener(v -> {
            dlg.dismiss();
            launchPlayer(item.guid, item.title, "", 0, null, "LiveChannel", 0, 0, item.parentGuid);
        });
        root.addView(play);

        final ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        root.addView(sv);

        dlg.setContentView(root);
        dlg.show();
        android.view.Window w = dlg.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF000000));
        }

        EpgService.Day cached = EpgService.cached(rawName);
        if (cached != null) {
            renderEpgRows(list, sv, cached);
        } else {
            TextView loading = new TextView(this);
            loading.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(80)));
            loading.setGravity(Gravity.CENTER);
            loading.setText("正在获取节目单…");
            loading.setTextColor(0xFF8A8F96);
            loading.setTextSize(14);
            list.addView(loading);
        }

        EpgService.loadToday(this, rawName, new EpgService.Callback() {
            @Override
            public void onResult(EpgService.Day day) {
                if (!dlg.isShowing()) return;
                if (day == null || day.programs.isEmpty()) {
                    if (list.getChildCount() == 1 && list.getChildAt(0) instanceof TextView) {
                        ((TextView) list.getChildAt(0)).setText("没有取到该频道的节目单");
                    }
                    return;
                }
                list.removeAllViews();
                renderEpgRows(list, sv, day);
            }
        });

        play.requestFocus();
    }

    private void renderEpgRows(LinearLayout list, final ScrollView sv, EpgService.Day day) {
        int nowMin = EpgService.nowMinutes();
        EpgService.Program current = EpgService.now(day);
        View currentRow = null;
        int rowH = dpToPx(isLandscape() ? 54 : 46);

        for (EpgService.Program p : day.programs) {
            boolean isNow = (p == current);
            boolean isPast = p.endMinAbs() <= nowMin;

            LinearLayout row = new LinearLayout(this);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, rowH));
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setFocusable(true);
            row.setBackgroundResource(R.drawable.bg_row_focus);
            row.setPadding(dpToPx(10), 0, dpToPx(10), 0);

            View bar = new View(this);
            bar.setLayoutParams(new LinearLayout.LayoutParams(
                    dpToPx(3), ViewGroup.LayoutParams.MATCH_PARENT));
            bar.setBackgroundColor(isNow ? 0xFFE50914 : 0x00000000);
            row.addView(bar);

            TextView time = new TextView(this);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                    dpToPx(isLandscape() ? 130 : 96), ViewGroup.LayoutParams.WRAP_CONTENT);
            tLp.leftMargin = dpToPx(12);
            time.setLayoutParams(tLp);
            time.setText(p.start + " - " + p.end);
            time.setTextSize(isLandscape() ? 14 : 12);
            time.setTextColor(isNow ? 0xFFFFFFFF : (isPast ? 0xFF565B62 : 0xFF9AA0A6));
            row.addView(time);

            TextView name = new TextView(this);
            name.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            name.setText(p.title);
            name.setTextSize(isLandscape() ? 16 : 13);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setTextColor(isNow ? 0xFFFFFFFF : (isPast ? 0xFF6E7278 : 0xFFD8DBDF));
            name.setTypeface(isNow ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            row.addView(name);

            if (isNow) {
                TextView tag = new TextView(this);
                tag.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                tag.setText("正在播");
                tag.setTextSize(11);
                tag.setTextColor(0xFFE50914);
                tag.setPadding(dpToPx(8), 0, dpToPx(4), 0);
                row.addView(tag);
            }

            list.addView(row);
            if (isNow) currentRow = row;
        }

        if (currentRow != null) {
            final View cr = currentRow;
            sv.post(new Runnable() {
                @Override
                public void run() {
                    sv.smoothScrollTo(0, Math.max(0, cr.getTop() - dpToPx(60)));
                    cr.requestFocus();
                }
            });
        } else if (list.getChildCount() > 0) {
            list.getChildAt(0).requestFocus();
        }
    }


    /** 直播频道查看全部 */
    private void browseLiveChannels() {
        savedDetailItem = null;
        savedDetailInfo = null;
        showingEpisodes = false;
        showingOverview = false;
        savedLiveChannelTitle = "直播频道";
        detachOverview();
        tvMoviesLoading.setVisibility(View.VISIBLE);
        tvMoviesLoading.setText("加载直播频道...");

        apiManager.getApi().getItemList(ItemListRequest.browseLiveChannels()).enqueue(new Callback<ApiResponse<ItemListResponse>>() {
            @Override
            public void onResponse(Call<ApiResponse<ItemListResponse>> call,
                                   Response<ApiResponse<ItemListResponse>> response) {
                tvMoviesLoading.setVisibility(View.GONE);
                if (!response.isSuccessful() || response.body() == null || response.body().code != 0
                        || response.body().data == null || response.body().data.list == null
                        || response.body().data.list.isEmpty()) {
                    TextView e = new TextView(HomeActivity.this);
                    e.setLayoutParams(new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, 120));
                    e.setGravity(Gravity.CENTER);
                    e.setText("暂无直播频道");
                    e.setTextColor(getResources().getColor(R.color.text_hint));
                    e.setTextSize(14);
                    moviesContainer.addView(e);
                    return;
                }
                List<PlayListItem> list = response.body().data.list;
                int total = response.body().data.total;
                Log.d("LiveChannel", "直播频道查看全部: total=" + total + " items=" + list.size()
                        + " resp=" + new com.google.gson.Gson().toJson(response.body()));
                renderLiveChannelGrid(list, total);
            }
            @Override
            public void onFailure(Call<ApiResponse<ItemListResponse>> call, Throwable t) {
                tvMoviesLoading.setVisibility(View.GONE);
                Toast.makeText(HomeActivity.this, "加载直播频道失败", Toast.LENGTH_SHORT).show();
            }
        });
    }

    /** 渲染直播频道网格（自适应列数） */
    private void renderLiveChannelGrid(List<PlayListItem> list, int total) {
        int gap = dpToPx(14);
        int width = getResources().getDisplayMetrics().widthPixels;
        int cols;
        if (isLandscape()) {
            cols = Math.max(3, (width - sidePad() * 2) / dpToPx(280));
        } else {
            cols = 2;
        }
        int usable = width - sidePad() * 2 - gap * (cols - 1);
        int cardW = usable / cols;

        TextView h = new TextView(this);
        h.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        h.setPadding(sidePad(), dpToPx(10), sidePad(), dpToPx(16));
        h.setText("直播频道  共 " + (total > 0 ? total : list.size()) + " 个");
        h.setTextColor(getResources().getColor(R.color.text_primary));
        h.setTextSize(sectionTitleSize());
        h.setTypeface(Typeface.DEFAULT_BOLD);
        moviesContainer.addView(h);

        for (int idx = 0; idx < list.size(); idx += cols) {
            LinearLayout row = new LinearLayout(this);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(sidePad(), 0, sidePad(), 0);
            int inRow = Math.min(cols, list.size() - idx);
            for (int c = 0; c < cols && idx + c < list.size(); c++) {
                View card = makeLiveChannelCard(list.get(idx + c), cardW);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (c > 0) lp.leftMargin = gap;
                card.setLayoutParams(lp);
                row.addView(card);
            }
            for (int e = inRow; e < cols; e++) {
                View spacer = new View(this);
                spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1));
                row.addView(spacer);
            }
            moviesContainer.addView(row);
            moviesContainer.addView(makeSpacer(14));
        }
    }


    // ==================== 按键 ====================

    @Override

    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            // 设置浮层 → 关掉浮层
            if (settingsOpen) {
                hideSettings();
                return true;
            }
            // 剧集选择页 → 返回详情页
            if (showingEpisodes && savedDetailItem != null && savedDetailInfo != null) {
                showingEpisodes = false;
                buildDetailPage(savedDetailItem, savedDetailInfo);
                return true;
            }
            if (!showingOverview) {
                restoreOverview();
                return true;
            }
            if (backPressedTime + 2000 > System.currentTimeMillis()) {
                finish();
            } else {
                backPressedTime = System.currentTimeMillis();
                Toast.makeText(this, "再按一次返回桌面", Toast.LENGTH_SHORT).show();
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }
    /** 沉浸式（小白条/状态栏）：内容延伸到系统栏下方，并给内容加 padding 避让 */
    private void applyEdgeToEdge() {
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            android.view.Window w = getWindow();
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.setStatusBarColor(0x00000000);
            w.setNavigationBarColor(0x00000000);
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                w.setStatusBarContrastEnforced(false);
                w.setNavigationBarContrastEnforced(false);
            }
            boolean night = (getResources().getConfiguration().uiMode
                    & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                    == android.content.res.Configuration.UI_MODE_NIGHT_YES;
            int flags = android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            if (!night && android.os.Build.VERSION.SDK_INT >= 23) {
                flags |= android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
            if (!night && android.os.Build.VERSION.SDK_INT >= 26) {
                flags |= android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            w.getDecorView().setSystemUiVisibility(flags);
        }
        if (android.os.Build.VERSION.SDK_INT < 20) return;   // API 19 没有 WindowInsets
        final android.view.View root = findViewById(android.R.id.content);
        if (root == null) return;
        final int padTop = root.getPaddingTop();
        final int padBottom = root.getPaddingBottom();
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = insets.getSystemWindowInsetTop();
            int bottom = insets.getSystemWindowInsetBottom();
            // 顶部避让状态栏；底部不再给根布局留白，而是让底部菜单栏本身延伸到手势条下方，
            // 这样小白条区域显示的就是菜单栏的同一种颜色，不会出现一条色差
            v.setPadding(v.getPaddingLeft(), padTop + top, v.getPaddingRight(), padBottom);
            return insets;
        });
        root.requestApplyInsets();
    }

}
