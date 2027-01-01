# Changelog

> **ReportDesk 更新日志**  
> 格式遵循 [Keep a Changelog 1.1.0](https://keepachangelog.com/en/1.1.0/) · 版本遵循 [Semantic Versioning 2.0.0](https://semver.org/spec/v2.0.0.html)

本文件记录 ReportDesk 的全部重要变更。它于 **2026-12-12** 依据仓库内当前源码、`config.yml`、`docs/`、插件描述符与 12 个语言包**从零重建**，未参考旧版变更日志；仓库提交历史已按要求清除，因此版本时间线以当前快照为准。

This file documents all notable changes to ReportDesk. It was rebuilt from scratch on **2026-12-12** using only the current source tree, `config.yml`, `docs/`, plugin descriptors and the 12 bundled language files. The old changelog was not used, and the repository history was reset as requested, so the timeline reflects the current snapshot.

---

## 阅读指引

| 分类 | 含义 |
| --- | --- |
| `Added` | 本次基线新引入的能力、模块、命令、接口或文档 |
| `Changed` | 既有行为的调整、架构演进、默认值或实现策略变化 |
| `Fixed` | 已确认并修复的缺陷、兼容性问题与异常路径 |
| `Security` | 权限、限流、输入校验、隐私与数据保护相关加固 |

## 版本速览

| 版本 | 日期 | 状态 | 主题 |
| --- | --- | --- | --- |
| [Unreleased] | 未发布 | 文档 | 重建变更日志、重写路线图 |
| [1.18.1] | 2027-01-01 | 界面优化 | AI 助手工作区体验优化：回复 Markdown 渲染与复制原文、智能滚动与回到底部、待确认操作横幅、发送失败输入恢复与新建会话二次确认 |
| [1.18.0] | 2027-01-01 | 安全加固 | 整个 Web 控制台新增三档访问权限（只读 / 操作员 / 完全访问），覆盖 REST、AI 助手与命令模式，并兼容旧账号权限配置 |
| [1.17.0] | 2027-01-01 | 功能更新 | AI 助手新增不依赖模型的 `/` 命令模式：23 条确定性命令覆盖全部工具，复用权限、二次确认、审计与撤回 |
| [1.16.0] | 2027-01-01 | 功能更新 | AI 助手工具轨迹新增「撤回」按钮：可逆 AI 更改的单次限时逆向回滚、权限复核与审计 |
| [1.15.0] | 2027-01-01 | 功能更新 | 网页管理后台新增默认关闭的 LLM 管理员助手（Agent）：23 个工具、多轮自然语言编排、破坏性操作二次确认与全新 AI 助手工作区 |
| [1.14.0] | 2027-01-01 | 回归测试 | 交付路线图 E3 本轮基线：主线程零 IO 字节码边界、WAL 损坏恢复、Web 权限矩阵、韧性与 5000 条举报内存性能基准 |
| [1.13.0] | 2027-01-01 | 重构 | 交付路线图 E2：拆分 `ReportsCommand` 为共享支撑基类与 6 组子命令处理器，主文件降至 376 行 |
| [1.12.0] | 2027-01-01 | 重构 | 交付路线图 E1：拆分 `GuiService` 为 5 个职责聚焦的协作类，主文件降至 1423 行 |
| [1.11.0] | 2027-01-01 | 功能更新 | 交付路线图 R7：本地化贡献与繁简回退规则固化、Web 控制台可访问性增强 |
| [1.10.0] | 2027-01-01 | 功能更新 | 交付路线图 R6：Web 控制台审计多维筛选、会话管理、任务状态与健康度 |
| [1.9.0] | 2027-01-01 | 功能更新 | 交付路线图 R4：轨迹扩展字段（默认关）与异步 JSON 导出 |
| [1.8.0] | 2027-01-01 | 功能更新 | 交付路线图 R3：默认关闭的标记物品右键举报入口（仅 InventoryClickEvent） |
| [1.7.0] | 2027-01-01 | 功能更新 | 交付路线图 R2：配置备份恢复（命令 + Web 双入口，二次确认、自动备份与重载） |
| [1.6.0] | 2027-01-01 | 功能更新 | 交付路线图 R8：随仓库提供可编译的最小示例插件工程与契约守护测试 |
| [1.5.0] | 2027-01-01 | 功能更新 | 交付路线图 R1：`/reports metrics` 只读运行指标命令（异步聚合 + 可配置 TTL 缓存） |
| [1.4.3] | 2027-01-01 | 缺陷修复 | 修复全量快照保存时旧 WAL 条目回滚较新状态的语义缺陷，改为按 `updatedAt` 版本感知合并 |
| [1.4.2] | 2027-01-01 | 缺陷修复 | 为 WAL 追加与快照写入补齐 fsync 崩溃安全，统一日志行尾为 `\n` 并新增可配置落盘策略 |
| [1.4.1] | 2027-01-01 | 缺陷修复 | 修复登录限流内存泄漏、维护任务并发状态覆盖、批量关闭校验绕过与关注列表竞态等 6 项缺陷 |
| [1.4.0] | 2026-12-31 | 安全加固 | 登录限流新增受信任反向代理感知与按用户名失败计数，修复共享代理 IP 误伤与分布式撞库 |
| [1.3.7] | 2026-12-31 | 缺陷修复 | 保护损坏或部分读取的 `reports.json`，避免 WAL 压缩静默覆盖造成不可恢复数据丢失 |
| [1.3.6] | 2026-12-31 | 安全加固 | 修复 `/api/bootstrap` 向受限账号下发敏感配置值及配置编辑审计日志明文记录密钥 |
| [1.3.5] | 2026-12-31 | 缺陷修复 | 裸 `/report` 在 GUI 禁用时降级为聊天输入流程，不再成为死胡同 |
| [1.3.4] | 2026-12-31 | 缺陷修复 | 修复审计日志分页超读取上限时丢失最新条目 |
| [1.3.3] | 2026-12-26 | 性能优化 | 主线程有界分页、玩家目录修订号缓存与导出减负 |
| [1.3.2] | 2026-12-26 | 性能优化 | 提交判分与玩家历史二级索引、主线程统计精确缓存失效 |
| [1.3.1] | 2026-12-26 | 性能优化 | Web 聚合主线程减负、精确缓存失效与内存索引清理 |
| [1.3.0] | 2026-12-26 | 功能更新 | Java 1.21.6+ 客户端原生自定义表单（官方 Dialog）支持 |
| [1.2.0] | 2026-12-26 | 功能更新 | 可选群组服（Velocity / BungeeCord 跨服）支持与描述符版本对齐 |
| [1.1.0] | 2026-12-25 | 功能更新 | 统一操作日志（管理员 + 玩家 + 系统） |
| [1.0.0] | 2026-12-12 | 基线版本 | 单 Jar 完整举报中心 |

## 关键规模

| 项目 | 数量 / 范围 |
| --- | --- |
| 内置语言 | 12 种 |
| 内置举报分类 | 7 类 |
| 生命周期事件 | 12 个 |
| 扩展点 SPI | 6 类 |
| 技术文档 | `docs/` 15 篇（含索引） |
| 测试类 | 116 个 |
| 支持服务端 | Spigot / Paper / Purpur / Leaves / Folia 1.20+ |
| 运行要求 | Java 17+ |

---

## [1.18.1] - 2027-01-01

对 Web 控制台 AI 助手工作区做一轮界面与交互优化，全部为前端变更，不触及任何 Java 行为、REST 契约与权限模型。助手回复新增轻量 Markdown 渲染（先整体 HTML 转义再拼装，杜绝注入）与「复制原文」按钮；聊天区改为智能滚动——向上翻阅历史时不再被强制拉回底部，新内容到达时以「回到底部」悬浮按钮提示跳转；存在待确认破坏性操作时在聊天区内固定显示琥珀色横幅，移动端（侧栏折叠为网格的布局）同样可见并可一键定位；修复发送失败时用户输入被清空且无法恢复的缺陷，失败后指令原文自动回填输入框可直接重发；「新建会话」在历史非空时新增确认弹窗，防止误触清空上下文。全部 674 个 JUnit 测试（116 类）与 `./gradlew test build` 通过；版本同步为 `1.18.1`，`api-version` 保持 `'1.20'`。

This release polishes the web console AI assistant workspace with frontend-only changes; no Java behavior, REST contract or permission model is touched. Assistant replies gain lightweight Markdown rendering (content is HTML-escaped as a whole before assembly, so injection is impossible) plus a "copy original" button. The chat area now scrolls intelligently: scrolling up through history is never overridden, and a floating "back to bottom" pill appears when new content arrives out of view. A sticky amber banner inside the chat stage surfaces pending destructive confirmations — also visible in the narrow layout where the side rail collapses below — with one-click navigation to the pending card. A defect is fixed where a failed send wiped the user's input; the original prompt is now restored into the composer for immediate retry. "New chat" asks for confirmation whenever history is non-empty to avoid accidental context loss. All 674 JUnit tests (116 classes) and `./gradlew test build` pass; version is aligned to `1.18.1` and `api-version` remains `'1.20'`.

### Added

- 助手回复轻量 Markdown 渲染：加粗、行内代码、围栏代码块、小标题、有序/无序列表，配套 `ag-md-*` 样式；用户消息保持纯文本。
- 助手消息「复制原文」按钮：剪贴板 API 优先，非安全上下文回退 `execCommand`，复制结果以 toast 反馈。
- 聊天区「回到底部」悬浮按钮（`agentJump`）与待确认操作横幅（`agentPendingStrip`，含「前往处理」定位并高亮右侧待确认卡片）。

### Changed

- 聊天滚动策略改为智能跟随：仅当视图位于底部附近时自动吸底，向上翻阅时重渲染后保持原阅读位置。
- 「新建会话」在会话历史非空时弹出确认对话框（复用既有 `confirmAsk` 模态），空会话仍一键重置。
- 版本号同步：`build.gradle.kts`、`plugin.yml`、`paper-plugin.yml` 更新为 `1.18.1`，`paper-plugin.yml` 的 `api-version` 保持 `'1.20'`。

### Fixed

- 修复 AI 请求失败（含限流）时输入框内容被清空且聊天历史中消息被移除后无法找回的问题：失败后指令原文自动回填输入框并保持可编辑，可直接重发。

## [1.18.0] - 2027-01-01

为整个 Web 管理控制台新增三档访问权限 `tier`（`readonly` 只读权限、`operator` 操作员、`full` 完全访问），在 `web-api.accounts.<name>.tier` 配置并叠加于既有精细权限节点之上。只读账号可查看全部控制台页面（含审计、指标、活动会话与掩码配置）且仅使用 AI 助手的 8 个只读洞察工具，禁止任何写操作；操作员可执行常规举报处置、关注列表与非破坏性 AI 工具，禁止配置修改、重载、维护清理/备份、删除举报、会话吊销与破坏性确认/撤回；完全访问账号在已授权精细节点内不受档位限制。未配置 `tier` 的旧账号按 `permissions` 自动推导，`permissions` 省略时按档位授予全部只读节点，临时管理员为 `full`。全部 674 个 JUnit 测试（116 类）与 `./gradlew test build` 通过；版本同步为 `1.18.0`，`api-version` 保持 `'1.20'`。

The entire web management console gains three access tiers (`readonly`, `operator`, `full`) configured via `web-api.accounts.<name>.tier`, layered on top of the existing fine-grained permission nodes. Read-only accounts can inspect every console surface (including audit logs, metrics, active sessions and masked configuration) and use the assistant's 8 read-only insight tools, with all mutations blocked. Operator accounts can perform routine report triage, watchlist management and non-destructive agent tools, while config edits, reload, maintenance purge/backup, report deletion, session revocation and destructive confirmation/undo remain reserved. Full-access accounts are uncapped within their granted permission nodes. Legacy accounts without `tier` are derived from `permissions`; omitting `permissions` grants all read nodes subject to the tier, and the temporary bootstrap account is `full`. All 674 JUnit tests (116 classes) and `./gradlew test build` pass; version is aligned to `1.18.0` and `api-version` remains `'1.20'`.

### Added

- `WebAccessTier` 枚举：三档权限定义、旧权限集合兼容推导、`allowsRequest(method, path)` 全站 HTTP 门禁与 `allowsTool(group, permission, destructive)` Agent/命令工具门禁。
- `WebApiConfig.WebAccount`、`WebAuth.Session`、`WebAuth.SessionView` 携带 `tier`；`/api/login`、`/api/me`、`/api/bootstrap`、`/api/agent` 状态与 `/api/sessions` 会话行返回档位信息。
- `ConfigLoader` 读取 `web-api.accounts.<name>.tier`，无效值告警并回退；支持仅配置 `tier` 的账号；`config.yml` 增加三档说明与三账号示例；12 个语言包补充档位文案。
- `WebAccessTierTest`（6 用例），覆盖档位解析与兼容推导、配置加载、会话与 SSE token、HTTP 门禁矩阵、Agent 工具与命令过滤、服务端与前端契约。

### Changed

- `WebApiServer` 在路由分发前统一执行 `session.tier().allowsRequest(method, path)`，Agent 工具、斜杠命令、确认与撤回逐项复核档位；`WebAgentBridge.tier()` 向工具与命令层传递会话档位。
- Web 控制台显示当前档位与权限节点读写状态，按档位隐藏或禁用举报处置、配置保存、维护操作与关注按钮；AI 助手连接信息显示权限档位。
- `docs/08-web-console.md`、`README.md`、`CHANGELOG.md`、`.gitignore`（忽略宿主生成的 `*.miora`）与三处版本号（`build.gradle.kts`、`plugin.yml`、`paper-plugin.yml`）同步为 `1.18.0`，`api-version` 保持 `'1.20'`。

### Security

- 三档权限与精细权限节点双重生效且不绕过服务层、审计与 SSE；破坏性确认与撤回令牌仅允许 `full` 档位执行，只读账号无法发起任何写请求。

## [1.17.0] - 2027-01-01

为网页控制台 AI 助手新增不依赖 LLM 的 `/` 命令模式。只要开启 `web-api.agent.enabled`，即使未配置 `base-url` 与 `model`，管理员也可输入 `/help`、`/overview`、`/reports status=overdue`、`/claim 128`、`/close 128 resolved 已警告`、`/setconfig server-name Survival`、`/purge 30` 等 23 条确定性命令，直接完成原本需要模型或人工点击的全部操作。命令由 `WebAgentCommands` 解析，支持引号与 `key=value` 选项，逐一映射到 `WebAgentTools` 工具规格，复用会话权限校验、参数校验、服务层规则、异步审计、SSE 广播、破坏性操作二次确认与轨迹「撤回」按钮。页面新增「命令速查」面板，按权限列出命令语法并可点击填入输入框；配置模型后自然语言与命令可在同一会话混用。全部 668 个 JUnit 测试（115 类）与 `./gradlew test build` 通过；版本同步为 `1.17.0`，`api-version` 保持 `'1.20'`。

The web console AI assistant gains a deterministic `/` command mode that does not require an LLM. As soon as `web-api.agent.enabled` is turned on — with no `base-url` or `model` configured — administrators can run 23 commands such as `/help`, `/overview`, `/reports status=overdue`, `/claim 128`, `/close 128 resolved 已警告`, `/setconfig server-name Survival` and `/purge 30` to perform every operation previously available through the model or manual clicks. `WebAgentCommands` parses quoted values and `key=value` options and maps each command onto a `WebAgentTools` specification, reusing session permission checks, argument validation, service-layer rules, asynchronous audit logging, SSE broadcasts, destructive-action confirmation and trace undo buttons. A "Command reference" panel lists permitted syntax and fills the input on click; once a model is configured, natural language and commands can be mixed in one conversation. All 668 JUnit tests (115 classes) and `./gradlew test build` pass; version is aligned to `1.17.0` and `api-version` remains `'1.20'`.

### Added

- `WebAgentCommands`：24 条命令定义（`/help` + 23 条工具命令），支持位置参数、引号包裹文本与 `key=value` 选项，提供按权限过滤的 `/help` 文本与前端命令目录。
- `WebAgentRuntime.command` 与 `/api/agent/command`（需 `admin`）；`/api/agent/chat` 对以 `/` 开头的输入自动转为命令执行，命令模式完全不发起 LLM 请求。
- AI 助手「命令速查」面板、`agentCmdRef` 交互与命令模式快捷指令；未配置模型时状态显示「命令模式」，输入框与空状态提示同步适配。
- `WebAgentCommandsTest`（5 用例）与 `WebAgentCommandModeTest`（5 用例），覆盖命令清单与工具一一映射、参数解析与错误提示、权限过滤、无模型执行、破坏性确认与撤回；`WebAgentContractTest` 补充新路由与前端标记契约。

### Changed

- `WebAgentRuntime.status` 新增 `commandMode` 与 `commands` 字段；`docs/08-web-console.md`、`README.md`、`CHANGELOG.md` 与三处版本号（`build.gradle.kts`、`plugin.yml`、`paper-plugin.yml`）同步为 `1.17.0`，`api-version` 保持 `'1.20'`。

### Security

- 命令模式仍受 `web-api.agent.enabled` 总开关控制，关闭时一次布尔短路；每个命令执行前校验会话细粒度权限与参数，破坏性命令同样生成限时单次确认令牌，不绕过既有服务层与审计。

## [1.16.0] - 2027-01-01

为网页控制台 AI 助手的工具执行轨迹新增「撤回」按钮，允许管理员直接回滚已成功执行且可逆的 AI 更改。服务端在工具执行前记录变更前状态快照，为每条可逆步骤生成单次有效、与当前 Web 账号绑定、受 `web-api.agent.undo-ttl-seconds`（默认 300 秒）约束的撤回令牌；浏览器只收到不透明的撤回令牌与操作摘要，不会接收逆操作参数或配置旧值。点击「撤回」后，逆操作重新经过权限校验、参数校验、插件服务层、异步审计（`WEB_AGENT_UNDO`）与 SSE 广播。支持撤回受理/释放/结案、指派/转派、关注/取消关注、批量结案与配置修改；备注、回复、重开、重载、过期清理与落盘备份等不可逆操作不提供撤回按钮。全部 658 个 JUnit 测试（113 类）与 `./gradlew test build` 通过；版本同步为 `1.16.0`，`api-version` 保持 `'1.20'`。

The AI assistant tool trace in the web console gains an "Undo" button that lets administrators roll back reversible AI changes that have already been executed. Before each tool runs, the server captures the prior-state snapshot and issues a single-use, operator-bound undo token limited by `web-api.agent.undo-ttl-seconds` (default 300 seconds); the browser receives only an opaque token and a human-readable label, never the inverse arguments or previous secret values. Clicking "Undo" replays the inverse operation through the same permission checks, argument validation, plugin service layer, asynchronous audit logging (`WEB_AGENT_UNDO`) and SSE broadcast. Undo is supported for claim/release/close, assign/transfer, watch/unwatch, bulk close and config edits; irreversible operations such as notes, replies, reopen, reload, purge and backup flush show no undo button. All 658 JUnit tests (113 classes) and `./gradlew test build` pass; version is aligned to `1.16.0` and `api-version` remains `'1.20'`.

### Added

- `WebAgentTools.Undo` / `UndoAction`：为可逆工具生成变更前状态快照与逆操作描述，新增 `executeUndo` 逐项复用正常执行路径。
- `WebAgentRuntime.undo` 与 `/api/agent/undo`（需 `admin`）：单次有效、账号绑定、限时撤回令牌，执行后写入 `WEB_AGENT_UNDO` 审计并追加会话轨迹消息。
- `web-api.agent.undo-ttl-seconds` 配置项，登记到 `ConfigKeys`、`ConfigLoader`、`config.yml` 与 12 个语言包的配置标签/说明。
- AI 助手轨迹行右侧「撤回」按钮与 `agentUndo` 交互，仅在已成功执行且可逆的步骤显示。
- `WebAgentUndoTest` 共 8 个用例，覆盖逆操作映射、配置恢复、密钥不泄露、单次使用、账号隔离、TTL 过期、权限复核与禁用短路；`WebAgentContractTest` 补充新路由与前端标记契约。

### Changed

- `WebAgentConfig` 新增 `undoTtlSeconds` 字段与钳制；`WebAgentConfigTest`、`WebAgentRuntimeTest` 同步构造参数。
- `docs/08-web-console.md`、`README.md`、`CHANGELOG.md` 与三处版本号（`build.gradle.kts`、`plugin.yml`、`paper-plugin.yml`）同步为 `1.16.0`，`api-version` 保持 `'1.20'`。

### Security

- 撤回令牌仅存于服务端内存并设有效期与数量上限（`history-limit`），过期、已使用或跨账号请求一律返回 `undo_expired`。
- 执行撤回前复核逆操作所需的细粒度权限；敏感配置旧值不进入浏览器或审计明文，审计始终记录 `<redacted>`。

## [1.15.0] - 2027-01-01

为网页管理控制台新增可选的 LLM 管理员助手（Agent，默认关闭）并升级 AI 助手工作区界面。管理员在配置中心填写 `web-api.agent.base-url`、`model`（可选 `api-key`）并开启 `web-api.agent.enabled` 后，即可用自然语言向自行配置的 OpenAI 兼容 LLM 表达想法；助手通过 23 个工具完成举报总览与检索、玩家档案与关注列表、审计与配置查询，以及受理、释放、指派/转派、结案、重开、备注、回复、批量结案、配置修改、在线重载、过期清理与落盘备份等原本需要人工点击的操作。所有工具调用逐项校验会话权限与参数，复用插件服务层与异步审计日志；删除、批量结案、配置修改、重载与清理等破坏性操作默认生成限时单次确认令牌，须由管理员在页面点击「确认执行」。工作区提供对话流、可展开的工具执行轨迹、确认卡片、能力矩阵、实时上下文与快捷指令，兼容深浅色主题与响应式布局。全部 650 个 JUnit 测试（112 类）与 `./gradlew test build` 通过；版本同步为 `1.15.0`，`api-version` 保持 `'1.20'`。

The web admin console gains an optional LLM-backed admin agent (disabled by default) and a redesigned AI assistant workspace. After configuring `web-api.agent.base-url`, `model` (and optionally `api-key`) and enabling `web-api.agent.enabled`, administrators can describe goals in natural language to their own OpenAI-compatible LLM. The agent uses 23 tools to inspect overviews, reports, player directories, watchlists, audit logs and configuration, and to perform triage and maintenance tasks that previously required manual clicks: claim, release, assign/transfer, close, reopen, note, reply, bulk close, config edit, online reload, purge and backup flush. Every tool call enforces session permissions and input validation and reuses the plugin service layer and asynchronous audit logging; destructive actions create a short-lived single-use confirmation token that must be approved in the page by default. The workspace adds a chat stream, expandable tool traces, confirmation cards, a capability matrix, live context and prompt suggestions, with dark/light theme and responsive support. All 650 JUnit tests (112 classes) and `./gradlew test build` pass; version is aligned to `1.15.0` and `api-version` remains `'1.20'`.

### Added

- `WebAgentConfig`、`WebAgentBridge`、`WebAgentTools`、`WebAgentClient`、`WebAgentRuntime`：`com.reportdesk.web.agent` 包提供 OpenAI 兼容 Chat Completions 客户端、多轮工具调用编排、会话历史与限流、破坏性操作确认令牌，以及覆盖只读分析、举报处置、系统运维的 23 个工具。
- `/api/agent`、`/api/agent/chat`、`/api/agent/confirm`、`/api/agent/reset` 四个需 `admin` 权限的接口，接入 `WebApiServer` 的异步执行与 SSE 广播路径。
- `web-api.agent.*` 共 15 个配置项（含默认关闭的总开关与标记 `secret` 的 `api-key`），全部登记到 `ConfigKeys`、`ConfigLoader`、`config.yml` 与 12 个语言包的配置标签/说明；支持在线编辑与热重建。
- 网页控制台「AI 助手」工作区：对话气泡、工具轨迹折叠卡、破坏性操作二次确认卡片、连接信息、能力矩阵、实时上下文与快捷指令，并补齐 12 语言控制台文案。
- `WebAgentConfigTest`、`WebAgentClientTest`、`WebAgentRuntimeTest`、`WebAgentContractTest` 共 18 个回归与契约用例，覆盖端点 SSRF 防护、阈值钳制、多轮工具循环、权限前置校验、确认令牌、限流与主线程零 IO 字节码边界。

### Changed

- `WebApiConfig` 新增 `agent` 配置字段并保留既有构造器兼容重载；`WebPermissionMatrixTest` 之外的新契约守护确认 Agent 路由的关闭短路与权限门禁顺序。
- `docs/08-web-console.md`、`README.md`、`CHANGELOG.md` 与三处版本号（`build.gradle.kts`、`plugin.yml`、`paper-plugin.yml`）同步为 `1.15.0`，`api-version` 保持 `'1.20'`。

### Security

- Agent 增强层默认关闭，关闭时入口一次开关判断直接返回，不创建 HTTP 客户端、不启动线程、不产生网络请求。
- 端点仅允许 HTTPS 远程地址，纯 HTTP 仅允许本机回环；拒绝 URL 凭据、控制字符与链路本地元数据地址；LLM 响应体按 `max-response-bytes` 限长。
- 所有 Agent 接口要求 `admin` 权限，工具逐项校验细粒度权限并在生成确认令牌前完成校验；提示词长度、控制字符、举报编号、判定枚举、玩家名与配置值均做输入校验；API 密钥以 `********` 掩码展示且审计记录 `<redacted>`。

## [1.14.0] - 2027-01-01

交付路线图 E3（回归与性能基准）本轮基线，共新增 5 个测试类、14 个有实值断言的回归/基准用例：`MainThreadIoBoundaryTest` 通过编译后字节码常量池验证全部 GUI、命令与 Web 交互类不直接引用 `java.nio.file.Files`、文件流、`FileChannel` 或 JDBC，并核对 `ReportDeskPlugin` 的凭据文件写入与 `HealthMetricsService` 的目录统计均在异步执行器上完成；`WalCorruptionRecoveryTest` 验证截断尾行被丢弃、损坏/非对象行不中断回放，以及后续保存对快照与 WAL 的完整恢复；`WebPermissionMatrixTest` 将 11 条静态端点与 9 个动态举报动作逐一绑定到 `require(session, ...)` 权限节点，覆盖 `full-evidence`、`watchlist`、`maintenance` 方法级门禁和公开端点白名单；`ResilienceBoundaryTest` 固化 Folia 无效实体短路/反射降级、更新检查守护线程+硬超时+失败降级以及全部 GUI 类的 `InventoryView` 兼容约束；`PerformanceBaselineTest` 在 5000 条举报规模下对仓储筛选分页与二级索引、Web 单次聚合与修订缓存、SLA/批量结案规划设置宽松耗时上界并同时校验精确结果。全部 632 个 JUnit 测试（108 类）与 `./gradlew test build` 通过；版本同步为 `1.14.0`，`api-version` 保持 `'1.20'`；`ROADMAP.md`（E3 标记 ✅）与 `CHANGELOG.md` 同步更新。

Roadmap E3 (regression and performance baselines) delivers this round's baseline with five new test classes and 14 regression/benchmark cases carrying concrete value assertions. `MainThreadIoBoundaryTest` inspects compiled constant pools to verify that no GUI, command or web interaction class references `java.nio.file.Files`, file streams, `FileChannel` or JDBC directly, and confirms that credential writes in `ReportDeskPlugin` and directory statistics in `HealthMetricsService` run on async executors. `WalCorruptionRecoveryTest` covers dropped truncated tail lines, malformed/non-object lines that must not abort replay, and clean recovery after a subsequent save. `WebPermissionMatrixTest` binds 11 static endpoints and 9 dynamic report actions to their exact `require(session, ...)` nodes, plus method-level `full-evidence`, `watchlist` and `maintenance` gates and the public endpoint whitelist. `ResilienceBoundaryTest` codifies Folia invalid-entity short-circuiting and reflection degradation, daemon-thread/hard-timeout/failure degradation of the update check, and `InventoryView` compatibility across all GUI classes. `PerformanceBaselineTest` sets generous time bounds with exact result assertions for repository filter/page/secondary index, single-pass web aggregation and revision caching, and SLA/bulk-close planning over 5,000 in-memory reports. All 632 JUnit tests (108 classes) and `./gradlew test build` pass; versions are aligned to `1.14.0`, `api-version` stays `'1.20'`; `ROADMAP.md` (E3 marked ✅) and `CHANGELOG.md` are updated.

### Added

- `MainThreadIoBoundaryTest`（3）、`WalCorruptionRecoveryTest`（2）、`WebPermissionMatrixTest`（3）、`ResilienceBoundaryTest`（3）与 `PerformanceBaselineTest`（3），共 14 个回归与性能基准用例。
- `MainThreadIoBoundaryTest` (3), `WalCorruptionRecoveryTest` (2), `WebPermissionMatrixTest` (3), `ResilienceBoundaryTest` (3) and `PerformanceBaselineTest` (3), 14 regression and baseline cases in total.

### Changed

- `ROADMAP.md`（E3 标记 ✅）、`CHANGELOG.md` 与构建/描述符版本同步为 `1.14.0`；未改动生产行为。
- `ROADMAP.md` (E3 marked ✅), `CHANGELOG.md` and build/descriptor versions aligned to `1.14.0`; no production behaviour changed.

## [1.13.0] - 2027-01-01

交付路线图 E2（`ReportsCommand` 拆分）：将 3482 行的 `ReportsCommand.java` 拆为共享支撑基类 `ReportsCommandSupport` 与 6 组职责聚焦的子命令处理器——`ReportQueryHandlers`（list/search/view/overdue/metrics/sla/smart）、`ReportActionHandlers`（claim/release/assign/transfer/close/reopen/tp/evidence/note/reply/replies/delete/purge）、`ReportBulkHandlers`（bulk/sendStats）、`ReportWatchHandlers`（watch/unwatch/watching）、`ReportAuditHandlers`（audit 及其 search/export）、`ReportOpsHandlers`（menu/export/reload/update/network/native/config）；`ReportsCommand` 保留 `CommandExecutor` / `TabCompleter` 公开入口、33 条分发分支与补全逻辑，降至 376 行。权限检查（`require`）、按发送者冷却（`allowAction`）、目标报告解析（`report`）、用法提示与结果输出统一由 `ReportsCommandSupport` 提供，所有处理器共享同一 `lastUse` 冷却表，保持既有选择性限流语义且命令冷却互不阻塞；`bulk-max`、冷却时长等阈值继续从 `config.yml` 读取。各处理器方法体与原始实现逐类 token 级等价，公开签名、权限语义与分发分支均不变。新增 `ReportsCommandSplitTest`（4）守护文件规模、公开命令入口、共享冷却状态以及配置驱动的限流与批量上限；全量 618 个 JUnit 测试与 `./gradlew test build` 通过。版本同步为 `1.13.0`，`api-version` 保持 `'1.20'`；`ROADMAP.md`（E2 标记 ✅）与 `CHANGELOG.md` 同步更新。

Roadmap E2 (`ReportsCommand` split) is delivered. The 3482-line `ReportsCommand.java` is split into a shared support base `ReportsCommandSupport` and six focused handler groups: `ReportQueryHandlers` (list/search/view/overdue/metrics/sla/smart), `ReportActionHandlers` (claim/release/assign/transfer/close/reopen/tp/evidence/note/reply/replies/delete/purge), `ReportBulkHandlers` (bulk/sendStats), `ReportWatchHandlers` (watch/unwatch/watching), `ReportAuditHandlers` (audit and its search/export), and `ReportOpsHandlers` (menu/export/reload/update/network/native/config). `ReportsCommand` retains the `CommandExecutor` / `TabCompleter` public surface, all 33 dispatch branches and tab completion, shrinking to 376 lines. Permission checks (`require`), per-sender cooldown (`allowAction`), report resolution (`report`), usage hints and result output are centralized in `ReportsCommandSupport`; every handler shares the same `lastUse` cooldown map so selective cooldown semantics are unchanged and command cooldowns do not interfere with each other. Thresholds such as `bulk-max` and the cooldown duration remain config-driven from `config.yml`. Handler method bodies are token-equivalent to the original implementation, with unchanged public signatures, permission semantics and dispatch branches. `ReportsCommandSplitTest` (4) guards the file size budget, public command surface, shared cooldown state and config-driven limits; all 618 JUnit tests and `./gradlew test build` pass. Versions are aligned to `1.13.0`, `api-version` stays `'1.20'`; `ROADMAP.md` (E2 marked ✅) and `CHANGELOG.md` are updated.

### Added

- 共享支撑基类 `ReportsCommandSupport` 与 6 个子命令处理器 `ReportQueryHandlers`、`ReportActionHandlers`、`ReportBulkHandlers`、`ReportWatchHandlers`、`ReportAuditHandlers`、`ReportOpsHandlers`，以及 `ReportsCommandSplitTest`（4 个回归测试）。
- Shared support base `ReportsCommandSupport` and six subcommand handlers `ReportQueryHandlers`, `ReportActionHandlers`, `ReportBulkHandlers`, `ReportWatchHandlers`, `ReportAuditHandlers`, `ReportOpsHandlers`, plus `ReportsCommandSplitTest` (4 regression tests).

### Changed

- `ReportsCommand.java` 从 3482 行降至 376 行，33 条分发分支与补全逻辑保持不变；参数校验、权限与限流统一走 `ReportsCommandSupport` 且共享冷却表，未新增权限语义或主线程 IO。
- `ReportsCommand.java` shrinks from 3482 to 376 lines with all 33 dispatch branches and completion unchanged; validation, permissions and cooldown are centralized in `ReportsCommandSupport` over one shared cooldown map, with no new permission semantics or main-thread IO.
- `ROADMAP.md`（E2 标记 ✅）、`CHANGELOG.md` 与构建/描述符版本同步为 `1.13.0`。
- `ROADMAP.md` (E2 marked ✅), `CHANGELOG.md` and build/descriptor versions aligned to `1.13.0`.

## [1.12.0] - 2027-01-01

交付路线图 E1（`GuiService` 拆分）：将 5969 行的 `GuiService.java` 按职责拆为 5 个协作类——`PlayerFlowGui`（玩家举报提交流程）、`AdminListGui`（管理队列与筛选）、`AdminDetailGui`（管理详情、证据、备注、回复与聊天复核）、`PlayerHistoryGui`（玩家自有举报历史与回复）、`PostProcessGui`（默认关闭的后处理增强面板）；`GuiService` 保留公开入口、点击分发、共享状态与布局辅助，降至 1423 行。抽取采用逐行迁移，除将共享成员访问显式限定为 `gui.*` 与放宽包内可见性外未改动方法体，并经逐类 token 级比对确认与原始实现等价；公开方法签名与数量保持不变，`AdminGuiService` 与所有监听器调用点无需修改。新增 `GuiSplitStructureTest`（3）守护文件行数预算、公开方法面以及全部 GUI 类不直接调用 `InventoryView#getTopInventory` / `getBottomInventory` 和不引用已移除的 `Enchantment.DURABILITY` 静态字段；`GuiBinaryCompatibilityTest`、`PerPlayerLanguageRenderingTest` 与全量 614 个 JUnit 测试、`./gradlew test build` 均通过。版本同步为 `1.12.0`，`api-version` 保持 `'1.20'`；`ROADMAP.md`（E1 标记 ✅）与 `CHANGELOG.md` 同步更新。

Roadmap E1 (`GuiService` split) is delivered. The 5969-line `GuiService.java` is split into five focused collaborators: `PlayerFlowGui` (player submission flow), `AdminListGui` (admin queue and filters), `AdminDetailGui` (admin detail, evidence, notes, replies and chat review), `PlayerHistoryGui` (player-owned history and replies), and `PostProcessGui` (the default-off post-processing action panel). `GuiService` retains the public entry points, click dispatch, shared state and layout helpers and shrinks to 1423 lines. Method bodies were migrated verbatim, with only explicit `gui.*` qualification of shared members and package-private visibility widening; token-level comparison against the original implementation confirms equivalence, and the public method surface is unchanged so `AdminGuiService` and all listener call sites needed no edits. `GuiSplitStructureTest` (3) guards the file size budget, the public method surface, and the absence of direct `InventoryView#getTopInventory` / `getBottomInventory` calls and removed `Enchantment.DURABILITY` static field references across all GUI classes; `GuiBinaryCompatibilityTest`, `PerPlayerLanguageRenderingTest`, all 614 JUnit tests and `./gradlew test build` pass. Versions are aligned to `1.12.0`, `api-version` stays `'1.20'`; `ROADMAP.md` (E1 marked ✅) and `CHANGELOG.md` are updated.

### Added

- 5 个包内协作类 `PlayerFlowGui`、`AdminListGui`、`AdminDetailGui`、`PlayerHistoryGui`、`PostProcessGui`，以及 `GuiSplitStructureTest`（3 个回归测试）。
- Five package-private collaborators `PlayerFlowGui`, `AdminListGui`, `AdminDetailGui`, `PlayerHistoryGui`, `PostProcessGui`, plus `GuiSplitStructureTest` (3 regression tests).

### Changed

- `GuiService.java` 从 5969 行降至 1423 行，公开入口与点击分发委托给协作类；共享常量、状态与布局辅助仍由 `GuiService` 持有，行为与公开签名保持不变，未新增或修改高频事件监听与主线程 IO 路径。
- `GuiService.java` shrinks from 5969 to 1423 lines with public entry points and click dispatch delegating to collaborators; shared constants, state and layout helpers remain on `GuiService`, with unchanged behaviour and public signatures and no new high-frequency listeners or main-thread IO paths.
- `ROADMAP.md`（E1 标记 ✅）、`CHANGELOG.md` 与构建/描述符版本同步为 `1.12.0`。
- `ROADMAP.md` (E1 marked ✅), `CHANGELOG.md` and build/descriptor versions aligned to `1.12.0`.

## [1.11.0] - 2027-01-01

交付路线图 R7（本地化与可访问性）：`docs/10-internationalization.md` 固化繁体/简体回退规则（扫描全部 BCP47/Java locale 子标签，`TW`/`HK`/`MO`/`HANT` → `zh_TW`，其余中文 → `zh_CN`；Web 端 `WebI18n.normalize` 复用同一纯函数，非法路径回退 `zh_CN`）、完整回退链、语言包贡献与校验清单及「不新增私有语言键」约束，并明确玩家语言探测全程使用预热内存缓存、不在主线程读文件。Web 控制台将深浅主题的 `--text-2` / `--text-3` 调整至 WCAG AA 正文对比度（深色 `#b6c5d8` / `#8b9db5`，浅色 `#3b4f68` / `#52657d`）；统一 `:focus-visible` 高对比焦点环，新增导航 `aria-current="page"`、对话框焦点移入/恢复与 Tab 循环、`prefers-reduced-motion` 支持，保留既有 `/` 与 `Esc` 快捷键及浅色/深色主题。R6 新增的 35 条界面文案同步至全部 12 个 `lang/*.yml` 的 `web.*` 字典（简体中文为源键，繁体与英文提供译文，其余语言先以英文回退待社区贡献），各语言键集保持完全一致。新增 `LanguageFallbackRulesTest`（4）与 `WebR7AccessibilityTest`（4），`MessagesTest` 全语言结构校验与 `WebPanelI18nTest` 均通过；全部 611 个 JUnit 测试与 `./gradlew test build` 通过。版本同步为 `1.11.0`，`api-version` 保持 `'1.20'`；`ROADMAP.md`（R7 标记 ✅）同步更新。

Roadmap R7 (localisation and accessibility) is delivered. `docs/10-internationalization.md` now codifies the Traditional/Simplified Chinese fallback rules (all BCP47/Java locale subtags are scanned; `TW`/`HK`/`MO`/`HANT` resolve to `zh_TW`, other Chinese tags to `zh_CN`; `WebI18n.normalize` reuses the same pure function and invalid paths fall back to `zh_CN`), the complete fallback chain, the language-pack contribution and validation checklist, and the "no private language keys" rule, explicitly documenting that player language detection uses only the pre-warmed in-memory cache and performs no main-thread file IO. The web console raises `--text-2` / `--text-3` in both themes to WCAG AA body contrast (dark `#b6c5d8` / `#8b9db5`, light `#3b4f68` / `#52657d`), unifies `:focus-visible` high-contrast focus rings, adds `aria-current="page"` to the active nav item, dialog focus intake/return with Tab containment, and `prefers-reduced-motion` support while preserving the existing `/` and `Esc` shortcuts and both themes. The 35 console strings introduced in R6 are added to all 12 `lang/*.yml` `web.*` dictionaries with identical key sets (Simplified Chinese as source keys, Traditional Chinese and English translations, English fallback for the remaining languages pending community contributions). `LanguageFallbackRulesTest` (4) and `WebR7AccessibilityTest` (4) were added; `MessagesTest` full-language key coverage and `WebPanelI18nTest` pass alongside all 611 JUnit tests and `./gradlew test build`. Versions are aligned to `1.11.0`, `api-version` stays `'1.20'`; `ROADMAP.md` (R7 marked ✅) is updated.

### Added

- `docs/10` 繁简回退规则表、语言包贡献/校验清单与玩家语言探测主线程 IO 边界说明；`LanguageFallbackRulesTest`（4）与 `WebR7AccessibilityTest`（4）。
- `docs/10` Traditional/Simplified fallback table, language-pack contribution/validation checklist and main-thread IO boundary for player language detection; `LanguageFallbackRulesTest` (4) and `WebR7AccessibilityTest` (4).
- Web 控制台 35 条新增界面文案同步至 12 个语言包的 `web.*` 字典，键集一致、不新增私有语言键。
- 35 new console strings synced to the `web.*` dictionaries in all 12 language files with identical key sets and no private language keys.

### Changed

- 深浅主题 `--text-2` / `--text-3` 提升至 WCAG AA 对比度；统一 `:focus-visible` 焦点环，增加 `aria-current`、对话框焦点移入/恢复/Tab 循环与 `prefers-reduced-motion`，保留既有主题与快捷键。
- Dark/light `--text-2` / `--text-3` raised to WCAG AA contrast; unified `:focus-visible` rings, `aria-current`, dialog focus intake/return and Tab containment, and `prefers-reduced-motion` support while keeping existing themes and shortcuts.
- `ROADMAP.md`（R7 标记 ✅）与构建/描述符版本同步为 `1.11.0`。
- `ROADMAP.md` (R7 marked ✅) and build/descriptor versions aligned to `1.11.0`.

## [1.10.0] - 2027-01-01

交付路线图 R6（Web 控制台精细化）：`GET /api/audit` 新增服务端时间范围（`from` / `to`，支持 epoch 毫秒与 ISO-8601）、操作人（`actor`）、动作（`action`）多维筛选，配合既有 `q` / `type` / `page` 由 `AuditQuery` 与 `AuditStorage#query` 在审计执行器上异步完成，返回准确的 `page`、`totalPages`、`totalItems` 与可选项 `actions`；无筛选路径保留对历史非结构化日志行的原样读取兼容。新增 `GET /api/sessions` 与 `POST /api/sessions/revoke`（均需 `admin`），只下发由 token 单向摘要派生的 12 位非密会话 id、账户名、权限与到期时间，拒绝吊销自身会话并同步清理其 SSE stream token，写 `WEB_SESSION_REVOKE` 异步审计。新增 `WebTaskRegistry` 与 `GET /api/tasks`、`tasks` SSE 事件，为全量 CSV 导出、清理、备份、配置重载与恢复提供运行状态与结果回显，容量由 `web-api.task-history-limit`（默认 50，范围 1–500）控制，普通账号仅见本人任务。新增 `GET /api/metrics`（需 `admin`），复用 `HealthMetricsService#snapshot()` 与 `/reports metrics` 的 24 小时窗口、SLA 逾期口径、TTL 缓存及目录统计。受限账号访问无权限接口时健康度与会话面板自动隐藏、导出降级为本地可见数据 CSV，不阻断控制台加载；默认绑定仍为 `127.0.0.1`，限流参数继续从 `config.yml` 读取。新增 5 个测试类共 15 个回归测试，全部 603 个 JUnit 测试与 `./gradlew test build` 通过；版本同步为 `1.10.0`，`api-version` 保持 `'1.20'`；`docs/06`、`docs/08`、`ROADMAP.md`（R6 标记 ✅）与中英文配置编辑文案同步更新。

Roadmap R6 (Web console refinement) is delivered. `GET /api/audit` now supports server-side multi-dimensional filtering by time range (`from` / `to`, epoch milliseconds or ISO-8601), actor (`actor`) and action (`action`) alongside `q` / `type` / `page`, executed asynchronously on the audit executor through `AuditQuery` and `AuditStorage#query`, returning exact `page`, `totalPages`, `totalItems` and available `actions`; the unfiltered path preserves byte-for-byte compatibility with legacy/unparseable log lines. `GET /api/sessions` and `POST /api/sessions/revoke` (both `admin`-gated) expose a non-secret view built from a one-way 12-character token digest, refuse self-revocation, invalidate the revoked user's SSE stream tokens and write an async `WEB_SESSION_REVOKE` audit entry. `WebTaskRegistry`, `GET /api/tasks` and `tasks` SSE events provide status feedback for full CSV export, purge, backup, config reload and restore; capacity is controlled by `web-api.task-history-limit` (default 50, range 1–500) and restricted accounts only see their own tasks. `GET /api/metrics` (`admin`) reuses `HealthMetricsService#snapshot()` and the exact 24-hour window, SLA overdue definition, TTL cache and directory sizes of `/reports metrics`. Accounts without permission see graceful degradation — health and session panels hide automatically and export falls back to a local CSV of visible reports — without blocking console load; the default bind stays `127.0.0.1` and rate-limit thresholds remain config-driven. Five new test classes add 15 regression tests; all 603 JUnit tests and `./gradlew test build` pass. Versions are aligned to `1.10.0`, `api-version` stays `'1.20'`; `docs/06`, `docs/08`, `ROADMAP.md` (R6 marked ✅) and the English/Chinese config-editor labels are updated.

### Added

- `AuditQuery`、`AuditStorage#query` 与 `GET /api/audit` 时间范围/操作人/动作服务端多维筛选分页；保留无筛选时对历史非结构化行的原始读取兼容。
- `AuditQuery`, `AuditStorage#query` and server-side `GET /api/audit` filtering by time range, actor and action with accurate paging; unfiltered reads keep compatibility with legacy unparseable lines.
- `GET /api/sessions` 与 `POST /api/sessions/revoke`（需 `admin`）：非密会话视图、按 id 吊销、禁止自吊销、清理对应 SSE stream token 并写 `WEB_SESSION_REVOKE` 异步审计。
- `GET /api/sessions` and `POST /api/sessions/revoke` (`admin`): non-secret session view, revocation by id, self-revocation guard, stream-token cleanup and async `WEB_SESSION_REVOKE` audit.
- `WebTaskRegistry`、`GET /api/tasks`、`tasks` SSE 事件与 `web-api.task-history-limit`（默认 50，1–500）：导出与维护任务状态回显，普通账号仅见本人任务。
- `WebTaskRegistry`, `GET /api/tasks`, `tasks` SSE events and `web-api.task-history-limit` (default 50, 1–500): export/maintenance status feedback, owner-scoped for restricted accounts.
- `GET /api/metrics`（需 `admin`）：与 `/reports metrics` 同源的运行健康度与 TTL 缓存；前端健康度卡片、会话管理与任务状态面板。
- `GET /api/metrics` (`admin`): operational health view sharing the `/reports metrics` aggregation and TTL cache; console health cards, session panel and task status panel.
- 5 个新测试类共 15 个回归测试（`AuditQueryTest`、`AuditStorageQueryTest`、`WebTaskRegistryTest`、`WebAuthSessionManagementTest`、`WebR6ContractTest`）。
- Five new test classes with 15 regression tests (`AuditQueryTest`, `AuditStorageQueryTest`, `WebTaskRegistryTest`, `WebAuthSessionManagementTest`, `WebR6ContractTest`).

### Changed

- 前端审计筛选改为服务端执行与分页，动作下拉由服务端 `actions` 动态填充；受限账号对无权限面板独立降级，导出按权限自动降级为本地 CSV。
- Console audit filters now run server-side with paging and dynamic `actions` options; restricted accounts degrade each gated panel independently and fall back to local CSV export without the maintenance permission.
- `HealthMetricsService#snapshot()` 提取共享异步 TTL 缓存入口，`/reports metrics` 的行为与口径保持不变；`docs/06`、`docs/08`、`ROADMAP.md` 与中英文配置文案同步更新，版本同步为 `1.10.0`。
- `HealthMetricsService#snapshot()` extracts a shared async TTL-cached entry point without changing `/reports metrics` behaviour or semantics; `docs/06`, `docs/08`, `ROADMAP.md` and English/Chinese config labels are synchronised; version aligned to `1.10.0`.

## [1.9.0] - 2027-01-01

交付路线图 R4（轨迹字段增强与 JSON 导出，增强层）：新增独立开关 `evidence.movement.extra-fields.enabled`（默认 `false`）。关闭时仅维护原有六字段 `MoveSample`，每个样本的内存占用与默认行为完全不变；开启后在**独立有界队列**（同样受 `max-samples` 限制）额外采集 `yaw` / `pitch` / `velocity`。新增 `/reports evidence export-movement <player>`，在存储执行器异步导出在线玩家的有界轨迹到 `data/export/movement-<player>-<timestamp>.json`，主线程零 IO；复用 `reportdesk.evidence` 权限与 `evidence.retention-days` 证据保留策略（过期导出随证据清理一并删除）。导出文档 `movement-export-v1` 仅含目标名、时间戳、坐标与可选朝向/速度，不含明文 IP、举报人身份或聊天内容；`MovementExport.parse()` 对缺失、截断、损坏或 schema 不匹配的文件一律返回空文档而不抛异常。新增 4 个管理文案键同步至 12 个语言包，新增 6 个回归测试（`MovementExportTest` 3、`MovementExportStorageTest` 3），全部 588 个 JUnit 测试与 `./gradlew test build` 通过。构建与描述符版本同步为 `1.9.0`，`api-version` 保持 `'1.20'`；`docs/05`、`docs/11` 与 `ROADMAP.md`（R4 标记 ✅）同步更新。

Roadmap R4 (extended movement fields and JSON export, enhancement layer) is delivered behind the independent switch `evidence.movement.extra-fields.enabled` (default `false`). When off, only the original six-field `MoveSample` is recorded, leaving per-sample memory footprint and default behaviour unchanged; when on, `yaw`, `pitch` and `velocity` are collected into a separate bounded deque under the same `max-samples` cap. The new `/reports evidence export-movement <player>` exports a player's bounded trajectory asynchronously to `data/export/movement-<player>-<timestamp>.json` on the storage executor with zero main-thread IO, reusing the `reportdesk.evidence` permission and `evidence.retention-days` policy (expired exports are purged alongside evidence). The `movement-export-v1` document contains only target name, timestamps, coordinates and optional orientation/velocity — never plain-text IPs, reporter identities or chat content; `MovementExport.parse()` returns an empty document without throwing on missing, truncated, corrupt or unknown-schema input. Four new admin message keys are synced across all 12 language files; six regression tests (`MovementExportTest` 3, `MovementExportStorageTest` 3) were added; all 588 JUnit tests and `./gradlew test build` pass. Build and descriptor versions are aligned to `1.9.0`, `api-version` stays `'1.20'`; `docs/05`, `docs/11` and `ROADMAP.md` (R4 marked ✅) are updated accordingly.

### Added

- `evidence.movement.extra-fields.enabled`（默认 `false`）与 `MoveSampleExtra`：独立有界队列采集 `yaw` / `pitch` / `velocity`，关闭时默认采样字段与内存占用零变化。
- `evidence.movement.extra-fields.enabled` (default `false`) and `MoveSampleExtra`: separate bounded deque for `yaw` / `pitch` / `velocity`; default sample fields and memory footprint are unchanged when off.
- `/reports evidence export-movement <player>`：异步 JSON 导出在线玩家轨迹，复用 `reportdesk.evidence` 权限与 `evidence.retention-days` 保留策略，写 `MOVEMENT_EXPORT` 异步审计；`MovementExport` 精确 schema 解析，缺失/损坏返回空且不抛异常，导出不含明文 IP 等敏感字段。
- `/reports evidence export-movement <player>`: async JSON trajectory export reusing `reportdesk.evidence` permission and `evidence.retention-days` retention, audited as `MOVEMENT_EXPORT`; `MovementExport` validates schema and returns empty on missing/corrupt input without throwing, with no plain-text IPs or sensitive fields in the output.
- 4 个管理文案键同步至 12 个语言包；6 个回归测试（`MovementExportTest` 3、`MovementExportStorageTest` 3）。
- Four admin message keys synced across all 12 language files; six regression tests (`MovementExportTest` 3, `MovementExportStorageTest` 3).

### Changed

- `FileStorage#purgeEvidenceBefore` 同时按证据保留期清理 `movement-*.json` 导出；`docs/05`、`docs/11` 与 `ROADMAP.md` 同步更新；构建与描述符版本同步为 `1.9.0`。
- `FileStorage#purgeEvidenceBefore` now also cleans expired `movement-*.json` exports using the evidence retention window; `docs/05`, `docs/11` and `ROADMAP.md` are updated; build and descriptor versions are aligned to `1.9.0`.

## [1.8.0] - 2027-01-01

交付路线图 R3（头颅右键举报入口，增强层）：新增独立开关 `gui.report-entry-head.enabled`（默认 `false`）。开启后，右键带有明确 PDC 标记（`reportdesk:report_entry_head`，`BYTE=1`）的头颅或任意物品即可打开标准举报目标选择；插件不发放专用物品，任何带标记的物品都可用。点击只走 `GuiService#beginReport` → 正常 GUI 流程 → `ReportService.submit`，与 `/report` 共享冷却、每日上限、限流和输入校验，复制物品无法绕过任何限制。实现仅使用 `InventoryClickEvent`（`RIGHT` / `SHIFT_RIGHT`），不注册 `PlayerInteractEvent`、`BlockBreakEvent`、`PlayerMoveEvent` 等事件；开关为 `false` 时不注册监听器，监听器入口第一行即短路返回。新增文案键 `report.head-entry-gui-disabled` 同步进入全部 12 个语言包，`MessagesTest` 全语言结构校验通过；新增 3 个回归测试（默认关闭、显式开启与非法值回退、事件与监听器注册守卫），全部 582 个 JUnit 测试与 `./gradlew test build` 通过。构建与描述符版本同步为 `1.8.0`，`api-version` 保持 `'1.20'`；`docs/06`、`docs/11` 与 `ROADMAP.md`（R3 标记 ✅）同步更新。

Roadmap R3 (marked-item right-click report entry, enhancement layer) is delivered behind the independent switch `gui.report-entry-head.enabled` (default `false`). When enabled, right-clicking a player head or any item carrying the explicit PDC marker `reportdesk:report_entry_head` (`BYTE=1`) opens the standard report target selection; ReportDesk distributes no special item, and any marked item works. The click only enters `GuiService#beginReport` → the normal GUI flow → `ReportService.submit`, sharing cooldown, daily limits, rate limiting and input validation with `/report`, so duplicating the item cannot bypass any restriction. Only `InventoryClickEvent` (`RIGHT` / `SHIFT_RIGHT`) is used — `PlayerInteractEvent`, `BlockBreakEvent` and `PlayerMoveEvent` are not registered; while the switch is off, no listener is registered at all and the handler short-circuits on its first line. The new message key `report.head-entry-gui-disabled` is synced into all 12 bundled languages with `MessagesTest` structure validation green. Three regression tests were added (default off, explicit enable and invalid-value fallback, event/registration guards); all 582 JUnit tests and `./gradlew test build` pass. Build and descriptor versions are aligned to `1.8.0`, `api-version` stays `'1.20'`; `docs/06`, `docs/11` and `ROADMAP.md` (R3 marked ✅) are updated accordingly.

### Added

- `gui.report-entry-head.enabled`（默认 `false`）+ `ReportEntryHeadListener`：右键带 `reportdesk:report_entry_head`（BYTE=1）PDC 标记的物品打开举报目标选择，仅使用 `InventoryClickEvent`，开关关闭时不注册监听器且入口第一行短路。
- `gui.report-entry-head.enabled` (default `false`) + `ReportEntryHeadListener`: right-clicking an item carrying the `reportdesk:report_entry_head` (BYTE=1) PDC marker opens target selection using only `InventoryClickEvent`; no listener registered when off, with a first-line switch short-circuit.
- 新文案键 `report.head-entry-gui-disabled` 同步至 12 个语言包；`config-editor` 目录新增该配置键的中英文名称与说明；3 个 `ReportEntryHeadTest` 回归测试。
- New message key `report.head-entry-gui-disabled` synced across all 12 language files; config editor catalog gains en_US/zh_CN name and help; three `ReportEntryHeadTest` regression tests.

### Changed

- `docs/06-configuration.md` 与 `docs/11-enhancements.md` 补充标记物品入口说明；`ROADMAP.md` 将 R3 标记为 ✅；构建与描述符版本同步为 `1.8.0`。
- `docs/06-configuration.md` and `docs/11-enhancements.md` document the marked-item entry; `ROADMAP.md` marks R3 ✅; build and descriptor versions are aligned to `1.8.0`.

## [1.7.0] - 2027-01-01

交付路线图 R2（配置备份恢复）：补齐 `config-editor` 保存前的自动备份缺失的「恢复」半步。新增 `/reports config restore [latest|编号|备份名] [confirm]`（无参列出最新优先的备份列表；`confirm` 为破坏性二次确认），Web 配置中心新增「恢复备份」按钮与 `GET /api/config/backups`、`POST /api/config/restore` 端点。恢复按最新优先索引或精确备份名解析，仅接受生成的 `config-yyyyMMdd-HHmmss-SSS.yml` 纯文件名，绝对路径与 `..` 遍历在进入文件系统前被拒绝；恢复前自动备份当前 config.yml，恢复内容原子写入，失败时原文件不变，成功后立即 reload 插件并刷新在线编辑器文档。权限沿用 `reportdesk.config`，动作写 `CONFIG_RESTORE` / `WEB_CONFIG_RESTORE` 异步审计，6 个新文案键同步进入全部 12 个语言包。新增 9 个回归测试（弄脏配置→恢复→逐 key 校验、恢复失败原文件不变、令牌解析与路径穿越拒绝），全部 579 个 JUnit 测试与 `./gradlew test build` 通过。构建与描述符版本同步为 `1.7.0`，`api-version` 保持 `'1.20'`；`docs/05`、`docs/08` 与 `ROADMAP.md`（R2 标记 ✅）同步更新。

Roadmap R2 (config backup restore) is delivered: the missing "restore" half of `config-editor`'s automatic pre-save backups is now in place. The new `/reports config restore [latest|index|name] [confirm]` command lists backups newest-first when called without a token, and requires the explicit `confirm` word before overwriting config.yml; the Web config page gains a restore button backed by `GET /api/config/backups` and `POST /api/config/restore`. Restore tokens resolve against newest-first indexing or an exact backup name; only generated `config-yyyyMMdd-HHmmss-SSS.yml` plain filenames are accepted, rejecting absolute paths and `..` traversal before any filesystem access. The current config is backed up automatically before restoring, the backup content is written atomically (leaving the original untouched on failure), and a successful restore reloads the plugin and refreshes the in-memory editor document. Permission remains `reportdesk.config`, actions are written to the async audit log as `CONFIG_RESTORE` / `WEB_CONFIG_RESTORE`, and six new message keys are synced across all 12 language files. Nine regression tests were added (dirty config → restore → key-by-key verification, failed restore leaves original untouched, token resolution and traversal rejection); all 579 JUnit tests and `./gradlew test build` pass. Build and descriptor versions are aligned to `1.7.0`, `api-version` stays `'1.20'`; `docs/05`, `docs/08` and `ROADMAP.md` (R2 marked ✅) are updated accordingly.

### Added

- `/reports config restore [latest|编号|备份名] [confirm]`：备份列表、二次确认、恢复前自动备份、原子写入与自动 reload；权限 `reportdesk.config`，写异步审计 `CONFIG_RESTORE`。
- `/reports config restore [latest|index|name] [confirm]`: backup listing, destructive confirmation, automatic pre-restore backup, atomic write and reload; guarded by `reportdesk.config` and audited asynchronously as `CONFIG_RESTORE`.
- Web 端点 `GET /api/config/backups` 与 `POST /api/config/restore`，配置中心新增「恢复备份」按钮（二次确认 + 自动备份 + 重载 + `WEB_CONFIG_RESTORE` 审计）。
- Web endpoints `GET /api/config/backups` and `POST /api/config/restore`, plus a "Restore Backup" button in the web config page (double confirmation, automatic pre-restore backup, reload and `WEB_CONFIG_RESTORE` audit).
- `FileStorage#listConfigBackups/readConfigBackup/restoreConfigBackup` 与 `ConfigEditService#restore/resolveBackupToken`；仅接受纯备份文件名，拒绝绝对路径与 `..`。
- `FileStorage#listConfigBackups/readConfigBackup/restoreConfigBackup` and `ConfigEditService#restore/resolveBackupToken`; plain backup filenames only, rejecting absolute paths and `..`.
- 6 个 `config.*` 文案键进入 12 个语言包；9 个回归测试（`ConfigBackupRestoreTest` 4、`ConfigRestoreTokenTest` 5）。
- Six `config.*` message keys synced into all 12 language files; nine regression tests (`ConfigBackupRestoreTest` 4, `ConfigRestoreTokenTest` 5).

### Changed

- `docs/05-commands-permissions.md` 与 `docs/08-web-console.md` 补充恢复命令及端点说明；`ROADMAP.md` 将 R2 标记为 ✅；构建与描述符版本同步为 `1.7.0`。
- `docs/05-commands-permissions.md` and `docs/08-web-console.md` document the restore command and endpoints; `ROADMAP.md` marks R2 ✅; build and descriptor versions are aligned to `1.7.0`.

## [1.6.0] - 2027-01-01

交付路线图 R8（开发者契约守护与示例）：仓库新增独立 Gradle 子项目 `examples/sample-integration/`，提供一个可编译、可安装的最小第三方集成示例插件。示例覆盖五类文档化接触点——通过 `ReportDeskAPIProvider.get()` 获取 API（含 ReportDesk 异步启动未就绪时的首 tick 重试）、只读查询（`/samplestats`）、异步写入与完整失败路径处理（`/samplenote`，区分 `ActionStatus` 非 SUCCESS 与 future 异常完成）、注册/注销一个 `SubmitInterceptor` SPI、监听 `ReportSubmittedEvent` 生命周期事件。示例随 `./gradlew test build` 一起编译并产出 `ReportDeskSampleIntegration-1.6.0.jar`；`ApiSurfaceGuardTest` 新增守护测试，断言示例存在于仓库、覆盖全部五类接触点、且只允许 import `com.reportdesk.api.*` 与 `com.reportdesk.event.*`。`docs/09-api-events-extensions.md` 新增 §9.8，补充示例索引与第三方集成的线程及失败处理注意事项。`API_VERSION` 保持 `1.0` 不变。全部 570 个 JUnit 测试（89 个测试类）与 `./gradlew test build` 通过。构建与描述符版本同步为 `1.6.0`，`api-version` 保持 `'1.20'`，存储格式、配置键与既有命令语义不变；`ROADMAP.md` 将 R8 标记为 ✅。

Roadmap R8 (developer contract guard and examples) is delivered: the repository gains an independent Gradle subproject `examples/sample-integration/` containing a compilable, installable minimal third-party integration example. It demonstrates the five documented touchpoints — obtaining the API via `ReportDeskAPIProvider.get()` (with a first-tick retry for ReportDesk's async startup window), read-only queries (`/samplestats`), async writes with full failure-path handling (`/samplenote`, distinguishing non-SUCCESS `ActionStatus` from failed futures), registering and unregistering one `SubmitInterceptor` SPI, and listening to the `ReportSubmittedEvent` lifecycle event. The example compiles as part of `./gradlew test build` and produces `ReportDeskSampleIntegration-1.6.0.jar`; a new guard test in `ApiSurfaceGuardTest` asserts the example exists in the repository, covers all five touchpoints, and only imports `com.reportdesk.api.*` and `com.reportdesk.event.*`. `docs/09-api-events-extensions.md` gains §9.8 with an example index plus threading and failure-handling notes for third-party integrations. `API_VERSION` remains `1.0`. All 570 JUnit tests (89 test classes) and `./gradlew test build` pass. Build and descriptor versions are aligned to `1.6.0`, `api-version` stays `'1.20'`, and storage format, configuration keys and command semantics are unchanged; `ROADMAP.md` marks R8 ✅.

### Added

- `examples/sample-integration/`：最小示例插件子项目（获取 API、只读查询、异步写入、SPI 注册、事件监听），随主构建编译，产物 `ReportDeskSampleIntegration-1.6.0.jar` 不随 ReportDesk 发布。
- `examples/sample-integration/`: minimal example plugin subproject (obtain API, read-only queries, async writes, SPI registration, event listening); compiled with the main build, artifact `ReportDeskSampleIntegration-1.6.0.jar` is not shipped with ReportDesk.
- `ApiSurfaceGuardTest` 新增 `sampleIntegrationPluginShipsAndTouchesOnlyThePublicSurface`：守护示例存在性、五类接触点覆盖与「只 import 公共 API/事件包」契约。
- `ApiSurfaceGuardTest` gains `sampleIntegrationPluginShipsAndTouchesOnlyThePublicSurface`: guards example presence, five-touchpoint coverage and the "public API/event imports only" contract.

### Changed

- `docs/09-api-events-extensions.md` 新增 §9.8（示例索引 + 线程与失败处理注意事项）；`settings.gradle.kts` 引入 `examples:sample-integration` 子项目；构建与描述符版本同步为 `1.6.0`。
- `docs/09-api-events-extensions.md` gains §9.8 (example index plus threading and failure-handling notes); `settings.gradle.kts` includes the `examples:sample-integration` subproject; build and descriptor versions are aligned to `1.6.0`.

## [1.5.0] - 2027-01-01

交付路线图 R1（运维可观测性）：新增只读命令 `/reports metrics`，一条命令即可回答「举报系统现在健康吗」。输出包含近 24 小时提交/关闭数、当前进行中/逾期（SLA）数、数据目录与备份目录占用、审计日志行数与体积、关注目标数。聚合与文件统计全部在异步线程执行，主线程零 IO、零全表扫描；结果按 `metrics.health-cache-ttl-seconds`（新增配置键，默认 60 秒、0-86400 带非法值回退）缓存，缓存期内重复调用不触发二次聚合，逾期口径与 `/reports sla` 复用同一语义并经测试交叉断言。权限沿用 `reportdesk.admin`；新增 9 个管理文案键与 1 个帮助键同步进入全部 12 个语言包，`MessagesTest` 全语言结构校验通过。新增 5 个回归测试，全部 569 个 JUnit 测试（89 个测试类）与 `./gradlew test build` 通过。构建与描述符版本同步为 `1.5.0`，`api-version` 保持 `'1.20'`；`docs/05`、`docs/06` 与 `ROADMAP.md`（R1 标记 ✅）同步更新。

Roadmap R1 (operational observability) is delivered: a new read-only command `/reports metrics` answers "is the reporting system healthy right now" in one line of output — 24-hour submit/close counts, open and SLA-overdue counts, data-directory and backup footprint, audit log line count and size, and watched-target count. Aggregation and file sizing run entirely on an async worker with zero main-thread IO and zero full-table scans; results are cached for `metrics.health-cache-ttl-seconds` (new key, default 60 s, range 0-86400 with invalid-value fallback), so repeat calls within the TTL never trigger a second aggregation. The overdue semantics reuse `SlaStats.compute` and are cross-asserted in tests, keeping the output consistent with `/reports sla`. The permission gate remains `reportdesk.admin`; nine admin message keys and one help key were added to all 12 bundled languages with `MessagesTest` structure validation green. Five regression tests were added; all 569 JUnit tests (89 test classes) and `./gradlew test build` pass. Build and descriptor versions are aligned to `1.5.0`, `api-version` stays `'1.20'`; `docs/05`, `docs/06` and `ROADMAP.md` (R1 marked ✅) are updated accordingly.

### Added

- `/reports metrics`：只读运维指标命令（近 24h 提交/关闭、进行中/逾期、存储与备份占用、审计行数、关注目标数），聚合在异步线程执行并按 TTL 缓存，重复调用命中缓存不再聚合。
- `/reports metrics`: read-only operational metrics command (24 h created/closed, open/overdue, storage and backup footprint, audit lines, watched targets); aggregation runs asynchronously and is TTL-cached so repeat calls do not re-aggregate.
- 新增配置键 `metrics.health-cache-ttl-seconds`（默认 `60`，范围 0-86400，非法值回退默认），`0` 表示禁用缓存；同步进入 `config.yml`、`ConfigLoader` 校验、`ConfigKeys` 与 Web 配置编辑目录（en_US / zh_CN 文案）。
- Added configuration key `metrics.health-cache-ttl-seconds` (default `60`, range 0-86400 with fallback; `0` disables caching) wired into `config.yml`, `ConfigLoader` validation, `ConfigKeys` and the web config editor catalog (en_US / zh_CN entries).
- `HealthMetricsService`：纯函数 `aggregateReports()`（口径与 `SlaStats.compute` 一致）+ 异步存储统计 + TTL 缓存；`AuditStorage#countLines()`、`FileStorage#dataDirectory()`/`backupDirectory()`、`WatchlistService#watchedTargetCount()` 支撑访问器。
- `HealthMetricsService`: pure `aggregateReports()` (semantics identical to `SlaStats.compute`) plus async storage sizing and TTL caching; supporting accessors `AuditStorage#countLines()`, `FileStorage#dataDirectory()`/`backupDirectory()` and `WatchlistService#watchedTargetCount()`.
- 9 个管理文案键（`admin.metrics-*`）与 `admin.help-metrics` 帮助键，12 个语言包全部同步；新增 `HealthMetricsServiceTest`（4 测试）与 `AuditStorageTest#countLinesCountsEveryAppendedEntry`。
- Nine admin message keys (`admin.metrics-*`) plus the `admin.help-metrics` help line synced across all 12 language files; new `HealthMetricsServiceTest` (4 tests) and `AuditStorageTest#countLinesCountsEveryAppendedEntry`.

### Changed

- `docs/05-commands-permissions.md` 补充 `/reports metrics` 行；`docs/06-configuration.md` 补充新配置键；`ROADMAP.md` 将 R1 标记为 ✅ 并附交付证据；`ReportDeskPlugin` 新增 `runOnMain()` 公共调度助手。
- `docs/05-commands-permissions.md` documents `/reports metrics`; `docs/06-configuration.md` documents the new key; `ROADMAP.md` marks R1 ✅ with delivery evidence; `ReportDeskPlugin` gains a public `runOnMain()` scheduler helper.

## [1.4.3] - 2027-01-01

修复 `FileStorage.saveReports()` 无条件让待回放 WAL 覆盖全量快照可能把较新状态回滚为旧状态的语义缺陷。现在合并按 `Report.updatedAt()` 进行版本感知比较：仅当 WAL 条目不早于快照条目时才覆盖快照，既防止旧 WAL 尾部回滚新快照，也保留较新在未合并写入（in-flight save）不被全量保存丢弃；`deleteReport()` 的删除墓碑新增 `deletedAt` 时间戳，仅当快照版本严格晚于删除时间才允许恢复该举报，旧格式无时间戳墓碑继续按保守策略始终尊重删除。`loadReports()` 与 `compactInPlace()` 的顺序回放语义不变。新增 4 个回归测试，全部 564 个 JUnit 测试（88 个测试类）与 `./gradlew test build` 通过。构建与描述符版本同步为 `1.4.3`，`api-version` 保持 `'1.20'`，配置键、权限模型与既有对外行为契约不变。

Fixed a semantic defect in `FileStorage.saveReports()` where replaying the pending write-ahead log unconditionally over the supplied full snapshot could roll newer state back to an older version. Merging is now version-aware using `Report.updatedAt()`: a WAL entry overrides a supplied report only when it is at least as new, so stale WAL lines cannot roll back a newer snapshot while newer in-flight saves are still preserved. Delete markers written by `deleteReport()` now include a `deletedAt` timestamp and are overridden only by a strictly newer supplied report; legacy markers without a timestamp remain conservative and always honour the deletion. Sequential replay in `loadReports()` and `compactInPlace()` is unchanged. Four regression tests were added; all 564 JUnit tests (88 test classes) and `./gradlew test build` pass. Build and descriptor versions are aligned to `1.4.3`, `api-version` stays `'1.20'`, and configuration keys, permissions and external behaviour contracts are unchanged.

### Added

- `deleteReport()` 写入的 WAL 删除墓碑新增 `deletedAt` 毫秒时间戳；旧格式 `{"op":"delete","id":N}` 仍可正常回放并按保守策略处理。
- `deleteReport()` now includes a `deletedAt` millisecond timestamp in WAL delete markers; legacy `{"op":"delete","id":N}` lines remain replayable and are handled conservatively.
- 新增 4 个回归测试：较新快照压过旧 WAL、较新 WAL 压过旧快照、WAL 删除不被旧快照复活、严格晚于删除时间的新快照可恢复举报。
- Added four regression tests covering newer snapshot over stale WAL, newer WAL over stale snapshot, no resurrection by a stale snapshot after a WAL delete, and recovery by a snapshot strictly newer than the deletion.

### Changed

- `saveReports()` 改用 `mergeSnapshotWithWal()` 按 `updatedAt` 合并全量快照与 WAL，`loadReports()` 与 `compactInPlace()` 继续使用顺序回放 `replayInto()`。
- `saveReports()` now uses `mergeSnapshotWithWal()` to reconcile the full snapshot with the WAL by `updatedAt`, while `loadReports()` and `compactInPlace()` keep sequential `replayInto()` semantics.
- `docs/07-storage-and-data.md` 更新删除墓碑格式与版本感知合并说明；构建与描述符版本同步为 `1.4.3`。
- `docs/07-storage-and-data.md` documents the delete marker format and version-aware merge; build and descriptor versions are aligned to `1.4.3`.

### Fixed

- 修复 `saveReports()` 中旧 WAL 条目覆盖较新全量快照导致历史状态回退的问题，同时保留较新 WAL 条目优先以保护已确认写入。
- Fixed `saveReports()` allowing older WAL entries to overwrite a newer full snapshot, while preserving precedence for newer WAL entries so confirmed saves are not discarded.

## [1.4.2] - 2027-01-01

修复 `FileStorage` 写前日志在掉电或内核崩溃场景下可能丢失尾部已确认写入、以及日志行尾依赖操作系统换行符的可靠性缺陷。`reports.log` 现由存储线程持有的长打开 `FileChannel` 追加，行尾统一为 `\n`，并按新增的 `storage.wal-fsync-mode`（默认 `always`）与 `storage.wal-fsync-interval-millis`（默认 `1000`）执行 `FileChannel#force(true)`；快照原子写入在移动前对临时文件执行 `force(true)`，并在支持的系统上对目录执行 fsync；压缩与关闭路径先刷新再关闭 WAL 通道。新增 5 个回归测试，全部 560 个 JUnit 测试（88 个测试类）与 `./gradlew test build` 通过。构建与描述符版本同步为 `1.4.2`，`api-version` 保持 `'1.20'`，权限模型与既有对外行为契约不变；新增配置项已登记到 `config.yml`、`ConfigKeys` 与 12 个语言包。

Fixed a crash-safety defect in `FileStorage` where appended write-ahead log entries could be lost on power loss or kernel panic, and where the log line terminator depended on the host operating system. `reports.log` is now appended through a long-lived `FileChannel` owned by the storage executor with a fixed `\n` terminator, calling `FileChannel#force(true)` according to the new `storage.wal-fsync-mode` (default `always`) and `storage.wal-fsync-interval-millis` (default `1000`) settings; atomic snapshot writes force the temporary file before moving it and best-effort fsync the parent directory, while compaction and shutdown flush and close the WAL channel first. Five regression tests were added; all 560 JUnit tests (88 test classes) and `./gradlew test build` pass. Build and descriptor versions are aligned to `1.4.2`, `api-version` stays `'1.20'`, permissions and external behaviour contracts are unchanged, and the new settings are registered in `config.yml`, `ConfigKeys` and all 12 language bundles.

### Added

- 新增配置项 `storage.wal-fsync-mode`（`always` / `interval` / `off`，默认 `always`）与 `storage.wal-fsync-interval-millis`（默认 `1000`，范围 `0..600000`），提供默认值、非法值回退与告警；已登记到 `config.yml`、`ConfigKeys`（需重启）、`docs/06-configuration.md`、`docs/07-storage-and-data.md` 及 12 个语言包。
- Added `storage.wal-fsync-mode` (`always` / `interval` / `off`, default `always`) and `storage.wal-fsync-interval-millis` (default `1000`, range `0..600000`) with defaults, invalid-value fallback and warnings, registered in `config.yml`, `ConfigKeys` (restart-required), `docs/06-configuration.md`, `docs/07-storage-and-data.md` and all 12 language bundles.
- 新增 5 个回归测试：WAL 统一 `\n` 与长打开通道复用、压缩后关闭通道并写入 fsynced 快照、`interval` 策略延迟重复 fsync、`off` 策略跳过 fsync 且关闭时释放通道、`ConfigLoader` 校验落盘模式与间隔。
- Added five regression tests covering Unix line endings and long-lived WAL channel reuse, channel closure and fsynced snapshot on compaction, deferred fsync under `interval`, skipped fsync and channel closure under `off`, and `ConfigLoader` validation of mode and interval.

### Changed

- `FileStorage.appendLine()` 改用存储线程独占的长打开 `FileChannel` 追加 UTF-8 字节，替代每次追加 open/close 的 `BufferedWriter`，行尾固定为 `\n`；`clearWal()` 与 `shutdown()` 先刷新并关闭通道，保证 Windows 下可删除 WAL。
- `FileStorage.appendLine()` now appends UTF-8 bytes through a long-lived `FileChannel` owned by the storage executor instead of opening and closing a `BufferedWriter` per append, with a fixed `\n` terminator; `clearWal()` and `shutdown()` flush and close the channel first so the WAL can be deleted on Windows.
- `writeAtomically()` 在 `ATOMIC_MOVE` 前对临时文件执行 `force(true)`，并尽力对父目录执行 fsync（`off` 模式跳过；目录 fsync 在不支持的平台上安全忽略）。
- `writeAtomically()` forces the temporary file before `ATOMIC_MOVE` and best-effort fsyncs the parent directory (skipped under `off`; unsupported platforms are ignored safely).
- 构建与描述符版本同步为 `1.4.2`。
- Build and descriptor versions are aligned to `1.4.2`.

### Fixed

- 修复掉电或内核崩溃时 WAL 尾部未落盘导致已确认举报写入丢失的问题：默认每次追加后执行 `FileChannel#force(true)`，压缩与关闭前确保刷新。
- Fixed potential loss of confirmed report writes on power loss or kernel panic when unforced WAL bytes remained only in the OS page cache: `FileChannel#force(true)` now runs after every append by default and before compaction or shutdown.
- 修复 WAL 行尾使用 `System.lineSeparator()` 导致 Windows 与 Linux 日志文件格式不一致的问题。
- Fixed OS-dependent WAL line terminators caused by `System.lineSeparator()` so `reports.log` always uses `\n`.

## [1.4.1] - 2027-01-01

修复代码审查确认的 6 项缺陷：Web 控制台按用户名失败登录窗口未在周期性清理中移除且用户名长度无上限，可能被大量随机用户名失败登录耗尽堆内存；30 分钟自动关闭与 15 分钟 SLA 超时告警在共同触发时刻并发执行，非原子写回可能将已自动关闭的举报回滚为 `OPEN`；批量关闭未复用单条关闭的备注校验与 `ReportPreCloseEvent` 事件；关注列表并发切换可能产生重复条目并突破上限；配置重载期间账号表先清空后填充存在瞬时空窗；Web 控制台端口绑定失败仍生成并展示临时管理员密码。新增 6 个回归测试，全部 555 个 JUnit 测试（88 个测试类）与 `./gradlew test build` 通过。构建与描述符版本同步为 `1.4.1`，`api-version` 保持 `'1.20'`，配置键、权限模型与既有对外行为契约不变。

Fixed six confirmed defects found during code review: expired per-username failed-login windows were never removed by the periodic sweeper and usernames had no length bound, allowing repeated failures with random usernames to grow heap usage without limit; the 30-minute auto-close and 15-minute SLA overdue alert tasks can fire at the same tick and their non-atomic writes could revert an already auto-closed report back to `OPEN`; bulk close bypassed both the close-note validation and the `ReportPreCloseEvent` hook used by single close; concurrent watchlist toggles could insert duplicate entries or exceed the configured cap; configuration reloads briefly exposed an empty account map while clearing and repopulating it; and a failed Web console port bind still generated and displayed a temporary administrator password. Six regression tests were added; all 555 JUnit tests (88 test classes) and `./gradlew test build` pass. Build and descriptor versions are aligned to `1.4.1`, `api-version` stays `'1.20'`, and configuration keys, permissions and external behaviour contracts are unchanged.

### Security

- `WebAuth.prune()` 现在同时按 `resetAt` 清理 `accountLoginWindows`；规范化用户名超过 64 字符时直接拒绝登录，仍计入按客户端 IP 的失败窗口但不写入按用户名窗口，避免超长字符串成为限流键。
- `WebAuth.syncAccounts()` 改为构造不可变账号快照后整体替换 `volatile` 引用，消除重载期间并发登录短暂看到空账号表的竞态；`ensureBootstrapAccount()` 与 `installBootstrapAccount()` 同步改为原子替换。
- `ReportService.close()` 与 `bulkClose()` 共用 `validateCloseNote()`，批量关闭的备注同样执行长度、控制字符、颜色码与屏蔽词校验；批量关闭为每个待关闭报告触发可取消的 `ReportPreCloseEvent`，被取消的条目计入 `skipped`，审计、事件与返回占位符均以实际关闭数量为准。

### Fixed

- `MaintenanceService` 引入 `maintenanceLock`，自动关闭、保留清理、手动清理与 SLA 告警的读-改-写循环串行执行，且每次更新前重新读取仓库中的最新报告，消除并发覆盖造成的状态回退与幽灵报告。
- `WatchlistService.toggle()`、`remove()` 与启动加载同步执行，消除重复关注与并发突破单管理员关注上限。
- `WebApiServer.start()` 仅在 `HttpServer.start()` 成功后才调用 `auth.ensureBootstrapAccount()`，绑定失败时返回 `null`，不再打印或写入无法使用的临时管理员凭据。

### Added

- `WebAuthLoginLimitTest` 新增 3 个回归测试，覆盖 `accountLoginWindows` 过期清理、超长用户名拒绝且不污染窗口、账号表原子替换下的并发登录；新增 `ReportServiceCloseNoteTest`（3 个测试）覆盖单条与批量关闭共用的备注校验规则。

### Changed

- 构建与 `paper-plugin.yml` / `plugin.yml` 版本同步为 `1.4.1`。

## [1.4.0] - 2026-12-31

修复 Web 控制台登录限流仅按 TCP 对端地址计数的安全缺陷：在反向代理后所有管理员共享代理 IP，任一来源连续失败达到 `login-limit-per-minute`（默认 10）就会使同一代理后的全部账号在一分钟内被返回 `429 rate_limited`，且缺少按用户名的失败计数导致多 IP 分布式撞库不受限制。现在新增 `web-api.trusted-proxy-ips`（默认空，仅接受 IP 字面量），只有 TCP 对端命中受信任代理列表时才解析 `X-Forwarded-For` 并取最右侧非受信任 IP；登录失败同时按解析后的客户端 IP 与规范化用户名两个维度计数，阈值分别为 `login-limit-per-minute` 与新增的 `login-user-limit-per-minute`（默认 10），成功登录清除对应窗口，配置重载即时生效。新增 16 个回归测试，全部 549 个 JUnit 测试（87 个测试类）与 `./gradlew test build` 通过。构建与描述符版本同步为 `1.4.0`，`api-version` 保持 `'1.20'`，原有权限模型与对外行为契约不变。

Fixed a login rate-limiting defect in the browser console: failed logins were counted solely by the TCP peer address. Behind a reverse proxy every administrator shared the proxy IP, so 10 consecutive failures from any source returned `429 rate_limited` for everyone behind that proxy for up to one minute, while the absence of per-username failure counts left multi-IP credential stuffing unrestricted. `web-api.trusted-proxy-ips` (empty by default, IP literals only) now gates forwarded-header parsing: `X-Forwarded-For` is consulted only when the TCP peer is trusted, and the rightmost untrusted IP is used. Failed logins are counted along two independent dimensions — the resolved client IP (`login-limit-per-minute`) and the normalized username (`login-user-limit-per-minute`, default 10) — with successful logins clearing both windows and configuration reloads taking effect immediately. Sixteen regression tests were added; all 549 JUnit tests (87 test classes) and `./gradlew test build` pass. Build and descriptor versions are aligned to `1.4.0`, `api-version` stays `'1.20'`, and the existing permission model and external behaviour contracts are unchanged.

### Security

- 新增 `ClientIpResolver`：仅当 TCP 对端位于 `web-api.trusted-proxy-ips` 时才读取 `X-Forwarded-For`，从右向左跳过受信任代理跳数并取首个非受信任 IP 字面量；所有候选均经严格字面量校验（不触发 DNS 解析），非法条目被忽略且不会成为限流键，未命中受信任代理时伪造头完全无效。
- `WebAuth.login()` 新增按规范化用户名（去空格、转小写）的独立失败窗口，与按客户端 IP 的窗口并行检查、分别计数；任一维度超限即拒绝并返回 `RATE_LIMITED`，登录成功后清除对应 IP 与用户名窗口。解析后的客户端 IP 同时用于可选的 Turnstile `remoteip` 参数。
- `WebApiConfig` 对两个登录失败阈值执行 1–10000 范围钳制并规范化受信任代理 IP 列表；`ConfigLoader` 记录非法代理 IP 告警；`WebAuth.syncConfig()` 与 `ReportDeskPlugin` 重载流程配合，使限流阈值在线修改即时生效而不丢弃活动会话。

### Added

- 新增配置项 `web-api.login-user-limit-per-minute`（默认 `10`）与 `web-api.trusted-proxy-ips`（默认空），已登记到 `ConfigKeys`、`config.yml` 及 `zh_CN` / `en_US` 标签与说明字典。
- 新增 `ClientIpResolverTest`（8 个测试）与 `WebAuthLoginLimitTest`（8 个测试），覆盖伪造代理头、多级受信任代理、IPv4 映射 IPv6 规范化、共享 IP 限流、多 IP 分布式撞库、窗口过期与成功重置、配置钳制与在线重载。

### Changed

- `README.md`、`docs/06-configuration.md`、`docs/08-web-console.md` 更新公网反向代理部署建议与双维度登录限流说明；构建与描述符版本同步为 `1.4.0`。

## [1.3.7] - 2026-12-31

修复 `FileStorage` 在 `reports.json` 解析失败或包含损坏条目时可能被后续 WAL 压缩静默覆盖并造成不可恢复数据丢失的缺陷。此前 `readReportSnapshot()` 遇到 `IOException | RuntimeException` 仅告警并返回空或部分 Map，随后 `compactInPlace()` 或 `saveReports()` 会把「该快照 + 尚未压缩的 WAL 增量」写回 `reports.json` 并删除 `reports.log`；写前备份受 `backup-interval-minutes`（默认 60 分钟）节流，若最近已备份则直接跳过，原始快照字节随之被覆盖。现在一旦检测到快照读取失败或条目损坏，存储线程立即将原始文件原样隔离为 `data/reports-corrupt-<时间戳>.json`（不受备份间隔节流），并暂停覆盖 `reports.json` 与删除 `reports.log`；期间 `saveReport()` / `deleteReport()` 仍可继续追加 WAL，管理员恢复或修复快照并重启后自动解除限制。新增 4 个回归测试，全部 533 个 JUnit 测试（85 个测试类）与 `./gradlew test build` 通过。构建与描述符版本同步为 `1.3.7`，`api-version` 保持 `'1.20'`，配置键、权限模型与对外行为契约不变。

Fixed a data-loss defect in `FileStorage` where a failed or partial read of `reports.json` could be silently overwritten by a later WAL compaction. Previously `readReportSnapshot()` caught `IOException | RuntimeException` with a single warning and returned an empty or partial map; `compactInPlace()` or `saveReports()` then wrote that snapshot plus the pending WAL tail back to `reports.json` and deleted `reports.log`. The pre-write backup was throttled by `backup-interval-minutes` (60 by default), so a recent backup caused it to be skipped and the original snapshot bytes were lost. The storage thread now quarantines the untouched original file as `data/reports-corrupt-<timestamp>.json` (independent of the backup interval) as soon as a read failure or corrupt entry is detected, and suspends overwriting `reports.json` and deleting `reports.log`; `saveReport()` / `deleteReport()` may still append to the WAL, and the restriction clears automatically after the snapshot is repaired or restored and the server restarts. Four regression tests were added; all 533 JUnit tests (85 test classes) and `./gradlew test build` pass. Build and descriptor versions are aligned to `1.3.7`, `api-version` stays `'1.20'`, and configuration keys, permissions and external behaviour contracts are unchanged.

### Fixed

- `readReportSnapshot()` 区分「文件不存在」与「文件存在但整体解析失败或含无效/损坏条目」；后者将原始快照隔离为 `data/reports-corrupt-<时间戳>.json` 并输出含隔离路径的告警，隔离不受 `backup-on-save` 与 `backup-interval-minutes` 节流限制。
- `compactInPlace()`、`saveReports()` 与 `writeReportSnapshot()` 在损坏保护生效时拒绝覆盖 `reports.json` 与清空 `reports.log`，同时保留 WAL 追加能力，避免已确认写入或历史记录被静默丢弃。
- 新增 4 个回归测试：整体损坏快照压缩保护、部分条目损坏压缩保护、`saveReports()` 覆盖拒绝、备份节流期间仍执行损坏隔离。

### Changed

- `docs/07-storage-and-data.md` 补充损坏快照隔离与暂停写入的可靠性说明；构建与描述符版本同步为 `1.3.7`。

## [1.3.6] - 2026-12-31

修复 Web 控制台初始化接口 `/api/bootstrap` 向任意已登录账号下发全部配置值（含 Webhook URL 与 IP 哈希盐）的安全缺陷，以及 `/api/config/set` 将密钥明文写入操作审计日志的问题。现在完整 `configKeys` 目录仅向具备 `config` 权限的会话下发，受限账号只接收 15 个非敏感 UI 值组成的 `publicConfig`；`ConfigKey` 新增 `secret` 标记，4 个敏感键在聊天、GUI 与 Web 展示路径统一以 `********` 掩码，`/api/config/set` 拒绝掩码占位值并在审计日志中记录 `<redacted>`。新增 9 个回归测试，全部 529 个 JUnit 测试（85 个测试类）与 `./gradlew test build` 通过。构建与描述符版本同步为 `1.3.6`，`api-version` 保持 `'1.20'`，配置键集合、权限模型与对外行为契约不变。

Fixed a security defect in which the browser console initialization endpoint `/api/bootstrap` returned every configuration value (including Webhook URLs and the IP hash salt) to any authenticated account, and `/api/config/set` wrote secret values in clear text to the activity log. The full `configKeys` catalog is now delivered only to sessions holding the `config` permission; restricted accounts receive a `publicConfig` map of 15 non-sensitive UI values. `ConfigKey` gained a `secret` flag, so the four sensitive keys are masked as `********` across chat, GUI and Web display paths, while `/api/config/set` rejects the masked placeholder and records `<redacted>` in the audit trail. Nine regression tests were added; all 529 JUnit tests (85 test classes) and `./gradlew test build` pass. Build and descriptor versions are aligned to `1.3.6`, `api-version` stays `'1.20'`, and the configuration key set, permission model and external behaviour contracts are unchanged.

### Changed

- Web 控制台对敏感配置项使用密码输入框与掩码基线：未修改时不提交，输入新值或清空时才写入；无 `config` 权限的会话通过 `publicConfig` 获取仪表盘所需的非敏感值。
- `docs/08-web-console.md` 更新 `/api/bootstrap`、`/api/config*` 的权限与掩码说明，以及 8.6 节敏感配置安全机制条目；构建与描述符版本同步为 `1.3.6`。

### Fixed

- 新增 `ConfigSecretTest`（5 个测试）并扩展 `WebApiAuthorizationTest`（4 个测试），覆盖敏感键标记、掩码展示、掩码值拒写、bootstrap 权限裁剪、公开配置白名单与审计日志脱敏。

### Security

- `ConfigKey` 新增 `secret` 属性与 `MASK` 常量；`display()` 对非空密钥统一返回 `********`，`parse()` 拒绝掩码占位值，因此聊天 `/reports config get`、管理 GUI 与 `ConfigEditService` 日志均不再回显明文。
- `notifications.webhook.url`、`notifications.webhook.secondary-url`、`security.ip-hash-salt`、`network.shared-directory` 注册为 `secret`；`WebApiServer.bootstrap()` 仅在 `session.has("config")` 时下发 `configKeys`，敏感键的 `value` 与 `defaultValue` 均经 `display()` 掩码。
- `/api/config/set` 对敏感键拒绝掩码占位值（返回 `400 masked_value`），成功编辑的 `WEB_CONFIG_SET` 审计详情改为 `<redacted>`，密钥不再落入审计日志。

## [1.3.5] - 2026-12-31

修复裸 `/report` 在 `gui.enabled=false` 时的降级缺口。此前无参数路径始终调用 `plugin.gui().beginReport(player)`，虽然 `GuiService.beginReport` 内部守卫会阻止面板打开并提示"GUI 已禁用"，但玩家此后没有任何继续举报的途径；而带目标名的 `/report <player>` 分支在 GUI 禁用时直接以默认分类提交，两条路径行为不对称。现在命令层显式判断 `gui.enabled`：禁用时改走聊天输入流程（提示输入要举报的玩家名，`cancel` 取消），玩家名经现有校验后复用带名分支相同的默认分类直接提交路径。修正同时使命令层不再隐式依赖 GUI 服务的内部守卫。`api-version` 保持 `'1.20'`，配置键、权限模型与对外行为契约不变，全部 520 个 JUnit 测试（84 个测试类）与 `./gradlew test build` 通过。构建与描述符版本同步为 `1.3.5`。

Fixed the downgrade gap of the bare `/report` command when `gui.enabled=false`. The no-argument path previously always called `plugin.gui().beginReport(player)`; the guard inside `GuiService.beginReport` did prevent the panel from opening and showed a "GUI disabled" notice, but the player was left with no way to continue filing a report, while the named-target branch (`/report <player>`) submits directly with the default category when the GUI is off — the two paths behaved asymmetrically. The command now checks `gui.enabled` explicitly: when disabled it falls back to the chat-input flow (prompting for the target name, `cancel` aborts) and, after the existing name validation, submits through the same default-category direct path the named branch uses. The command layer no longer relies implicitly on the GUI service's internal guard. `api-version` stays `'1.20'`, configuration keys, permissions and external behaviour contracts are unchanged; all 520 JUnit tests (84 test classes) and `./gradlew test build` pass. Build and descriptor versions are aligned to `1.3.5`.

### Fixed

- **GUI 禁用时裸 `/report` 不再是死胡同**
  - `ReportCommand` 无参数分支在 `gui.enabled=false` 时改走聊天输入流程：发送 `report.search-prompt` 提示输入目标玩家名（支持 `cancel` 取消），输入经 `validatePlayerName` 校验后按默认分类直接提交，与带目标名分支的降级行为完全一致。
  - GUI 启用路径行为不变（仍由 `GuiService.beginReport` 打开玩家选择面板）。

## [1.3.4] - 2026-12-31

修复统一操作日志分页的一个缺陷：`AuditStorage.readPageInfo` 此前按时间顺序读取各日志文件并在累计达到内部读取上限（10,000 行）时中途截断，导致被截断文件中较新的条目被丢弃、其较旧的条目反而保留，分页结果在时间线中出现缺失，与"最新条目优先"的文档语义相反。现在每个文件从末尾（最新）向开头（最旧）反向收集匹配行，截断时保留的恰为全部日志中最新的条目，且天然形成全局最新优先顺序。新增 1 个回归测试（构造超过读取上限的日志文件并断言第 1 页与末页边界），全部 520 个 JUnit 测试（84 个测试类）与 `./gradlew test build` 通过。构建与描述符版本同步为 `1.3.4`，`api-version` 保持 `'1.20'`，配置键、权限模型、命令与对外行为契约不变；审计日志检索（`search`）本就从最新端反向扫描，不受此缺陷影响。

Fixed a defect in the unified activity-log paging: `AuditStorage.readPageInfo` previously read each log file chronologically and truncated mid-file once the internal read cap (10,000 lines) was reached, dropping the newer entries of the cut file while keeping its older ones and leaving a hole in the paged timeline — the opposite of the documented "newest entries first" behaviour. Each file is now scanned backwards from its newest line, so the retained window is exactly the newest entries across all logs and the result is globally newest-first. One regression test was added (a log file exceeding the read cap with first-page and last-page boundary assertions); all 520 JUnit tests (84 test classes) and `./gradlew test build` pass. Build and descriptor versions are aligned to `1.3.4`, `api-version` stays `'1.20'`, and configuration keys, permissions, commands and external behaviour contracts are unchanged; the audit search path (`search`) already scanned newest-first and was unaffected.

### Fixed

- **审计日志分页在读取上限截断时保留最新条目**
  - `AuditStorage.readPageInfo`（影响 `/reports audit`、`/reports log`、`/reports activity` 与 Web 控制台 `/api/audit` 的分页读取）改为按文件从最后一行向前收集匹配条目，内部 10,000 行读取上限截断时保留的是最新的条目而非被截断文件中较旧的条目，消除分页时间线中的条目缺失。
  - `AuditStorage.search` 的反向扫描逻辑未改动，检索结果顺序与此前一致。
  - 新增回归测试 `readPageKeepsNewestEntriesWhenReadCapCutsAFile`：写入 10,020 行日志后断言第 1 页以最新条目开头、末页最后一行为保留窗口的最旧边界。

## [1.3.3] - 2026-12-26

继续收敛主线程分页、玩家目录与导出路径的 CPU 与内存开销：`ReportRepository.page` 改为有界 top-k 选择，将分页从 O(N log N) 全排序降为 O(N log K) 且仅保留请求页所需的引用；玩家目录聚合抽离为按仓库修订号失效的 `PlayerDirectoryCache`，在线状态按在线名单轻量合并，单玩家详情查找降为 O(1)；两处全量 CSV 导出改用无序 `snapshot()`，避免多余的排序与复制。新增 4 个回归测试，全部 519 个 JUnit 测试（84 个测试类）与 `./gradlew test build` 通过。构建与描述符版本同步为 `1.3.3`，`api-version` 保持 `'1.20'`，配置键、权限模型、命令与对外行为契约不变。

Further main-thread CPU and memory reductions on paging, the player directory and CSV exports: `ReportRepository.page` now uses a bounded top-k selection, lowering paging from O(N log N) full sorting to O(N log K) while retaining only the references needed for the requested page; player directory aggregation is factored into a revision-keyed `PlayerDirectoryCache` with cheap per-read online merging and O(1) single-player lookups; two full CSV exports now read the unsorted `snapshot()` instead of the sorted `all()`. Four regression tests were added; all 519 JUnit tests (84 test classes) and `./gradlew test build` pass. Build and descriptor versions are aligned to `1.3.3`, `api-version` stays `'1.20'`, and configuration keys, permissions, commands and external behaviour contracts are unchanged.

### Changed

- **有界分页选择**
  - `ReportRepository.page` 由 `Page.of(filter(filter), ...)` 改为单遍遍历 + 有界最大堆的 top-k 选择，保留至请求页末尾的元素并按原比较器与遍历序号稳定排序；`totalItems`、页码钳制与各排序模式的输出与旧实现严格等价，成员过滤同样复用 `byReporter` 二级索引。
  - 通过 `sourceFor(ReportFilter)` 统一 `filter` 与 `page` 的数据源选择逻辑。
- **玩家目录按修订号缓存**
  - `PlayerSummary` 抽出纯数据的 `aggregate(reports)`、`mergeOnline`、`filterQuery` 与公共排序器 `ORDER`，并新增 `withOnline`；原有 `build` 重载委托至这些方法，聚合口径、名称大小写合并与展示名规则保持不变。
  - 新增纯 Java 类 `com.reportdesk.core.PlayerDirectoryCache`：按 `ReportRepository.revision()` 缓存举报聚合快照，在线标志每次按当前在线名单 O(在线人数) 合并，单玩家查询直接命中归一化名称映射。
  - `AdminGuiService` 的玩家目录页与单玩家详情接入该缓存，不再每次渲染都全表聚合与排序。
- **CSV 导出与版本对齐**
  - `ReportsCommand` 与 `AdminGuiService` 的全量导出由 `repository().all()` 改为 `repository().snapshot()`，与 Web `/api/export` 保持一致，省去主线程复制与全排序。
  - `build.gradle.kts`、`plugin.yml` 与 `paper-plugin.yml` 的 `version` 统一为 `1.3.3`；`api-version` 继续为 `'1.20'`。

### Fixed

- 修复大举报量下 GUI 翻页与玩家目录每次操作都要 O(N log N) 全排序或 O(N) 全量聚合的问题，以及单玩家详情查看触发全目录构建的问题。

### Security

- 玩家目录缓存仅暴露不可变快照与不可变列表；权限校验、输入校验、限流与异步持久化/审计路径未做任何放宽。

## [1.3.2] - 2026-12-26

对举报提交判分、玩家历史查询与主线程统计渲染的热路径继续做性能与缓存加固：内存仓库新增按举报人及已结案维度的二级索引，使智能判分因子、玩家历史分页与过滤不再扫描全量举报；统计、逾期计数与趋势聚合改为按仓库修订号与精确时间边界（SLA 截止时刻、UTC 日界）失效的共享快照，取代此前 60 秒时间窗缓存，同时收敛管理 GUI 中重复的统计与逾期遍历。新增 6 个回归测试，全部 515 个 JUnit 测试（82 个测试类）与 `./gradlew test build` 通过。构建与描述符版本同步为 `1.3.2`，`api-version` 保持 `'1.20'`，配置键、权限模型、命令与对外行为契约不变。

Continued performance and cache hardening on the report submission scoring, player history and main-thread statistics hot paths: the in-memory repository gains secondary indexes by reporter and resolved status, so smart-priority factors and player history queries no longer scan every report; statistics, overdue counts and daily trends now use a shared snapshot invalidated by repository revision and exact time boundaries (SLA deadlines and UTC day boundaries) instead of a 60-second wall-clock TTL, and duplicate statistics/overdue traversals in the admin GUIs are consolidated. Six regression tests were added; all 515 JUnit tests (82 test classes) and `./gradlew test build` pass. Build and descriptor versions are aligned to `1.3.2`, `api-version` stays `'1.20'`, and configuration keys, permissions, commands and external behaviour contracts are unchanged.

### Changed

- **内存仓库二级索引**
  - `ReportRepository` 新增 `byReporter`（按举报人 UUID 分组的举报 ID 集合）、`resolvedByReporter` 与 `resolvedByTarget`（按归一化目标名统计已结案数），并提供 `countByReporter`、`countResolvedByReporter`、`countResolvedForTarget` 常数级查询。
  - `byReporter(UUID)` 与 `filter(ReportFilter)` 在过滤器携带 `reporter` 时只遍历该举报人的索引条目，不再扫描全量仓库；`byReporter` 结果按创建时间与 ID 倒序稳定排序。
  - 索引在 `seed`、`put`、`remove` 中同步维护，计数归零时移除空键；`put` 覆盖同一 ID 且举报人变化时会防御性迁移索引，避免索引漂移。
- **提交判分因子读取**
  - `ReportService.scoreFactors` 由对仓库快照的单次全表遍历改为四次二级索引查询；被评分举报在调用时尚未入库，因此举报人总数仍精确排除其自身，评分口径不变。
- **主线程统计、逾期与趋势缓存**
  - `ReportStats` 新增 `computeWithOverdue(reports, now)`，在既有 `compute` 的同一遍遍历中同时产出统计、逾期数与最近的未来 SLA 截止时刻；`compute` 委托至该方法，保证两份口径完全一致。
  - 新增纯 Java 类 `com.reportdesk.core.ReportAggregateCache`：统计快照按仓库修订号与 `nextDueAt` 失效，趋势快照按修订号、窗口天数与 UTC 日序失效；`ReportViewService` 以该缓存取代原先的 60 秒 TTL 缓存，并新增 `overdue()` 入口与 `cachedStats()` 共享同一次计算。
  - `GuiService` 的队列/筛选菜单与 `AdminGuiService` 的主页、统计页和杂项页改为复用 `cachedStats()` / `overdue()`，移除重复的 `ReportStats.computeCounts`、快照复制与逐页 `overdueCount` 遍历。
- **构建与描述符版本对齐**
  - `build.gradle.kts`、`plugin.yml` 与 `paper-plugin.yml` 的 `version` 统一为 `1.3.2`；`api-version` 继续为 `'1.20'`。

### Fixed

- 修复玩家历史分页、智能判分与管理 GUI 渲染中每次操作都要 O(N) 扫描全量举报的问题。
- 修复统计与趋势的 60 秒时间窗缓存会在仓库变更后短暂返回陈旧结果的问题；逾期计数与 SLA 截止时间跨越同步精确刷新。

### Security

- 统计与趋势缓存仅暴露不可变记录及其不可变内部 Map；权限校验、输入校验、限流与异步持久化/审计路径未做任何放宽。

## [1.3.1] - 2026-12-26

对 Web 控制台与内存仓库的热路径进行性能与稳定性加固：将状态统计、玩家目录与关注目标汇总合并为一次遍历生成的不可变快照，按仓库变更版本与最近 SLA 截止时间精确失效，消除了每次 Web 分页请求在主线程执行 O(N) 全表重统计以及关注列表对每个目标重复扫描的问题；同时收紧二级索引空键与原生表单冷却状态的生命周期。新增 7 个回归测试，全部 509 个 JUnit 测试（80 个测试类）与 `./gradlew test build` 通过。构建与描述符版本同步为 `1.3.1`，`api-version` 保持 `'1.20'`，配置键、权限模型与对外行为契约不变。

Hardened the hot paths of the web console and in-memory repository: status statistics, player directory rows and per-target summaries are now produced in a single pass into an immutable snapshot invalidated by repository revision and the nearest SLA deadline, removing the O(N) main-thread rescan on every web page request and the repeated per-target scans of the watchlist. Secondary index empty keys and native-form cooldown state are now bounded over time. Seven regression tests were added; all 509 JUnit tests (80 test classes) and `./gradlew test build` pass. Build and descriptor versions are aligned to `1.3.1`, `api-version` stays `'1.20'`, and configuration keys, permissions and external behaviour contracts are unchanged.

### Changed

- **Web 聚合快照与主线程减负**
  - 新增纯 Java 类 `com.reportdesk.web.WebAggregates`：一次遍历 `repository.snapshot()` 同时生成状态统计、玩家目录基础行与小写归一的目标汇总，返回不可变快照并按 `ReportRepository.revision()` 与 `nextDueAt`（缓存时点之后最近的 SLA 截止时刻）双重失效；仓库无变化时复用同一份结果，跨越 SLA 截止点时自动重算，避免超时计数陈旧。
  - `WebApiServer` 的 `/api/reports`、`/api/players`、`/api/bootstrap` 与 `/api/watchlist` 共用该快照。玩家目录的在线标记拆为「HTTP worker 线程读取聚合行 + 主线程只遍历在线玩家名集合」两步，主线程开销由 O(举报总数) 降为 O(在线人数)，保持既有 JSON 字段与口径完全一致。
  - `/api/watchlist` 由「每个关注目标各扫描并排序一次全量举报」改为按目标汇总表 O(1) 查得总数、未结数与最近提交时间，整体复杂度由 O(W×N) 降为 O(N+W)。
- **内存仓库变更版本与索引生命周期**
  - `ReportRepository` 新增单调递增的 `revision()`，在 `seed` 新增、`put` 与 `remove` 时递增，为聚合缓存提供严格一致的版本键；`indexOpenRemove` 与 `indexTotalRemove` 在计数归零时移除空键，避免曾被举报的玩家名长期占用二级索引内存。
  - `ReportDeskPlugin` 的既有异步维护任务按 `native-forms.enabled` 单次开关判断调用 `NativeFormGuards.pruneCooldowns`，以已配置的 `native-forms.callback-lifetime-minutes` 为空闲上限，清理异常断连残留的冷却条目；关闭时零额外开销，未新增任何监听器或后台任务。
- **构建与描述符版本对齐**
  - `build.gradle.kts`、`src/main/resources/plugin.yml` 与 `src/main/resources/paper-plugin.yml` 的 `version` 统一为 `1.3.1`；`api-version` 继续为 `'1.20'`。

### Fixed

- 修复 Web 控制台每次举报分页都重复执行状态统计与玩家目录全表遍历，且将玩家目录全表重统计放在主线程执行的问题（违反「主线程不做大范围重统计」的既有性能约束）。
- 修复关注列表接口随关注目标数量线性放大全表扫描与排序的耗时问题；修复举报删除后二级索引仍为目标名保留空计数键、原生表单冷却表缺乏定期回收的问题。

### Security

- 聚合快照中的统计、玩家行与目标汇总均为不可变对象，在线标记只在副本上写入，避免 HTTP worker 并发请求污染共享缓存；权限校验、Bearer token 与限流逻辑未做任何放宽。

新增可选的 Minecraft Java **1.21.6+ 客户端原生自定义表单（官方 Dialog / Custom Form）** 支持：在支持条件满足时使用客户端原生的文本输入、多行输入、下拉单选与多列按钮界面完成举报提交、我的举报分页/详情/回复以及管理员队列/详情/认领/释放/重开/结案表单，取代对应流程的箱子 GUI。本层属于默认关闭的增强功能（`native-forms.enabled: false`），关闭时所有公开入口第一行一次布尔判断直接返回，不新增任何事件监听器。支持矩阵经服务端 API 与字节码核实为「客户端 Minecraft Java 1.21.6+（协议 >= 771）+ 服务端提供 `io.papermc.paper.dialog` API 的 Paper 系核心（Paper 1.21.7+）」——Paper 1.21.6 服务端核心尚无 Dialog API，与其他不支持环境一样自动回退原箱子 GUI 或文本流程。为保证 Spigot 1.20.1 编译基线与重定位 Adventure 的兼容性，对话框桥采用纯反射（`Class.forName` + JDK `Proxy`）调用服务端原生类。构建与描述符版本统一升级为 `1.3.0`，`api-version` 保持 `'1.20'` 不变；全部 502 个 JUnit 测试（78 个测试类）与 `./gradlew test build` 通过。

Added opt-in native custom dialog (form) support for Minecraft Java Edition 1.21.6+ clients using the official Dialog system (text/multiline inputs, single-option dropdowns, multi-column action buttons) for report submission, paginated own-history viewing/replies, and admin queue/detail/claim/release/reopen/close workflows instead of inventory chest GUIs. This enhancement layer is disabled by default (`native-forms.enabled: false`) and short-circuits on a single boolean check at every entry point without registering any extra listeners. The verified support matrix requires a Java 1.21.6+ client (protocol >= 771) and a Paper-family server exposing the `io.papermc.paper.dialog` API (Paper 1.21.7+); Paper 1.21.6 server builds do not ship that API and, like all unsupported environments, automatically fall back to the standard chest GUI or text flows. A pure-reflection bridge (using `Class.forName` and JDK dynamic proxies, with server-side MiniMessage deserialization) keeps Spigot 1.20.1 compilation and relocated Adventure compatibility intact. Versions in `build.gradle.kts`, `plugin.yml` and `paper-plugin.yml` are aligned to `1.3.0` while `api-version` remains `'1.20'`. All 502 JUnit tests (across 78 test classes) and `./gradlew test build` pass.

### Added

- **`native-forms` 配置分区（默认关闭，13 个标量键，全部支持在线编辑与热重载）**
  - `config.yml` 新增带中文注释的 `native-forms:` 块：`enabled`（默认 `false`）、`callback-lifetime-minutes`（15，1~120）、`callback-max-uses`（8，1~64）、`submit-cooldown-millis`（1500，200~10000）、`min-client-protocol`（771，1~5000）、`text-input-width`（320，100~1024）、`input-max-chars`（256，16~1024）、`multiline-detail`（`true`）、`detail-max-lines`（4，1~32）、`detail-height`（72，32~512）、`body-max-chars`（600，100~2000）、`menu-columns`（2，1~6）、`list-page-size`（8，1~24）。
  - `PluginConfig` 新增第 23 个组件 `NativeForms nativeForms`（紧凑构造器做空值兜底与范围二次钳制，`defaults()` 提供安全默认值）；`ConfigLoader.readNativeForms` 逐项读取并对越界值告警钳制；13 个键全部注册进 `ConfigKeys`（均 `restartRequired=false`）。
  - `ReportDeskPlugin.ensureConfigDefaults` 自动为已有 `config.yml` 补齐缺失的 `native-forms` 键而不覆盖已有配置；热重载与 `/reports config set` 后下次打开表单即生效。
- **纯 Java 核心包 `com.reportdesk.nativeform`（无 Bukkit / Paper / Adventure 编译依赖，可单测）**
  - `NativeFormSpec`：不可变纯数据模型（`ScreenKind`、`InputKind`、`OptionSpec`、`InputSpec`、`ButtonSpec`、`DialogSpec`），紧凑构造器校验键名/宽度/下拉非空并防御性复制集合。
  - `NativeFormSupport`：客户端协议号兼容判定（`771` 默认基线，未知协议 `-1` 在服务端 API 存在时允许）、`escapeMm` MiniMessage 转义（转义 `\` 与 `<`）、`truncate` 与 `cleanLabel` 单行控制字符清洗。
  - `NativeFormGuards`：有界 LRU 一次性表单令牌表（上限 8192 条，防 `uses > 1` 下双击重复提交）与基于 `ConcurrentHashMap.compute` 的原子每玩家提交冷却，提供 `forget` 与 `pruneCooldowns` 清理。
- **纯反射对话框桥 `com.reportdesk.service.NativeDialogBridge`**
  - 类签名零 Paper / `net.kyori` 类型引用；启动时在服务端 classloader 上反射解析 `Dialog.create`、`DialogBase.create`、`DialogBody.plainMessage`、`ActionButton.create`、`DialogType.notice/multiAction`、`DialogInput.text/singleOption`、`TextDialogInput$MultilineOptions.create`、`SingleOptionDialogInput$OptionEntry.create`、`DialogAction.customClick`、`ClickCallback.Options` 构造器链、`MiniMessage.deserialize` 与 `Audience.showDialog`；任一缺失则 `available=false` 不阻断插件启动。
  - 按钮动作通过 `Proxy.newProxyInstance` 实现服务端 `DialogActionCallback`，在闭包内直接绑定服务端业务 handler 并按输入控件类型读取 `DialogResponseView` 快照；`single_option` 兼容字符串 ID 与索引数字两种返回。
  - 客户端协议号优先经 ViaVersion API（`getPlayerVersion`）获取，回退到 Paper `getProtocolVersion()`；未识别时不阻断桥调用而交由客户端握手能力兜底。
- **原生表单业务服务 `com.reportdesk.service.NativeFormService`**
  - 玩家举报自定义表单：`target` 文本输入、`category` 服务端启用分类下拉、`detail` 多行/单行文本输入；提交复用 `ReportService.submit(..., "native-form")`（保留原有限流、校验与异步落盘/审计），失败将原因发至聊天栏并带原输入重新打开表单（新令牌），成功后显示含「查看我的举报」入口的结果框。
  - 我的举报分页列表、详情与回复：强制 `withReporter(playerUuid)` 并在点击时复核 `reporterId` 归属，按 `hasPrevious`/`hasNext` 提供翻页按钮，详情自动 `markReporterRead`，在回复开关允许时提供原生回复表单并复用 `ReportService.addReply`。
  - 管理工作台：未结/全部队列分页、实时重读最新举报详情（含状态/结论/优先级/认领人/所在子服/详情摘要），按状态与权限显示认领、释放认领、结案、重新打开、回复、聊天栏完整详情与返回队列按钮；结案表单使用固定 `Verdict` 白名单下拉与备注多行输入，复用 `ReportService.claim/release/close/reopen` 并发送对应结果消息。
  - 所有回调业务统一通过 `taskScheduler.forPlayer` 调度回玩家区域/主线程后重新查询在线 `Player`、复核权限与举报归属再执行业务；所有动态文本拼入 MiniMessage 模板前经 `escapeMm` 转义。
- **命令、生命周期与多语言接线**
  - 玩家侧：`/report`（无参）与 `/report <玩家>` 在基岩表单判断之后优先尝试原生表单（不支持自动回退箱子 GUI）；`/report status`/`list` 支持原生历史列表；新增显式子命令 `/report native [玩家|list] [页]`（别名 `form`、`dialog`），开关关闭或不兼容时发送明确提示而非静默打开箱子 GUI；补全与 `/report help` 同步更新。
  - 管理侧：`/reports native [queue [页]|list|view <id>|help]`（别名 `dialog`）显式管理工作台；`/reports menu` 与 `/reports view <id>` 在开关开启且客户端支持时优先原生界面；Tab 补全覆盖子命令与举报编号。
  - `ReportDeskPlugin` 装配 `nativeFormBridge` / `nativeForm` 并输出单行启动状态日志，提供 `nativeForm()` 访问器；复用已有 `PlayerSessionListener.onQuit` 清理冷却状态，未注册任何新监听器。
  - `MessageKeys` 新增 43 个 `NATIVE_FORM_*` 常量；12 个内置语言包全部新增本地化的顶层 `nativeform:` 消息块（43 键）；`zh_CN` 与 `en_US` 额外补齐 `gui.admin` 下 `section` / `section-desc` / `config-label` / `config-desc` 的全部 `native-forms` 配置标签与描述。
- **文档与测试**
  - 新增 `docs/14-native-forms.md`（支持矩阵与回退规则、纯反射原因、玩家与管理流程、命令表、13 项配置全表、安全模型与故障排查）；同步更新 `README.md`、`docs/README.md`、`docs/05-commands-permissions.md`、`docs/06-configuration.md`（新增 6.15 节，在线编辑顺延为 6.16 并标明 211 个在线键）、`docs/11-enhancements.md`（新增 11.12 节）。
  - 新增 `NativeFormsConfigTest`（5 个方法）与 `NativeFormCoreTest`（8 个方法），覆盖默认关闭、配置钳制与告警、`ConfigKeys` 注册与 getter 映射、协议判定与 MiniMessage 转义、Spec 校验与不可变性、一次性令牌/LRU 与冷却边界、无 Paper API 环境下桥安全降级；`ConfigKeysTest` 预期分区列表加入 `native-forms`，`NetworkConfigTest` 分区断言改为包含式校验。

### Changed

- **插件版本号升级为 `1.3.0`**
  - `build.gradle.kts`、`src/main/resources/plugin.yml` 与 `src/main/resources/paper-plugin.yml` 的 `version` 同步为 `1.3.0`；`paper-plugin.yml` 与 `plugin.yml` 的 `api-version` 均保持 `'1.20'` 不变。

### Security

- **原生表单回调防伪造、防重放与输入防注入**
  - 按钮业务动作只由服务端闭包绑定，不解析客户端传来的动作名或命令字符串；分类与结论下拉值在服务端做白名单/枚举映射，绝不直接信任客户端返回值。
  - 每次表单渲染生成独立 UUID 一次性令牌（消费一次后拒绝重放），叠加按玩家 UUID 的提交冷却（默认 1500ms）与 `ReportService` 既有举报限流；状态变更回调均二次检查权限与举报归属，全部经异步持久化与审计路径执行。
  - 玩家输入的详情、昵称与备注等动态文本在生成 MiniMessage 前统一转义 `\` 与 `<`，阻断通过表单字段或详情伪造 `<click>`、`<open_url>` 标签注入。

---



新增可选的群组服（跨服）支持：在 Velocity / BungeeCord 代理下，多个子服可通过共享目录中的追加式同步日志与原生 BungeeCord 插件消息加速，共享举报副本、跨服在线名单、玩家通知、跨服传送与联动处罚路由，全程不引入数据库，代理端也无需安装额外插件。群组服总开关 `network.enabled` 默认 `false`，关闭时不读写同步文件、不注册插件消息通道、不调度同步任务；开启时强制要求 16~256 位共享密钥并对全部信封与实时消息做 HMAC-SHA256 验签。同时将 `plugin.yml` 与 `paper-plugin.yml` 中此前停留在 `1.0.0` 的描述符版本与构建版本统一对齐为 `1.2.0`，修复更新检测把自身识别为旧版的问题。全量 489 个 JUnit 测试与 `./gradlew test build` 通过。

Added opt-in cross-server (server network) support for Velocity / BungeeCord backends. Each node keeps its local WAL + JSON storage and exchanges append-only per-node journals in a shared directory, accelerated by native BungeeCord `Forward` / `Connect` plugin messages without requiring a proxy-side plugin or a database. Cross-server capabilities include synchronized report replicas with last-write-wins and delete tombstones, remote online presence and cross-server target validation, player notices with cluster-wide acknowledgements, cross-server staff teleportation and safe punishment routing. Network mode stays disabled by default (`network.enabled: false`), fail-closed unless a 16-256 character shared secret is configured, and HMAC-SHA256 authenticated on every journal envelope and live plugin message. This release also aligns the plugin descriptor versions in `plugin.yml` and `paper-plugin.yml` (previously `1.0.0`) with `build.gradle.kts` at `1.2.0`, fixing false update-available warnings. All 489 JUnit tests pass via `./gradlew test build`.

### Added

- **群组服同步配置与安全默认值**
  - `config.yml` 新增 `network:` 分区（24 个配置项），默认 `enabled: false`、`punish-routing: 'local'`；`ReportDeskPlugin.ensureConfigDefaults` 会为旧配置自动补齐缺失的 `network` 键而不覆盖已有值。
  - `ConfigLoader` 新增 `readNetwork` 校验：`node-id`（`^[A-Za-z0-9_-]{1,32}$`）、`proxy-server-name`（`^[A-Za-z0-9_.-]{1,64}$`）、`shared-directory`（非空且禁止 `..`）、`punish-routing` 白名单、`maintenance-node` 及全部数值范围校验与钳制；启用网络但 `secret` 不在 16~256 字符时打印警告并强制 `enabled=false`（fail-closed）。
  - 23 个非敏感标量键注册进 `ConfigKeys` 并支持在线编辑与热重载（`NetworkService.reconfigure`）；`network.secret` 刻意不注册到 `ConfigKeys`、GUI 编辑器与聊天回显中，防止密钥泄露。
- **纯 Java 同步核心包 `com.reportdesk.network`（无 Bukkit 依赖）**
  - `NetworkProtocol` / `NetworkEnvelope` / `NetworkCodec`：协议常量、键名清洗与 UUID 解析；基于 JDK `HmacSHA256` 与常量时间比较的签名验签；对象键排序的规范化 JSON 保证签名不受键序影响；紧凑构造器对 `payload` 深拷贝并做空值归一。
  - `NetworkJournal`：在 `<shared>/nodes/<nodeId>.log` 上按节点各自追加写各自文件（不共享 `reports.log` WAL，避免多 JVM 清空覆盖丢数据）；单守护线程执行器串行处理全部磁盘 IO；32KB 固定缓冲流式读取，只推进到最后一个换行符，超长行丢弃保护，文件缩小（对端压缩原子替换）自动从 0 重读并靠单调 `seq` 去重；`compactSync` 以临时文件加原子移动压缩本节点日志，保留每报告最新 `UPSERT`、未过期删除墓碑、最新一条 `HEARTBEAT` 与未过期任务，绝不重置 `seq`；本节点日志也会回读以消费自身写入的 `NOTICE` / `ACK`。
  - `NetworkMerger`：`updatedAt` 最后写入者胜出（相等时按来源 `nodeId` 字典序决胜），删除墓碑防 ID 复用与旧数据复活；心跳在线名单按本地接收时间与 `node-offline-seconds` 判定活跃；`NOTICE` 入队与 `ACK` 确认、有界 `BoundedIds` 去重缓存防止压缩残留或乱序 ACK/NOTICE 造成重复投递；`PUNISH` 与 `TP_REQUEST` 按 `targetNode` 过滤并校验 TTL 与时钟窗口，忽略自身非 `NOTICE`/`ACK` 回声。
  - `NetworkIdGenerator`：20 位节点哈希前缀 + 32 位本地序列生成小于 `2^52` 的正 ID，启动扫描同前缀已有最大值并避开仓库已占用 ID；关闭网络模式恢复默认顺序 ID。
  - `PunishmentReceipts`：本机数据目录下的 `network-punish-receipts.log` 持久化回执台账，采用原子移动写盘，按 `punish-retention-seconds` 过期，防止节点在执行处罚后于保留窗口内重启而重复执行命令。
- **网络编排服务与 Bukkit 集成**
  - 新增 `NetworkService` 与 `NetworkMessagingBridge`（`com.reportdesk.service`）：出站使用原生 `BungeeCord` 通道 `Forward` 到内通道 `reportdesk:net` 发送 `PING`（立即唤醒对端轮询）与 `HEARTBEAT`（实时在线心跳），跨服切服使用标准 `Connect`；代理端无需安装插件，无在线玩家中转消息时共享日志轮询仍独立保证最终一致。
  - 生命周期接入：`loadData()` 返回 `CompletableFuture<Void>` 并在初始数据加载完成后于主线程启动网络层；`reloadAll()` 与在线配置热应用后重配网络运行时；`onDisable` 在存储关闭前调用 `networkService.shutdown()` 排空同步写队列。
  - 本地持久化钩子 `plugin.persistReport` / `persistDelete` 替代 `ReportService`、`MaintenanceService`、`WebApiServer` 中直接落盘调用，本地保存完成后异步追加 `UPSERT`/`DELETE` 并向对端发 `SYNC_PING`；远端合并直接调 `FileStorage.saveReport`/`deleteReport` 避免回环重发，新同步到的开放举报按 `staff-notifications` 在本服提醒在线管理员且不重复触发 Webhook。
  - 跨服在线判定（`cross-server-online-check`）：远端在线玩家可令 `limits.require-target-online` / `allow-offline-target` 视为在线通过，并自动补全目标 UUID 与 `targetServer`。
  - 跨服玩家通知（`player-notices`）：目标不在本服时投递通知经共享队列到玩家当前所在子服发送（Folia 实体调度安全），成功后回传 `ACK` 全群移除；暂存期间在任意子服上线均可收到，关闭时回退本服 `offlineNotices()`。
  - 证据同步（`sync-evidence`）：带证据举报异步以临时文件加原子移动写入 `<shared>/evidence/evidence-<id>.json` 并在其他子服合并时拉取到本地证据目录。
  - 跨服传送（`cross-server-teleport`）：`/reports tp` 在目标于远端在线时写入持久化 `TP_REQUEST` 并通过 `Connect` 切换管理员到 `proxy-server-name` 对应子服；目标子服主线程二次校验管理员 `reportdesk.admin` 权限与目标在线后先出队再经 `taskScheduler.forPlayer` 完成传送，写异步审计 `TELEPORT`。
  - 跨服处罚路由（`punish-routing` 支持 `local` / `target-server` / `all`）：`PunishmentService.apply` 接入 `routePunishment`，拆出 `applyInternal` 与 `applyRemote`；远端执行先检查本机 `punishments.enabled`，只执行本机 `punishments.*-commands` 模板并跳过第三方 `punishmentChannelRegistry` 防外部接口重复调用；执行前先在 `journal` 线程异步落盘 `PunishmentReceipts` 回执再回主线程派发命令。
  - 维护委派（`maintenance-node`）：非空且与本机 `node-id` 不匹配（不区分大小写）时跳过 `maintenance.runOnce()`、SLA 超时提醒 `alertOverdue()` 与 `SLA 周报 pushSlaWeekly()`；留空保持各服原有维护行为。
  - 在线玩家变化钩子复用已有 `PlayerSessionListener` 的 `onJoin`/`onQuit` 通知 `NetworkService`，未新增任何监听器注册，也未监听 `PlayerMoveEvent` / `BlockBreakEvent`。
- **领域字段与多端展示**
  - `Report` 新增第 34 个组件 `targetServer`（紧凑构造器 `null` 归一为 `""`），保留原 21 参数与 33 参数兼容构造器，所有 `with*` 复制保留该字段；旧版 JSON 无此字段时反序列化为 `""`。
  - `ReportSubmissionService.SubmitRequest` 新增第 14 个组件 `targetServer` 并保留 13/11 参数兼容构造器。
  - `/report view` 文本详情输出 `general.server` 与 `general.target-server`（空时回退 `server`）；`gui.detail-info-lore` 增加目标所在服行；`NotificationService` 占位符新增 `%server%` 与 `%target_server%`；Web API `WebDto` 输出 `targetServer`。
- **`/reports network` 管理命令**
  - 新增子命令 `network`（别名 `net`，帮助条目 `admin.help-network`），需 `reportdesk.admin` 权限：`status`/`info`、`nodes`、`find <玩家>`（别名 `where`）、`sync`，附带 Tab 补全。
  - `network find` 校验玩家名格式并受管理操作冷却限流，写异步操作日志 `NETWORK_FIND`；`network sync` 受限流保护、触发异步 `requestPoll` 并写 `NETWORK_SYNC` 审计；网络未开启时明确提示 `network.disabled`。
- **多语言资源**
  - `MessageKeys` 新增 `ADMIN_HELP_NETWORK`、`GENERAL_SERVER`、`GENERAL_TARGET_SERVER` 与全部 `NETWORK_*` 常量。
  - 12 个内置语言包全部补齐 `MessageKeys` 要求的键：`zh_CN`/`en_US` 另含全部 `gui.admin.section.network`、`section-desc.network`、`config-label.network.*` 与 `config-desc.network.*`；其余 10 种语言补齐本地化后的 `general.server`、`general.target-server`、`admin.help-network` 与顶层 `network.*` 消息块（GUI 配置标签按既有机制回退英文）。
- **文档与测试**
  - 新增 `docs/13-network.md`（架构原理、LWW 与墓碑、部署步骤、功能行为、命令与 24 项配置全表、安全模型与故障排查），并在 `docs/README.md`、`docs/03-architecture.md`、`docs/05-commands-permissions.md`、`docs/06-configuration.md`（新增 6.14 节）、`README.md`、`ROADMAP.md`（更新「明确不做」中不再成立的跨服边界描述）与 `PLATFORM_DESCRIPTION.md` 同步群组服说明。
  - 新增 6 个单元测试类共 27 个测试方法：`NetworkCodecTest`、`NetworkIdGeneratorTest`、`NetworkJournalTest`（`@TempDir` 多实例交互、半截尾行、伪造签名/冒名 origin、压缩与序号延续、自身 `NOTICE` 回读）、`NetworkMergerTest`、`PunishmentReceiptsTest` 与 `NetworkConfigTest`；同步把 `ConfigKeysTest` 预期分区列表补上 `network`。

### Changed

- **插件版本号统一升级并对齐**
  - `build.gradle.kts` 的 `version` 由 `1.1.0` 升至 `1.2.0`（SemVer minor：新增向后兼容的可选功能）。
  - `src/main/resources/plugin.yml` 与 `src/main/resources/paper-plugin.yml` 的 `version` 由 `'1.0.0'` 改为 `'1.2.0'`（同时修复 1.1.0 发布时描述符版本未同步的问题），保证 `UpdateService.currentVersion()` 读取 `plugin.getDescription().getVersion()` 得到真实运行版本。
- **兼容底线与性能约束保持不变**
  - `paper-plugin.yml` 与 `plugin.yml` 的 `api-version` 继续保持 `'1.20'`；网络层关闭路径入口只做一次布尔判断，不读写文件、不注册插件消息通道与任务。

### Fixed

- 修复 `plugin.yml` 与 `paper-plugin.yml` 描述符版本停留在 `1.0.0`、而构建版本与变更日志已到 `1.1.0` 导致启动更新检查误报「当前为 1.0.0 存在新版」的版本不一致缺陷。
- 修复配置热编辑（`ConfigEditService`）对 `node-id` / `maintenance-node` 的解析一致性：加载与记录中保留用户配置的大小写，仅在文件路径归一与比较时使用忽略大小写，避免混合大小写输入因 `ConfigKey.matches` 区分大小写而被误判拒绝。

### Security

- 所有跨服同步信封与实时内部插件消息均强制使用 `network.secret` 做 HMAC-SHA256 签名并常量时间验签；验签失败或 `origin` 与日志文件名不匹配的行不会推进 `lastSeqByOrigin`，伪造坏行无法阻塞后续合法高序号事件。
- 实时消息入口第一行短路检查网络开关，限制单包不超过 32767 字节，忽略自身来源广播，校验 `clock-skew-seconds` 时间窗并通过有界 LRU 缓存防重放。
- 跨服协议绝不传输命令字符串：跨服处罚仅传 `reportId`、白名单枚举 `verdict`、处理人名称与目标 `nodeId`；离线节点过期任务（超 `punish-retention-seconds`）直接丢弃，重启重放由持久化回执拦截。
- `network.secret` 不进入 `ConfigKeys` 与在线配置编辑器，避免在聊天、管理 GUI 列表与 Web 配置面板中回显明文密钥；`shared-directory` 拒绝 `..` 防止目录穿越到任意路径。
- 跨服传送在目标子服执行前重新校验管理员仍在线且具备 `reportdesk.admin` 权限，防止代理切换期间权限被撤销后仍执行传送；`network find`、`network sync` 及跨服传送动作均写入异步操作日志，主线程零文件 IO。

## [1.1.0] - 2026-12-25

**统一操作日志 / Unified activity log**

将原有的管理操作审计日志升级为统一操作日志，同时记录管理员、玩家、Web 控制台与系统自动动作；对外界面统一命名为「操作日志」，并保留 `audit.*` 配置节、`/reports audit` 命令与 `audit/` 目录以确保历史日志和既有配置零迁移。

The former staff-only audit trail is upgraded to a unified activity log covering staff, player, web console and system actions. All player-facing and administrative surfaces are renamed to "Activity Log", while the `audit.*` configuration section, `/reports audit` command and `audit/` directory remain compatible so existing configurations and historical log files require no migration.

### Added

- **玩家操作记录（默认开启，高粒度）**
  - 新增 `REPORT_CREATE`（携带真实举报人 UUID 与提交来源）、`PLAYER_REPLY`、`REPORT_FORM_OPEN`、`REPORT_CANCEL`、`REPORT_VIEW`、`REPORT_HISTORY_VIEW`、`REPORT_LIST_VIEW`、`REPORT_REPLIES_VIEW`、`REPORT_HELP` 与 `REPORT_REJECTED` 等玩家动作。
  - `AuditEntry` 增加第 7 列 `actorType`（`STAFF/PLAYER/CONSOLE/WEB/SYSTEM/UNKNOWN`）；旧 6 列历史日志按动作推断角色，保持兼容。
  - `AuditStorage` 新增按角色过滤的 `readPage*`、`search`、`exportCsv`，以及按角色分别保留的 `purgeExpired(staffCutoff, playerCutoff)`；CSV 导出增加 `actor_type` 列。
  - `/reports audit` 新增 `all|staff|player|system|console|web` 角色筛选与 `log` / `activity` 别名；管理 GUI 与 `/api/audit?type=` 支持角色筛选与角色标签；Web 控制台同步显示角色标签与筛选器。
  - `config.yml` 新增 `audit.staff-enabled`、`player-enabled`、`system-enabled`、`log-views`、`log-rejected`、`detail-max-chars`、`player-retention-days`，并在 `ConfigKeys`、在线配置编辑器与 12 个语言包中补齐配置标签与描述。

### Changed

- **统一命名与入口**
  - 命令、GUI、Web 控制台、语言包、README 与 `docs/` 中的用户可见名称统一改为「操作日志」，不再以「管理日志 / 管理操作审计日志」指代。
  - 新增 `plugin.logStaff` / `logPlayer` / `logPlayerView` / `logPlayerRejected` / `logSystem` / `logWeb` 入口，原 `audit` / `auditActor` 保留委托；玩家、Web 与系统动作按各自角色开关写入。
  - 维护任务改用 `purgeExpired` 按行清理，玩家日志默认保留 90 天、非玩家日志默认保留 180 天。
  - 插件版本同步升级至 `1.1.0`。

### Fixed

- `ReportService.finalizeNewReport` 中 `REPORT_CREATE` 此前以 `console` 身份记录，现改为写入真实举报人 UUID、名称与提交来源（command/gui/bedrock）。
- 玩家回复此前与管理员回复共用 `auditActor` 入口，现明确归类为 `PLAYER` 并保留回复者 UUID。

### Security

- 玩家操作日志详情按 `audit.detail-max-chars`（默认 300）截断，并沿用制表符/换行清洗，防止日志注入与磁盘膨胀。
- `/api/audit` 与 `/reports audit` 继续要求 `admin` 权限：玩家操作日志可能包含举报详情与回复内容，不向低权限账号开放。

## [Unreleased]

**文档变更 / Documentation only**

本次未发布变更仅涉及项目文档：变更日志按语义化版本 2.0.0 与 Keep a Changelog 1.1.0 标准格式重建；`ROADMAP.md` 同步按当前 v1.0.0 交付现状重写。

The only unreleased changes are documentation: the changelog was rebuilt in strict Semantic Versioning 2.0.0 and Keep a Changelog 1.1.0 format, and `ROADMAP.md` was rewritten against the delivered v1.0.0 baseline.

### Added

- **变更日志重建**
  - 采用方括号版本标题 `[1.0.0] - YYYY-MM-DD`、标准分类 `### Added / Changed / Fixed / Security` 与底部链接引用。
  - 所有条目均以当前源码、配置、文档、描述符与语言包为唯一素材，未从旧文件派生。
  - 保留 `Unreleased` 区段，用于记录本次尚未随版本发布的文档调整。

### Changed

- **路线图重写**
  - `ROADMAP.md` 以当前源码、描述符、README、`docs/` 与变更日志为唯一素材重写，版本基准对齐 `v1.0.0`。
  - 把已交付的指派转派、SLA 报表、审计检索、趋势统计、Web 控制台等内容移出待办，删除「不做网页管理面板」「BStats 默认关闭」等与现状不符的表述。
  - 新增版本策略、分优先级条目与验收标准、技术债、明确不做边界、风险缓解、里程碑出口条件与维护约定，并为每项保留可查证的实现入口。

### 平台发布文案（Publishing copy）

**版本：Unreleased（基于 v1.0.0 交付） · 日期：2026-12-12**

新增面向 Modrinth 与 Hangar 的发布文案，按服主可读性整理核心卖点，提供中英文长短两版与发布页填写建议；文案仅描述当前源码与配置已实现的能力，不引入新的行为。

Added publishing copy for Modrinth and Hangar, with Chinese and English summary/long-form versions and submission-field suggestions. The copy describes only capabilities already implemented in the current source and configuration and introduces no behavioral changes.

#### Added

- **发布平台文案**
  - 新增 `PLATFORM_DESCRIPTION.md`：中文与英文摘要栏短版、可直接粘贴的长简介各一份，覆盖零配置上手、举报闭环、异步存储与审计、默认关闭的增强层、内置 Web 控制台、12 种语言、兼容性与开发者 API。
  - 附发布页填写建议（类别、加载器、游戏版本、运行环境、源码与 Issues 链接、许可证），并保留单服、文件存储、人工裁决与 GPL-3.0-only 的边界说明。
  - 在「防刷与权限」卖点中补充可选智能判分模型的实际能力：五维加权 0–100 分、高分提升优先级 / 低分标记或按配置降级与自动关闭、`/reports smart review` 以管理员裁决校准精确率与召回率；描述与 `SmartPriorityPolicy` / `SmartReviewStats` 实现一致，且强调默认关闭、只排序不处罚。
  - 文案措辞升级为「分层治理 / 可解释、可校准的排序层」，中英文摘要同步加入「可校准智能判分」；新增 SLA 快速通道、新玩家中性起点、十个分数段与审计留痕等表述，均可在源码与默认配置中逐项查证。
  - 中英文长简介全文改写为更凝练的发布文案：标题改为「让每一条举报，都有可追溯的结局 / Every Report Reaches a Traceable Verdict」，章节改为「服主能直接感受到的几点 / What server owners get」与「上线路径 / From download to first case」；所有卖点重新措辞，但仅使用源码、默认配置与技术文档中可查证的事实。
  - 按可读性把智能判分卖点整段压缩为一段短文案，标题恢复为「分层治理：硬规则拦截噪音，智能判分完成精排 / Layered governance: hard guards first, explainable ranking next」；保留五维评分、0–100 分、高低分处理与 `/reports smart review` 复盘校准，删去权重数值与次要细节。
  - 新增「基岩版原生表单」卖点：开启 `bedrock-forms.enabled` 且安装 Geyser + Floodgate 后，基岩玩家用原生表单提交举报、查看历史、管理队列，Java 玩家保留 Inventory GUI；后端缺失时降级为 `unavailable` 并空操作，默认关闭。描述与 `docs/11` 及 `BedrockFormBridge` 行为一致。
  - 强化「12 语言原生内置，五大核心全覆盖」卖点：强调语言包随 Jar 交付、逐玩家渲染（中文客户端看到中文界面、英文客户端看到英文界面）、Web 控制台共用字典，以及 Spigot / Paper / Purpur / Leaves / Folia 1.20+ 原生适配；未使用无法验证的「100%」「所有小版本」表述。
  - 新增「一份配置，四处可改」卖点：约 170 项标量键可在 `config.yml`、游戏内管理 GUI、`/reports config` 指令与 Web 配置面板修改，写入前备份、保留注释、多数热重载；结构性配置仍以文件为准。措辞未采用无法验证的「所有配置」绝对表述。
  - 新增「几乎没有不能调的地方」卖点：基于 `config.yml` 实测 559 行 / 17 个分区 / 约 250 个键，列举分类、冷却、GUI 材质音效、通知 Webhook、证据采样、处罚模板、判分权重、审计保留、Web 权限与限流等可调范围，并说明非法值回退默认与告警；同时清理英文段落中误入的空表格行。
  - 发布文案定稿为纯英文单语版本：移除中文长/短版，仅保留 `Short Summary`、`Long Description` 与 `Publishing checklist`；长简介按「Core workflow / Monitoring & alerts / Compatibility & extension」三组重排卖点，并新增面向 tagline 字段的一句话标语（One-Liner）。
  - 文案中补充高优先级卖点：Discord Webhook 推送、SLA 跟踪与周报、玩家关注列表与玩家目录、结案重开（reopen）；并降低技术黑话密度、弱化对竞品的贬低表述，使普通服主更易读。

### 网页管理控制台 UI 全面优化（Web console UI overhaul）

**版本：Unreleased（基于 v1.0.0 交付） · 日期：2026-12-25**

对插件内置网页管理控制台（`src/main/resources/web/index.html`）进行设计系统重构与交互修复：统一深色 / 浅色主题令牌、卡片、表格、抽屉、模态框、登录页与响应式断点；修复玩家档案页因未定义变量导致渲染中断、深色主题语义色变量自引用失效、退出登录提示被登录页遮挡等问题；并新增主题偏好持久化、移动端侧栏遮罩、趋势图图例与空状态图标等可用性改进。控制台仍为零外部依赖单文件，全部 438 条 i18n 词典键保持覆盖，`./gradlew test build` 通过。

Rebuilt the bundled web admin console (`src/main/resources/web/index.html`) with a unified design system and interaction fixes: consolidated dark/light theme tokens, cards, tables, drawer, modals, login page and responsive breakpoints; fixed the player profiles page crash caused by an undefined variable, the broken self-referencing semantic colour variables in the dark theme, and the logout toast hidden behind the login screen; added persisted theme preference, a mobile sidebar scrim, a trend-chart legend and empty-state icons. The console remains a zero-dependency single file, all 438 i18n dictionary keys stay covered, and `./gradlew test build` passes.

#### Added

- **设计系统与视觉重构**
  - 重写 `index.html` 内联样式表：拆分设计令牌（背景、表面、描边、文本、语义色、圆角、阴影、焦点环）并统一深色与浅色主题，修复原深色主题 `--rose-text` / `--amber-text` / `--blue-text` 自引用导致语义色失效的问题。
  - 重做侧边栏、顶栏、KPI 统计卡、仪表盘状态横幅、面板、图表图例、状态分布环图、分类条形、工作量与超时列表、数据表格、抽屉、模态框、Toast、批量操作条、通知面板、登录页与账户页的版式与层级。
  - 统一徽章、优先级、分类标签、开关、按钮、输入框、下拉框、分页与空状态的交互态与焦点可见性；为通用空状态增加占位图标，为趋势图增加「新建 / 结案」图例。
  - 优化响应式断点：1280px 下队列表格不再横向溢出；窄屏下 KPI 卡片改为两列紧凑布局、面板标题自动换行并隐藏重复的图例合计；新增移动端侧边栏遮罩层，点击遮罩或按 `Esc` 可关闭侧栏。

#### Changed

- **交互与主题**
  - 主题选择持久化到 `localStorage`（`reportdesk.theme`），首次访问按系统 `prefers-color-scheme` 选择深浅主题，并在 `<head>` 内提前写入 `data-theme` 避免闪烁；同步更新 `meta[name="theme-color"]`。
  - 仪表盘状态横幅按队列状态着色（正常 / 待跟进 / 超时）；平均处理时长卡片移除重复的「分钟」标签。
  - 举报详情抽屉仅保留一个主操作按钮：待受理状态突出「受理」，已受理状态突出「结案」；移除玩家档案页名称下方与「在线」徽章重复的状态文字。
  - 登录页密码可见性按钮切换为对应的睁眼 / 闭眼图标；图标按钮补充 `title` 提示，模态框与抽屉补充 `role="dialog"`、`aria-modal` 与 `aria-labelledby`，Toast 容器补充 `aria-live="polite"`。

#### Fixed

- **渲染与可用性缺陷**
  - 修复 `computePlayers()` 引用未定义变量 `playerPool` 导致玩家档案页空白、并在登录后中断 `rerender()` 后续渲染的问题；改为基于玩家名哈希的稳定在线判定。
  - 修复深色主题语义色变量自引用失效，导致超时、优先级、审计动作等文字颜色丢失的问题。
  - 修复浅色主题选择器 `body[data-theme="light"] body::before` 无效的问题，改用 `:root[data-theme="light"]`。
  - 修复退出登录成功提示被登录页（`z-index` 更高）遮挡的问题，提升 Toast 层级。
  - 修复账户设置页个人卡片右侧留白与权限面板错位的问题，改为两栏自适应布局。

### 液态玻璃界面（Liquid Glass UI）

**版本：Unreleased（基于 v1.0.0 交付） · 日期：2026-12-25**

为网页管理控制台新增液态玻璃视觉层：在慢速漂移的极光背景之上，以半透明磨砂材质、镜面高光边、玻璃内填充与更强的弹层模糊重塑侧边栏、顶栏、卡片、面板、表格、抽屉、模态框、通知、Toast 与登录页；深浅主题各自维护完整的玻璃令牌，并提供不支持 `backdrop-filter` 时的降级方案与 `prefers-reduced-motion` 下的静态背景。控制台仍为零外部依赖单文件，全部 438 条 i18n 词典键保持覆盖，`./gradlew test build` 通过。

Added a Liquid Glass visual layer to the web admin console: over a slowly drifting aurora backdrop, translucent frosted materials, specular rim highlights, glass inner fills and stronger overlay blur reshape the sidebar, topbar, cards, panels, tables, drawer, modals, notifications, toasts and login page. Dark and light themes each keep a complete set of glass tokens, with a no-`backdrop-filter` fallback and a static backdrop under `prefers-reduced-motion`. The console remains a zero-dependency single file, all 438 i18n dictionary keys stay covered, and `./gradlew test build` passes.

#### Added

- **液态玻璃视觉层**
  - 新增动态极光背景：`body::before` 以五组径向渐变（翠绿、靛蓝、青色、紫色、玫红）在 26 秒内缓慢漂移、旋转与缩放，为玻璃表面提供可折射的色彩；登录页通过独立的 `::after` 极光层呈现同样效果。
  - 新增深色 / 浅色两套玻璃令牌：`--glass-bg`、`--glass-bg-2`、`--glass-line`、`--glass-line-2`、`--glass-spec`、`--glass-sheen`、`--glass-shadow`、`--glass-shadow-hover`、`--glass-blur`、`--glass-blur-strong`、`--glass-fill`、`--glass-fill-hover`、`--glass-inner`、`--glass-head`、`--glass-solid`、`--drawer-shadow`。
  - 侧边栏、顶栏、面板、KPI 统计卡、状态横幅、玩家汇总卡、配置统计卡、工具卡、账户卡、配置分类侧栏均使用半透明渐变 + `backdrop-filter: blur() saturate()` + 镜面内高光；面板、模态框、抽屉增加独立的 1px 镜面高光边。
  - 按钮、输入框、下拉框、搜索框、图标按钮、用户胶囊、语言选择器、标签页、开关、配置行、权限项、信息卡、对话气泡、统计小卡等控件改用玻璃填充与内高光。
  - 抽屉、模态框、通知面板、用户菜单、Toast、批量操作条改用强模糊玻璃材质；遮罩层模糊提升至 9px，表格表头使用半透明玻璃底色，选中行增加左侧强调线。
  - 品牌徽标、主按钮与登录按钮增加顶部高光层；登录页新增玻璃卡片与极光背景层。

#### Changed

- **适配与降级**
  - 移动端（≤720px）自动降低玻璃模糊半径（16px / 20px）以减轻渲染压力；`@supports not (backdrop-filter)` 场景下自动回退为高不透明度表面，保证可读性。
  - `prefers-reduced-motion: reduce` 下关闭极光漂移动画并复位变换。
  - 浅色主题同步调整极光色值、玻璃边框、阴影与选中态，移除旧的纯色表面覆盖规则。

### 举报详情页完整重做（Report detail page rebuild）

**版本：Unreleased（基于 v1.0.0 交付） · 日期：2026-12-25**

将网页管理控制台的举报处理界面由右侧窄抽屉完整重做为覆盖主内容区的全屏举报详情工作台：顶部固定标题栏展示面包屑、状态/分类/优先级徽章与受理、指派、转派、结案、重开、删除等操作；主列以卡片化呈现举报描述、证据快照、处理时间线、管理员备注与举报对话；侧栏集中展示被举报玩家、举报人、受理人、SLA 处理时限进度条、智能分进度条及基础元数据。备注与回复改为内联输入框并支持字数统计与 `Ctrl/Cmd + Enter` 提交，移动端提供单列布局与底部操作条。控制台仍为零外部依赖单文件，全部 438 条 i18n 词典键保持覆盖，`./gradlew test build` 通过。

Rebuilt the report handling view from a narrow right-hand drawer into a full-screen report detail workspace covering the main content area: a pinned top bar shows breadcrumbs, status/category/priority badges and claim, assign, transfer, close, reopen and delete actions; the main column presents the report description, evidence snapshot, processing timeline, staff notes and reporter conversation as cards; the side column groups the reported player, reporter, assignee, SLA deadline meter, smart-score meter and core metadata. Notes and replies now use inline composers with character counts and `Ctrl/Cmd + Enter` submission, while narrow screens get a single-column layout and a bottom action bar. The console remains a zero-dependency single file, all 438 i18n dictionary keys stay covered, and `./gradlew test build` passes.

#### Added

- **全屏举报详情工作台**
  - 以 `.detail-page` 替换旧 `.drawer` 结构，包含顶部 `.detail-topbar`、面包屑与标题行（`#drawerTitle` / `#drawerSub`）、顶部操作区 `#drawerActions`、独立滚动区 `#detailScroll`、主列 `#drawerBody`、侧栏 `#detailSide` 与移动端底部操作条 `#drawerFoot`。
  - 新增返回按钮 `#drawerBack` 与关闭按钮 `#drawerClose`，二者均可关闭详情页；保留 `role="dialog"`、`aria-modal="true"` 与 `aria-labelledby` 无障碍属性。
  - 主列新增五张卡片：举报描述（含玩家提交 / 系统自动检测来源标签）、证据快照（坐标、世界、游戏模式、生命/饥饿、延迟、采集时间、背包与聊天记录、行为采样）、三阶段处理时间线、管理员备注、举报对话；无证据或无记录时显示空状态占位。
  - 侧栏新增「详情」卡片，以键值对展示被举报玩家、举报人、受理人、来源、编号、分类、优先级、提交时间与已结案时的结案时间，并加入 SLA 处理时限进度条与 0–100 智能分进度条。
  - 新增 `focusComposer(kind)` 与 `submitComposer(kind)`：备注与回复改为页面内输入框，支持实时字数统计、空内容禁用提交、基于 `security.note-max-length` / `reports.replies.max-length` 的长度校验、`Ctrl/Cmd + Enter` 快捷提交与提交中禁用按钮。
  - 新增 `cfgDef(path)` 与 `cfgLimit(path)` 辅助函数，输入上限与配置默认值均取自运行时配置，未在代码中硬编码业务阈值。
  - 移动端底部操作条提供「备注」「回复举报人」与未结案时的「结案」快捷入口。

#### Changed

- **详情加载与交互**
  - `openDrawer(id)` 合并 `/api/reports/{id}` 详情接口与快照数据，接口失败时自动回退到快照；同一举报刷新时保留 `#detailScroll` 滚动位置。
  - 「备注」「回复」操作由浏览器 `prompt()` 改为定位并聚焦页面内输入框，避免阻塞主线程与打断上下文。
  - 顶部操作按钮按状态与权限动态呈现，结案弹窗等模态层始终显示在详情页之上。

#### Fixed

- **样式与响应式清理**
  - 删除旧窄抽屉的 `.drawer` 样式及响应式残留规则，消除与新详情页并存的冗余样式。
  - 390px 视口下重新排列顶栏顺序，返回按钮、标题与关闭按钮保持同一行，操作按钮单独换行，避免关闭按钮错位；1280 / 1024 / 900 / 768 / 390px 宽度均无横向溢出。
  - 浅色主题补充 `.detail-topbar` / `.detail-foot` 等覆盖规则，统一详情页卡片边框、阴影与层次。

### 举报详情页卷宗工作台重做（Report detail dossier workspace redesign）

**版本：Unreleased（基于 v1.0.0 交付） · 日期：2026-12-25**

对网页管理控制台的举报详情页进行整体版式与信息架构重做：改为整页铺满的案件卷宗工作台，新增四格概览带（被举报玩家、举报人、受理人、SLA 处理时限），将已结案的裁决结论与结案说明前置到举报描述下方；证据快照重构为 Minecraft 风格的坐标调试条、生命/饥饿与延迟状态行、背包格子槽位与护甲条、游戏聊天终端及行为采样栏；举报对话与管理员备注合并为带独立草稿的双 Tab 卡片；右栏重组为案件详情与智能分、被举报玩家风险统计与关联举报跳转、竖向处理时间线三张卡片。控制台仍为零外部依赖单文件，全部 438 条 i18n 词典键保持覆盖，`./gradlew test build` 通过。

Redesigned the report detail page layout and information architecture as a full-viewport case dossier workspace: added a four-cell summary strip (reported player, reporter, assignee, SLA deadline), surfaced verdict and close notes directly beneath the report description for closed cases, and rebuilt the evidence view into a Minecraft-inspired coordinate debug strip, vitals row, inventory slot grid with armor strip, game-chat console and behavior sampling bar. Merged reporter conversation and staff notes into one dual-tab card with draft preservation, and reorganized the right rail into three cards covering case metadata and smart score, target risk stats with clickable related reports, and a vertical processing timeline. The console remains a zero-dependency single file, all 438 i18n dictionary keys stay covered, and `./gradlew test build` passes.

#### Added

- **案件概览与裁决摘要**
  - 新增 `#drawerHero` 四格概览带：被举报玩家（含累计被举报次数与未结次数、档案入口）、举报人（含历史举报次数）、受理人（含编号与服务器）、处理时限（SLA 状态文案、进度条与到期 / 结案时间）。
  - 已结案举报在「举报描述」下方直接展示裁决横幅（`裁决`、裁决结果、`closeNote` 结案说明、结案人与结案时间），顶部色线与背景光晕按当前状态色（`--case-c`）着色。
- **Minecraft 风格证据台**
  - 坐标调试条采用 X / Y / Z 语义配色（红 / 绿 / 蓝）与等宽数字，附带一键复制坐标按钮（`data-xyz`，`copyCoords` 写入剪贴板并提示）。
  - 背包物品解析名称与数量后渲染为带色相图标、数量角标与名称的 `.mc-slot` 格子槽位，附护甲列表；聊天记录以深色游戏终端 `.mc-chat` 呈现并按发言者着色、自动换行展示完整内容，不再单行省略截断。
  - 支持仅有证据元数据（`evidence.full === false`）时的降级视图，点击「查看证据快照」调用 `GET /api/reports/{id}/full-evidence`（`loadFullEvidence`）补全完整背包与聊天记录。

#### Changed

- **双栏均衡与信息架构**
  - `.detail-page` 由带外间距的浮层改为 `inset:0` 整页铺满工作台，顶部操作按流程主从排列（「结案」改用 `gavel` 图标，「删除」弱化为幽灵危险按钮并以分隔线与主操作隔开）。
  - 主列收敛为「举报描述（含裁决）」「证据快照」「对话与备注」三张卡片；「举报对话」与「管理员备注」合并为 `#chatPane` / `#notePane` 双 Tab（`switchDetailTab`），各自保留内联输入框、字数统计与 `Ctrl/Cmd + Enter` 提交。
  - 右栏新增被举报玩家风险三格统计（被举报 / 未结 / 已成立）与最近关联举报列表（`data-rel-id` 点击切换举报并重置滚动位置）；处理时间线改为右栏竖向节点 `.vtl`；「详情」卡精简重复字段并保留智能分进度条。
  - 点击当事人名字或「档案」（`data-detail-player`）关闭详情页并跳转至玩家档案页按该玩家筛选。
  - 移动端概览带采用 2×2 紧凑网格、顶栏标题与返回/关闭按钮顶部对齐，底部保留快捷操作条。

#### Fixed

- **刷新草稿丢失与重复按钮焦点问题**
  - 同一举报后台刷新（如 SSE 触发 `openDrawer`）时保留 `#noteInput` 与 `#replyInput` 未提交草稿、当前激活 Tab 及字数/按钮状态，避免正在输入的内容被覆盖。
  - `focusComposer(kind)` 在定位输入框前先自动切换到对应 Tab，修复移动端底部「备注 / 回复举报人」按钮在另一 Tab 激活时无法聚焦的问题。
  - 同步更新浅色主题下新增容器、格子槽位、时间线与 Tab 的边框和底色覆盖规则，确保深浅主题对比度一致。

### 详情页连续审单导航与用户内容防混翻（Detail triage navigation and i18n content guard）

**版本：Unreleased（基于 v1.0.0 交付） · 日期：2026-12-25**

为举报详情页加入连续审单导航（顶栏上一条/下一条与队列位置计数、键盘方向键切换、`N`/`R` 快速聚焦备注或回复）与 12 语言词条；新增 `data-i18n-skip` 机制保护举报正文、证据聊天、背包物品、结案说明、备注与对话内容不被运行时子串翻译替换破坏；修正移动端顶栏加入导航控件后的多行挤压换行问题。全部 441 条 i18n 词典键在 12 种语言中保持键集合一致并在 HTML 源码中覆盖，`./gradlew test build` 通过。

Added sequential triage navigation to the report detail page (previous/next controls and position counter in the top bar, arrow-key switching, and `N`/`R` shortcuts for note/reply composers) with entries in all 12 language bundles, and introduced a `data-i18n-skip` guard so player-generated report descriptions, evidence chat, item names, close notes, staff notes and conversation messages are no longer mangled by mixed-substring translation. Also fixed mobile topbar wrapping after adding the navigation control. All 441 i18n dictionary keys stay consistent across the 12 languages and present in the HTML source, and `./gradlew test build` passes.

#### Added

- **连续审单导航与快捷键**
  - 顶栏新增 `#drawerNav` 上一条/下一条胶囊控件与位置计数（如 `9 / 32`）：`detailNavList()` 优先沿用当前队列筛选与排序结果（`filteredReports()`），当前举报不在筛选列表时回退到按提交时间倒序的全部举报；到达首条/末条自动禁用对应按钮（`navDetail(step)`）。
  - 键盘快捷键：详情页打开且模态框未打开时，`←` / `→` 切换上一条/下一条，`N` 切换至管理员备注 Tab 并聚焦输入框，`R` 切换至举报对话 Tab 并聚焦输入框；`Esc` 关闭逻辑保持不变。桌面端底部新增 `.dp-kbd-hint` 快捷键提示条。
  - `zh_CN`、`zh_TW`、`en_US`、`de_DE`、`es_ES`、`fr_FR`、`ja_JP`、`ko_KR`、`pl_PL`、`pt_BR`、`ru_RU`、`tr_TR` 共 12 个语言包的 `web:` 区段同步新增 `上一条`、`下一条`、`切换举报` 词条，术语对齐各语言既有译法。

#### Changed

- **智能分配色与移动端顶栏**
  - 侧栏智能分进度条在读取到 `smart-priority.thresholds.high-score` 配置阈值且分数达到阈值时改用红色警示渐变（`over`），未配置时使用原有蓝紫渐变，未在代码中硬编码业务阈值。
  - 移动端（≤920px / ≤680px）顶栏第一行固定为返回、标题/徽章/面包屑与关闭按钮，第二行放置上一条/下一条导航胶囊与可横向滑动的操作按钮，快捷键提示条在窄屏隐藏。

#### Fixed

- **混合语言翻译污染用户内容**
  - 修复控制台切换至英文等非中文语言时，`translateMixed` 按词典子串替换把举报正文、证据聊天与对话内容误译的问题（例如「公共」「天」「玩家」「有人」等片段被替换进句中导致中英文混杂错乱）。
  - `translateTextNode` 与 `translateAttributes` 新增 `[data-i18n-skip]` 祖先检测并跳过整棵子树；详情页中的 `.desc-box`、`.dp-verdict-note`、`.mc-slots`、`.armor-items`、`.mc-chat`、`.chat-bubble`、备注正文以及玩家名节点均已标注该属性，界面标签与状态徽章仍正常翻译。

### 详情页分类分页信息架构（Categorized tab-based detail information architecture）

**版本：Unreleased（基于 v1.0.0 交付） · 日期：2026-12-25**

针对举报详情页信息全部平铺导致杂乱的问题，重构为「精简常驻上下文 + 四个一级分类 Tab + 单栏互斥面板」的信息架构：移除右侧常驻信息栏与四格大卡片，固定一条单行上下文条（被举报玩家、举报人、受理人、处理时限）和四个分类标签；概览、证据快照、对话与备注、相关举报一次只展示其中一个分类，切换为纯前端 DOM 显示切换且不丢失输入草稿。12 个语言包的 `web:` 区段同步新增 `概览`、`对话与备注`、`相关举报` 词条（共 444 键），键集合一致并在 HTML 源码中完整覆盖，`./gradlew test build` 通过。

Rebuilt the report detail page's information architecture around categorized tabs instead of flat everything-on-one-page stacking: removed the always-visible right sidebar and large four-cell hero in favor of a pinned single-line context strip (reported player, reporter, assignee, SLA deadline) and four primary tabs (Overview, Evidence snapshot, Conversation & notes, Related reports) rendered in a single centered column where only one category is visible at a time. Switching tabs toggles DOM visibility without refetching or losing drafts. Added `概览`, `对话与备注` and `相关举报` to all 12 language bundles (444 keys total, identical key sets and full HTML source coverage); `./gradlew test build` passes.

#### Added

- **一级分类导航与上下文条**
  - 新增固定在顶栏下方的 `.dp-subhead`（`#drawerContext` 单行上下文条 + `#detailSectionTabs` 标签栏），四个 Tab 分别为「概览」「证据快照」「对话与备注」（带消息与备注合计计数）、「相关举报」（带关联条数计数）。
  - 新增 `switchDetailSection(sec, resetScroll)`：通过 `data-dsec` / `data-dsec-go` / `data-dsec-panel` 专属属性控制四个面板互斥显示，避免与配置中心的 `data-sec` 属性冲突；切换标签时回到面板顶部，同一举报后台刷新时保留当前分类。
- **独立的「相关举报」分类列表**
  - 「相关举报」标签页以完整列表行 `.rel-line` 展示该被举报玩家的全部其他举报（状态徽章、编号、分类、优先级、举报人、提交时间与跳转箭头），顶部配三格风险统计与档案入口，替代原先塞在侧栏的四行小列表。

#### Changed

- **各分类内容归位**
  - 「概览」默认只呈现举报描述（含已结案裁决横幅）与下方两栏的「处理时间线」「详情（智能分、三格风险统计、来源/编号/时间）」，在 1440×960 视口下一屏完整容纳无需纵向滚动；详情卡中的风险统计可点击直达「相关举报」标签。
  - 「证据快照」独立整宽展示坐标 HUD、背包槽位与护甲、聊天终端和行为采样；「对话与备注」保留「举报对话 / 管理员备注」二级分段切换，并为消息列表设置最大高度滚动区，保证回复/备注输入框始终紧随可见。
  - 移除右侧常驻 `aside#detailSide` 与 `.detail-grid` 双栏布局，内容统一收敛到最大宽度 1120px 的单栏容器 `.detail-panels`；移动端底部「备注 / 回复举报人」按钮会先切换到「对话与备注」标签再聚焦对应输入框，窄屏下四个一级标签等宽铺满一行。

#### Fixed

- **跨标签输入与证据补全状态保持**
  - 在一级分类之间来回切换（如从「对话与备注」切到「证据快照」再切回）不会重渲染 DOM，输入框草稿与二级 Tab 选择完整保留。
  - 在仅有证据元数据的视图点击「查看证据快照」（`loadFullEvidence`）补全后自动定位到「证据快照」标签；从「相关举报」列表打开另一条举报时重置为「概览」标签。

### 举报详情页恢复为原全屏工作台版本（Restore original report detail workspace）

**版本：Unreleased（基于 v1.0.0 交付） · 日期：2026-12-25**

应使用方要求，撤销本次针对举报详情页的三次界面改版尝试，将 `src/main/resources/web/index.html` 与 12 个语言包恢复至提交 `69ff97d` 时的内容：举报详情页回到带间距圆角的全屏浮层工作台，主列按顺序展示举报描述、证据快照、横向三节点处理时间线、管理员备注与举报对话五张卡片，右侧常驻「详情」栏展示当事人、受理人、SLA 处理时限、智能分与基础元数据；多语言 `web:` 区段回到 438 键，`./gradlew test build` 通过。

At the requester's direction, reverted the three report detail redesign attempts from this session and restored `src/main/resources/web/index.html` and the 12 language bundles to their state at commit `69ff97d`: the detail page returns to the inset rounded full-screen workspace with five main-column cards (description, evidence snapshot, horizontal three-step timeline, staff notes, and reporter conversation) and a pinned right-hand details rail for participants, assignee, SLA meter, smart score and metadata. The `web:` locale sections return to 438 keys and `./gradlew test build` passes.

#### Changed

- **界面回滚**
  - 将 `src/main/resources/web/index.html` 恢复为 `69ff97d` 版本：还原 `#drawerHero` 之前的布局，即 `.detail-topbar`（面包屑 + 标题 + 徽章行）与 `.detail-grid` 两栏（`#drawerBody` 五张主卡片 + 常驻 `aside#detailSide` 详情卡），恢复横向 `.steps` 时间线、原证据九宫格/文本胶囊样式以及独立的备注与对话内联输入区。
  - 保留详情页之前的液态玻璃视觉层、控制台整体 UI 与其他页面功能；详情页顶部操作恢复为纯按钮布局，不再包含本次新增的队列上一条/下一条胶囊与键盘切换逻辑。

#### Removed

- **移除本次详情页新增的辅助入口**
  - 移除本次改版引入的上下文概览条、一级/二级分类 Tab、`data-i18n-skip` 防混翻标记、`loadFullEvidence` 补全入口与关联举报跳转列表；数据接口与后端逻辑未做任何改动。
  - 从全部 12 个语言包的 `web:` 区段移除本次详情页改版新增的 6 个词条（`上一条`、`下一条`、`切换举报`、`概览`、`对话与备注`、`相关举报`），所有语言包恢复为一致的 438 个键且均在 HTML 源码中存在。

### 举报详情页恢复至第一版重做成果（Restore first detail redesign 43cdfa2）

**版本：Unreleased（基于 v1.0.0 交付） · 日期：2026-12-25**

经使用方澄清，目标是保留第一次重做的举报详情页版本（提交 `43cdfa2`），撤下的是后续第二次、第三次迭代。现将 `src/main/resources/web/index.html` 精确恢复至 `43cdfa2` 内容（`src/` 目录与该提交完全一致）：恢复四格案件概览带、Minecraft 格子背包与游戏聊天终端证据台、对话与管理员备注双 Tab 合并卡片，以及右侧「详情 / 被举报玩家风险与关联举报 / 竖向处理时间线」三栏布局；不保留后续新增的上一条/下一条连续审单导航、键盘切换和四个一级分类 Tab。`./gradlew test build` 通过。

Following clarification from the requester, the target state is the first redesign of the report detail page (commit `43cdfa2`), while the subsequent second and third iterations are the ones being rolled back. `src/main/resources/web/index.html` has been restored byte-for-byte to `43cdfa2` (the entire `src/` tree now matches that commit): restoring the four-cell summary strip, Minecraft slot-grid inventory and game-chat console evidence view, the dual-tab conversation/notes card, and the right-hand cards for details/smart score, target risk with related reports and vertical timeline. Later additions (previous/next triage navigation, keyboard shortcuts, and the four primary category tabs) remain removed. `./gradlew test build` passes.

#### Changed

- **恢复第一版卷宗工作台**
  - 将 `src/main/resources/web/index.html` 还原为 `43cdfa2` 的版本（`dossier` 全屏工作台），保持 438 个多语言 `web:` 词条键不变，后端接口与插件逻辑无任何改动。

### 举报详情页液态玻璃视觉层（Liquid Glass layer for report detail page）

**版本：Unreleased（基于 v1.0.0 交付） · 日期：2026-12-25**

在保留举报详情页现有四格概览带、五类主卡片区与右侧三卡栏布局不变的前提下，为详情页引入与主控制台一致的液态玻璃视觉质感：新增随时间缓慢漂移的四色极光背景层，将概览带、卡片、卡片头部、坐标 HUD、背包槽位、子面板、标签分段控件、对话气泡、备注卡、输入框与风险统计块改为半透明玻璃填充、`backdrop-filter` 磨砂模糊、顶部镜面高光线与内外高光阴影，并为深色和浅色主题分别调校通透度；提供移动端降模糊、无 `backdrop-filter` 回退与 `prefers-reduced-motion` 静态背景兜底。本次仅修改 CSS，全部 438 个 i18n 词典键保持不变，`./gradlew test build` 通过。

Applied a Liquid Glass visual layer to the report detail page while keeping its current layout unchanged (four-cell summary strip, main cards and three-card right rail). Added a slowly drifting four-color aurora backdrop behind frosted surfaces and converted the summary strip, cards, card headers, coordinate HUD, inventory slots, sub-panels, segmented tabs, chat bubbles, note items, textareas and risk stat tiles to translucent glass fills with `backdrop-filter` blur, specular top rim highlights and inner/outer glass shadows, tuned separately for dark and light themes. Includes reduced mobile blur, non-`backdrop-filter` fallbacks and a static `prefers-reduced-motion` backdrop. Changes are CSS-only, all 438 i18n dictionary keys remain intact, and `./gradlew test build` passes.

#### Added

- **极光折射背景层与玻璃令牌适配**
  - 在 `.detail-page` 新增 `::after` 极光层（`inset:0`、`z-index:0`、`pointer-events:none`），以翠绿、`--case-c` 状态色、紫色与青色四组径向渐变在 26 秒周期内缓慢漂移（`dpGlassAurora` 动画）；`.detail-page` 设置 `isolation:isolate` 与 `overflow:hidden` 限制在页面边界内，并令 `.detail-scroll` 位于其上（`z-index:1`）。
  - 浅色主题新增对应的青绿、状态色、紫、蓝 pastel 极光配色，使白色磨砂面板背后的色彩扩散可见。
- **全套详情组件玻璃材质**
  - `.dp-hero`、`.detail-card` 改用 `var(--glass-sheen), var(--glass-bg)` 背景、`var(--glass-line)` 描边、`var(--glass-shadow)` 阴影、`var(--glass-blur)` 磨砂，并增加居中渐隐的顶部镜面高光 `::before` 细线；顶栏 `.detail-topbar` 改为半透明毛玻璃。
  - `.ev-hud`、`.ev-panel`、`.mc-slot`、`.risk-stat`、`.dp-tabs`、`.note-item`、`.chat-bubble`、`.composer`、`.detail-chip` 等次级组件统一改用 `--glass-fill`、`--glass-line` 与 `--glass-inner` 内高光；`.mc-slot` 增加轻微悬停上浮与边框提亮过渡。
  - `.dp-verdict` 裁决横幅改为带内高光的彩色磨砂玻璃；`.mc-chat` 改为带内发光与半透明玻璃质感的深色控制台窗口；`.composer textarea` 使用玻璃内凹填充并强化聚焦光晕。

#### Changed

- **浅色主题玻璃细节调校与性能兜底**
  - 重写 `:root[data-theme="light"]` 下的详情覆盖规则：白色半透卡片描边与外投影、子面板（`.ev-hud` / `.ev-panel`）半透明填充、激活 Tab 白玻璃质感，保留 `.mc-chat` 深色控制台对比。
  - 移动端（≤720px）降低玻璃模糊半径以减轻渲染负担；`@supports not (backdrop-filter: blur(1px))` 回退为不透明玻璃渐变背景；`prefers-reduced-motion: reduce` 下关闭极光动画与槽位过渡。

### 详情页顶栏流程按钮样式统一（Uniform workflow action buttons in detail top bar）

**版本：Unreleased（基于 v1.0.0 交付） · 日期：2026-12-25**

将举报详情页顶栏的流程处置按钮统一为同一种玻璃按钮样式：「受理」不再使用绿色主按钮高亮，「结案」在已受理状态下也不再切换为 `btn-primary`；「受理」「指派」「结案」「释放」「转派」「重新打开」均统一使用 `class="btn"`，尺寸、背景、边框、字重完全一致，仅文字与图标不同；「删除」继续保持分隔后的低调危险样式。`./gradlew test build` 通过。

Unified the workflow action buttons in the report detail top bar to one shared glass button style: claim no longer uses the bright primary green button, and close no longer switches to `btn-primary` when a report is claimed. Claim, assign, close, release, transfer and reopen all use `class="btn"` with identical size, background, border and weight, differing only in text and icon; delete remains the separated low-emphasis danger button. `./gradlew test build` passes.

#### Changed

- **统一顶栏操作按钮样式**
  - 移除 `data-act="claim"` 按钮上的 `btn-primary` 类，以及 `data-act="close"` 按钮随 `status === 'claimed'` 动态添加的 `btn-primary` 类，所有非危险流程操作按钮统一为普通 `.btn` 样式，避免「受理」在视觉上过度突出。

---

## [1.0.0] - 2026-12-12

ReportDesk 1.0.0 是一个单 Jar 分发的 Minecraft 举报中心，把**玩家举报、管理员受理、异步持久化、审计追踪、可选证据采集、浏览器管理后台、公开 Java API 与 12 种语言**整合进同一份产物。基础流程不注册高频事件，所有增强功能默认关闭，所有业务阈值集中在 `config.yml`，兼容 Java 17+ 与 1.20+ 的 Spigot、Paper、Purpur、Leaves、Folia 服务端。

ReportDesk 1.0.0 is a single-jar player reporting desk for Minecraft, combining the player reporting flow, staff workflow, asynchronous persistence, audit trail, optional evidence layer, browser console, public Java API and 12 bundled languages. The core flow registers no high-frequency events, every enhancement is off by default, all business thresholds live in `config.yml`, and the plugin targets Java 17+ and Minecraft 1.20+ on Spigot, Paper, Purpur, Leaves and Folia.

### Added

- **玩家举报工作流**
  - `/report`（别名 `/rdreport`、`/jb`）提供 GUI 打开、快捷提交 `/report <玩家> <分类> <详情...>`、状态查询、分页历史、单条详情、对话回复与聊天输入取消。
  - GUI 流程覆盖目标选择、分类选择、详情填写与提交确认；聊天输入具备取消与超时机制；命令与 GUI 均提供 Tab 补全。
  - 玩家可查看自身举报的 `OPEN / CLAIMED / RESOLVED / REJECTED / DUPLICATE / AUTO_CLOSED` 状态，并按状态筛选历史。
  - 校验覆盖命令冷却 `limits.command-cooldown-millis`、举报冷却 `limits.cooldown-seconds`、每日上限 `limits.daily-limit`、同目标间隔 `limits.same-target-interval-seconds`、重复窗口 `limits.duplicate-window-seconds`、单目标未结上限 `limits.max-open-per-target`、账号年龄 `limits.min-account-age-minutes`、禁止自报与离线目标策略。
  - 详情校验由 `security.*` 驱动：最短/最长长度、是否必填、颜色代码开关、屏蔽词与玩家名正则 `security.player-name-pattern`。

- **管理员受理与协作**
  - `/reports`（别名 `/reportdesk`、`/rd`）提供 `help / menu / list / search / view / claim / release / assign / transfer / close / reopen / tp / evidence / note / reply / delete / purge / overdue / sla / smart review / bulk close / bulk export / stats / export / audit / reload / update / config / watch` 等子命令。
  - 指派与转派由纯核心 `ReportAssignmentService` 约束幂等、冲突与终态拒绝；转派保留原 `claimedAt`，SLA 时间线不中断；被指派者收到定向提醒。
  - 结案结论支持 `resolved / rejected / duplicate / insufficient`，对应状态映射为 `RESOLVED / REJECTED / DUPLICATE / AUTO_CLOSED`，支持重开与删除。
  - `reportdesk.admin.close / assign / delete / config / reload / watch / evidence / notify` 等权限节点在 `plugin.yml` 声明，并由运行时注册兜底。
  - 管理操作限流 `security.admin-cooldown-millis` 与统一输入校验对所有子命令生效；管理操作写异步审计日志。

- **领域模型与状态机**
  - `Report` 为不可变 record，字段覆盖身份、分类、详情、状态、结论、认领与结案信息、对话、备注、证据、聊天多选、优先级/SLA、智能分、系统生成标记与溯源字段。
  - 提供 `withStatus / withClaim / withRelease / withTransfer / withClosed / withReopened / withNote / withEvidence / withPriority / withSlaAlerted / withReply / withChatSelections / withSmartScore` 等副本方法。
  - `ReportRepository` 使用 `ConcurrentHashMap` 维护主键、按目标未结/总数索引、未结计数与小写检索字段缓存，命令、GUI、Web 与 API 的读取均命中内存。
  - `ReportSubmissionService` 按固定顺序校验目标、分类、自报、在线状态、账号年龄、详情、限流与重复窗口，并以 `SubmitReason` 返回明确失败原因。
  - `PriorityPolicy` 根据分类严重度与目标未结数解析优先级及 SLA 截止时间；超时提醒每条举报只触发一次。

- **存储、审计与数据管理**
  - `FileStorage` 采用 `reports.log` 写前日志 + `reports.json` 全量快照：单条修改只追加一行，达到 `storage.compact-after-entries`（默认 50）或 `storage.compact-interval-minutes`（默认 360）后合并。
  - 快照写入使用临时文件 + `ATOMIC_MOVE`，损坏条目跳过、WAL 尾部截断行丢弃；关闭时排队最终合并并等待 `storage.shutdown-timeout-seconds`。
  - `reports.json` 使用 schema v2，兼容 v1 旧文件；新增字段按缺省值回读，不破坏既有数据。
  - `AuditStorage` 按天写入 `audit/audit-YYYY-MM-DD.log`，支持分页、关键字搜索、CSV 导出、按 `audit.retention-days` 与 `audit.max-size-mb` 清理。
  - 备份与轮转覆盖快照 `storage.max-backups`、备份间隔 `storage.backup-interval-minutes` 与配置备份 `config-editor.max-backups`。
  - 离线通知 `pending-notices.json`、关注列表 `watchlist.json`、证据快照 `data/evidence/evidence-<id>.json` 与 CSV 导出 `data/export/` 均在异步存储执行器上完成。
  - CSV 导出带 UTF-8 BOM，列为 `id,created_at,status,category,target,reporter,claimed_by,closed_by,verdict,detail,notes,reported_from,ip_hash`。

- **统计、报表与运维**
  - `/reports stats [天数 1-90]` 汇总总量、状态分布、热门目标、处理量 Top、新建/结案趋势与分类占比；趋势聚合带 TTL 缓存。
  - `/reports sla [天数]` 按优先级、分类、管理员维度统计超时数量与平均超时时长；管理首页与队列显示逾期徽章。
  - `/reports smart review [天数]` 在增强层开启时输出智能分精确率、召回率、垃圾标记率与十分档分布。
  - `/reports bulk close <裁决> <id...>` 与 `/reports bulk export [状态|overdue]` 受 `reports.bulk-max`（默认 50）限制，并写合并审计。
  - `/reports config list|get|set|reset` 覆盖约 170 个标量键，复用文件加载校验，保留 YAML 注释并在写入前备份；结构性配置仍通过文件编辑。
  - 更新检查在后台执行只读 GET，仅比较版本信息，不下载、不安装、不阻塞主线程；`/reports update` 可手动触发。

- **通知与 Webhook**
  - 新举报通知在线管理员（权限 `reportdesk.notify`，可配提示音），举报人状态变更支持离线暂存 `notifications.reporter.queue-offline` 与上线补发。
  - `/reports watch <玩家>` 关注目标，新举报时提醒关注者；结案可通知被举报人；指派/转派定向提醒由 `notifications.assign-notify-enabled` 控制。
  - Discord Webhook 异步发送，支持 `created / claimed / closed` 事件、指数退避重试 `notifications.webhook.retry-count`、失败告警与第二地址 `secondary-url` 分流。
  - SLA 周报由 `notifications.sla.weekly-enabled` 控制（默认关闭），周期推送超时统计摘要。

- **Web 控制台与 HTTP API**
  - 内置基于 JDK `HttpServer` 的单页应用，默认 `web-api.enabled: true`、`bind: 127.0.0.1`、`port: 8888`，无需额外部署。
  - 界面分区：总览、举报队列、玩家目录、关注列表、数据分析、审计、配置、维护、账号；支持浅色/深色主题与多语言。
  - SSE 实时推送新举报与状态变化，心跳 `sse-heartbeat-seconds` 穿透代理，连接上限 `max-sse-clients`。
  - HTTP API 使用 Bearer token 鉴权，覆盖登录/登出/会话、举报查询与操作、批量关闭、关注列表、配置、维护、审计、导出、i18n 与健康检查。
  - Web 权限模型独立于游戏内：`admin / close / assign / delete / config / watch / evidence / maintenance`。

- **开发者 API、事件与扩展**
  - `com.reportdesk.api` 契约版本 `1.0`，可通过 `ReportDeskAPIProvider.get()` 或 Bukkit `ServicesManager` 获取，未安装时返回空而不抛异常。
  - `queries()` 基于内存索引、任意线程安全、返回不可变快照；`actions()` 返回 `CompletableFuture`，主线程内联执行、其它线程调度回主线程，并复用既有校验、限流、审计与事件。
  - `ActionResult` 提供稳定 `ActionStatus`、本地化消息、原始 i18n key 与占位符；`SubmitReason` 映射为 `SUCCESS / RATE_LIMITED / DUPLICATE / DETAIL_PROBLEM / CANCELLED` 等稳定结果码。
  - 6 类 SPI：`SubmitInterceptor`、`CategoryProvider`、`EvidenceProvider`、`VerdictAdvisor`、`NotificationChannel`、`PunishmentChannel`；按 `id()` 去重，异常 provider 被记录并跳过。
  - 12 个生命周期事件：`ReportPreSubmitEvent`、`ReportSubmittedEvent`、`ReportClaimedEvent`、`ReportStatusChangedEvent`、`ReportPreCloseEvent`、`ReportClosedEvent`、`ReportReopenedEvent`、`ReportDeletedEvent`、`ReportNoteAddedEvent`、`ReportReplyAddedEvent`、`ReportEvidenceCapturedEvent`、`ReportBulkClosedEvent`；前两者可取消。

- **国际化**
  - 内置 `zh_CN / zh_TW / en_US / pt_BR / es_ES / ru_RU / de_DE / fr_FR / tr_TR / pl_PL / ja_JP / ko_KR` 12 种语言，基于 Adventure MiniMessage 渲染。
  - `PlayerLanguageResolver` 按 Floodgate locale、`Player#getLocale()`、反射探测的顺序探测客户端语言，映射为纯函数；繁体中文变体 `TW/HK/MO/HANT` 映射到 `zh_TW`。
  - 所有语言在后台线程预热，玩家首次操作不触发文件 IO；Web 控制台通过 `WebI18n` 复用同一套语言字典。

- **增强功能层（全部默认关闭）**
  - `evidence.enabled`：提交时采集在线目标快照（位置、模式、血量、物品栏、聊天、Ping），字段由 `evidence.capture.*` 独立开关控制。
  - `evidence.block-break.enabled` / `evidence.movement.enabled`：仅开启后分别注册 `BlockBreakEvent` / `PlayerMoveEvent`，监听器内只做轻量采集与入队。
  - `evidence.auto-detect.enabled`：窗口内高频破坏或聊天刷屏检测，只生成系统举报或提醒，绝不自动处罚；子策略 `chat-spam-enabled` 独立开关。
  - `punishments.enabled`：结案为成立/不成立时执行命令，占位符 `%player% %reason% %id% %staff% %verdict%`。
  - `post-process.enabled`：结案为成立后弹出人工确认面板，分别对被举报玩家和举报人执行处罚/奖励模板，支持 `%reporter% %category%`。
  - `smart-priority.enabled`：五维加权评分（举报人信誉、目标历史、详情质量、聊天证据、分类严重度），阈值与垃圾处理方式由 `smart-priority.*` 控制。
  - `bedrock-forms.enabled`：Geyser + Floodgate 玩家使用原生表单，Java 玩家继续使用 Inventory GUI；后端缺失时自动降级。
  - `reports.chat-report.enabled`：聊天违规多选举报，与证据层的聊天记录采集联动。
  - `security.ip-hash-enabled`：加盐 SHA-256 IP 哈希，只存哈希、不落明文 IP。

- **兼容性、构建与文档**
  - Java 17+，`api-version: '1.20'`，Spigot 1.20.1 API 仅编译期依赖；Folia 通过反射探测区域调度器，无编译期依赖。
  - Shadow 将 Adventure、Gson、bStats 重定位到 `com.reportdesk.libs.*` 并打入单个 shaded jar，普通 jar 被禁用。
  - `GuiBinaryCompatibilityTest` 守护 Paper 1.21 的 `InventoryView` 接口变更；`ApiSurfaceGuardTest` 守护 API 表面。
  - `docs/` 下 13 篇技术手册与 README、AGENTS.md 覆盖架构、领域模型、命令权限、配置、存储、Web、API、i18n、增强层与开发约束。

### Changed

- **架构与调用链**
  - 系统分层为「交互层 → 服务编排层 → 纯领域层 → 异步存储层」；所有写操作统一经过 `ReportService`，使命令、GUI、Web 与 API 的冷却、校验、审计、通知和事件行为一致。
  - 可脱离 Bukkit 的判定（校验、限流、评分、状态转换）下沉到 `core` 纯 Java 层，配合可注入 `Clock` 做确定性测试。
  - `ReportRepository` 增加按目标未结/总数索引、未结计数与查询字段缓存，`snapshot()` 为统计与维护提供无排序副本。
  - `RateLimiter` 定期 `prune()` 清理过期冷却与每日计数，避免长时间运行后内存无限增长。

- **存储与数据兼容**
  - 举报持久化由整文件重写改为 WAL 追加 + 阈值/时间合并；新增字段按缺省值回读，旧 `reports.json` 可直接加载。
  - 报告模型改为 `Record` + `with*` 副本；转派保留原 `claimedAt`，优先级与 SLA 截止时间随举报一起持久化，配置变化不会造成排序漂移。

- **配置与增强层策略**
  - 所有业务阈值集中到 `config.yml`，`ConfigLoader` 提供默认值、非法值回退与控制台告警；`ConfigKeys` 注册可在线查看/编辑的标量键并标记需重启项。
  - 增强层统一默认 `false`，关闭时入口一次开关判断直接返回，不读配置、不调度异步任务、不注册高频监听器。
  - 基础功能只注册 `ChatInputListener`、`PlayerSessionListener`、`GuiClickListener`，不注册 `BlockBreakEvent` 或 `PlayerMoveEvent`。

- **Web 与运行时行为**
  - `WebApiConfig` 将端口、token 有效期、请求体、SSE 客户端数等钳制到安全范围；损坏配置不会打开无界端口或接受无限请求。
  - Web 重载复用 `WebAuth`，HTTP 监听器延后 20 tick 重建，配置变更不再使已登录会话失效；写路由在 `callOnMain` 内重新读取举报，避免过期快照覆盖并发操作。
  - 语言渲染由服务器单一语言改为按玩家客户端语言逐人渲染；探测结果按玩家缓存并节流 2 秒，玩家切换语言后下一次界面或命令即纠正。
  - 更新检查运行在独立守护线程并带硬超时；404、超时与畸形响应降级为单条日志；仅在配置实际变化时重载后才重新检查。

### Fixed

- **GUI 与客户端渲染**
  - 统一使用 `InventoryEvent#getInventory()`，避免 Paper 1.21 将 `InventoryView` 从抽象类改为接口后调用 `getView().getTopInventory()` 导致的二进制兼容问题。
  - 发光效果按 enchantment key 解析，不再读取 1.21 中已移除的静态字段，避免举报流程在更新后的服务端上中断。
  - 语言包前缀由 Java 客户端不支持的 `light_blue` 标签改为 `aqua`，客户端显示颜色而不是字面标签。
  - 玩家切换客户端语言或 locale 晚到时，缓存会自我纠正并回退到受支持语言，不再长期使用过期语言。

- **Web 控制台**
  - 内置页面资源路径改为 `web/index.html`（无前导 `/`），匹配插件类加载器的资源查找规则。
  - 配置重载保留浏览器会话与临时管理员密码；只有切换为固定账号时才撤销临时全权会话并删除明文凭据文件。
  - 写路由在回到主线程后重新读取举报当前状态，避免 HTTP worker 上的过期快照覆盖并发认领、结案或回复。
  - 受限账号访问无权限接口时界面自动降级，不会因 403 阻断整个控制台。

- **存储与配置**
  - 缺失或损坏的证据快照返回空 Optional，证据页与命令不再抛出空指针；WAL 尾部截断行被丢弃，损坏条目跳过且不影响整体加载。
  - 在线配置写入保留带引号 key 的行尾注释、Windows 行尾与配置分区顺序，避免重载后出现顺序漂移或注释丢失。
  - 新增 `Report` 字段时旧文件读为 `null` 由构造器收敛为安全默认值，避免 Gson 回放异常。
  - bStats 类被正确重定位，避免未重定位时拒绝启动或与其它插件的 bStats 冲突。

- **限流、兼容与异常路径**
  - `RateLimiter` 清理过期冷却与每日计数；控制台等非玩家发送者不受每玩家冷却限制；`/report reply` 与 `/report` 使用互不阻塞的独立命令冷却。
  - Folia 调度器方法选择优先匹配 `Runnable` 参数签名，避免误选 `Callable` 重载导致整条 Folia 路径静默降级。
  - Geyser 或 Floodgate 未安装时，基岩表单桥接通过反射探测降级为 `unavailable`，所有调用为空操作，不影响 Java 玩家，也不会导致插件加载失败。
  - 更新检查遇到 404、DNS/TLS 失败、超时或无法解析的响应体时只记录一条信息日志并降级，不再向管理员展示异常结果；普通重载不会重复请求同一配置。
  - 事件监听器异常被隔离，单个监听器抛错不会影响举报提交、结案等主流程。

### Security

- **Web 访问控制**
  - Web 控制台默认仅绑定 `127.0.0.1`；暴露到局域网或公网必须显式修改 `web-api.bind` 并配置固定账号。
  - Web 账号只保存 SHA-256 摘要；临时管理员账号随机生成密码并通过控制台横幅、游戏内提醒与异步文件提示，配置固定账号后临时会话被撤销、明文凭据文件被删除。
  - Bearer token 与逐端点权限白名单共同控制访问；会话请求数 `rate-limit-per-minute`、单 IP 登录失败数 `login-limit-per-minute`、请求体 `max-body-bytes` 与 SSE 连接数 `max-sse-clients` 均有上限。
  - SSE 使用短期只读 stream token，登出即撤销；完整会话 token 不会进入 URL。
  - Cloudflare Turnstile 可选且 fail-closed：开启后 secret 为空、复核失败或网络异常都会拒绝登录。

- **输入与路径校验**
  - 玩家名正则、详情长度与屏蔽词、颜色码开关、备注长度、举报 id/页码均做校验；语言 code 禁止包含 `/`、`\` 与 `..`，防止目录穿越。
  - 存储目录配置拒绝绝对路径与 `..`，非法值回退到默认相对目录。
  - 语言包中的玩家可控占位符以未解析文本插入，举报内容无法注入 MiniMessage 标签。

- **数据保护与审计**
  - CSV 导出对以 `=`、`+`、`-`、`@` 或 tab 开头的单元格前置单引号并压平 CR/LF，防止电子表格公式注入。
  - 管理操作必须有权限并写异步审计日志；审计支持按天与按总大小清理，审计、导出等高敏端点要求更高权限。
  - IP 哈希默认关闭；开启后只保存加盐 SHA-256 哈希，绝不落明文 IP，且完整证据/导出接口需更高 Web 权限。
  - 举报限流覆盖命令冷却、举报冷却、每日上限、同目标间隔、重复窗口与单目标未结上限，降低刷屏和重复举报风险。

---

[Unreleased]: https://github.com/WilliamNexus/ReportDesk/compare/v1.3.3...HEAD
[1.3.3]: https://github.com/WilliamNexus/ReportDesk/compare/v1.3.2...v1.3.3
[1.3.2]: https://github.com/WilliamNexus/ReportDesk/compare/v1.3.1...v1.3.2
[1.3.1]: https://github.com/WilliamNexus/ReportDesk/compare/v1.3.0...v1.3.1
[1.3.0]: https://github.com/WilliamNexus/ReportDesk/compare/v1.2.0...v1.3.0
[1.2.0]: https://github.com/WilliamNexus/ReportDesk/compare/v1.1.0...v1.2.0
[1.1.0]: https://github.com/WilliamNexus/ReportDesk/compare/v1.0.0...v1.1.0
[1.0.0]: https://github.com/WilliamNexus/ReportDesk/releases/tag/v1.0.0
[1.4.0]: https://github.com/WilliamNexus/ReportDesk/compare/v1.3.7...v1.4.0
[1.4.1]: https://github.com/WilliamNexus/ReportDesk/compare/v1.4.0...v1.4.1
[1.4.2]: https://github.com/WilliamNexus/ReportDesk/compare/v1.4.1...v1.4.2
[1.4.3]: https://github.com/WilliamNexus/ReportDesk/compare/v1.4.2...v1.4.3
