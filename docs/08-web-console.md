# 08 · Web 控制台与 HTTP API

`web` 包实现一个基于 JDK 内置 `com.sun.net.httpserver.HttpServer` 的浏览器控制台，单 Jar 分发，静态页面来自 `web/index.html`。仅当 `web-api.enabled=true` 时创建服务器；关闭时零线程、零 socket、零监听器。

## 8.1 启用与登录

1. 默认 `web-api.enabled=true`、`bind=127.0.0.1`、`port=8888`，启动后访问 `http://localhost:8888/`。
2. 若 `accounts` 为空，自动生成临时管理员并在控制台横幅、游戏内提醒与 `web-console-credentials.txt` 中提示密码。
3. 登录：`POST /api/login`（用户名 + 密码，可选 Turnstile token），返回 Bearer token；后续请求带 `Authorization: Bearer <token>`。
4. `token-ttl-minutes`（默认 480）控制有效期；`POST /api/logout` 登出。

> 浏览器 `EventSource` 不能自定义请求头，SSE 使用短期只读 stream token（`POST /api/stream-token` 换取，通过查询串传递），完整会话 token 不会进入 URL。

## 8.2 界面功能

单页应用（无需额外部署），侧栏分区：

| 分区 | 功能 | 所需权限 |
| --- | --- | --- |
| 总览 | 实时数据、待处理数量；SSE 推送新举报与状态变化 | 依账号可见范围 |
| AI 助手 | 自然语言向已配置 LLM 下达管理任务，工具调用查询数据并执行处置/运维操作，破坏性操作二次确认 | `admin`（默认关闭，见 8.7） |
| 举报队列 | 筛选、认领/释放、指派/转派、结案、对话、证据、批量操作 | 视操作而定 |
| 玩家目录 | 按玩家聚合的举报与被举报记录 | 基础可见 |
| 关注列表 | 管理关注中的玩家 | `watch` |
| 数据分析 | 统计、趋势与 SLA 概览 | 基础可见 |
| 审计 | 管理操作记录；按时间范围、操作人、角色、动作与关键字多维筛选 | `admin` |
| 统计报表 | 运行健康度卡片（与 `/reports metrics` 同源） | `admin`（403 时自动隐藏） |
| 配置 | 可视化在线编辑与热重载、搜索、备份、恢复 | `config` |
| 维护 | 清理、备份、导出与任务状态回显 | `maintenance` |
| 账号 | 查看当前会话与权限；活动会话列表与吊销 | 基础 / 会话管理需 `admin` |

界面支持浅色/深色主题与多语言；语言字典由服务端 `WebI18n` 下发（见 [10 国际化](10-internationalization.md)）。受限账号登录时，无权接口返回 403，界面自动降级而不阻断控制台：健康度与会话管理面板自动隐藏，导出降级为本地可见数据 CSV，任务列表仅显示本人发起的任务。

## 8.3 账号与权限

在 `web-api.accounts` 配置永久账号，密码为 SHA-256 摘要（64 位小写十六进制）。每个账号可指定一个**三档访问权限 `tier`**，作用于整个 Web 控制台、AI 助手与 `/` 命令模式，并与既有精细权限节点叠加生效：

```yaml
web-api:
  accounts:
    admin:
      tier: full
      password-sha256: '240be518fabd2724ddb6f04eeb1da5967448d7e831c08c8fa822809f74c720a9'
    operator:
      tier: operator
      password-sha256: '240be518fabd2724ddb6f04eeb1da5967448d7e831c08c8fa822809f74c720a9'
    viewer:
      tier: readonly
      password-sha256: '240be518fabd2724ddb6f04eeb1da5967448d7e831c08c8fa822809f74c720a9'
```

| 档位 | 读取范围 | 允许写操作 | 禁止写操作 |
| --- | --- | --- | --- |
| `readonly`（只读权限） | 所有 GET 页面与接口（含审计、指标、活动会话、配置目录与掩码密钥、AI 洞察工具） | 仅登出与 SSE 只读令牌 | 全部写接口、会话吊销、Agent 写工具、确认与撤回 |
| `operator`（操作员） | 同上 | 常规举报处置（受理/释放/结案/重开/备注/回复/指派/转派/批量结案）、关注列表、非破坏性 AI 工具、`/help` 与对应 `/` 命令 | 配置修改/重载/恢复、维护清理/备份/导出、删除举报、会话吊销、破坏性 Agent 工具及其确认/撤回 |
| `full`（完全访问） | 同上 | 在已授权精细权限节点内不受档位限制 | 未授予的精细权限节点仍被拒绝 |

可用精细权限节点：`admin`、`close`、`assign`、`delete`、`config`、`watch`、`evidence`、`maintenance`。

