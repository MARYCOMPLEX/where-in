# 食途 · Where-In（纯移动端零部署吃住行调研 Agent）

**Where-In** 是 [Food Agent](https://github.com/MARYCOMPLEX/food_agent) 演进出的**纯 Android 零部署独立版**。无需自建后端服务器、无需 Docker/PostgreSQL/Redis/Temporal——安装一个 APK，在设置页填入 LLM Key（默认 DeepSeek 标准 OpenAI 兼容接口）与高德 Web 服务 Key，即可在任意 Android 8.0+ 真机上独立完成「**吃（小红书 + 大众点评）· 住（携程）· 行（高德）**」全链路调研。

---

## 核心特性

- **零部署纯端侧大脑（ReAct Engine）**
  - 直接通过标准 OpenAI 兼容流式接口（默认 `https://api.deepseek.com` / `deepseek-chat`，支持任意兼容服务与自由模型参数配置）驱动多轮自主调研。
  - 支持流式 Markdown 输出、分片 `tool_calls` 拼接、`reasoning_content` 进度展示、Token 与估算费用统计、可配置轮次/Token/时长护栏与一键停止取消。
- **13 个端侧内置 MCP 工具（全链路吃·住·行）**
  - **小红书 & 大众点评（一等公民，默认开启）**：基于隔离 WebView 沙箱（零 `@JavascriptInterface`、主域 MainFrame 校验、仅读取公开初始状态/DOM、绝不接触 Cookie/Token/LocalStorage）完成真实食客笔记、评论避坑、门店档案与营业时间采集；首次需要验证时平滑拉起人工登录/滑块抽屉，默认不设抓取上限（支持设置页按需自调）。
  - **高德地理与确定性时间引擎（6 工具）**：`geo_resolve_location`、`geo_search_around`、`geo_route_plan`（驾车/步行/骑行/公交自动回退打车）、`geo_distance_matrix`、`geo_weather`、`geo_time_check`（纯本地跨午夜/`24小时`/分段营业时间解析与 30 分钟最后点单防打烊判定），内置本机 WGS-84 → GCJ-02 转换与 QPS 退避节流。
  - **携程酒店与住客点评（2 工具）**：`ctrip_hotel_search`（城市解析 + 华住/如家/锦江/亚朵/格林五大连锁集团展开 + H5 `__NEXT_DATA__` 价格/开业装修年份/评分/坐标）与 `ctrip_hotel_detail`（房型、大床/双床、住客正负口碑线索，风控或不可达时诚实降级）。
  - **本地历史档案（1 工具）**：`local_history_search` 基于标准 SQLite（禁用 FTS5，兼容全部国产 ROM）检索历史合并门店档案与预选车。
- **严格事实台账接地与零编造组装**
  - 每条工具返回自动登记短 ID（`p1`/`h1`/`r1`/`m1`/`w1`/`t1`/`s1`/`n1`），送入 LLM 的观测裁剪至 ≤3500 字、不含经纬度与折线，且第三方内容严格包裹于 `<untrusted_source>`。
  - 最终组装器按台账 ID 确定性回填坐标、评分、人均、房价、营业时间与通勤耗时，自动为缺失坐标的纯小红书门店补查高德坐标并执行 300m 空间去重锁。
- **隐私与密钥安全防线**
  - LLM API Key 与高德 Key 仅存于 `EncryptedSharedPreferences`，绝不写入 `config.json`、会话文件、SQLite、Logcat 或诊断日志；按精确同源 + 强制 HTTPS 附加请求头/参数，跨源重定向自动剥离认证头。
  - 全局 `cleartextTrafficPermitted="false"` 与 `allowBackup="false"`；实时定位仅本机转 GCJ-02 供高德调用，严禁发送原始经纬度给 LLM 或写入缓存。
- **全链路后台持续运行（切微信/锁屏不中断）**
  - 调研期间自动拉起 `AgentForegroundService`（`dataSync`）并持有 15 分钟硬上限 `PARTIAL_WAKE_LOCK`；小红书与大众点评采用后台保活 `BackgroundCapableWebView`（保持 Chromium 渲染可见态）+ `RENDERER_PRIORITY_IMPORTANT`（`waivedWhenNotVisible=false`）+ Kotlin 协程外部轮询（零页内 `setTimeout`，免疫后台 JS 定时器降频），切后台后仍静默完成采集并在完成时推送通知。
  - 仅在平台真实触发滑块或登录验证时才在后台发出高优提醒通知；设置页内置「一键加入电池白名单」入口适配国产 ROM 保活。

---

## 快速上手

### 1. 构建与安装

需要 JDK 17 与 Android SDK（`compileSdk = 35`, `minSdk = 26`）：

```bash
# 运行全部 JVM 单元测试（含 MockWebServer 回放）
./gradlew testDebugUnitTest

# 构建 Debug / Release APK
./gradlew assembleDebug
./gradlew assembleRelease
```

### 2. 应用内配置

1. 打开 App 点击右上角设置图标；
2. 确认「小红书」「大众点评」一等公民数据源处于开启状态（可点「打开登录页」预登录，也可在首次调研触发验证时自动弹出）；
3. 填入 **LLM API Key**（默认 DeepSeek `https://api.deepseek.com` / `deepseek-chat`，可自由修改 Base URL、模型、温度、最大轮次、Token 上限、每日可选抓取配额与个人口味偏好）；
4. 建议填入 **高德 Web 服务 Key**（注意选择「Web 服务」类型而非 Android SDK Key，未填时地理工具自动诚实降级）；
5. 点击「一键检测 4 项配置」验证 LLM 工具调用能力、高德 Key、携程接口与 WebView 登录态，即可开始提问。

---

## 目录结构

```text
app/src/main/java/com/foodagent/app/
├── core/
│   ├── agent/       # OpenAiCompatibleLlmClient, TurnFactLedger, AgentPrompts,
│   │                # DossierAssembler, OnDeviceAgentEngine, AgentForegroundService, DiagnosticReportStore
│   ├── tools/       # ToolContracts (13 工具 Schema 真源), AmapClient, LocalTimeEngine,
│   │                # CtripClient, LocalHistoryTool, OnDeviceToolRegistry
│   ├── edge/        # IsolatedWebViewEngine, WebMessageOriginGuard (+EdgePayloadSanitizer),
│   │                # OnDeviceXhsRunner, OnDeviceDianpingRunner
│   ├── storage/     # SecretKeyStore, LocalAgentDatabase, LocalRepository
│   ├── network/     # SseFrame, JsonMappers
│   ├── model/       # Models (AppConfig, TurnTokenUsage, TurnMemorySummary, RestaurantCard, SpatialPlan...)
│   ├── update/      # GithubReleaseUpdater (SemVer 比对/流式下载/SHA-256 校验), ApkInstaller (FileProvider 安装)
│   └── external/    # ExternalAppLauncher (高德/点评/携程/小红书/浏览器一键外跳)
├── feature/
│   ├── chat/        # ChatViewModel, ChatScreen (对话优先 5 页签), PinboardAndSettingsSheets (2+7 分页含关于与更新), PlatformChallengeSheet
│   └── spatial/     # SpatialItineraryCard (酒店预选起点 + 3 子块行程), MapSurfaceSlot (双模式多轮分色地图 + 图例详情与 TipPop)
└── ui/theme/        # 青瓷液态玻璃（Celadon Liquid Glass）主题、Inter + Noto Sans SC VF 字体与液态玻璃弹窗体系
```

---

## CI/CD 自动发布与 CHANGELOG 规范

本项目已接入 **GitHub Actions 持续集成与 Tag 自动发版**、**Keep a Changelog 1.1.0** 与 **应用内 GitHub Release 自动检查更新**：

- **版本单一真源**：根目录 [`version.properties`](version.properties) 统一维护 `VERSION_NAME`（遵循 [SemVer 2.0.0](https://semver.org/)）与 `VERSION_CODE`（计算规则：`major × 10000 + minor × 100 + patch`，例如 `1.3.0 → 10300`）。
- **变更日志规范**：[`CHANGELOG.md`](CHANGELOG.md) 遵循 [Keep a Changelog 1.1.0](https://keepachangelog.com/zh-CN/1.1.0/) 与 [Conventional Commits](https://www.conventionalcommits.org/)（`feat:` / `fix:` / `refactor:` / `docs:` / `ci:`）；CI 与发版流均会自动运行 [`scripts/extract_changelog.py`](scripts/extract_changelog.py) 校验格式并提取对应版本的 Release Notes。
- **持续集成（`.github/workflows/ci.yml`）**：每次 `push` / `pull_request` 自动校验 `CHANGELOG.md`、运行全量 JVM 单元测试并构建 Debug APK 上传为 Artifact。
- **自动发版（`.github/workflows/release.yml`）**：推送 `vX.Y.Z`（或预发布 `vX.Y.Z-rc.1`）标签后自动执行单测、校验并抽取 `CHANGELOG.md` 对应章节、签名构建 APK、生成 `SHA256SUMS.txt` 并发布至 GitHub Releases；App 内「设置 → 关于」与左侧抽屉底部「关于食途」可直接拉取最新版 Release 说明、流式下载、校验 SHA-256 并调起系统安装器覆盖升级。

### 一次性配置 Release 签名密钥（强烈推荐，保证后续版本可无卸载直接覆盖升级）

1. 在本地生成持久化签名密钥（**切勿提交到 Git**，`.gitignore` 已屏蔽 `*.jks` / `*.keystore`）：
   ```bash
   keytool -genkeypair -v -keystore where-in-release.jks -alias where-in \
     -keyalg RSA -keysize 2048 -validity 10000
   ```
2. 将 `where-in-release.jks` 转为单行 Base64（PowerShell）：
   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("where-in-release.jks")) | Set-Clipboard
   ```
3. 在 GitHub 仓库 `Settings → Secrets and variables → Actions` 新增 4 个 Repository Secrets：
   - `RELEASE_KEYSTORE_BASE64`：上一步复制的 Base64 字符串
   - `RELEASE_STORE_PASSWORD`：Keystore 密码
   - `RELEASE_KEY_ALIAS`：`where-in`
   - `RELEASE_KEY_PASSWORD`：Key 密码
   > 若尚未配置以上 4 项 Secret，发版工作流会自动回退为打包可安装的 `where-in-vX.Y.Z-debug.apk` 并在 Release 说明顶部标注提示。

### 一键发版流程

```bash
# 1. 更新 version.properties 与 CHANGELOG.md 对应版本段落后提交
git add version.properties CHANGELOG.md
git commit -m "chore(release): prepare v1.3.0"
git push origin main

# 2. 打上 SemVer 标签并推送，GitHub Actions 自动构建并发布 Release
git tag -a v1.3.0 -m "Release v1.3.0"
git push origin v1.3.0
```

---

## 致谢与演进关系

- 全栈服务端架构版本请见原仓库：[MARYCOMPLEX/food_agent](https://github.com/MARYCOMPLEX/food_agent)
- License: [MIT](LICENSE)
