# Changelog

All notable changes to **Where-In（食途纯移动端）** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/lang/zh-CN/).

Commit messages follow [Conventional Commits](https://www.conventionalcommits.org/zh-hans/v1.0.0/) (`feat`, `fix`, `style`, `refactor`, `perf`, `docs`, `test`, `ci`, `chore`).

## [Unreleased]

## [1.5.4] - 2026-12-06

### Added
- **全新高质感开屏启动体验「V04 · 江南水墨晕染（Jiangnan Ink Bloom）」（`JiangnanInkSplashOverlay.kt`、`MainActivity.kt`、`res/font/noto_serif_*`）**：
  - 以宣纸暖白底布（`#F7F4EC`）叠加低透明纸纤维纹理，内置 12 KB 精简子集版 SIL OFL 思源宋体（Medium/Bold）与斜体衬线字体，确保全机型呈现正统宋体书法「食途」与斜体 `WHERE-IN` 字标而不回退为黑体。
  - 实现多层青瓷水墨径向晕染、墨韵水线、双层江南远山薄雾缓升、朱砂方印「味」弹性落纸与微涟漪动效；使用 `drawBehind` 将水墨中心光学锁定在书法轴心（兼容各种长宽比与横竖屏），并以 `withFrameNanos` 双帧同步确保首帧排版完成后从墨滴初晕完整起播，约 1.5 秒轻抬淡出无缝进入底层并行就绪的主页工作台（260ms 后轻点屏幕可加速跳过，同时兼容系统关闭动画选项）。

### Fixed
- **彻底消除 Android 12–15 纯黑冷启动屏与居中原生图标闪现（`values-v31/themes.xml`、`splash_transparent_icon.xml`、`values*/themes.xml`、`MainActivity.kt`）**：
  - 新增 `values-v31/themes.xml` 并将系统 `windowSplashScreenBackground` 与低版本 `windowBackground` 统一配置为宣纸暖白 `#F7F4EC`，配合透明占位图标 `splash_transparent_icon.xml` 与 `splashScreen.setOnExitAnimationListener { it.remove() }` 实现 0ms 无黑屏、无丑图标无缝交接。
  - 通过进程级标记保证开屏动画仅在冷启动播放一次（横竖屏/字号变更不重播），并将 Android 13+ 通知权限弹窗延后至开屏结束后触发，避免打断开屏画面；同步在 `AdaptiveLayoutTest.kt` 补充启动主题防黑屏、字体资源与交接逻辑守护单测。

## [1.5.3] - 2026-12-06

### Fixed
- **修复地图页上方店铺胶囊排不随底部卡片切换、同 ID 多点重复高亮与 WebView 重复重绘抖动（`MapSurfaceSlot.kt`、`assets/map/index.html`）**：
  - 将地图底部卡片上方的店铺胶囊排重构为 `LazyRow(state = spotStripState)`，以索引 `idx == safeSelectedIndex` 唯一高亮并自动平滑居中滚动当前选中店铺；为胶囊切换补充色彩与微缩放动效。
  - 将底部浮卡从裸拖拽瞬切升级为 1:1 跟手 `HorizontalPager` 卡片轮播（附 GPU `graphicsLayer` 景深缩放与阻尼弹簧翻页），并在 `settledPage` 增加 85ms 防抖后才平移地图镜头，合并重复 JS `selectMarker` 调用与 `focusMarker` 二次全量重绘；同时补充地图首帧青瓷淡出加载层与进出地图过渡动画。
- **消除流式生成期间的高频全屏重渲染与抢滚问题（`ChatViewModel.kt`、`ChatScreen.kt`）**：
  - 在 `ChatViewModel` 为 SSE `chunk/text_delta` 引入线程安全的 60ms 微批合帧节流（步骤切换/完成/取消前同步 `flush` 零丢字），显著降低流式期间的 `uiState` 与 Markdown 重算频次。
  - 将流式自动滚底升级为 90ms 节流 + 临近底部判定（`!isScrollInProgress && isNearBottom`），避免用户上滑阅读历史消息时被强行拽回底部。

### Changed
- **全站交互切换与重渲染微动效统一打磨（`ChatScreen.kt`、`RestaurantSection.kt`、`SpatialItineraryCard.kt`、`PinboardAndSettingsSheets.kt`、`TurnActivitySection.kt`、`ShopPhotoComponents.kt`）**：
  - 为欢迎页 ↔ 对话工作台、顶栏 5-Tab、消息卡高度与底部快捷跳转、调研进度条标题切换、门店分类筛选、行程 3 段与口碑 2 段子页签全面补齐方向感知 `AnimatedContent` / `AnimatedVisibility` / `animateContentSize` 平滑过渡。
  - 将设置页 7-Tab 顶栏升级为 `LazyRow` 真实居中联动（适配 1.25× 大字号）并增加保存反馈条自动淡出；将详情页情绪分布条、多图轮播指示点与全屏灯箱缩略图条升级为弹性动画与自动居中联动；扩展 `scripts/verify_mumu_overlays_and_bounds.py` 自动化验证地图连滑切卡与胶囊居中滚动。

## [1.5.2] - 2026-12-05

### Fixed
- **彻底修复门店详情封面图与大众点评实际封面不一致并消灭误导性本地假美食兜底图（`OnDeviceDianpingRunner.kt`、`AmapClient.kt`、`Models.kt`、`TurnFactLedger.kt`、`DossierAssembler.kt`、`JsonMappers.kt`、`OnDeviceToolRegistry.kt`、`ShopPhotoComponents.kt`）**：
  - 在大众点评 PC 搜索（`#shop-all-list li .pic img` / 页面状态树）与详情探针（`window.__xhrCache__` 中的 `unify/shop.bin` 官方封面 `defaultPic`、`wxmapi/shop/shopinfo`、相册/推荐菜接口、JSON-LD `image`、`og:image` 及 DOM 相册节点）打通真实封面图与多图相册提取，严格置顶大众点评官方主封面并经白名单输出 `cover_url` + `photo_urls`（最多 10 张，继续严禁任何个人券/会员折扣泄露）；同步在高德 `AmapClient` 提取 POI `photos` 数组作为二次实拍图补充。
  - 新增 `ShopPhotoUrlUtils`（自动升级 `//` 与 `http://` 为 `https://`、过滤头像/图标/SVG/GIF/极小缩略图，并在保留原始签名参数前提下对同源多尺寸 CDN 变体去重）及 `buildShopImageRequest()`（自动附带桌面 `User-Agent` 与平台 `Referer` 头，避免 `meituan.net`/`dpfile.com` 防盗链 403）。
  - 在 `OnDeviceToolRegistry` 引入 `shop_photo_schema = 2` 自动失效升级前的无图旧缓存；彻底移除列表、预选车与详情页中误导性的本地静态食物兜底图（如小笼包 `img_soup_dumplings`），无图时改为诚实的青瓷磨砂占位卡并直达大众点评官方相册。

### Added
- **门店详情多图滑动相册轮播与全屏液态玻璃灯箱（`ShopPhotoComponents.kt`、`RestaurantSection.kt`、`PinboardAndSettingsSheets.kt`、`ChatScreen.kt`）**：
  - 详情页顶部升级为可左右滑动的 `HorizontalPager` 多图实拍画廊（附动态页码圆点与 `1 / N 相册` 液态玻璃胶囊），支持点击打开符合安全区/挖孔规范的全屏 `ShopPhotoLightboxDialog` 原图浏览器与底部缩略图导航条；同步打通 `PinnedShop.coverUrl` 使预选排程车及地图切入详情均完整保留实拍封面。
  - 新增 `ShopPhotoPipelineTest.kt`（6 项全链路单测 + 禁止 UI 引用本地假食物兜底图的静态架构守卫），并扩展 `scripts/verify_mumu_overlays_and_bounds.py` 自动化验证多图轮播左滑、全屏灯箱与无图诚实占位。

## [1.5.1] - 2026-12-05

### Fixed
- **彻底修复真机挖孔/刘海屏打开全屏地图时底部浮动卡片被截断一半的历史问题（`MapSurfaceSlot.kt`、`ChatScreen.kt`）**：将 `DualModeMapExplorerDialog` 从独立 Android `Dialog` 次级窗口重构为 `MainActivity` 原生 Edge-to-Edge 窗口内的全屏叠加层（配合 `BackHandler` 响应系统返回键与显式根 `Box` 层级管理），彻底消除真机 ROM 上 `Dialog` 窗口无法进入挖孔状态栏而被整块下移导致的顶部深灰遮罩条与底部按钮截断问题；同步优化底部安全留白至 `14.dp` 并调整地图视野避让像素。
- **全站排查并统一修复全部浮空弹窗与底部表单的 Edge-to-Edge 挖孔模糊、双倍底栏内边距与小屏截断隐患**：
  - 在 `LiquidGlassEngine.kt` 升级 `ApplyWindowBehindBlur`（统一为次级 `Dialog`/`ModalBottomSheet` 窗口配置 `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS / SHORT_EDGES`、透明状态栏/导航栏与 `isNavigationBarContrastEnforced = false`），并新增 `LiquidGlassDialogHost` 统一承载全部 4 处浮空弹窗（`LiquidGlassConfirmDialog`、`DiagnosticLogViewerDialog`、`PlatformQrLoginModal`、`InteractiveVerificationWebViewDialog`），严格限定在 `safeTopBarPadding() ∩ safeBottomDockPadding(includeIme = true)` 安全视口内。
  - 为全站全部 5 处 `ModalBottomSheet`（预选排程车、7 页设置、门店详情、平台风控验证、系统动作表）统一补充 `contentWindowInsets = { WindowInsets(0, 0, 0, 0) }`，消除三键导航栏/底部安全区双倍垫高与底部磨砂断层；统一 `PlatformChallengeSheet` 为顶角 `36.dp` 磨砂底板并补充纵向滚动；为 `PinboardBottomSheet` / `SettingsBottomSheet` 启用输入法键盘避让（`includeIme = true`）与按屏高动态计算的响应式分页高度（`computeResponsiveSheetPagerBounds`）。
  - 修复打开左侧历史会话抽屉后按系统返回键直接退出 App 而非收起抽屉的问题（新增 `BackHandler(enabled = drawerState.isOpen)`）。

### Added
- **补齐窗口安全区与多形态真机边界自动化回归测试体系**：
  - 在 `AdaptiveLayoutTest.kt` 新增响应式分页高度数学边界单测与静态架构防回归守卫（CI 自动校验全站零裸 `Dialog(` 调用、地图页禁用 `Dialog(`、全部 `ModalBottomSheet` 必须声明 `contentWindowInsets = WindowInsets(0)` + `ApplyWindowBehindBlur` + `safeBottomDockPadding`）。
  - 新增 `scripts/verify_mumu_overlays_and_bounds.py` 多形态模拟器压力回归脚本，自动在顶底双刘海（`cutout.emulation.double`）+ 1.25x 大字体 + 瀑布曲面屏（`cutout.emulation.waterfall`）下遍历全站 10 个核心场景并通过 `uiautomator` 执行逐控件坐标安全边界数学断言。

## [1.5.0] - 2026-12-05

### Added
- **原生 iOS 26 级「青瓷液态玻璃（Celadon Liquid Glass）」光学渲染与交互引擎**：集成 `dev.chrisbanes.haze:haze:1.5.1`，新增 `LiquidGlassEngine.kt`，构建双层无递归 GPU 实时背景模糊管线（`LocalAuroraHazeState` + `LocalChromeHazeState`）、8 档光学材质（`ClearCapsule` / `RegularControl` / `TintedCeladon` / `SheetFrost` / `DarkOverlay` / `MintTint` / `AmberTint` / `RoseTint`）、120° 左上角高光与青瓷色散折射描边、冷/暖双态动态极光画布（`LiquidGlassAuroraBackdrop`）、弹性按压缩放触控反馈（`0.965f` + 触觉反馈）、支持 `HorizontalPager` 1:1 跟手滑动的液态玻璃透镜分段栏（`LiquidGlassSlidingSegmentBar`）以及 Android 12+ 弹窗/底栏系统级 `FLAG_BLUR_BEHIND` 实时高斯背景模糊。

### Changed
- **全站 13 个界面 100% 高保真液态玻璃重构（零功能减损，完整保留异形/曲面屏适配）**：
  - **对话工作台与悬浮玻璃导航壳层（`ChatScreen.kt`）**：升级为无硬边界悬浮顶栏/底栏与上下渐进模糊边缘（`LiquidGlassProgressiveEdgeScrim`），动态测算安全留白使滚动内容可顺滑滚入玻璃栏下方并实时折射模糊；历史会话抽屉（`ModalDrawerSheet`）接入跨层 26dp 实时 GPU 模糊背景。
  - **探店卡片、口碑与门店详情弹窗（`RestaurantSection.kt`）**：升级门店卡片、双面争议/原帖 2 段滑动玻璃胶囊及 `36.dp` `SheetFrost` 详情底部弹窗（暗玻璃评分与关闭球、4 格彩透生态直达瓷砖、情绪分布条、红黑榜语义玻璃卡）。
  - **酒店推荐与行程规划（`SpatialItineraryCard.kt`）**：升级携程酒店玻璃卡片、行程 3 段暗透镜滑动玻璃栏与薄荷/玫瑰/琥珀语义玻璃时间轴节点（防打烊预警/排队提醒/顺畅）。
  - **预选排程车、7 页端侧设置、全屏双模地图与验证弹窗（`PinboardAndSettingsSheets.kt`、`MapSurfaceSlot.kt`、`PlatformQrLoginModal.kt`、`PlatformChallengeSheet.kt`、`LiquidGlassComponents.kt`）**：全量升级为统一光学层级玻璃容器、胶囊操作栏、地图悬浮双模/图例/品类/缩放玻璃控件及 3 步扫码认证与脱敏日志玻璃弹窗。

## [1.4.0] - 2026-12-05

### Added
- **官方 Jetpack 多形态屏幕与异形/曲面屏安全区适配体系**：引入 `androidx.compose.material3.adaptive:adaptive:1.0.0`，新增 `AdaptiveLayout.kt`（`LocalAdaptiveScreenSpec` + `AdaptiveLayoutTest` 5 组边界单测）与 `values-v28/v30` 异形屏裁剪配置（`LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS`）。统一封装 `safeTopBarPadding()`（`statusBars ∪ displayCutout` 避让刘海/水滴/居中挖孔/灵动岛）、`safeBottomDockPadding(includeIme)`（底部导航条与键盘避让）及 `safeHorizontalEdges()`（读取 `WindowInsets.waterfall` 与横屏 `displayCutout` 左右边距，并叠加 `20dp` 微曲屏 ROM 防误触安全槽，避免贴边卡片与系统侧滑返回冲突）；在 `≥ 640dp` 折叠屏展开态/平板自动居中限宽并切换双栏门店网格。

### Changed
- **全站移动端舒适字体与触控热区重构（彻底消除“被缩小”观感，零信息增删）**：按新版 Figma v2.0 移动端人机工程规范全面升级 `CeladonTypography` 及全站 11 个 Compose 界面文件，100% 清零原有的 166 处 `9.0–11.5sp` 微缩文案（最小角标硬底线 `≥ 12sp`、正文与 Markdown `15sp / 23.5sp` 行高、卡片标题 `16.5–17.5sp`、弹层标题 `20sp`、首页 Hero `24–26sp`）；同步将顶栏高度升至 `58–60dp`、图标点击热区升至 `44–48dp`、Tab/筛选胶囊升至 `38–40dp`、底部提问栏升至 `52–54dp`（发送键 `44dp`）、主/次操作按钮统一升级至 `44–50dp`，在 `360dp` 小屏叠瀑布曲面屏下自动紧凑顶栏胶囊防止标题拥挤。

## [1.3.2] - 2026-12-05

### Added
- **「详细调试模式（全链路日志）」持久化开关与顶栏快捷导出条**：在 `设置 → 诊断缓存` 顶部新增调试模式开关（状态持久化并跨重启保留，分页指示变为 `诊断 ●`）；开启后在主界面顶部呈现轻量 `DEBUG 详细日志录制中 · 自动脱敏` 快捷条，随时一键进入管理或直接导出日志包。关闭时仅低开销记录警告、错误与崩溃堆栈。
- **全链路端侧脱敏事件录制与异常页面 DOM 结构快照**：新增 `AppDebugLogger`（支持 `2 MB × 2` 磁盘轮转与未捕获异常崩溃钩子），贯通记录 `APP`、`DIAG`（4 项连通性自检）、`LLM`（轮次 Token / `tool_calls` / HTTP 错误）、`TOOL`（入参与结果预览）、`WEBVIEW`（切页 / 网络错误 / 桥接拒收 / 验证码 / 超时）、`QR`、`AGENT`（`DossierAssembler` 组装计数）全链路轨迹；调试开启且 WebView 发生 `parser_empty`、`note_unavailable`、`challenge_required` 或 `exec_timeout` 时自动采集只读 DOM 结构诊断快照（绝不触碰 Cookie 与本地存储）。
- **5 段式全量脱敏诊断包一键导出与分类筛选预览**：支持通过系统分享面板（`FileProvider` + Android 15 `ClipData` 文件预览授权）、系统文件选择器「保存到手机」（`CreateDocument` 导出 `wherein-debug-v{ver}-{ts}.txt`）以及弹窗内按 `全部事件 / WebView / 工具 / LLM/组装 / 仅告警/错误 / 轮次摘要` 实时筛选预览与复制；导出包完整收录设备与 WebView 内核快照、近期调研诊断报告、当前会话卡片摘要、跨重启事件时间线与本进程 Android Logcat 尾段，写入与导出前全程强力打码全部 API Key、Bearer 令牌、`web_session`、`dper`、`xsec_token` 及 Cookie。

## [1.3.1] - 2026-12-04

### Fixed
- **彻底修复小红书笔记评论抓取跳 `/404` 与误弹扫码窗**：在 `OnDeviceXhsRunner` 内新增私有持久化 `XhsNoteTokenStore`（零外泄，不进入模型载荷与日志），于 `xhs_notes_search` 时同步从 `window.__INITIAL_STATE__`（严格跳过用户/评论节点）与 DOM 卡片链接提取笔记级 `xsec_token`/`xsec_source`，访问评论页时自动拼装 `/explore/<note_id>?xsec_token=...&xsec_source=...`；合并状态树与 PC 评论区 DOM（含子回复与笔记正文摘录），优先拦截 `/404` 笔记不可浏览页并驱逐失效令牌，彻底移除裸 `.qrcode-img` 误报。
- **消除 Android WebView 移动端特征检测与切页抢跑**：在 `IsolatedWebViewEngine` 全面接入 `WebSettingsCompat.setUserAgentMetadata`（发送真实 Windows Desktop Chrome Client Hints `Sec-CH-UA-Mobile: ?0`）与 `setRequestedWithHeaderOriginAllowList(emptySet())` 剥离 `X-Requested-With`；按 `displayMetrics.density` 将离屏桌面视口换算为真实 `1440×960` CSS 像素并注入文档起始 `viewport`（`width=1280`）与 `Win32` 平台标识，彻底杜绝小红书/大众点评回退移动端底部导航栏；同步修复 `onPageStarted`/`onPageFinished` 旧页抢跑探测并增加脱敏诊断日志。
- **全面修复大众点评搜店与门店详情解析（`PARSER_EMPTY`）**：将大众点评采集通道统一升级至 PC 桌面端（`www.dianping.com` + `Referer: https://www.dianping.com/`），内置 128+ 城市 `city_id` 自动映射与 `%20` 路径编码（`/search/keyword/{city_id}/10_{kw}` 与 `/shop/{shop_id}`）；搜店探针切至 PC SSR `#shop-all-list li` 并等待 HTML 解析完成避免流式半包早退；详情探针优先解析 `window.__xhrCache__`（`unify/shop.bin`、`shopinfo`、`rankinfo`）并优化推荐菜叶子选择器，杜绝多菜拼接。
- **平滑升级旧版搜索缓存**：为 `xhs_notes_search` 缓存信封引入 `xhs_token_schema=2` 校验，从 `v1.3.0` 覆盖升级后自动刷新旧版无令牌缓存，无需手动清缓存或重新登录。

## [1.3.0] - 2026-12-04

### Added
- **青瓷液态玻璃（Celadon Liquid Glass）跨端视觉体系与字体引擎**：全站升级为淡青瓷瓷白画布、青瓷主色 `#0F8B7D` 与多轮矿物色板；内置开源字体 `Inter-VF`（西文与等宽数字）+ `Noto Sans SC VF`（苹方光学字重 `390/480/560/590`），在 Android 10+ 通过 `Typeface.CustomFallbackBuilder` 实现按字形级联回退，并同步更新青瓷自适应桌面图标。
- **双模式按需多轮分色地图（`对话全部` & `我的预选` 子集）**：空对话隐藏地图，对话产生候选后解锁顶栏 `地图 N` 胶囊与 `综述` 全景入口卡；地图按对话轮次对点位分色并支持 `★` 预选徽章、可展开 `图例详情` 浮层、每轮圆形 `!` 原话 TipPop（查看原始提问、筛选本轮点位、一键回跳对话位置），并在预选排程车内置「在地图中查看已选点位」直达预选子集地图。
- **会话软归档与归档会话箱**：历史会话抽屉支持左滑软归档与底部深色玻璃撤销条，归档会话统一收纳至 `设置 → 归档` 分页，支持只读预览（锁定底部输入框）、一键恢复及二次确认彻底清除。
- **液态玻璃弹窗与系统动作表体系**：为替换起点酒店、清空预选车、清除加密密钥、清空缓存、彻底清除归档、中止平台安全验证、导航方式选择（高德驾车/步行/点位/复制地址）、多号码分拆拨号及外部 App 跳转全面增加确认弹窗与底部操作表单，并支持全量脱敏诊断日志预览。
- **小红书 & 大众点评 PC 桌面扫码登录弹窗与按需互动验证窗**：后台持久维护 `1280×960` Desktop Chrome UA 桌面 WebView（大众点评直连 `account.dianping.com/pclogin`、小红书直连 `www.xiaohongshu.com/login`，杜绝手机 H5 页误判），自动提取高清二维码直接弹窗展示，内置「保存二维码到相册 + 一键打开 App」单机扫码快捷栏；遇到风控滑块或手动验证时，先呈现可复制的验证链接卡片，由用户点击「打开验证窗口去验证」按需弹出大尺寸同实例可缩放 WebView，完成后自动 `CookieManager.flush()` 持久化状态并收起回到后台保活。
- **「关于与更新」页签与 GitHub Releases 应用内自动更新**：在设置页新增「关于」分页（历史抽屉底部直达），支持静默与手动拉取 GitHub Releases 最新版本、SemVer 语义化版本比对、Release Notes Markdown 渲染、SHA-256 校验、流式带进度条 APK 下载与 Android `FileProvider` 一键唤起系统安装。
- **GitHub Actions CI / Release 自动化流水线与发布规范**：新增 `ci.yml`（Push/PR 自动单元测试与 Debug 构建）、`release.yml`（打 `vX.Y.Z` Tag 自动验测、按 `CHANGELOG.md` 生成 Release Notes、签名发布 Release APK 与 `SHA256SUMS.txt`）及 `version.properties` 单一版本真源。

### Changed
- **对话优先（Chat-First）5 页签与轻量分页布局**：对话区升级为可左右滑动的 `综述 | 门店 | 酒店 | 行程 | 口碑` 5 页签（`门店` 含品类筛选、`行程` 拆分为 `时间轴 / 高德路段 / 通勤矩阵`、`口碑` 拆分为 `双面争议 / 小红书点评原帖`）；预选排程车拆分为 `已选清单 | 出发约束` 2 页签；设置页拆分为 7 个轻量独立分页；Markdown 新增横向可滚动表格；Token 统计去卡片化为细分隔线轻脚注。
- **修复选定酒店误发请求逻辑**：在酒店卡片点击「加入预选起点」与门店详情底栏操作均写入预选排程车（含独立起点酒店槽），不再误触发新一轮 LLM 请求。

## [1.2.0] - 2026-12-03

### Added
- **小红书 / 大众点评全链路真后台持续采集**：引入 `BackgroundCapableWebView` 与 `RENDERER_PRIORITY_IMPORTANT` 渲染保活策略，改为零 `setTimeout` 单次幂等探针 + `AgentForegroundService` 协程定时驱动与 15 分钟 `PARTIAL_WAKE_LOCK`，切微信或锁屏不中断采集，并在设置页提供电池白名单快捷入口。
- **低饱和杂志美学与地图精修**：升级暖石白画布、低饱和矿石配色与高德降饱和瓦片滤镜，修复序号圆标基线裁切与括号分店名智能截断。

### Fixed
- 修复小红书 WebView 移动端默认 UA 跳回「Open in App」落地页及无斜杠路径 301 降级 HTTP 触发 `ERR_CLEARTEXT_NOT_PERMITTED` 的问题。
- 更新大众点评有效搜索 URL 与 `mlogin.dianping.com` 移动端登录域识别。

## [1.1.0] - 2026-12-03

### Added
- **零 SDK 纯 WebView 空间点位地图（有序 Marker + 我的位置）**：通过 `WebViewAssetLoader`（严格 HTTPS-only）离线加载内置 Leaflet 1.9.4 与高德 GCJ-02 栅格瓦片，零 `@JavascriptInterface`，采用同源 `WebViewCompat.addWebMessageListener` 双向通信。
- 支持高密度街区未选中店名自动避让、实时 GPS 脉冲蓝点「我的位置」与直线距离测算，以及内嵌与全屏双形态联动。

## [1.0.0] - 2026-12-03

### Added
- **首个纯移动端零部署正式版**：移除云端网关依赖，全量强制 HTTPS-only（`cleartextTrafficPermitted="false"`）。
- **内置端侧 Agent 大脑（`core/agent/`）**：OpenAI 兼容流式 SSE 客户端、`TurnFactLedger` 事实台账、`DossierAssembler` 零编造组装器（300m 去重锁）、`AgentForegroundService` 与脱敏诊断报告。
- **内置 13 个端侧 MCP 工具（`core/tools/` + `core/edge/`）**：高德 5 项地理路网 + `LocalTimeEngine` 防打烊引擎、携程酒店搜索与详情、小红书与大众点评一等公民只读提取及 SQLite 本地历史检索（禁用 FTS5）。
- **加密存储与单元测试**：`SecretKeyStore`（`EncryptedSharedPreferences` 精确同源隔离 + 全局脱敏）、`LocalAgentDatabase`（TTL + 1000 条 LRU）及 10 套 JVM 单元测试。

[Unreleased]: https://github.com/MARYCOMPLEX/where-in/compare/v1.5.1...HEAD
[1.5.1]: https://github.com/MARYCOMPLEX/where-in/compare/v1.5.0...v1.5.1
[1.5.0]: https://github.com/MARYCOMPLEX/where-in/compare/v1.4.0...v1.5.0
[1.4.0]: https://github.com/MARYCOMPLEX/where-in/compare/v1.3.2...v1.4.0
[1.3.2]: https://github.com/MARYCOMPLEX/where-in/compare/v1.3.1...v1.3.2
[1.3.1]: https://github.com/MARYCOMPLEX/where-in/compare/v1.3.0...v1.3.1
[1.3.0]: https://github.com/MARYCOMPLEX/where-in/compare/v1.2.0...v1.3.0
[1.2.0]: https://github.com/MARYCOMPLEX/where-in/compare/v1.1.0...v1.2.0
[1.1.0]: https://github.com/MARYCOMPLEX/where-in/compare/v1.0.0...v1.1.0
[1.0.0]: https://github.com/MARYCOMPLEX/where-in/releases/tag/v1.0.0
