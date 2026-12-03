# Changelog

All notable changes to **Where-In（食途纯移动端）** are documented in this file.

## [1.2.0] - 2026-12-03

### 重磅升级：小红书 / 大众点评全链路真后台持续采集 + 低饱和杂志美学改版

- **彻底移除前台挂起锁，实现真后台持续采集**：
  - 移除 `IsolatedWebViewEngine` 人工后台阻塞逻辑，切到微信、按 Home 键或锁屏后，小红书与大众点评 WebView 均在后台静默持续采集不中断。
  - 引入 `BackgroundCapableWebView`（重写窗口/视图可见性回调保持 Blink `visibilityState='visible'`）+ `setRendererPriorityPolicy(RENDERER_PRIORITY_IMPORTANT, false)`，防止 Android 在后台降级/冻结 Chromium 渲染进程。
  - 将小红书与大众点评提取脚本改造为**零 `setTimeout` 单次幂等探针**，改由 `AgentForegroundService` 内的 Kotlin 协程外部定时驱动（免疫 Chromium 后台 JS 定时器限频与第三方埋点拖慢 `onPageFinished`）。
  - `AgentForegroundService` 新增 15 分钟硬上限 `PARTIAL_WAKE_LOCK` 及高优双通道提醒：后台静默完成后推送「食途调研已完成」通知；仅在平台真实触发滑块/登录验证时才提醒返回处理，并在设置页提供「一键加入电池白名单」入口适配国产 ROM。
  - 修复小红书 WebView 在移动端默认 UA 下被跳回「Open in App」落地页及无斜杠路径 301 降级 HTTP 触发 `ERR_CLEARTEXT_NOT_PERMITTED` 的问题（改为桌面 Chrome UA + 标准尾部斜杠 + 主框架 `http://` 自动原地升级 `https://`），并更新大众点评有效搜索 URL 与 `mlogin.dianping.com` 移动端登录域识别。
- **低饱和高级杂志色系与地图细节精修**：
  - 全站切换至低饱和杂志风暖石白画布（`#F6F6F3`）+ 纯白悬浮卡（`#FFFFFF`）+ 曜石黑主色（`#17181B`）+ 哑光陶土棕（`#A65A38`）/ 深矿石松绿（`#2D5B57`）/ 钢蓝（`#2E5A88`），高德底图瓦片降饱和度滤镜防抢眼。
  - 修复序号圆标基线裁切问题，优化高德括号分店名智能截断展示。

## [1.1.0] - 2026-12-03

### 新增：零 SDK 纯 WebView 空间点位地图（有序 Marker + 我的位置）

- **离线内置轻量前端（零原生地图 SDK）**：通过 `WebViewAssetLoader`（严格 HTTPS-only）加载内置 Leaflet 1.9.4 与单页前端（`app/src/main/assets/map/`），直连高德中文原生 GCJ-02 栅格瓦片（无需额外申请高德 JS API Key），断网自动降级清爽网格视图；零 `@JavascriptInterface`，严格同源 `WebViewCompat.addWebMessageListener` 双向通信。
- **极简空间分布呈现（无路径规划折线）**：按推荐与住宿顺位绘制编号 Marker（美食暖橙 `#EA580C` / 酒店静谧紫 `#7C3AED`），支持高密度街区未选中店名浮标自动避让与缩放渐现；显示本机实时 GPS 脉冲蓝点「我的位置」（仅存内存转 GCJ-02，不落盘、不发给 LLM）及距我直线距离。
- **双形态无缝交互**：
  - **对话流内嵌地图卡**：替换原预留地图插槽（218dp 高、禁用拖拽防抢占聊天滚动），配横向序号胶囊与选中底栏一键「高德导航」；纯餐饮带坐标回答也自动呈现地图。
  - **全屏空间点位总览**：支持自由缩放拖拽、按「全部 / 美食 / 酒店」筛选、右下角「全览 / 定位到我」控制钮，以及底部点位详情卡与预选车收藏双向联动。

## [1.0.0] - 2026-12-03

### 首个纯移动端零部署正式版

- **彻底移除云端网关依赖**
  - 删除自建后端客户端、设备注册与云端工具轮询链路，全量网络配置收紧为严格 HTTPS-only（`cleartextTrafficPermitted="false"`）。
- **内置端侧 Agent 大脑（`core/agent/`）**
  - 实现 `OpenAiCompatibleLlmClient`（默认 DeepSeek 标准 OpenAI 兼容流式 SSE，支持分片 `tool_calls`、`reasoning_content`、Token 与费用估算及 401/402/429/5xx 错误治理）。
  - 实现 `TurnFactLedger`（短 ID 事实台账与最近 3 轮追问恢复）、`AgentPrompts`（小红书/点评一等公民提示词 + `<untrusted_source>` 防注入）、`DossierAssembler`（流式 ```` ```dossier ```` 零泄漏截断、缺坐标自动补查、300m 去重锁、严格 ID 回填与破损降级）及 `AgentForegroundService`（`dataSync` 前台托底与后台停止控制）。
- **内置 13 个端侧 MCP 工具（`core/tools/` + `core/edge/`）**
  - 完整移植高德 5 个地理/路线/矩阵/天气接口 + 本地 `LocalTimeEngine` 营业时间/防打烊时间引擎 + 本机 WGS-84→GCJ-02 转换。
  - 完整移植携程酒店搜索（城市解析 + 五大连锁集团展开 + `__NEXT_DATA__`）与 `hk.trip.com` 详情/住客正负点评线索及风控降级。
  - 升级小红书与大众点评一等公民采集适配器为双路只读提取 + 全周期前台守卫，支持默认不设抓取上限（`0 = 不限`）与设置页自调。
  - 新增标准 SQLite 本地历史检索 `local_history_search`（禁用 FTS5）。
- **加密密钥、本地缓存与参数配置页（`core/storage/` + `feature/chat/`）**
  - 新增 `SecretKeyStore`（`EncryptedSharedPreferences` + 精确同源 HTTPS 隔离 + 全局脱敏）与 `LocalAgentDatabase`（TTL 缓存 + 1000 条门店档案 LRU）。
  - 重构 6 分区设置配置页：小红书/点评一等公民预登录与状态卡、DeepSeek/OpenAI 模型与全参数配置、高德/携程/GPS 开关、个人偏好、一键 4 项配置检测、缓存清理与脱敏诊断日志复制。
- **全量 JVM 单元测试覆盖**
  - 交付 10 套 JVM 单元测试（含 OkHttp `MockWebServer` 录制回放、密钥零泄漏、Dossier 幻觉丢弃与 300m 去重、高德/携程/时间引擎边界、WebView 安全边界）。