- 省略 `permissions` 时自动授予全部只读节点，由 `tier` 决定可执行哪些写操作；同时显式配置 `permissions` 时，节点集合与档位取交集。
- 向后兼容：省略 `tier` 时按旧 `permissions` 推导——含 `config`/`maintenance`/`delete` 为 `full`，含 `admin`/`close`/`assign` 为 `operator`，其余为 `readonly`；未配置账号时自动生成的临时管理员为 `full`。
- 无效 `tier` 值会写入配置警告并回退到按权限推导。
- 服务端在路由分发前统一执行 `session.tier().allowsRequest(method, path)` 门禁，Agent 工具与斜杠命令另按 `WebAccessTier.allowsTool(...)` 逐项复核；页面同步显示当前档位并隐藏/禁用无权写控件，但界面收敛不替代服务端校验。
- `/api/login`、`/api/me`、`/api/bootstrap` 与 `/api/agent` 状态均返回 `tier` 字段，`/api/sessions` 的活动会话行同时显示档位。
- 生成 SHA-256 摘要（PowerShell）：

  ```powershell
  [System.BitConverter]::ToString([System.Security.Cryptography.SHA256]::HashData([Text.Encoding]::UTF8.GetBytes('你的密码'))).Replace('-','').ToLower()
  ```

- 无效账号（用户名空、摘要非 64 位 hex、缺少 tier 且权限为空）被忽略；权限只接受白名单内的键。
- 重载时 `WebAuth.syncAccounts()` 应用新账号但保留活动会话；切换为固定账号时撤销临时全权会话。
- 会话在监听器重建间复用；统一在插件关闭时 `invalidateAll()`。

**公网部署建议**

1. 先把 `bind` 改为 `0.0.0.0` 之前配置固定账号并删除临时凭据文件；
2. 反向代理 + HTTPS，限制来源 IP；若经反代访问，须在 `trusted-proxy-ips` 中填写反代 IP（逗号分隔，仅 IP 字面量，默认留空不信任代理头）。仅当 TCP 对端命中该列表时才读取 `X-Forwarded-For`，并取最右侧非受信任 IP 作为登录限流键与 Turnstile `remoteip`，避免共享代理 IP 导致全员互相锁死或伪造头绕过；
3. 开启 `turnstile-enabled: true` 并填 site-key / secret-key（校验 fail-closed：secret 为空或网络异常一律拒绝）；
4. 关注 `rate-limit-per-minute`、`login-limit-per-minute`、`login-user-limit-per-minute`、`max-body-bytes`、`max-sse-clients` 限流项。登录失败同时按「解析后的客户端 IP」与「规范化用户名」两个维度计数，前者防单机爆破，后者防多 IP 分布式撞库。

## 8.4 HTTP API 端点清单

路径前缀 `/api`。鉴权：除登录/健康检查/语言端点外均需 Bearer token。以下为主要路由：

**认证与运维**

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/login` | 登录，返回 token / 用户名 / 权限 |
| POST | `/api/logout` | 登出 |
| GET | `/api/me` | 当前会话信息 |
| GET | `/api/metrics` | 运行健康度（需 `admin`；与 `/reports metrics` 共用 24 小时窗口、SLA 逾期口径与 TTL 缓存） |
| GET | `/api/sessions` | 活动会话视图（需 `admin`；只返回非密 id、账户名、权限、到期时间，不含 token） |
| POST | `/api/sessions/revoke` | 吊销指定会话（需 `admin`；body `{id}`，拒绝吊销自身，写 `WEB_SESSION_REVOKE` 审计） |
| GET | `/api/tasks` | 导出与维护任务状态（所有会话可读；普通会话仅见本人任务，`admin` 可见全部） |
| POST | `/api/stream-token` | 换取 SSE 短期 token |
| GET | `/api/turnstile` | 是否启用人机校验与 site key（登录前可用） |
| GET | `/api/health` | 健康检查（含版本），无需鉴权 |
| GET | `/api/i18n/languages` | 语言列表（登录前可用） |
| GET | `/api/i18n/{code}` | 指定语言字典（登录前可用，校验 code 防目录穿越） |

**数据读取**

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/bootstrap` | 控制台初始化数据；完整 `configKeys` 仅向 `config` 权限会话下发，其余会话仅返回 `publicConfig` 非敏感 UI 值，敏感项一律掩码 |
| GET | `/api/snapshot` | 仪表盘快照（受 `snapshot-limit` 限制） |
| GET | `/api/reports` | 举报列表（筛选/分页） |
| GET | `/api/reports/{id}` | 单条详情；有 `evidence` 权限时附带证据摘要 |
| GET | `/api/reports/{id}/full-evidence` | 完整证据（需 `evidence`） |
| GET | `/api/players` | 玩家目录 |
| GET | `/api/audit` | 操作日志（需 `admin`；支持 `?q=`、`?page=`、`?type=STAFF\|PLAYER\|WEB\|SYSTEM\|CONSOLE`、`?actor=`、`?action=`、`?from=`、`?to=`；时间与动作筛选在服务端异步执行，返回 `page` / `totalPages` / `totalItems` / `actions`） |
| GET | `/api/export` | 全量举报 CSV（需 `maintenance`；结果记入 `/api/tasks`） |

