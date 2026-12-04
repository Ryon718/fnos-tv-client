# 飞牛影视 TV（fnos-tv-client）

[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue.svg)](LICENSE)
[![Latest release](https://img.shields.io/github/v/release/Ryon718/fnos-tv-client?label=release)](https://github.com/Ryon718/fnos-tv-client/releases/latest)
[![Platform](https://img.shields.io/badge/platform-Android%204.4%2B-3ddc84.svg)](#环境要求)

飞牛 fnOS 影视的第三方 Android TV 客户端，在 [tianlmm/fnos_tv_danmu](https://github.com/tianlmm/fnos_tv_danmu) 基础上二次开发。

保留原项目的播放器、弹幕、在线扩展与登录协议，重做了界面与登录体验，并补上了直播的台标与节目单。

> 本项目为第三方客户端，与飞牛官方无关。

## 截图

<p align="center">
  <img src="docs/screenshots/tv-home.jpg" width="820" alt="电视端首页"><br>
  <sub>电视端：主视觉 + 继续播放 + 媒体库封面墙</sub>
</p>

<p align="center">
  <img src="docs/screenshots/mobile-home.jpg" width="250" alt="手机端首页">
  &nbsp;&nbsp;
  <img src="docs/screenshots/detail.jpg" width="250" alt="详情页与选集">
  &nbsp;&nbsp;
  <img src="docs/screenshots/login.jpg" width="470" alt="登录页">
</p>

## 下载

从 [Releases](https://github.com/Ryon718/fnos-tv-client/releases/latest) 下载最新 APK。

App 内「设置 → 检查更新」会从本仓库根目录的 `update.json` 自动检测新版本。

## 相比原版的改动

**登录**
- 局域网自动发现：枚举本机网段、并发探测 5666 端口，用 `/v/api/v1/sys/version` 校验是否飞牛服务，抓首页 `<title>` 作设备名
- 手机扫码输入：电视端内嵌 HTTP 服务 + 二维码，手机同 WiFi 填完自动回填并登录（一次性 token，30 分钟过期）
- 遥控器不用再一格一格敲账号密码

**界面**
- 影院风深色：纯黑画布、灰阶层次、单一红色强调
- 首页主视觉、媒体库封面墙、继续观看（一屏两部、焦点驱动平移）
- 遥控器焦点居中：焦点落到哪个卡片，页面平滑滚到屏幕中央
- 详情页、剧集列表重做；去掉多余的「外观」设置

**直播**
- 频道卡片显示台标、当前节目、进度条、下一档
- 长按 OK 看全天节目单，「正在播」高亮并自动定位
- 台标与节目单来自公开 EPG 服务，按频道名归一化匹配（自动剥离 FHD / 4K / 高清等前缀）
- 取不到时降级为文字徽标，不会出现裂图

## 安装

1. 下载 APK；
2. 电视 / 手机允许「安装未知来源应用」；
3. 打开 App，服务器填 `http://<你的NAS地址>:5666`，账号密码用**飞牛影视的账号**（不是 fnOS 系统账号）；
4. 弹幕服务器默认按 NAS 地址推算为 `:9321`，未部署 danmu-api 时可在设置里改成自己的地址。

> 本版包名 `com.ryon718.fnostv`、签名自签，与原版不一致，**升级前需先卸载旧版**。

## 环境要求

| 项 | 要求 |
|---|---|
| 系统 | Android 4.4（API 19）及以上 |
| 服务端 | 飞牛影视（trim.media）已安装并启用 |
| 在线资源（可选） | [fnmedia-ext](https://github.com/yujian0815/fnmedia-ext) 影视在线扩展 |
| 弹幕（可选） | [danmu_api](https://github.com/huangxd-/danmu_api)，默认端口 9321 |

## 构建

需要 JDK 17 与 Android SDK（compileSdk 34、build-tools 34.0.0）。

```bash
echo "sdk.dir=/path/to/android-sdk" > local.properties
export JAVA_HOME=/path/to/jdk17
./gradlew assembleRelease
```

产物在 `app/build/outputs/apk/release/`。

**签名**：仓库不含私钥。release 构建读取根目录的 `keystore.properties`：

```properties
storeFile=your-release.jks
storePassword=******
keyAlias=your_alias
keyPassword=******
```

没有这个文件时构建回退到 debug 签名。请自行用 `keytool` 生成并**离线备份**——丢了就无法覆盖升级。

## 配置

对外链接集中在 `app/src/main/java/com/fntv/app/AppConfig.java`：

```java
public static final String APP_NAME = "飞牛影视 TV";
public static final String GITHUB_OWNER = "Ryon718";
public static final String GITHUB_REPO = "fnos-tv-client";
public static final String BRANCH = "main";
```

改仓库只动这一处，更新与反馈地址都会跟着变。

## 发版

1. 改 `app/build.gradle` 里的 `versionCode` / `versionName`
2. `./gradlew assembleRelease`
3. 把 APK 传到 Releases，tag 用 `v<versionName>`
4. 更新根目录 `update.json`（`versionCode` 必须大于线上版本，`sha256` 用 APK 实际值）
5. 刷新 jsDelivr 缓存，否则客户端可能几小时内读不到新版本：

   ```bash
   curl "https://purge.jsdelivr.net/gh/Ryon718/fnos-tv-client@main/update.json"
   ```

   `apkUrls` 建议国内镜像在前（`ghfast.top` / `gh-proxy.com`），GitHub 直链在国内多数网络不可达，只作兜底。

`update.json` 格式：

```json
{
  "versionCode": 98,
  "versionName": "3.0.0",
  "apkUrl": "https://github.com/Ryon718/fnos-tv-client/releases/download/v3.0.0/FnOSTV_v3.0.0.apk",
  "changelog": "更新内容",
  "forceUpdate": false,
  "apkUrls": ["..."],
  "sha256": "..."
}
```

客户端按 jsDelivr → fastly → raw 三级回退拉取，因为 `raw.githubusercontent.com` 在国内经常不可达。

## 版本历史

逐版更新说明见 [Releases](https://github.com/Ryon718/fnos-tv-client/releases)。近期主要变化：

- 播放器控制条压成单排：播放/暂停图标按钮 + −10s / +10s / 倍速 / 选集 / 下一集 / 信息 / 画质 / 弹幕 / 音轨 / 字幕 / 比例 / 片头尾 / HDR，并删除实测无效的亮度调节
- 弹幕、音轨、字幕、HDR 等播放设置从「信息」页移到播放界面底部
- 全局海报背景：接入 MoviePilot 海报墙、15 秒轮换、虚化强度用进度条连续调节、登录页同步显示
- 配置同步：电视端出二维码，手机扫码填地址（含节目单数据源），MoviePilot 地址可自动探测
- 竖屏顶栏适配（设置不再被挤出屏幕）、账号收进图标、电视桌面改为整块横幅 banner
- 移动端剧集详情页默认展开选集
- 播放收尾修正：播完写入终态进度（不再停在 9x%），并补上报「已看」标记
- 「设置 → 关于」新增开源许可入口，GPL-3.0 全文与 NOTICE 随安装包内置

以下为早期版本的详细记录：

- **1.1.3** 选中描边改为品牌蓝 #4FB2F7（2.5dp），当前集仍用白边标记
- **1.1.2** 选中描边：压在画面边缘、2dp，去掉「画面里画框」的双线观感
- **1.1.1** 选中边框修正：
  - 左右安全边距 40dp→48dp（电视过扫描会吃掉最边上一列）
  - 描边内缩 2dp、行首聚焦整行多让 6dp，边框不再被裁
  - 媒体库封面卡描边贴到封面图
- **1.1.0** 首页分区选中边框与评分：
  - 首页各分区（电视剧/电影/动漫/TOP250/直播）行容器不再裁切放大后的卡片，行首行尾自动让位
  - 评分统一保留一位小数（6.333253261743451 → 6.3），首页/列表/详情/角标全部生效
  - 海报圆角与描边圆角对齐
- **1.0.9** 聚焦效果：
  - 描边只贴画面（不再给整张卡套一圈白框），圆角与海报一致
  - 行首/行尾卡片放大时整行自动平移让位，不裁切、不压住邻卡
- **1.0.8** 修复首页「继续播放」：
  - 数据回来后真正渲染到新容器（原先仍指向已删除的轮播槽位，导致整行不显示）
  - 1-3 部时卡片放大到 1/3 屏宽，超过 5 部才横向滚动
  - 卡片选中效果与媒体库列表统一为整卡白框
- **1.0.7** 选中效果与跳转框排版：
  - 列表页卡片聚焦改为整卡白色圆角外框（不再只在边缘出现两条细线）
  - 选集跳转框选中由整块白底改为品牌蓝底白字，文字不再消失
  - 跳转框等宽、强制单行、一排 8 个自动换行
- **1.0.6** 选集交互重做：
  - 横竖屏按实际像素判定，修掉电视被当成竖屏、选集只排两列的问题
  - 详情页「继续播放 / 小海报」可选中，先选中它，选集与集卡片才展开
  - 选集每 20 集一档跳转框（1-20 / 21-40 …），自动落在正在看的那一档
  - 集卡片加载集截图，缺失时用剧海报压暗 + 集号兜底
- **1.0.5** 详情页对齐官方、选集内联：
  - 主视觉铺满整屏，信息压左侧，左下角小海报 + 「共 N 季」，支持标题艺术字
  - 选集改成详情页内的「季胶囊 + 集网格」，不再跳页
  - 修复点季进不去选集：季 / 剧 / 父级 guid 依次回退
- **1.0.4** 其他页面按官方版式重做：
  - 媒体库列表页：面包屑 + 排序/布局，海报带评分与 4K 角标，下方片名与「共 N 集 · 年份」
  - 详情页：主视觉大图铺底，标题/元信息/简介压在图上，白色播放胶囊，左上角返回
  - 选集页：三列 16:9 卡片（集号 + 片名 + 简介 + 4K + 已看进度）
  - 播放器控制条：底部渐变压暗 + 白色主按钮 + 胶囊次级按钮
  - 二级页面自动隐藏顶栏
- **1.0.3** 首页按官方版式重做：
  - 去掉底部三个标签，改单页滚动；顶栏新增搜索 / 刷新 / 账号 / 设置 + 时钟
  - 继续播放改为横排 16:9 卡片（一屏五部，带进度条与集数），媒体库改为横向封面墙
  - 删除原「媒体库」页（空白卡片与悬浮搜索框随之消失），搜索改为独立结果页
- **1.0.2** 视觉收尾：
  - 图标改为飞牛蓝渐变卡片 + 纯白图形（底色烘进前景层，电视桌面只取前景时也是完整图标）
  - 首页顶栏与登录页使用官方构图的横幅标识（飞牛蓝图形 + 官方字标）
  - 登录页输入框重复显示、横屏常驻扫码区修复
- **1.0.0** 首个版本。基于上游 v1.6.6 的完整重构：
  - 图标：飞牛影视官方图形（胶片格 + 牛头播放键），深空黑底
  - 登录：局域网自动扫描、手机扫码远程输入
  - 界面：影院风深色、焦点平滑居中、媒体库封面墙、继续观看一屏两部
  - 直播：台标、当前节目、全天节目单
  - 自有签名与包名 `com.ryon718.fnostv`，更新与反馈指向本仓库

## 致谢

- [**tianlmm/fnos_tv_danmu**](https://github.com/tianlmm/fnos_tv_danmu) — 上游项目
- [**rgcaafe/fnos_tv_danmu**](https://github.com/rgcaafe/fnos_tv_danmu) — 更早的上游
- [**fntv-electron**](https://github.com/QiaoKes/fntv-electron) — 飞牛影视 API 接口逻辑参考
- [**fnmedia-ext**](https://github.com/yujian0815/fnmedia-ext) — 影视在线扩展
- [**Danmu API**](https://github.com/huangxd-/danmu_api) — 弹幕数据服务
- **ExoPlayer** — 播放器

## 声明

本项目为第三方客户端，与飞牛官方无关。在线资源来自用户自行配置的扩展与接口，
本项目不提供、不存储、不分发任何影视内容，请自行确保合法使用。

**License**：[GPL-3.0](LICENSE)。本项目是 [tianlmm/fnos_tv_danmu](https://github.com/tianlmm/fnos_tv_danmu)（同为 GPL-3.0）的衍生作品，
原始版权归原作者所有，上游版权声明与许可证声明均予保留。

修改声明、上游版权归属、第三方组件许可证与商标说明见 [NOTICE](NOTICE)。

- 「飞牛」「fnOS」「飞牛影视」等名称与标识归其权利人所有，本项目仅在说明兼容性时提及，与官方无隶属或背书关系。
- 本项目按「现状」提供，不含任何担保；因使用造成的任何损失由使用者自行承担。
- 仓库不含签名私钥，`keystore.properties` 与 `*.jks` 已列入 `.gitignore`；自行构建的包与本仓库 Release 签名不同，无法互相覆盖安装。
