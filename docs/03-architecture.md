# 03 · 系统架构

## 3.1 分层概览

ReportDesk 采用「入口装配 → 服务编排 → 纯领域逻辑 → 异步存储」的分层结构：

```
                 ┌─────────────────────────────────────────────┐
  交互层          │ /report  /reports  GUI  Web控制台  Bukkit事件 │
                 └───────────────┬─────────────────────────────┘
                                 │ 调用
                 ┌───────────────▼─────────────────────────────┐
  服务编排层      │ ReportService / NotificationService /        │
  (Bukkit 感知)   │ WebhookService / PunishmentService / ...      │
                 │  ——主线程执行，负责状态变更、事件、审计、通知  │
                 └───────┬───────────────────┬─────────────────┘
                         │                   │
                 ┌───────▼────────┐   ┌──────▼──────────────────┐
  纯领域层        │ ReportSubmission│   │ ReportRepository        │
  (无 Bukkit 依赖)│ Service/RateLimiter│  │ (内存索引 + 统计)       │
                 │ InputValidator/策略 │  │                         │
                 └────────────────┘   └─────────────────────────┘
                                 │
                 ┌───────────────▼─────────────────────────────┐
  存储层          │ FileStorage (单线程 executor, WAL+快照)       │
  (全异步)        │ AuditStorage (单线程 executor, append-only)   │
                 └─────────────────────────────────────────────┘
```

- **交互层**：命令、GUI、Web 与监听器都只做输入校验与结果呈现，状态变更委托给服务层。
- **服务编排层**：`ReportService` 是核心，任何写操作都经过它，因此冷却、校验、审计、通知与生命周期事件与所有入口（命令/GUI/API/Web）完全一致。`ReportDeskPlugin` 自身也实现 `ReportDeskAPI`，暴露一组审计与配置门面方法。
- **纯领域层**：`core` 包内的提交流水线、限流器、校验器、策略与统计是无 Bukkit 依赖的纯 Java，可脱离服务端单测（约 70 个测试类中大量针对此层）。
- **存储层**：`FileStorage` 与 `AuditStorage` 各自持有专用单线程守护线程池，主线程只操作内存仓库，所有读写返回 `CompletableFuture`。

## 3.2 入口与服务装配

`ReportDeskPlugin#onEnable()` 按固定顺序装配：

1. `saveDefaultResources()`：保存默认 `config.yml` 与 12 个语言文件；`ensureConfigDefaults()` 为旧安装补齐缺失的 `web-api` / `update-check` / `network` 键（只写缺失项，不覆盖管理员已改的值）。
2. `loadConfiguration()`：`reloadConfig()` + `ConfigLoader` 校验 + 加载消息。
3. 创建 `ReportRepository`（内存索引）、`FileStorage`、`AuditStorage`。
4. `rebuildCoreServices()`：构建 `InputValidator`、`RateLimiter`（用仓库数据 seed）、`ReportSubmissionService`。
5. 依次创建证据、Webhook、离线通知、观察名单、配置编辑、调度适配、通知与各 SPI 注册表、公开 API、处罚、后处理、聊天输入、自动检测、维护、`ReportService`、指派服务、GUI、视图服务、基岩表单桥接、语言解析器。
6. 预热 12 种语言的消息缓存（后台线程），使玩家首次进服不触发文件 IO。
7. `registerPermissions()` / `registerCommands()`：注册权限与命令（含别名与 `CommandMap` 回退）。
8. `registerBaseListeners()`：只注册基础监听器——`ChatInputListener`、`PlayerSessionListener`、`GuiClickListener`。
9. `applyEvidenceListeners()`：按开关注册可选证据监听器（见下）。
10. `scheduleTasks()`：按开关注册后台任务。
11. `loadData()`：异步加载举报数据并 seed 仓库与限流器。
12. 加载离线通知、观察名单、配置编辑器；启动 Web API、bStats、更新检查。

**重载路径**（`reloadAll()` / `applyConfig()`）重新走配置加载、服务重建、监听器重排、任务重排、Web 监听器延迟重建（延后 20 tick 以让在途 HTTP 响应完成），并刷新 bStats 与更新检查。`WebAuth` 实例在监听器重建间复用，会话不丢失。

## 3.3 监听器注册策略（性能红线）

基础功能**只注册三个监听器**，与高频事件无关：

- `ChatInputListener`：处理 GUI 流程中的聊天输入（取消、超时）。
- `PlayerSessionListener`：处理进服/退服（语言探测、离线通知补发、清理每玩家状态）。
- `GuiClickListener`：处理 Inventory 点击。