**举报操作**（均为 POST，按操作需不同权限）

| 路径 | 说明 | 权限 |
| --- | --- | --- |
| `/api/reports/{id}/claim` | 认领 | `admin` |
| `/api/reports/{id}/release` | 释放 | `admin` |
| `/api/reports/{id}/reopen` | 重开 | `close` |
| `/api/reports/{id}/delete` | 删除 | `delete` |
| `/api/reports/{id}/close` | 结案（body: `verdict`、`note`） | `close` |
| `/api/reports/{id}/assign` | 指派（body: `staff`） | `assign` |
| `/api/reports/{id}/transfer` | 转派（body: `staff`） | `assign` |
| `/api/reports/{id}/note` | 备注（body: `text`） | `admin` |
| `/api/reports/{id}/reply` | 管理员回复（body: `text`） | `admin` |
| `/api/reports/bulk-close` | 批量结案 | `close` |

**管理**

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET / POST / DELETE | `/api/watchlist` | 关注列表管理 |
| GET / POST | `/api/config*` | 配置的读取与在线编辑（需 `config`；敏感项以 `********` 掩码展示，提交掩码值被拒绝，审计日志不记录明文） |
| GET | `/api/config/backups` | 列出 config.yml 备份文件名，最新优先（需 `config`；返回 `{backups: [...]}`） |
| POST | `/api/config/restore` | 恢复备份（需 `config`；`{name: "latest"\|编号\|文件名, confirm: bool}`；`confirm=false` 返回 `CONFIRM_REQUIRED`，`confirm=true` 自动备份当前配置、原子恢复并重载，写 `WEB_CONFIG_RESTORE` 审计） |
| POST | `/api/maintenance/*` | 清理、备份等维护操作；执行结果记入 `/api/tasks` 并广播 `tasks` SSE 事件 |
| GET | `/api/agent` | Agent 状态、模型、工具目录、会话历史与待确认操作（需 `admin` 且 `web-api.agent.enabled=true`） |
| POST | `/api/agent/chat` | 发送自然语言指令 `{message, reset?}`；以 `/` 开头时自动转为命令执行，执行多轮工具调用并返回 `{reply, steps, history, pending}`（需 `admin`，按 `rate-limit-per-minute` 限流） |
| POST | `/api/agent/command` | 执行不依赖 LLM 的斜杠命令 `{command}`（需 `admin`，复用工具权限、二次确认、审计与撤回令牌） |
| POST | `/api/agent/confirm` | 批准或取消待确认破坏性操作 `{confirmId, confirm}`（需 `admin`，令牌单次有效并限时） |
| POST | `/api/agent/undo` | 执行工具轨迹中某次 AI 更改的撤回 `{undoId}`（需 `admin`，令牌单次有效，有效期由 `undo-ttl-seconds` 控制） |
| POST | `/api/agent/reset` | 清空当前会话历史、待确认令牌与撤回令牌 |
| GET | `/api/events` | SSE 实时事件流（需开启 `sse-enabled`；包含 `tasks` 任务状态变更事件） |

> HTTP 接口面向控制台自身，可能随 UI 演进调整。跨插件集成请使用稳定的 Java API（见 [09 开发者 API](09-api-events-extensions.md)）。

## 8.5 实时推送 SSE

- `/api/events` 保持长连接推送新举报、状态变化等事件，浏览器自动刷新。
- `sse-heartbeat-seconds`（默认 25）发送心跳穿透反向代理空闲超时。
- `max-sse-clients`（默认 25）限制并发连接，防止单账号耗尽 HTTP 工作线程。
- SSE 写入串行化到单独线程池，慢浏览器不会卡住服务器主线程。
- 关闭时 `WebSseHub.close()` 断开所有连接。

## 8.6 安全机制与线程模型

