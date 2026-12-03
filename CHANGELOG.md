# Changelog

All notable changes to **Where-In（食途纯移动端）** are documented in this file.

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