可选证据监听器在 `applyEvidenceListeners()` 中按配置**按需注册**，重载时先 `HandlerList.unregisterAll` 再重建：

- `BlockBreakEvidenceListener`：仅当 `evidence.enabled && evidence.block-break.enabled` 时注册；事件内只做轻量采集与入队。
- `MovementEvidenceListener`：仅当 `evidence.enabled && evidence.movement.enabled` 时注册；监听器第一行判断开关，`false` 立即返回。
- `ChatEvidenceListener`：仅当 `evidence.enabled && evidence.capture.chat-log` 时注册。

> 关闭状态下 `applyEvidenceListeners()` 在 `if (!config.evidence().enabled()) return;` 处直接返回，不注册任何监听器，也没有后台轮询开销。

## 3.4 线程模型

| 关注点 | 规则 |
| --- | --- |
| 写操作（命令/GUI/API/Web） | 服务层在主线程执行 Bukkit 状态读写 |
| API `actions()` | 主线程调用则内联执行；其它线程自动调度回主线程，Future 在主线程完成 |
| API `queries()` | 只读内存快照，任意线程安全 |
| 存储读写 | `FileStorage` / `AuditStorage` 各自单线程 executor，主线程拿到的是 `CompletableFuture` |
| Web HTTP worker | 不直接访问 Bukkit 状态；通过 `callOnMain` 包装；存储读走 future |
| 后台任务 | 维护、超时检查、自动检测、SLA 周报均异步调度 |
| 关闭 | 依次停 Web、审计、bStats、更新检查、任务、聊天输入、证据，随后关闭群组服网络运行时（`networkService.shutdown()` 排空同步日志写队列），最后 `reportService.flush()` 把 WAL 合并进快照，再关闭存储 executor（等待 `storage.shutdown-timeout-seconds`） |

**GUI/命令异步回调**：`ReportsCommand#runOnMain` 把存储 future 的回调调度回主线程再发消息，避免跨线程调用 Bukkit API。

## 3.5 Folia 适配

`util.TaskScheduler` 是统一调度适配器：

- Paper/Spigot：所有任务走 `Bukkit.getScheduler()` 主线程。
- Folia（区域线程核心）：通过**反射**探测 `server.getRegionScheduler()`；实体相关任务（`forPlayer` / `forEntity`）路由到实体所属区域线程。
- 探测完全反射实现，无编译期 Folia 依赖；任何一步失败都安全降级到传统调度器。
- 重载方法选择优先匹配 `Runnable` 参数签名，避免误选 `Callable` 重载导致整条 Folia 路径静默降级。
- 实例：`/reports tp` 在 Folia 上先在目标区域读取位置与在线状态，再在管理员区域执行传送；`paper-plugin.yml` 带 `folia-supported: true`。

## 3.6 后台任务

`scheduleTasks()` 按开关注册并统一在 `cancelTasks()` 中取消：

| 任务 | 触发条件 | 周期 | 作用 |
| --- | --- | --- | --- |
| 聊天输入过期 | 始终 | 20 tick | `chatInput.expire()` 清理超时输入 |
| 维护任务 | 始终 | `reports.maintenance-interval-minutes`（最小 1 分钟） | 自动关闭、保留清理、审计/证据清理 |
| 超时检查 | `reports.priority.enabled && overdue-alert-enabled` | `overdue-check-minutes` | 对超时未结举报提醒在线管理员（每条仅一次） |
| 自动检测 | `evidence.enabled && auto-detect.enabled && (block-break 或 chat-spam)` | `check-interval-seconds` | 高频破坏/刷屏采样分析 |
| SLA 周报 | `notifications.sla.weekly-enabled && webhook.enabled` | `interval-hours`（默认 168） | 推送超时统计摘要到 Webhook |

## 3.7 数据加载与就绪

- `loadReports()` 异步读取快照并回放 WAL，然后 `repository.seed(loaded)` 与 `rateLimiter.seed(loaded)`。
- `repository.isReady()` 在各命令中被检查；未就绪时向玩家返回「加载中」提示，避免操作空索引。
- `ReportRepository#seed` 用 `putIfAbsent` 合并，保留加载完成前已由自动检测等创建的举报，并把 `nextId` 推进到最大值之后。

## 3.8 Web 控制台生命周期

- 仅当 `web-api.enabled` 为 true 才创建服务器；关闭时零线程、零 socket、零监听器。
- 复用 `WebAuth` 实例使重载不登出浏览器会话；`WebApiServer#stop()` 不撤销会话，统一在 `onDisable()` 撤销。
- 静态页面从 Jar 内 `web/index.html` 读取并缓存；缺失时返回占位页并每分钟告警一次（热替换场景可自恢复）。