- **鉴权**：Bearer token；按权限逐端点校验（`require(session, permission)`）；审计、导出等高敏端点要求更高权限。
- **敏感配置**：`notifications.webhook.url`、`notifications.webhook.secondary-url`、`security.ip-hash-salt`、`network.shared-directory`、`web-api.agent.api-key` 在 `ConfigKeys` 中标记为 `secret`；聊天、GUI 与 Web 一律显示 `********`，`/api/config/set` 拒绝该占位值，审计日志仅记录 `<redacted>`。
- **限流**：单会话请求数、单客户端 IP 与单用户名双维度登录失败数、请求体大小上限；仅受信任代理的 `X-Forwarded-For` 生效。
- **输入校验**：id 解析、语言 code 防目录穿越、请求体大小、结论枚举校验。
- **并发正确性**：写路由在 `callOnMain` 内**重新读取**举报当前状态（`currentReport`），避免用 HTTP worker 上已过期的快照覆盖并发的 claim/close/reply。
- **线程隔离**：HTTP worker 不直接访问 Bukkit 状态或做文件 IO——状态写通过 `callOnMain`，存储读通过 future。
- **Turnstile**：fail-closed 人机校验，仅在开启时执行；使用独立 HttpClient（连接超时 5s）。
- **重载安全**：`WebAuth` 在监听器重建间复用，会话/临时密码不失效；凭据文件只在首次生成临时账号时写入。

## 8.7 AI 管理员助手（Agent）

增强层功能，**默认关闭**（`web-api.agent.enabled: false`）。关闭时入口只做一次开关判断并返回 `404 agent_disabled`，不创建 HTTP 客户端、不启动后台线程、不产生网络请求。开启后需配置 `base-url` 与 `model`（可选 `api-key`，已标记为 `secret`），兼容任何 OpenAI Chat Completions 接口（OpenAI、DeepSeek、Qwen、Ollama、vLLM、OpenRouter 等）。

- **安全边界**：所有 Agent 端点要求 `admin` 权限与三档访问权限叠加校验；`readonly` 仅可使用 8 个只读洞察工具，仅 `operator` 可使用非破坏性举报处置工具，`full` 可使用全部 23 个工具以及破坏性确认与撤回。远程接口仅允许 HTTPS，纯 HTTP 仅允许本机回环（127.0.0.0/8、localhost、::1），并屏蔽链路本地元数据地址与 URL 凭据。
- **工具集**：23 个工具覆盖只读分析（总览、举报检索/详情、玩家目录、关注列表、审计、配置、在线管理员）、举报处置（受理、释放、结案、重开、备注、回复、指派/转派、批量结案、关注/取消关注）与系统运维（配置修改、重载、过期清理、落盘备份）。每次调用都按会话权限逐项校验、校验参数长度与枚举，并复用服务层与异步审计日志（`WEB_AGENT_*`）。
- **多轮执行**：按 `max-tool-rounds` 上限循环执行工具调用，按 `max-context-messages` / `history-limit` 裁剪上下文，按 `max-prompt-chars` / `max-response-bytes` / `timeout-seconds` 限制输入与响应，按 `rate-limit-per-minute` 限流。
- **破坏性操作二次确认**：`require-confirm-destructive: true`（默认）时，删除举报、批量结案、配置修改、重载、过期清理与落盘备份不会在模型发起调用时直接执行，而是生成限时单次确认令牌，需管理员在聊天卡片中点击「确认执行」；取消或超期自动作废。
- **命令模式（无需模型）**：只要 `web-api.agent.enabled=true`，即使未配置 `base-url` 与 `model`，管理员也可在 AI 助手输入 `/` 命令直接执行全部 23 个工具，例如 `/help`、`/overview`、`/reports status=overdue`、`/report 128`、`/claim 128`、`/close 128 resolved 已警告`、`/watch ShadowFox`、`/setconfig server-name Survival`、`/purge 30`。命令由 `WebAgentCommands` 确定性解析（支持引号与 `key=value` 选项），仍逐项校验会话权限、参数与服务层规则，破坏性命令同样需要页面二次确认，已执行的可逆步骤同样显示「撤回」按钮。页面「命令速查」面板按权限列出命令语法，点击即可填入输入框；配置模型后自然语言与命令可混用。
- **AI 更改一键撤回**：对已成功执行且可逆的工具步骤（受理/释放/结案、指派/转派、关注/取消关注、批量结案、配置修改），轨迹行右侧显示「撤回」按钮。服务端在变更前保存逆操作快照，只向浏览器下发单次有效、与账号绑定的限时令牌（`undo-ttl-seconds`，默认 300 秒）；点击后按逆操作重新经过权限校验、参数校验、服务层、审计（`WEB_AGENT_UNDO`）与 SSE 广播。不可逆操作（备注、回复、重开、重载、过期清理、落盘备份）不显示撤回按钮。
- **主线程零 IO**：LLM 请求与工具查询在 HTTP 工作线程执行；Bukkit 状态写仍通过 `callOnMain` 调度，存储读取通过异步 future 等待，不阻塞服务器主线程。
