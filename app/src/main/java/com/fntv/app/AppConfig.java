package com.fntv.app;

/**
 * 应用元信息与对外链接的唯一出处。
 *
 * 换仓库、换反馈地址、换应用名，只改这一个文件，不要散落到各处。
 * 填好 GITHUB_OWNER / GITHUB_REPO 之后，在线更新与问题反馈会自动指向你的仓库。
 */
public final class AppConfig {

    /** 应用显示名（首页「关于」、手机扫码页都会用到） */
    public static final String APP_NAME = "飞牛影视 TV";

    // ==================== 你的 GitHub ====================

    /** GitHub 用户名，留空则视为「本地自建版」，不检查在线更新 */
    public static final String GITHUB_OWNER = "Ryon718";

    /** 仓库名 */
    public static final String GITHUB_REPO = "fnos-tv-client";

    /** 默认分支 */
    public static final String BRANCH = "main";

    // ==================== 派生地址 ====================

    public static String repoUrl() {
        return "https://github.com/" + GITHUB_OWNER + "/" + GITHUB_REPO;
    }

    public static String issuesUrl() {
        return repoUrl() + "/issues";
    }

    public static String releasesUrl() {
        return repoUrl() + "/releases";
    }

    /** 是否已配置为自己的仓库 */
    public static boolean hasRepo() {
        return GITHUB_OWNER != null && GITHUB_OWNER.trim().length() > 0
                && GITHUB_REPO != null && GITHUB_REPO.trim().length() > 0;
    }

    /**
     * update.json 的候选地址，按优先级尝试。
     *
     * jsDelivr 的「分支 → 提交」解析结果会缓存十几个小时，purge 也未必立刻生效，
     * 所以第二、三位放两个国内的 raw 镜像：它们每次都回源，能立刻拿到最新 manifest。
     * 客户端会取所有源里 versionCode 最大的那份，谁新用谁。
     */
    public static String[] updateUrls() {
        if (!hasRepo()) return new String[0];
        String path = GITHUB_OWNER + "/" + GITHUB_REPO + "@" + BRANCH + "/update.json";
        String raw = "https://raw.githubusercontent.com/" + GITHUB_OWNER + "/" + GITHUB_REPO
                + "/" + BRANCH + "/update.json";
        // 发版时会把 update.json 也传一份到 Release 资产，这个地址每个版本都会变，最不可能命中旧缓存
        String asset = "https://github.com/" + GITHUB_OWNER + "/" + GITHUB_REPO
                + "/releases/latest/download/update.json";
        return new String[]{
                "https://ghfast.top/" + raw,
                "https://gh-proxy.com/" + raw,
                "https://ghfast.top/" + asset,
                "https://gh-proxy.com/" + asset,
                raw,
                "https://fastly.jsdelivr.net/gh/" + path,
                "https://cdn.jsdelivr.net/gh/" + path
        };
    }

    private AppConfig() {
    }
}
