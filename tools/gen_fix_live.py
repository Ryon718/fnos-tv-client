# -*- coding: utf-8 -*-
"""1) 分区标题去掉「查看全部」入口，只留标题；2) 直播库走直播频道接口。"""
import io

P = "app/src/main/java/com/fntv/app/HomeActivity.java"
s = io.open(P, encoding="utf-8").read()

def rep(old, new, note):
    global s
    assert old in s, "NOT FOUND: " + note
    s = s.replace(old, new, 1)
    print("ok:", note)

# ---------- 1. 分区标题只留标题 ----------
rep("""        final TextView arrow = new TextView(this);
        arrow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        arrow.setText("查看全部 ›");
        arrow.setTextColor(0xFF8A93A6);
        arrow.setTextSize(isLandscape() ? 14 : 12);
        arrow.setPadding(dpToPx(10), dpToPx(6), dpToPx(2), dpToPx(6));
        headerRow.addView(arrow);

        View.OnClickListener openLib = v -> browseItems(libGuid, libTitle);
        headerRow.setOnClickListener(openLib);
        headerRow.setClickable(true);
        headerRow.setFocusable(true);
        headerRow.setFocusableInTouchMode(false);
        headerRow.setOnFocusChangeListener((v, f) ->
                arrow.setTextColor(f ? 0xFFFFFFFF : 0xFF8A93A6));
        arrow.setOnClickListener(openLib);
        return headerRow;""",
    """        // 这里只是分区标签，不再是入口：进库统一走顶部「媒体库」封面墙，
        // 少一个焦点停靠点，也少一处视觉噪音。
        return headerRow;""",
    "section header label only")

# ---------- 2. 直播库识别 ----------
rep("""    private boolean isLandscape() {""",
    """    /** 直播类的虚拟媒体库：内容不是 Movie/TV，而是 LiveChannel，必须走直播接口 */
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

    private boolean isLandscape() {""",
    "isLiveLibrary helper")

# ---------- 3. 首页预览：直播库改走直播接口 ----------
rep("""            final String guid = lib.guid;
            apiManager.getApi().getItemList(ItemListRequest.browseLibrary(guid))""",
    """            final String guid = lib.guid;
            ItemListRequest previewReq = isLiveLibrary(guid)
                    ? ItemListRequest.browseLiveChannels()
                    : ItemListRequest.browseLibrary(guid);
            apiManager.getApi().getItemList(previewReq)""",
    "preview live branch")

# ---------- 4. 封面补拉：同样分支 ----------
rep("""        ItemListRequest req = new ItemListRequest(lib.guid,
                Arrays.asList("Movie", "TV", "Directory", "Video"),
                true, "create_time", "DESC", 6);""",
    """        ItemListRequest req = isLiveLibrary(lib.guid)
                ? ItemListRequest.browseLiveChannels()
                : new ItemListRequest(lib.guid,
                        Arrays.asList("Movie", "TV", "Directory", "Video"),
                        true, "create_time", "DESC", 6);""",
    "cover fetch live branch")

# ---------- 5. 点卡片进库：直播库分流 ----------
rep("""            MediaDbItem m = (MediaDbItem) card.getTag();
            AppLog.d("Lib", "打开媒体库：" + m.title);
            if (fromHome) browseItems(m.guid, m.title);
            else browseItemsInContainer(m.guid, m.title, libraryContainer, tvLibraryLoading);""",
    """            MediaDbItem m = (MediaDbItem) card.getTag();
            AppLog.d("Lib", "打开媒体库：" + m.title + " live=" + isLiveLibrary(m.guid));
            if (isLiveLibrary(m.guid)) {
                switchTab(0);
                browseLiveChannels();
            } else if (fromHome) {
                browseItems(m.guid, m.title);
            } else {
                browseItemsInContainer(m.guid, m.title, libraryContainer, tvLibraryLoading);
            }""",
    "card click live routing")

# ---------- 6. 「查看全部」调用点也分流（首页分区/其他入口仍可能走到） ----------
rep("""    private void browseItems(String ancestorGuid, String title) {
        browseItemsInContainer(ancestorGuid, title, moviesContainer, tvMoviesLoading);
    }""",
    """    private void browseItems(String ancestorGuid, String title) {
        if (isLiveLibrary(ancestorGuid)) {
            browseLiveChannels();
            return;
        }
        browseItemsInContainer(ancestorGuid, title, moviesContainer, tvMoviesLoading);
    }""",
    "browseItems live routing")

# ---------- 7. 空库文案不再提「查看全部」 ----------
rep("""                t.setText("暂无内容 · 点「查看全部 ›」进入");""",
    """                t.setText("暂无内容");""",
    "empty preview text")

io.open(P, "w", encoding="utf-8").write(s)
print("done")
