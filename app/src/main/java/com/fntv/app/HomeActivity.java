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

    private Button tabMovies, tabLibrary, tabSettings;
    private View panelMovies, panelLibrary, panelSettings;
    private LinearLayout moviesContainer, libraryContainer;
    private TextView tvMoviesLoading, tvLibraryLoading, tvLibraryEmpty;
    private EditText etSearch;
    private boolean isSearching = false;
    private TextView tvSettingUsername, tvSettingServer, tvDecoderValue, tvDanmuUrl;
    private Button btnLogout, btnFeedback, btnExportLog;
    private UpdateManager updateManager;
    private RelativeLayout rlDecoderSetting, rlDanmuSetting, rlSeekStep, rlBufferTime;
    private TextView tvSeekStepValue, tvBufferTimeValue;

    private int currentTab = 0;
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
    private TextView tvHomeClock, tvHomeTitle;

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
        if (savedDetailItem != null) {
            buildDetailPage(savedDetailItem, savedDetailInfo);
        } else if (savedBrowseList != null) {
            if (browseFromLibrary) { renderBrowseGrid(savedBrowseList, savedBrowseTitle); } else { renderGridInContainer(savedBrowseList, savedBrowseTitle, moviesContainer); }
        } else if (currentTab == 1 && savedBrowseGuid != null) {
            browseItemsInContainer(savedBrowseGuid, savedBrowseTitle,
                    libraryContainer, tvLibraryLoading);
        } else if (currentTab == 0) {
            loadingPreviews = false;
            overviewBuilt = false;
            showOverview();
            loadAllPreviews();
            loadLiveChannels();
        }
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
        setupTabs();
        setupSettings();
        setupLogout();
        updateManager.setup();
        setupFeedback();
        setupSearch();

        switchTab(0);
        tvMoviesLoading.setVisibility(View.VISIBLE);
        tvMoviesLoading.setText("正在加载媒体库...");
        loadOverview();
    }


    private void initViews() {
        tabMovies = findViewById(R.id.tabMovies);
        tabLibrary = findViewById(R.id.tabLibrary);
        tabSettings = findViewById(R.id.tabSettings);
        panelMovies = findViewById(R.id.panelMovies);
        panelLibrary = findViewById(R.id.panelLibrary);
        panelSettings = findViewById(R.id.panelSettings);
        moviesContainer = findViewById(R.id.moviesGridContainer);
        libraryContainer = findViewById(R.id.libraryGridContainer);
        etSearch = findViewById(R.id.etSearch);
        tvMoviesLoading = findViewById(R.id.tvMoviesLoading);
        tvLibraryLoading = findViewById(R.id.tvLibraryLoading);
        tvLibraryEmpty = findViewById(R.id.tvLibraryEmpty);
        tvSettingUsername = findViewById(R.id.tvSettingUsername);
        tvSettingServer = findViewById(R.id.tvSettingServer);
        // 顶部文字导航已移除，媒体库入口由封面墙承担；这两个控件保持为空即可
        libTabRow = null;
        libTabScroll = null;
        homeScroll = findViewById(R.id.homeScroll);
        setupFocusCenter();
        tvHomeClock = findViewById(R.id.tvHomeClock);
        tvHomeTitle = findViewById(R.id.tvHomeTitle);
        TextView btnHomeSearch = findViewById(R.id.btnHomeSearch);
        if (btnHomeSearch != null) btnHomeSearch.setOnClickListener(v -> showSearchDialog());
        TextView btnHomeRefresh = findViewById(R.id.btnHomeRefresh);
        if (btnHomeRefresh != null) btnHomeRefresh.setOnClickListener(v -> {
            overviewBuilt = false;
            loadOverview();
        });
        TextView btnHomeSettings = findViewById(R.id.btnHomeSettings);
        if (btnHomeSettings != null) btnHomeSettings.setOnClickListener(v -> switchTab(2));
        LinearLayout topBar = findViewById(R.id.homeTopBar);
        if (topBar != null) topBar.setPadding(sidePad(), 0, sidePad(), 0);
        int tabMinW = dpToPx(isLandscape() ? 190 : 84);
        if (tabMovies != null) tabMovies.setMinimumWidth(tabMinW);
        if (tabLibrary != null) tabLibrary.setMinimumWidth(tabMinW);
        if (tabSettings != null) tabSettings.setMinimumWidth(tabMinW);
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

        // 视觉恒为影院深色，不再提供外观切换
        rlDecoderSetting = findViewById(R.id.rlDecoderSetting);
        rlDanmuSetting = findViewById(R.id.rlDanmuSetting);
        rlSeekStep = findViewById(R.id.rlSeekStep);
        tvSeekStepValue = findViewById(R.id.tvSeekStepValue);
        rlBufferTime = findViewById(R.id.rlBufferTime);
        tvBufferTimeValue = findViewById(R.id.tvBufferTimeValue);
        tvDanmuUrl = findViewById(R.id.tvDanmuUrl);
        tvSettingServer.setText(prefs.getString("host", ""));

        TextView tvVersion = findViewById(R.id.tvVersionName);
        try {
            tvVersion.setText(AppConfig.APP_NAME + " v" + getPackageManager().getPackageInfo(getPackageName(), 0).versionName);
        } catch (Exception ignored) {}
    }


    // ======================== Tab ========================

    @Override

    protected void onResume() {
        super.onResume();
        if (savedDetailItem != null) {
            buildDetailPage(savedDetailItem, savedDetailInfo);
        } else if (currentTab == 0 && !mediaLibraries.isEmpty() && overviewBuilt && showingOverview) {
            // 只刷新“继续观看”的进度，不重建整页（否则每张海报都会重新走一遍加载流程）
            loadContinueWatching();
        } else if (currentTab == 0 && !overviewBuilt && showingOverview) {
            loadOverview();
        }
    }


    private void setupTabs() {
        tabMovies.setOnClickListener(v -> switchTab(0));
        tabLibrary.setOnClickListener(v -> { switchTab(1); loadMediaLibraries(); });
        tabSettings.setOnClickListener(v -> switchTab(2));
    }


    private void switchTab(int index) {
        int prevTab = currentTab;
        currentTab = index;
        // 从媒体库切换到其他标签时清除搜索状态
        if (prevTab == 1 && isSearching) clearSearch();
        // 切换标签时清除保存的页面状态，防止横竖屏切回时错误恢复
        savedBrowseList = null; savedBrowseGuid = null;
        panelMovies.setVisibility(index == 0 ? View.VISIBLE : View.GONE);
        panelLibrary.setVisibility(index == 1 ? View.VISIBLE : View.GONE);
        panelSettings.setVisibility(index == 2 ? View.VISIBLE : View.GONE);
        tabMovies.setSelected(index == 0);
        tabLibrary.setSelected(index == 1);
        tabSettings.setSelected(index == 2);
        int selColor = getResources().getColor(R.color.text_primary);
        int norColor = getResources().getColor(R.color.text_hint);
        tabMovies.setTextColor(index == 0 ? selColor : norColor);
        tabLibrary.setTextColor(index == 1 ? selColor : norColor);
        tabSettings.setTextColor(index == 2 ? selColor : norColor);
        tabMovies.setTypeface(index == 0 ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        tabLibrary.setTypeface(index == 1 ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        tabSettings.setTypeface(index == 2 ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        if (index == 0) tabMovies.requestFocus();
        else if (index == 1) tabLibrary.requestFocus();
        else tabSettings.requestFocus();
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

        // 媒体库封面墙：直接放到页面最顶（替代原来的文字导航行）
        if (!mediaLibraries.isEmpty()) moviesContainer.addView(makeLibShelf());

        TextView heroTitle = new TextView(this);
        heroTitle.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        heroTitle.setText("继续观看");
        heroTitle.setTextColor(getResources().getColor(R.color.text_primary));
        heroTitle.setTextSize(sectionTitleSize());
        heroTitle.setTypeface(Typeface.DEFAULT_BOLD);
        heroTitle.setPadding(sidePad(), dpToPx(18), sidePad(), dpToPx(10));
        moviesContainer.addView(heroTitle);

        // 主视觉轮播槽位，内容由 refreshHero() 稍后填充
        FrameLayout heroSlot = new FrameLayout(this);
        heroSlot.setTag(HERO_SLOT_TAG);
        heroSlot.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        moviesContainer.addView(heroSlot);

        // 继续观看（占位，稍后由 loadContinueWatching 填充）
        LinearLayout continueWatchingBox = new LinearLayout(this);
        continueWatchingBox.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        continueWatchingBox.setOrientation(LinearLayout.VERTICAL);
        continueWatchingBox.setTag("continue_watching");
        moviesContainer.addView(continueWatchingBox);
        // 观看记录由顶部两部卡片承担，不再在这里重复铺一排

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
        new Handler(Looper.getMainLooper()).postDelayed(this::focusFirstCardIfIdle, 2200);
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
        headerBox.setPadding(sidePad(), dpToPx(isLandscape() ? 26 : 18), sidePad(), dpToPx(2));

        TextView h = new TextView(this);
        h.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        h.setText("继续观看");
        h.setTextColor(getResources().getColor(R.color.text_primary));
        h.setTextSize(sectionTitleSize());
        h.setTypeface(Typeface.DEFAULT_BOLD);
        headerBox.addView(h);
        cont.addView(headerBox);

        // 继续观看用 16:9 横版缩略图（Netflix 就是这样），比竖版海报更符合「续播」语境
        int[] size = computeCardSize();
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int cardW = isLandscape() ? (int) (screenW * 0.22f) : (int) (size[0] * 1.35f);
        int posterH = cardW * 9 / 16;
        int gap = dpToPx(isLandscape() ? 18 : 9);

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setClipToPadding(false);
        hsv.setClipChildren(false);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setClipChildren(false);
        row.setPadding(sidePad(), dpToPx(10), sidePad(), dpToPx(10));

        for (PlayListItem item : items) {
            View card = makeContinueCard(item, cardW, posterH);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cardW, posterH);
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

    private View makeContinueCard(PlayListItem item, int cardW, int posterH) {
        FrameLayout card = new FrameLayout(this);
        card.setBackgroundResource(R.drawable.bg_media_card);
        card.setFocusable(true);
        card.setClickable(true);

        RoundedImageView poster = new RoundedImageView(this);
        poster.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setCornerRadius(7);
        poster.setBackgroundColor(getResources().getColor(R.color.hero_bg));
        String imgUrl = makePosterUrl(item.poster);
        if (imgUrl != null) { poster.setTag(imgUrl); }
        card.addView(poster);

        // 底部渐变：片名 + 观看进度
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setGravity(Gravity.BOTTOM);
        bottom.setBackgroundResource(R.drawable.bg_poster_scrim);
        bottom.setPadding(dpToPx(9), dpToPx(6), dpToPx(9), dpToPx(9));
        card.addView(bottom, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(dpToPx(58), posterH * 52 / 100),
                Gravity.BOTTOM));

        TextView title = new TextView(this);
        title.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        title.setSingleLine(true);
        title.setHorizontallyScrolling(true);
        title.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        title.setMarqueeRepeatLimit(-1);
        title.setTextSize(13);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(0xFFFFFFFF);
        title.setText(formatContinueTitle(item));
        title.setFocusable(false);
        bottom.addView(title);
        title.post(() -> title.setSelected(true));

        int pct = item.duration > 0
                ? Math.max(0, Math.min(100, (int) (item.ts * 100 / item.duration))) : 0;
        Log.d("Overview", "进度条: ts=" + item.ts + " dur=" + item.duration + " pct=" + pct
                + " " + formatContinueTitle(item));

        LinearLayout pBar = new LinearLayout(this);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(4));
        pLp.topMargin = dpToPx(7);
        pBar.setLayoutParams(pLp);
        pBar.setOrientation(LinearLayout.HORIZONTAL);
        pBar.setWeightSum(100);
        if (pct > 0) {
            View f = new View(this);
            f.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, pct));
            f.setBackgroundColor(getResources().getColor(R.color.progress_fill));
            pBar.addView(f);
        }
        if (pct < 100) {
            View r = new View(this);
            r.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 100 - pct));
            r.setBackgroundColor(getResources().getColor(R.color.progress_track));
            pBar.addView(r);
        }
        bottom.addView(pBar);

        View ring = UiKit.focusRing(this);
        card.addView(ring, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 点击：可播放的条目直接续播，目录/剧集文件夹则进详情页选集
        final PlayListItem fi = item;
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean isDir = "Directory".equalsIgnoreCase(fi.type) || "Folder".equalsIgnoreCase(fi.type)
                        || (fi.guid != null && fi.guid.contains("folder"));
                AppLog.d("Continue", "点击继续观看 guid=" + fi.guid + " type=" + fi.type + " 直接播放=" + !isDir);
                if (isDir) {
                    showDetail(fi);
                } else {
                    launchPlayer(fi.guid, fi.title, fi.tvTitle != null ? fi.tvTitle : "",
                            fi.episodeNumber, fi.poster, fi.getCategoryLabel(),
                            fi.ts, fi.duration, fi.parentGuid);
                }
            }
        });

        UiKit.bindCardFocus(card, ring, 1.06f);
        return card;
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
    }

    /** 首页加载完把焦点送到第一张海报，遥控器不用先往下按一堆方向键 */
    private boolean pendingHomeFocus = true;

    private void focusFirstCardIfIdle() {
        if (!pendingHomeFocus) return;
        View cur = getCurrentFocus();
        boolean onTab = cur == tabMovies || cur == tabLibrary || cur == tabSettings;
        if (!onTab) {
            pendingHomeFocus = false;
            return;
        }
        View target = findFirstFocusable(moviesContainer);
        if (target != null) {
            pendingHomeFocus = false;
            target.requestFocus();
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
        if (libraryContainer != null)
            libraryContainer.setPadding(side, dpToPx(8), side, dpToPx(8));
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density + 0.5f);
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
        row.setPadding(sidePad(), dpToPx(10), sidePad(), dpToPx(10));

        for (int i = 0; i < items.size(); i++) {
            View card = makeItemCard(items.get(i), cardW, posterH);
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
    private View makeItemCard(PlayListItem item, int cardW, int posterH) {
        FrameLayout card = new FrameLayout(this);
        card.setFocusable(true);
        card.setClickable(true);
        card.setBackgroundResource(R.drawable.bg_media_card);
        card.setClipChildren(true);

        RoundedImageView iv = new RoundedImageView(this);
        FrameLayout.LayoutParams ivLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        iv.setLayoutParams(ivLp);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackgroundColor(getResources().getColor(R.color.hero_bg));
        iv.setCornerRadius(7);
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

        String mv = item.voteAverage;
        String m = "";
        if (mv != null && !mv.isEmpty() && !"0".equals(mv) && !"0.0".equals(mv)) m = "★ " + mv;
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

        View ring = UiKit.focusRing(this);
        card.addView(ring, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        card.setTag(item);
        card.setOnClickListener(v -> onItemClick((PlayListItem) card.getTag()));
        UiKit.bindCardFocus(card, ring, 1.06f);
        return card;
    }


    /** 兼容旧调用：按当前屏幕尺寸生成一张卡片 */
    private View makeItemCard(PlayListItem item) {
        int[] size = computeCardSize();
        return makeItemCard(item, size[0], size[1]);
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
        return getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
    }

    /** 全页统一左右留白：电视给 40dp，手机上 18dp */
    private int sidePad() {
        return isLandscape() ? dpToPx(40) : dpToPx(18);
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

        TextView all = new TextView(this);
        all.setText("查看全部 ›");
        all.setTextColor(0xFF8A93A6);
        all.setTextSize(isLandscape() ? 14 : 12);
        all.setPadding(dpToPx(10), dpToPx(6), dpToPx(2), dpToPx(6));
        all.setFocusable(true);
        all.setClickable(true);
        all.setOnClickListener(v -> { switchTab(1); loadMediaLibraries(); });
        all.setOnFocusChangeListener((v, f) ->
                ((TextView) v).setTextColor(f ? 0xFFFFFFFF : 0xFF8A93A6));
        header.addView(all);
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
        row.setPadding(sidePad(), dpToPx(10), sidePad(), dpToPx(6));

        int screenW = getResources().getDisplayMetrics().widthPixels;
        int gap = dpToPx(isLandscape() ? 18 : 12);
        int cardW = isLandscape()
                ? (screenW - sidePad() * 2 - gap * 3) / 4
                : (int) (screenW * 0.46f);
        for (MediaDbItem lib : mediaLibraries) {
            View card = makeLibraryCoverCard(lib, cardW, true);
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
    private View makeLibraryCoverCard(final MediaDbItem lib, int cardW, final boolean fromHome) {
        FrameLayout card = new FrameLayout(this);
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
                switchTab(0);
                browseLiveChannels();
            } else if (fromHome) {
                browseItems(m.guid, m.title);
            } else {
                browseItemsInContainer(m.guid, m.title, libraryContainer, tvLibraryLoading);
            }
        });
        UiKit.bindCardFocus(card, null, 1.03f);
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

    private String heroMeta(PlayListItem item) {
        StringBuilder sb = new StringBuilder();
        String mv = item.voteAverage;
        if (mv != null && !mv.isEmpty() && !"0".equals(mv) && !"0.0".equals(mv)) sb.append("★ ").append(mv);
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
        String url = makePosterUrl(heroPosterPath(item), isLandscape() ? 900 : 640);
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
        browseFromLibrary = (container == libraryContainer);
        if (browseFromLibrary) etSearch.setVisibility(View.GONE);
        if (container == moviesContainer) showingOverview = false;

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
                        TextView h = new TextView(HomeActivity.this);
                        h.setLayoutParams(new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                        h.setPadding(dpToPx(16), dpToPx(12), dpToPx(16), dpToPx(4));
                        h.setText(title + "  ·  " + total + " 项");
                        h.setTextColor(getResources().getColor(R.color.text_primary));
                        h.setTextSize(17);
                        h.setTypeface(Typeface.DEFAULT_BOLD);
                        container.addView(h);

                        // 排序筛选栏
                        LinearLayout sortFilterBar = makeLibSortFilterBar();
                        sortFilterBar.setTag("lib_sort_bar");
                        container.addView(sortFilterBar);
                        container.addView(makeSpacer(8));

                        browseRenderCursor = 0;
                        browseRenderList = list;
                        appendBrowseRows(container, list, total);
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
        int cols = Math.max(3, Math.min(8, (int) (screenW / (130 * density))));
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
            int inRow = Math.min(cols, end - idx);
            for (int c = 0; c < cols && idx + c < end; c++) {
                View card = makeItemCard(list.get(idx + c), cardW, posterH);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, posterH, 1);
                lp.leftMargin = gap;
                lp.rightMargin = gap;
                card.setLayoutParams(lp);
                row.addView(card);
            }
            for (int e = inRow; e < cols; e++) {
                View spacer = new View(this);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, posterH, 1);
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
        renderGridInContainer(list, title, libraryContainer);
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
            row.setPadding(dpToPx(4), dpToPx(8), dpToPx(4), dpToPx(8));
            int inRow = Math.min(cols, list.size() - idx);
            for (int c = 0; c < cols && idx + c < list.size(); c++) {
                PlayListItem pli = list.get(idx + c);
                View card = makeItemCard(pli, cardW, posterH);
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
        switchTab(0);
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
        savedDetailItem = item; savedDetailInfo = info;

        boolean isLandscape = getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE;

        String epTitle = info.item != null && info.item.title != null ? info.item.title : item.title;
        String series = info.item != null && info.item.tvTitle != null ? info.item.tvTitle : "";
        int epNum = info.item != null ? info.item.episodeNumber : 0;

        // 海报路径
        String posterPath = info.getBackdropPath();
        if (posterPath == null || (info.item != null && info.item.backdrops == null)) {
            posterPath = info.getPosterPath();
        }
        if (posterPath == null) posterPath = item.poster;
        String pUrl = makePosterUrl(posterPath);

        if (isLandscape) {
            // ====== 横屏：左图右信息 ======
            int screenH = getResources().getDisplayMetrics().heightPixels;
            // 减去状态栏高度
            int sbId = getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (sbId > 0) screenH -= getResources().getDimensionPixelSize(sbId);
            // 减去导航栏高度（手机底部虚拟键）
            int nbId = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
            if (nbId > 0) screenH -= getResources().getDimensionPixelSize(nbId);
            // 减去底部菜单栏（tabBar 52dp + divider 1dp）
            screenH -= (int)(53 * getResources().getDisplayMetrics().density);
            LinearLayout rootRow = new LinearLayout(this);
            rootRow.setOrientation(LinearLayout.HORIZONTAL);
            rootRow.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            // 左侧海报（用卡片同款竖图 9:16），圆角处理
            String posterLand = makePosterUrl(heroPosterPath(item), 900);
            RoundedImageView posterL = new RoundedImageView(this);
            // 宽度同时受屏幕宽度限制，超宽屏（电视）上不会占掉半屏以上
            int posterW = (int) Math.min(screenH * 2 / 3,
                    getResources().getDisplayMetrics().widthPixels * 0.34f);
            posterL.setLayoutParams(new LinearLayout.LayoutParams(posterW, screenH));
            posterL.setScaleType(ImageView.ScaleType.CENTER_CROP);
            posterL.setBackgroundColor(getResources().getColor(R.color.bg_input));
            posterL.setCornerRadius(10);
            if (posterLand != null) {
                posterL.setTag(posterLand);
                new Handler(Looper.getMainLooper()).post(() ->
                        SimpleImageLoader.load(posterLand, posterL, apiManager.getClient()));
            }
            rootRow.addView(posterL);

            // 右侧滚动内容
            androidx.core.widget.NestedScrollView svL = new androidx.core.widget.NestedScrollView(this);
            svL.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
            LinearLayout contentL = new LinearLayout(this);
            contentL.setOrientation(LinearLayout.VERTICAL);
            contentL.setPadding(sidePad(), dpToPx(24), sidePad(), dpToPx(28));
            buildDetailContent(contentL, item, info, epTitle, series, epNum, pUrl);
            svL.addView(contentL);
            rootRow.addView(svL);

            moviesContainer.addView(rootRow);
        } else {
            // ====== 竖屏：原布局 ======
            androidx.core.widget.NestedScrollView scrollView = new androidx.core.widget.NestedScrollView(this);
            scrollView.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            LinearLayout content = new LinearLayout(this);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setPadding(14, 0, 14, 20);

            // 海报
            int pScreenW = getResources().getDisplayMetrics().widthPixels;
            int pScreenH = getResources().getDisplayMetrics().heightPixels;
            // 竖屏海报：满宽但限制高度（最多 42% 屏高），避免 2:3 竖图把内容顶下去
            int pPosterH = (int) Math.min(pScreenW * 4f / 3f, pScreenH * 0.42f);
            RoundedImageView poster = new RoundedImageView(this);
            poster.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, pPosterH));
            poster.setAdjustViewBounds(false);
            poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
            poster.setBackgroundColor(getResources().getColor(R.color.bg_card));
            poster.setCornerRadius(10);
            if (pUrl != null) { poster.setTag(pUrl); }
            content.addView(poster);
            if (pUrl != null) {
                new Handler(Looper.getMainLooper()).post(() ->
                        SimpleImageLoader.load(pUrl, poster, apiManager.getClient()));
            }
            content.addView(makeSpacer(12));

            buildDetailContent(content, item, info, epTitle, series, epNum, pUrl);

            scrollView.addView(content);
            moviesContainer.addView(scrollView);
        }
    }

    /** 给页面包一层下拉刷新 */
    private View wrapWithRefresh(View inner, final String tag, final Runnable onRefresh) {
        androidx.swiperefreshlayout.widget.SwipeRefreshLayout srl =
                new androidx.swiperefreshlayout.widget.SwipeRefreshLayout(this);
        srl.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        srl.setColorSchemeColors(getResources().getColor(R.color.colorAccent));
        srl.addView(inner, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        srl.setOnRefreshListener(() -> {
            AppLog.d("Refresh", "下拉刷新 " + tag);
            srl.setRefreshing(false);
            onRefresh.run();
        });
        return srl;
    }

    /** 详情页下拉刷新：重新请求 play/info 并重建（季/集列表也会重新加载） */
    private View wrapDetailWithRefresh(View inner, final PlayListItem item) {
        return wrapWithRefresh(inner, "详情 " + item.guid, () -> {
            seasonsLoading.clear();          // 允许重新请求季列表
            showDetail(item);
        });
    }

    /** 构建详情页的核心内容（元数据、播放按钮、剧集列表） */
    private void buildDetailContent(LinearLayout content, PlayListItem item, PlayInfoResponse info,
                                     String epTitle, String series, int epNum, String pUrl) {
        // 元数据卡片
        LinearLayout metaCard = new LinearLayout(this);
        metaCard.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        metaCard.setOrientation(LinearLayout.VERTICAL);
        metaCard.setBackgroundDrawable(null);
        metaCard.setPadding(0, 0, 0, 0);

        String typeStr = info.type != null ? info.type : item.type;
        String typeLabel = "电影";
        if ("Episode".equals(typeStr)) typeLabel = "剧集";
        else if ("TV".equals(typeStr)) typeLabel = "剧集";
        else if ("Video".equals(typeStr)) typeLabel = "视频";

        int runtime = info.item != null ? info.item.runtime : item.runtime;
        // 评分（直接取 PlayListItem 的 vote_average，保留一位小数）
        String voteRaw = item.voteAverage;
        Log.d("Detail", "vote_average from item=" + voteRaw
                + " from info=" + (info.item != null ? info.item.voteAverage : "null"));
        String voteLabel = null;
        if (voteRaw != null && !voteRaw.isEmpty() && !voteRaw.equals("0") && !voteRaw.equals("0.0")) {
            try {
                float v = Float.parseFloat(voteRaw);
                // vote_average 是 0~10 分
                if (v > 0) voteLabel = String.format("%.1f", v);
            } catch (NumberFormatException ignored) {}
        }

        // 标题
        String bigTitle = epTitle != null ? epTitle : "";
        if (!series.isEmpty() && !series.equals(epTitle)) {
            bigTitle = series + (epNum > 0 ? " " + epNum + "集" : "") + (epTitle != null ? " " + epTitle : "");
        }
        TextView titleBig = new TextView(this);
        titleBig.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        titleBig.setText(bigTitle.trim());
        titleBig.setTextColor(0xFFFFFFFF);
        titleBig.setTextSize(isLandscape() ? 28 : 22);
        titleBig.setTypeface(Typeface.DEFAULT_BOLD);
        metaCard.addView(titleBig);

        // 元数据行
        TextView meta = new TextView(this);
        meta.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        meta.setPadding(0, 8, 0, 0);
        StringBuilder mt = new StringBuilder(typeLabel);

        // 剧集信息: tv_title + parent_title
        if (info.item != null && info.item.tvTitle != null && !info.item.tvTitle.isEmpty()) {
            mt.append("  ").append(info.item.tvTitle);
        }
        if (info.item != null && info.item.parentTitle != null && !info.item.parentTitle.isEmpty()) {
            mt.append("  ").append(info.item.parentTitle);
        }
        if (info.item != null && info.item.episodeNumber > 0) {
            mt.append("  第").append(info.item.episodeNumber).append("集");
        }
        if (runtime > 0) {
            long durSec = info.item != null && info.item.duration > 0 ? info.item.duration : runtime * 60L;
            mt.append("  ·  ").append(formatDuration(durSec));
        }
        if (voteLabel != null) mt.append("  ·  ⭐").append(voteLabel);
        // 分辨率
        if (info.item != null && info.item.mediaStream != null
                && info.item.mediaStream.resolutions != null
                && !info.item.mediaStream.resolutions.isEmpty()) {
            mt.append("  ·  ").append(info.item.mediaStream.resolutions.get(0));
        }
        // 音轨
        if (info.item != null && info.item.mediaStream != null
                && info.item.mediaStream.audioType != null
                && !info.item.mediaStream.audioType.isEmpty()) {
            mt.append("  ·  ").append(info.item.mediaStream.audioType.get(0));
        }
        // 日期
        String date = info.item != null && info.item.releaseDate != null
                ? info.item.releaseDate : (info.item != null ? info.item.airDate : null);
        if (date != null && !date.isEmpty()) mt.append("  ·  ").append(date);

        meta.setText(mt.toString());
        meta.setTextColor(getResources().getColor(R.color.text_secondary));
        meta.setTextSize(isLandscape() ? 14 : 13);
        metaCard.addView(meta);

        content.addView(metaCard);
        content.addView(makeSpacer(12));

        // 简介卡片（限制最大高度，防过长遮挡播放按钮）
        String overview = info.item != null && info.item.overview != null
                ? info.item.overview : item.overview;
        if (overview != null && !overview.isEmpty()) {
            TextView ov = new TextView(this);
            ov.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            ov.setText(overview);
            ov.setTextColor(getResources().getColor(R.color.text_secondary));
            ov.setTextSize(isLandscape() ? 15 : 13);
            ov.setLineSpacing(dpToPx(5), 1.12f);
            ov.setMaxLines(isLandscape() ? 4 : 5);
            ov.setEllipsize(TextUtils.TruncateAt.END);
            content.addView(ov);
            content.addView(makeSpacer(18));
        }

        // 播放时间优先用 play/info 接口返回的 ts
        final String pGuid = item.guid;
        final String pTitle = item.title;
        final String pTV = info.item != null && info.item.tvTitle != null ? info.item.tvTitle : "";
        final String pPoster = item.poster;
        final String pCat = item.getCategoryLabel();
        final long pTs = info.ts > 0 ? info.ts : (item.ts > 0 ? item.ts : 0);
        // 总时长优先用 play/info 接口的 duration，其次是 runtime 转秒、item.duration
        long rawDur = info.item != null && info.item.duration > 0 ? info.item.duration : 0;
        if (rawDur <= 0 && info.item != null && info.item.runtime > 0) rawDur = info.item.runtime * 60L;
        if (rawDur <= 0) rawDur = item.duration;
        final long pDur = rawDur;

        final int pEp = item.episodeNumber;
        final int progressPct = pDur > 0 ? Math.max(0, Math.min(100, (int)(pTs * 100 / pDur))) : 0;
        final String pParentGuid = info.parentGuid != null && !info.parentGuid.isEmpty() ? info.parentGuid : item.parentGuid;

        Log.d("Detail", "pParentGuid=" + pParentGuid + " info.parentGuid=" + (info.parentGuid != null ? info.parentGuid : "null") + " item.parentGuid=" + (item.parentGuid != null ? item.parentGuid : "null"));
        Log.d("Detail", "继续播放: info.ts=" + info.ts + " pTs=" + pTs
                + " info.item.duration=" + (info.item != null ? info.item.duration : "null")
                + " info.item.runtime=" + (info.item != null ? info.item.runtime : "null")
                + " item.duration=" + item.duration + " → pDur=" + pDur + " pTs=" + pTs);

        // 播放按钮（自适应高度）
        FrameLayout playFrame = new FrameLayout(this);
        playFrame.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        playFrame.setMinimumHeight(dpToPx(isLandscape() ? 58 : 48));

        // 圆角背景（进度条用两层：蓝色 + 灰色）
        if (progressPct > 0) {
            LinearLayout progressLayer = new LinearLayout(this);
            progressLayer.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            progressLayer.setOrientation(LinearLayout.HORIZONTAL);
            progressLayer.setWeightSum(100);

            // 圆角裁剪：用 GradientDrawable 做背景
            float r = 10 * getResources().getDisplayMetrics().density;
            android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
            gd.setCornerRadii(new float[]{r, r, r, r, r, r, r, r});
            gd.setColor(0xFF2A2C30);
            progressLayer.setBackgroundDrawable(gd);

            View fill = new View(HomeActivity.this);
            fill.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, progressPct));
            android.graphics.drawable.GradientDrawable fillGd = new android.graphics.drawable.GradientDrawable();
            fillGd.setCornerRadii(new float[]{r, r, 0, 0, 0, 0, r, r});
            fillGd.setColor(0xFFE50914);
            fill.setBackgroundDrawable(fillGd);
            progressLayer.addView(fill);

            View rest = new View(HomeActivity.this);
            rest.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 100 - progressPct));
            rest.setBackgroundColor(0x00000000); // 透明
            progressLayer.addView(rest);

            playFrame.addView(progressLayer);
        } else {
            android.graphics.drawable.GradientDrawable whiteBg =
                    new android.graphics.drawable.GradientDrawable();
            float wr = dpToPx(6);
            whiteBg.setCornerRadii(new float[]{wr, wr, wr, wr, wr, wr, wr, wr});
            whiteBg.setColor(0xFFFFFFFF);
            playFrame.setBackgroundDrawable(whiteBg);
        }

        // 按钮本身（透明背景）
        Button playBtn = new Button(this);
        playBtn.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        playBtn.setBackgroundDrawable(null);
        playBtn.setFocusable(true);
        playBtn.setGravity(Gravity.CENTER);
        playBtn.setTextColor(progressPct > 0 ? 0xFFFFFFFF : 0xFF000000);
        playBtn.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                playBtn.setBackgroundColor(progressPct > 0 ? 0x22FFFFFF : 0x22000000);
                playBtn.setScaleX(1.05f);
                playBtn.setScaleY(1.05f);
            } else {
                playBtn.setBackgroundColor(0x00000000);
                playBtn.setScaleX(1.0f);
                playBtn.setScaleY(1.0f);
            }
        });
        playBtn.setSingleLine(true);
        playBtn.setEllipsize(TextUtils.TruncateAt.END);
        if (pTs > 0) {
            playBtn.setTextSize(isLandscape() ? 18 : 15);
            playBtn.setText("▶  继续播放   " + shortDur(pTs) + " / " + shortDur(pDur));
        } else {
            playBtn.setTextSize(isLandscape() ? 20 : 17);
            playBtn.setText("▶  播放");
        }
        // setText 之后重新断言一次，避免系统按钮默认色把字冲成灰色
        playBtn.setTextColor(progressPct > 0 ? 0xFFFFFFFF : 0xFF111111);
        playBtn.setTypeface(Typeface.DEFAULT_BOLD);

        playBtn.setOnClickListener(v -> {
            Object tag = playBtn.getTag();
            long finalDur = tag instanceof Long ? (Long) tag : pDur;
            launchPlayer(pGuid, pTitle, pTV, pEp, pPoster, pCat, pTs, finalDur, pParentGuid);
        });
        playFrame.addView(playBtn);
        content.addView(playFrame);

        // Episode 类型 → 先加载季列表，点击某季后加载该季剧集
        if (item.guid != null && !item.guid.isEmpty()) {
            content.addView(makeSpacer(16));
            // 扩展片源：直接点的可能是「集」而不是「季/文件夹」，season/list(集 guid) 会返回空，
            // 这时用 play/info 里的 parentGuid 再试一次，避免「必须先播一遍才能看到集数」
            String altGuid = null;
            if (info != null && info.parentGuid != null && !info.parentGuid.isEmpty()
                    && !info.parentGuid.equals(item.guid)) {
                altGuid = info.parentGuid;
            }
            AppLog.d("Detail", "进入详情 item.guid=" + item.guid + " type=" + info.type
                    + " info.guid=" + info.guid + " parentGuid=" + (info.parentGuid == null ? "null" : info.parentGuid)
                    + " altGuid=" + altGuid);
            loadSeasons(content, item.guid, item, playBtn, pTs, altGuid);
        }

    }

    /** 加载剧集列表并按季分组 */
    private void loadEpisodes(final LinearLayout content, final String parentGuid, final PlayListItem item,
                              final Button playBtn, final long pTs, final String historyEpGuid) {
        apiManager.getApi().getEpisodeList(parentGuid).enqueue(new Callback<ApiResponse<List<PlayListItem>>>() {
            @Override
            public void onResponse(Call<ApiResponse<List<PlayListItem>>> call,
                                   Response<ApiResponse<List<PlayListItem>>> response) {
                if (!response.isSuccessful() || response.body() == null || response.body().code != 0
                        || response.body().data == null || response.body().data.isEmpty()) return;
                List<PlayListItem> episodes = response.body().data;
                showSeasons(content, episodes, item);
                // 从剧集列表找到历史记录对应的那一集，用它的精确时长覆盖按钮
                if (historyEpGuid != null) {
                    for (PlayListItem ep : episodes) {
                        if (ep.guid.equals(historyEpGuid) && ep.duration > 0) {
                            long epDur = ep.duration;
                            Log.d("Detail", "剧集列表匹配到历史剧集, 时长: " + formatDuration(epDur));
                            playBtn.setText("▶  继续播放\n" + formatDuration(pTs) + " / " + formatDuration(epDur));
                            // 通过 setTag 把修正后的时长传给点击监听
                            playBtn.setTag(epDur);
                            break;
                        }
                    }
                }
            }
            @Override public void onFailure(Call<ApiResponse<List<PlayListItem>>> call, Throwable t) {}
        });
    }

    /** 加载季列表（从 season/list 接口获取） */
    private void loadSeasons(final LinearLayout content, final String itemGuid, final PlayListItem item,
                              final Button playBtn, final long pTs) {
        loadSeasons(content, itemGuid, item, playBtn, pTs, null);
    }

    private void loadSeasons(final LinearLayout content, final String itemGuid, final PlayListItem item,
                              final Button playBtn, final long pTs, final String altGuid) {
        if (seasonsLoading.contains(itemGuid)) {
            AppLog.d("Seasons", "跳过重复请求 " + itemGuid);
            return;
        }
        seasonsLoading.add(itemGuid);
        TextView h = new TextView(this);
        h.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        h.setPadding(0, 14, 0, 14);
        h.setText("选择剧集");
        h.setTextColor(getResources().getColor(R.color.text_primary));
        h.setTextSize(sectionTitleSize());
        h.setTypeface(Typeface.DEFAULT_BOLD);
        content.addView(h);

        apiManager.getApi().getSeasonList(itemGuid).enqueue(new Callback<ApiResponse<List<PlayListItem>>>() {
            @Override
            public void onResponse(Call<ApiResponse<List<PlayListItem>>> call,
                                   Response<ApiResponse<List<PlayListItem>>> response) {
                seasonsLoading.remove(itemGuid);
                if (!response.isSuccessful() || response.body() == null || response.body().code != 0
                        || response.body().data == null || response.body().data.isEmpty()) {
                    // 集 guid 查不到季 → 用父级 guid 再试一次
                    if (altGuid == null || altGuid.isEmpty()) {
                        AppLog.d("Seasons", "season/list(" + itemGuid + ") 为空，且 parentGuid 为空，改用 episode/list 直接列集");
                        // 扩展里很多「文件夹」里直接就是集，没有季这一层 → 直接拉 episode/list
                        apiManager.getApi().getEpisodeList(itemGuid).enqueue(new Callback<ApiResponse<List<PlayListItem>>>() {
                            @Override
                            public void onResponse(Call<ApiResponse<List<PlayListItem>>> call,
                                                   Response<ApiResponse<List<PlayListItem>>> response) {
                                if (!response.isSuccessful() || response.body() == null
                                        || response.body().code != 0 || response.body().data == null
                                        || response.body().data.isEmpty()) {
                                    AppLog.d("Seasons", "episode/list(" + itemGuid + ") 也为空");
                                    return;
                                }
                                List<PlayListItem> eps = response.body().data;
                                AppLog.d("Seasons", "episode/list(" + itemGuid + ") → " + eps.size() + " 集");
                                TextView eh = new TextView(HomeActivity.this);
                                eh.setLayoutParams(new LinearLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                                eh.setPadding(0, 10, 0, 10);
                                eh.setText("剧集（" + eps.size() + "）");
                                eh.setTextColor(getResources().getColor(R.color.text_primary));
                                eh.setTextSize(sectionTitleSize());
                                eh.setTypeface(Typeface.DEFAULT_BOLD);
                                content.addView(eh);
                                for (PlayListItem ep : eps) {
                                    content.addView(makeEpisodeItem(ep, ep.guid != null && ep.guid.equals(item.guid)));
                                    content.addView(makeSpacer(8));
                                }
                                focusCurrentEpisode(content, item.guid);
                            }
                            @Override public void onFailure(Call<ApiResponse<List<PlayListItem>>> call, Throwable t) {
                                AppLog.e("Seasons", "episode/list(" + itemGuid + ") 失败: " + t.getMessage());
                            }
                        });
                    }
                    if (altGuid != null && !altGuid.isEmpty()) {
                        AppLog.d("Seasons", "season/list(" + itemGuid + ") 为空，改用父级 " + altGuid);
                        // 去掉上一次加的「选择剧集」标题，避免重复
                        if (content.getChildCount() > 0) {
                            View lastChild = content.getChildAt(content.getChildCount() - 1);
                            if (lastChild instanceof TextView
                                    && "选择剧集".contentEquals(((TextView) lastChild).getText())) {
                                content.removeView(lastChild);
                            }
                        }
                        loadSeasons(content, altGuid, item, playBtn, pTs, null);
                    }
                    return;
                }
                List<PlayListItem> seasons = response.body().data;
                AppLog.d("Seasons", "season/list(" + itemGuid + ") → " + seasons.size() + " 项");
                for (final PlayListItem season : seasons) {
                    LinearLayout card = new LinearLayout(HomeActivity.this);
                    card.setOrientation(LinearLayout.HORIZONTAL);
                    card.setBackgroundResource(R.drawable.bg_media_card);
                    card.setPadding(16, 18, 16, 18);
                    card.setFocusable(true);
                    card.setMinimumHeight(56);

                    LinearLayout tc = new LinearLayout(HomeActivity.this);
                    tc.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                    tc.setOrientation(LinearLayout.VERTICAL);
                    tc.setGravity(Gravity.CENTER_VERTICAL);
                    TextView st = new TextView(HomeActivity.this);
                    st.setTextSize(16);
                    st.setTextColor(getResources().getColor(R.color.text_primary));
                    st.setText("第 " + season.seasonNumber + " 季");
                    tc.addView(st);
                    TextView ss = new TextView(HomeActivity.this);
                    ss.setTextSize(12);
                    ss.setTextColor(getResources().getColor(R.color.text_hint));
                    ss.setText(season.localNumberOfEpisodes > 0 ? season.localNumberOfEpisodes + " 集" : "");
                    tc.addView(ss);
                    card.addView(tc);

                    TextView ar = new TextView(HomeActivity.this);
                    ar.setLayoutParams(new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    ar.setText(">");
                    ar.setTextColor(getResources().getColor(R.color.text_hint));
                    ar.setTextSize(20);
                    ar.setGravity(Gravity.CENTER);
                    ar.setPadding(8, 0, 0, 0);
                    card.addView(ar);

                    final int sn = season.seasonNumber > 0 ? season.seasonNumber : 1;
                    card.setOnClickListener(v -> loadEpisodesForSeason(season.guid, sn, item));
                    content.addView(card);
                    content.addView(makeSpacer(12));
                }
            }
            @Override public void onFailure(Call<ApiResponse<List<PlayListItem>>> call, Throwable t) {
                seasonsLoading.remove(itemGuid);
            }
        });
    }

    /** 该季的集列表：进入自动加载 → 首次为空自动重试 → 仍为空用父文件夹 guid 兜底 → 再空显示空态 */
    private void loadEpisodesForSeason(final String seasonGuid, final int seasonNumber,
                                       final PlayListItem original) {
        showingEpisodes = true;
        detachOverview();
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        moviesContainer.addView(page);
        currentPageRefresh = () -> {
            episodesLoading.clear();
            episodesCache.remove(seasonGuid);
            detachOverview();
            loadEpisodesForSeason(seasonGuid, seasonNumber, original);
        };

        TextView h = new TextView(this);
        h.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 78));
        h.setGravity(Gravity.CENTER);
        h.setText("第 " + seasonNumber + " 季");
        h.setTextColor(getResources().getColor(R.color.text_primary));
        h.setTextSize(21);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        page.addView(h);
        page.addView(makeSpacer(8));

        final String folderGuid = original != null ? original.guid : null;
        List<PlayListItem> cached = episodesCache.get(seasonGuid);
        if (cached != null && !cached.isEmpty()) {
            AppLog.d("Episodes", "命中缓存 " + seasonGuid + " → " + cached.size() + " 集");
            renderEpisodeBatch(page, cached, 0, original);
        } else {
            showEpisodesLoading(page);
            requestEpisodes(page, seasonGuid, folderGuid, original, 0, false);
        }
    }

    private void requestEpisodes(final LinearLayout page, final String guid, final String folderGuid,
                                 final PlayListItem original, final int stage, final boolean triedFolder) {
        if (guid == null || guid.isEmpty()) {
            showEpisodesEmpty(page);
            return;
        }
        // 命中缓存直接渲染
        List<PlayListItem> cached = episodesCache.get(guid);
        if (cached != null && !cached.isEmpty()) {
            AppLog.d("Episodes", "命中缓存 " + guid + " → " + cached.size() + " 集");
            hideEpisodesLoading(page);
            renderEpisodeBatch(page, cached, 0, original);
            return;
        }
        if (!episodesLoading.add(guid)) {
            AppLog.d("Episodes", "跳过重复请求 " + guid);
            return;
        }
        apiManager.getApi().getEpisodeList(guid).enqueue(new Callback<ApiResponse<List<PlayListItem>>>() {
            @Override
            public void onResponse(Call<ApiResponse<List<PlayListItem>>> call,
                                   Response<ApiResponse<List<PlayListItem>>> response) {
                episodesLoading.remove(guid);
                boolean ok = response.isSuccessful() && response.body() != null && response.body().code == 0
                        && response.body().data != null && !response.body().data.isEmpty();
                AppLog.d("Episodes", "episode/list(" + guid + ") → "
                        + (ok ? response.body().data.size() + " 集" : "空") + " stage=" + stage);
                if (ok) {
                    episodesCache.put(guid, response.body().data);
                    hideEpisodesLoading(page);
                    renderEpisodeBatch(page, response.body().data, 0, original);
                    return;
                }
                scheduleEpisodeRetry(page, guid, folderGuid, original, stage, triedFolder);
            }

            @Override
            public void onFailure(Call<ApiResponse<List<PlayListItem>>> call, Throwable t) {
                episodesLoading.remove(guid);
                AppLog.e("Episodes", "episode/list(" + guid + ") 失败: " + t.getMessage());
                scheduleEpisodeRetry(page, guid, folderGuid, original, stage, triedFolder);
            }
        });
    }

    /** 空结果处理：按 1.2s/4s/8s/15s 重试，仍空再用父文件夹，最后才显示空态 */
    private void scheduleEpisodeRetry(final LinearLayout page, final String guid, final String folderGuid,
                                      final PlayListItem original, final int stage, final boolean triedFolder) {
        if (stage < EPISODE_RETRY_DELAYS.length) {
            long delay = EPISODE_RETRY_DELAYS[stage];
            AppLog.d("Episodes", "第 " + (stage + 1) + " 次重试将在 " + delay + "ms 后");
            new Handler(Looper.getMainLooper()).postDelayed(
                    () -> requestEpisodes(page, guid, folderGuid, original, stage + 1, triedFolder), delay);
            return;
        }
        if (!triedFolder && folderGuid != null && !folderGuid.isEmpty() && !folderGuid.equals(guid)) {
            AppLog.d("Episodes", "多次为空，改用父文件夹 " + folderGuid);
            requestEpisodes(page, folderGuid, null, original, EPISODE_RETRY_DELAYS.length, true);
            return;
        }
        hideEpisodesLoading(page);
        showEpisodesEmpty(page);
    }

    private void showEpisodesLoading(LinearLayout page) {
        TextView t = new TextView(this);
        t.setTag("episodes_loading");
        t.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(90)));
        t.setGravity(Gravity.CENTER);
        t.setText("正在准备剧集…（扩展抓取需要几秒）");
        t.setTextColor(getResources().getColor(R.color.text_hint));
        t.setTextSize(14);
        page.addView(t);
    }

    private void hideEpisodesLoading(LinearLayout page) {
        for (int i = page.getChildCount() - 1; i >= 0; i--) {
            if ("episodes_loading".equals(page.getChildAt(i).getTag())) {
                page.removeViewAt(i);
            }
        }
    }

    /** 分批渲染，每批 30 集，避免 80 集一次性 addView 卡顿 */
    private void renderEpisodeBatch(final LinearLayout page, final List<PlayListItem> eps,
                                    final int from, final PlayListItem original) {
        int to = Math.min(from + 30, eps.size());
        for (int i = from; i < to; i++) {
            PlayListItem ep = eps.get(i);
            page.addView(makeEpisodeItem(ep, original != null && ep.guid != null
                    && ep.guid.equals(original.guid)));
            page.addView(makeSpacer(8));
        }
        if (from == 0) focusCurrentEpisode(page, original != null ? original.guid : null);
        if (to < eps.size()) {
            Button more = new Button(this);
            more.setText("加载更多（还有 " + (eps.size() - to) + " 集）");
            more.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(48)));
            more.setBackgroundResource(R.drawable.bg_btn_primary);
            more.setTextColor(getResources().getColor(R.color.text_white));
            more.setOnClickListener(v -> {
                page.removeView(more);
                renderEpisodeBatch(page, eps, to, original);
            });
            page.addView(more);
            page.addView(makeSpacer(8));
        }
    }

    private void showEpisodesEmpty(LinearLayout page) {
        TextView t = new TextView(this);
        t.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(120)));
        t.setGravity(Gravity.CENTER);
        t.setText("该季暂无剧集\n可以下拉刷新重试，或返回上一层换一季");
        t.setTextColor(getResources().getColor(R.color.text_hint));
        t.setTextSize(15);
        page.addView(t);
    }

    /** 显示季列表 */

    private void showSeasons(LinearLayout content, List<PlayListItem> episodes, PlayListItem item) {
        Map<Integer, List<PlayListItem>> map = new HashMap<>();
        for (PlayListItem ep : episodes) {
            int sn = ep.seasonNumber > 0 ? ep.seasonNumber : 1;
            if (!map.containsKey(sn)) map.put(sn, new ArrayList<PlayListItem>());
            map.get(sn).add(ep);
        }

        TextView h = new TextView(this);
        h.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        h.setPadding(0, 14, 0, 14);
        h.setText("选择剧集");
        h.setTextColor(getResources().getColor(R.color.text_primary));
        h.setTextSize(sectionTitleSize());
        h.setTypeface(Typeface.DEFAULT_BOLD);
        content.addView(h);

        List<Integer> nums = new ArrayList<>(map.keySet());
        java.util.Collections.sort(nums);
        for (final int sn : nums) {
            final List<PlayListItem> eps = map.get(sn);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setBackgroundResource(R.drawable.bg_media_card);
            card.setPadding(16, 18, 16, 18);
            card.setFocusable(true);
            card.setMinimumHeight(56);

            LinearLayout tc = new LinearLayout(this);
            tc.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            tc.setOrientation(LinearLayout.VERTICAL);
            tc.setGravity(Gravity.CENTER_VERTICAL);
            TextView st = new TextView(this); st.setTextSize(16); st.setTextColor(getResources().getColor(R.color.text_primary));
            st.setText("第 " + sn + " 季"); tc.addView(st);
            TextView ss = new TextView(this); ss.setTextSize(12); ss.setTextColor(getResources().getColor(R.color.text_hint));
            int epCount = 0;
            for (PlayListItem one : eps) {
                if (one.numberOfEpisodes > 0) epCount = Math.max(epCount, one.numberOfEpisodes);
            }
            ss.setText(epCount > 0 ? epCount + " 集" : "集数未知"); tc.addView(ss);
            card.addView(tc);

            TextView ar = new TextView(this);
            ar.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            ar.setText(">"); ar.setTextColor(getResources().getColor(R.color.text_hint)); ar.setTextSize(20);
            ar.setGravity(Gravity.CENTER); ar.setPadding(8, 0, 0, 0);
            card.addView(ar);

            card.setOnClickListener(v -> showEpisodes(eps, sn, sn == 1 ? item : item));
            content.addView(card);
            content.addView(makeSpacer(6));
        }
    }

    /** 显示某季剧集 */

    private void showEpisodes(List<PlayListItem> eps, int sn, PlayListItem original) {
        showingEpisodes = true;
        detachOverview();

        // 标题
        TextView h = new TextView(this);
        h.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 78));
        h.setGravity(Gravity.CENTER);
        h.setText("第 " + sn + " 季");
        h.setTextColor(getResources().getColor(R.color.text_primary)); h.setTextSize(21);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        moviesContainer.addView(h);
        moviesContainer.addView(makeSpacer(8));

        for (PlayListItem ep : eps) {
            moviesContainer.addView(makeEpisodeItem(ep, ep.guid.equals(original.guid)));
            moviesContainer.addView(makeSpacer(8));
        }
        focusCurrentEpisode(moviesContainer, original != null ? original.guid : null);
    }

    /** 剧集条目卡片 */

    /** 剧集列表渲染后滚到并聚焦当前在看的那一集 */
    private void focusCurrentEpisode(final ViewGroup container, final String currentGuid) {
        if (container == null || currentGuid == null || currentGuid.isEmpty()) return;
        container.post(new Runnable() {
            @Override
            public void run() {
                View target = null;
                for (int i = 0; i < container.getChildCount(); i++) {
                    View v = container.getChildAt(i);
                    if (v.getTag() instanceof String && ("ep_" + currentGuid).equals(v.getTag())) {
                        target = v;
                        break;
                    }
                }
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

    /** 把秒数压成 37:07，详情页按钮放得下 */
    private String shortDur(long sec) {
        if (sec <= 0) return "0:00";
        long m = sec / 60;
        long ss = sec % 60;
        return m + ":" + (ss < 10 ? "0" : "") + ss;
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


    // ==================== 媒体库 Tab ====================


    private void loadMediaLibraries() {
        isSearching = false;
        etSearch.setVisibility(View.VISIBLE);
        clearContainer(libraryContainer, tvLibraryLoading, tvLibraryEmpty);
        tvLibraryLoading.setVisibility(View.VISIBLE);

        final int[] retryCount = {1};
        apiManager.getApi().getMediaDbList().enqueue(new Callback<ApiResponse<List<MediaDbItem>>>() {
            @Override
            public void onResponse(Call<ApiResponse<List<MediaDbItem>>> call,
                                   Response<ApiResponse<List<MediaDbItem>>> response) {
                tvLibraryLoading.setVisibility(View.GONE);
                // Auth Failed 时重试一次
                if (response.body() != null && response.body().code == -2 && retryCount[0] > 0) {
                    retryCount[0]--;
                    Log.d("Home", "Auth Failed，重试中...");
                    call.clone().enqueue(this);
                    return;
                }
                if (response.isSuccessful() && response.body() != null && response.body().code == 0
                        && response.body().data != null && !response.body().data.isEmpty()) {
                    mediaLibraries.clear();
                    List<MediaDbItem> filteredLibs = new ArrayList<>();
                    for (MediaDbItem lib : response.body().data) {
                        // 同上：refresh_disabled 只表示禁止刷新，不代表隐藏。
                        filteredLibs.add(lib);
                    }
                    mediaLibraries.addAll(filteredLibs);
                    populateLibGrid(libraryContainer, filteredLibs);
                    loadLibCounts(filteredLibs);
                    return;
                }
                tvLibraryEmpty.setVisibility(View.VISIBLE);
            }
            @Override
            public void onFailure(Call<ApiResponse<List<MediaDbItem>>> call, Throwable t) {
                tvLibraryLoading.setVisibility(View.GONE);
                tvLibraryEmpty.setText("加载失败: " + t.getMessage());
                tvLibraryEmpty.setVisibility(View.VISIBLE);
            }
        });
    }

    // ==================== 搜索 ====================

    private void setupSearch() {
        etSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH
                    || actionId == EditorInfo.IME_ACTION_DONE
                    || actionId == EditorInfo.IME_ACTION_GO
                    || actionId == EditorInfo.IME_ACTION_UNSPECIFIED
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                String q = v.getText().toString().trim();
                performSearch(q);
                hideKeyboard();
                return true;
            }
            return false;
        });
    }

    private void hideKeyboard() {
        android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0);
    }

    /** 首页搜索入口：弹窗输入片名，结果在「媒体库」页展示 */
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
            switchTab(1);
            etSearch.setText(q);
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

    private void performSearch(String query) {
        if (query.isEmpty()) {
            clearSearch();
            return;
        }
        isSearching = true;
        libraryContainer.removeAllViews();
        tvLibraryLoading.setVisibility(View.VISIBLE);
        tvLibraryLoading.setText("搜索中...");

        SearchHelper.search(apiManager, query, new SearchHelper.SearchCallback() {
            @Override
            public void onResults(List<PlayListItem> results) {
                tvLibraryLoading.setVisibility(View.GONE);
                showSearchResults(results);
            }

            @Override
            public void onEmpty() {
                tvLibraryLoading.setVisibility(View.GONE);
                showSearchEmpty();
            }

            @Override
            public void onError(String msg) {
                tvLibraryLoading.setVisibility(View.GONE);
                tvLibraryEmpty.setText(msg);
                tvLibraryEmpty.setVisibility(View.VISIBLE);
            }
        });
    }

    private void showSearchResults(List<PlayListItem> results) {
        libraryContainer.removeAllViews();
        String q = etSearch.getText().toString().trim();

        TextView head = new TextView(this);
        head.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        head.setPadding(dpToPx(16), dpToPx(12), dpToPx(16), dpToPx(10));
        head.setText("「" + q + "」· " + results.size() + " 个结果");
        head.setTextColor(getResources().getColor(R.color.text_primary));
        head.setTextSize(16);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        libraryContainer.addView(head);

        boolean landscape = getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int perRow = landscape ? 6 : 3;
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int hpad = dpToPx(14), gap = dpToPx(8);
        int cardW = (screenW - hpad * 2 - gap * (perRow - 1)) / perRow;
        if (cardW < dpToPx(90)) cardW = dpToPx(90);
        int posterH = cardW * 4 / 3;

        for (int idx = 0; idx < results.size(); idx += perRow) {
            LinearLayout row = new LinearLayout(this);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(hpad, 0, hpad, gap);
            for (int c = 0; c < perRow; c++) {
                int i = idx + c;
                View child;
                if (i < results.size()) {
                    child = makeItemCard(results.get(i), cardW, posterH);
                } else {
                    child = new View(this);
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (c < perRow - 1) lp.rightMargin = gap;
                child.setLayoutParams(lp);
                row.addView(child);
            }
            libraryContainer.addView(row);
        }
        new Handler(Looper.getMainLooper()).post(() -> loadImagesLazily(libraryContainer, 0));
    }

    private void showSearchEmpty() {
        libraryContainer.removeAllViews();
        TextView empty = new TextView(this);
        empty.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 120));
        empty.setGravity(Gravity.CENTER);
        empty.setText("搜索无结果");
        empty.setTextColor(getResources().getColor(R.color.text_hint));
        empty.setTextSize(14);
        libraryContainer.addView(empty);
    }

    private void clearSearch() {
        if (isSearching) {
            isSearching = false;
            etSearch.setText("");
            etSearch.setVisibility(View.VISIBLE);
            loadMediaLibraries();
        }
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
                populateLibGrid(libraryContainer, libs);
            }
            @Override public void onFailure(Call<ApiResponse<Map<String, Integer>>> call, Throwable t) {}
        });
    }

    private void populateLibGrid(LinearLayout cont, List<MediaDbItem> libs) {
        cont.removeAllViews();

        int screenW = getResources().getDisplayMetrics().widthPixels;
        int gap = dpToPx(isLandscape() ? 18 : 12);
        int cols = isLandscape() ? 4 : 2;

        TextView head = new TextView(this);
        head.setText("媒体库  ·  " + libs.size());
        head.setTextColor(0xFFFFFFFF);
        head.setTextSize(sectionTitleSize());
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setPadding(sidePad(), dpToPx(10), sidePad(), dpToPx(6));
        cont.addView(head);

        int cardW = (screenW - sidePad() * 2 - gap * (cols - 1)) / cols;
        for (int idx = 0; idx < libs.size(); idx += cols) {
            LinearLayout row = new LinearLayout(this);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setClipChildren(false);
            row.setPadding(sidePad(), dpToPx(8), sidePad(), dpToPx(8));
            for (int c = 0; c < cols && idx + c < libs.size(); c++) {
                View card = makeLibraryCoverCard(libs.get(idx + c), cardW, false);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = gap;
                card.setLayoutParams(lp);
                row.addView(card);
            }
            cont.addView(row);
        }
    }



    private View makeLibCard(MediaDbItem lib) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setBackgroundResource(R.drawable.bg_media_card);
        card.setPadding(20, 20, 20, 20);
        card.setFocusable(true);
        card.setMinimumHeight(68);

        LinearLayout text = new LinearLayout(this);
        text.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        text.setOrientation(LinearLayout.VERTICAL);
        text.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setTextSize(18);
        title.setTextColor(getResources().getColor(R.color.text_primary));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setText(lib.title);
        text.addView(title);

        TextView sub = new TextView(this);
        sub.setTextSize(13);
        sub.setTextColor(getResources().getColor(R.color.text_secondary));
        Integer cnt = libCounts.get(lib.guid);
        sub.setText(cnt != null ? (cnt + " 部 · " + (lib.category != null ? lib.category : "未分类"))
                                : (lib.category != null ? lib.category : "未分类"));
        text.addView(sub);

        card.addView(text);

        TextView arrow = new TextView(this);
        arrow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        arrow.setText("❯");
        arrow.setTextColor(getResources().getColor(R.color.text_hint));
        arrow.setTextSize(20);
        arrow.setGravity(Gravity.CENTER);
        arrow.setPadding(8, 0, 0, 0);
        card.addView(arrow);

        card.setTag(lib);
        card.setOnClickListener(v -> {
            MediaDbItem m = (MediaDbItem) card.getTag();
            browseItemsInContainer(m.guid, m.title, libraryContainer, tvLibraryLoading);
        });
        return card;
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

    private void setupSettings() {
        tvSettingUsername.setText("用户名: " + prefs.getString("user", ""));
        String d = prefs.getString(PREF_DECODER, "hardware");
        tvDecoderValue.setText("hardware".equals(d) ? "硬解" : "软解");
        rlDecoderSetting.setOnClickListener(v -> toggleDecoder());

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
            card.setNextFocusDownId(tabMovies.getId());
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
            // 搜索框有焦点 → 隐藏键盘并清除搜索
            if (etSearch.isFocused()) {
                hideKeyboard();
                etSearch.clearFocus();
            }
            // 搜索模式 → 清除搜索
            if (isSearching) {
                clearSearch();
                return true;
            }
            // 媒体库浏览中 → 返回媒体库首页
            if (currentTab == 1 && savedBrowseGuid != null) {
                savedBrowseGuid = null; savedBrowseList = null;
                loadMediaLibraries();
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
        final android.view.View tabBar = findViewById(R.id.tabBar);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = insets.getSystemWindowInsetTop();
            int bottom = insets.getSystemWindowInsetBottom();
            // 顶部避让状态栏；底部不再给根布局留白，而是让底部菜单栏本身延伸到手势条下方，
            // 这样小白条区域显示的就是菜单栏的同一种颜色，不会出现一条色差
            v.setPadding(v.getPaddingLeft(), padTop + top, v.getPaddingRight(), padBottom);
            if (tabBar != null) {
                int baseH = (int) (52 * getResources().getDisplayMetrics().density);
                android.view.ViewGroup.LayoutParams lp = tabBar.getLayoutParams();
                if (lp.height != baseH + bottom) {
                    lp.height = baseH + bottom;
                    tabBar.setLayoutParams(lp);
                }
                if (tabBar.getPaddingBottom() != bottom) {
                    tabBar.setPadding(tabBar.getPaddingLeft(), tabBar.getPaddingTop(),
                            tabBar.getPaddingRight(), bottom);
                }
            }
            return insets;
        });
        root.requestApplyInsets();
    }

}
