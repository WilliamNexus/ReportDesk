# ReportDesk 路线图（Roadmap）

> **版本基准**：`v1.0.0`（以 `build.gradle.kts`、`paper-plugin.yml`、`plugin.yml` 为准）
> **最近修订**：2026-12-12 · **维护人**：项目维护者
> **状态图例**：✅ 已交付（计入 1.0.0 基线） · 🔧 进行中 · ⬜ 规划中 · ⏸ 条件触发（不排期） · ❌ 明确不做
>
> 相关文档：[README.md](README.md) · [CHANGELOG.md](CHANGELOG.md) · [技术文档目录](docs/README.md) · [开发硬约束 AGENTS.md](AGENTS.md)

---

## 1. 愿景与不变量

ReportDesk 的目标不是「再做一个举报表单」，而是：**在不拖慢服务器的前提下，让每一条举报都有一个可追溯的结局**。路线图中任何条目都必须同时满足以下不变量，违反者不进入开发：

1. **主线程不碰 IO**：文件、审计、导出与统计落异步执行器；Bukkit 状态读写回主线程，Folia 走区域调度器。
2. **业务阈值全部进 `config.yml`**：代码中不写业务魔法数，配置有默认值与非法值回退。
3. **增强层默认关闭**：证据采集、轨迹采样、自动检测、联动处罚、结案后处理、基岩表单等默认 `false`；关闭时入口一次判断直接返回。
4. **基础功能不注册高频事件**：`BlockBreakEvent` / `PlayerMoveEvent` 只允许出现在增强层，且按需注册。
5. **兼容底线不动**：Java 17+，`api-version: '1.20'`，Spigot / Paper / Purpur / Leaves / Folia 1.20+。
6. **发布纪律**：`./gradlew test build` 全绿 → 更新 `CHANGELOG.md` → 提交推送，顺序不可颠倒（见 `AGENTS.md`）。

范围边界：**默认单服闭环、文件存储、人工裁决**（可选开启基于共享目录的群组服同步，见 `docs/13-network.md`）。本路线图只列尚未交付或需要持续投入的工作；已交付能力统一放在下一节，不再作为「待办」重复维护。

---

## 2. 当前基线：v1.0.0（已交付）

| 能力域 | 已交付内容 | 查证入口 |
| --- | --- | --- |
| 玩家与管理流程 | `/report` / `/reports` 双命令、Inventory GUI、状态流转、认领/指派/转派、对话、批量结案与导出、优先级与 SLA | [README](README.md#功能总览) · [docs/05](docs/05-commands-permissions.md) |
| 数据与运维 | WAL + 快照（schema v2，兼容 v1）、异步审计、备份轮转、统计/SLA/趋势报表、CSV 安全导出 | [docs/07](docs/07-storage-and-data.md) |
| Web 控制台 | 内嵌单页应用、SSE 实时推送、Bearer token 与独立权限模型、配置编辑、维护与审计 | [docs/08](docs/08-web-console.md) |
| 扩展与生态 | `com.reportdesk.api` 契约 `1.0`、12 个生命周期事件、6 类 SPI、稳定 `ActionStatus` | [docs/09](docs/09-api-events-extensions.md) |
| 国际化与增强层 | 12 种内置语言、按玩家语言渲染；证据/检测/处罚/智能优先级等增强功能（默认关） | [docs/10](docs/10-internationalization.md) · [docs/11](docs/11-enhancements.md) |
| 质量与兼容 | 约 70 个测试类、API 表面与 GUI 二进制兼容守护、依赖重定位后的单 Jar | [CHANGELOG.md](CHANGELOG.md) |

> 旧版路线图中以「待办」出现的指派转派、SLA 报表、审计检索、智能分复盘、批量操作、Webhook 分流、事件与 SPI、趋势图、Leaves 支持、结案后处理面板等，均已在 1.0.0 交付，本文件不再重复列出。

---

## 3. 版本策略

- **语义化版本 2.0.0**：`x.y.z` = 主版本.次版本.修订号。
  - `1.0.x`：仅修复缺陷、文档与安全加固，不改变存储格式与 API 契约。
  - `1.1.x`：向后兼容的新能力，配置只增键、不改既有键语义；`reports.json` v2 必须继续可读。
  - `2.0.0`：破坏性变更（存储格式、API 契约或命令语义不兼容），必须先落地 R5 数据迁移框架。
- **API 契约**：`com.reportdesk.api` 保持 `API_VERSION = 1.0` 直至 2.0.0；实现类可重构，接口不可随意增删或改签名。
- **配置兼容**：新增键必须有默认值；重命名键需保留旧键至少一个次版本并告警。
- **发布出口**：每个版本都必须满足 `./gradlew test build` 全绿、`CHANGELOG.md` 按 Keep a Changelog 1.1.0 记录、测试服（Paper 1.21.11）实测核心流程。

---

## 4. 路线图总览

| ID | 条目 | 用户价值 | 目标版本 | 优先级 | 依赖 | 状态 |
| --- | --- | --- | --- | --- | --- | --- |
| R1 | 运维可观测性 `/reports metrics` | 不开文件即可回答「服务器现在健康吗」 | 1.1.0 | P1 | 无 | ✅ |
| R2 | 配置备份恢复 | 补上 `config-editor` 的「恢复」半步 | 1.1.x | P2 | 无 | ✅ |
| R3 | 头颅右键举报入口 | 让举报从「记命令」变成「点物品」 | 1.1.x | P2 | R8 的事件契约 | ✅ |
| R4 | 轨迹字段增强与 JSON 导出 | 把证据交给外部工具做可视化 | 1.1.x | P2 | 无 | ✅ |
| R5 | 数据迁移框架 | 为首个破坏性 schema 变更做准备 | 条件触发 | P0（触发后） | 无 | ⏸ |
| R6 | Web 控制台精细化 | 让高负载服的审核与审计更顺手 | 1.2.0 | P2 | R1 的指标口径 | ✅ |
| R7 | 本地化与可访问性 | 降低多语言服与键盘用户的门槛 | 1.2.0 | P2 | 社区贡献 | ✅ |
| R8 | 开发者契约守护与示例 | 让第三方集成不猜 API 用法 | 1.1.0 | P1 | 无 | ✅ |
| E1 | `GuiService` 拆分 | 降低 6000 行单文件的维护与回归成本 | 持续 | P1 | 无 | ✅ |
| E2 | `ReportsCommand` 拆分 | 子命令隔离，减少误改互相影响 | 持续 | P2 | 无 | ✅ |
| E3 | 回归与性能基准 | 让「主线程不 IO」可被持续验证 | 持续 | P1 | 无 | ✅ |

> 优先级含义：**P0** = 阻断发布或触发即做；**P1** = 当前周期应完成；**P2** = 有明确需求后按排期做。每个条目独立可交付，不捆绑发布。

---

## 5. 详细条目

### R1 · 运维可观测性 `/reports metrics`（1.1.0，P1）

> **状态**：✅ 已于 1.5.0 交付。证据：`HealthMetricsService`（异步聚合 + TTL 缓存，TTL 键 `metrics.health-cache-ttl-seconds`）、`ReportsCommand#metrics`、`AuditStorage#countLines`、`HealthMetricsServiceTest`（4 测试）、`AuditStorageTest#countLinesCountsEveryAppendedEntry`；逾期口径与 `SlaStats.compute` 交叉断言一致。

- **动机**：`MetricsService` 已存在但仅承担匿名用量统计；服主无法用一条只读命令查看举报系统的实时健康度。
- **范围**：近 24 小时提交/关闭数、当前逾期数、存储占用（`reports.json` / WAL / 备份 / 审计目录）、审计行数、关注人数；只读、带 TTL 缓存；权限复用 `reportdesk.admin`。
- **验收**：
  - 主线程零 IO、零全表扫描；缓存 TTL 由 `config.yml` 提供（不硬编码）。
  - 无权限执行被拒绝；两次连续调用只触发一次全量聚合（缓存命中可测）。
  - 输出口径与 `/reports stats`、`/reports sla` 一致，不产生新的统计定义。
- **风险**：统计口径漂移；实现时复用 `ReportViewService` / `SlaStats` 的既有聚合入口，不另起一套。

### R2 · 配置备份恢复（1.1.x，P2）

> **状态**：✅ 已于 1.7.0 交付。证据：`ConfigEditService#restore`、`FileStorage#listConfigBackups/readConfigBackup/restoreConfigBackup`（仅接受纯备份文件名、拒绝绝对路径与 `..`；恢复前自动备份、原子写入）、`ReportsCommand#configRestore`（`reportdesk.config` + 二次确认 + `CONFIG_RESTORE` 异步审计）、Web `GET /api/config/backups` + `POST /api/config/restore` 与「配置中心」恢复按钮；回归测试 `ConfigBackupRestoreTest`（4）与 `ConfigRestoreTokenTest`（5）。

- **动机**：`ConfigEditService` 已在保存前自动备份，但缺少「恢复」这半步，误改后仍需手工编辑 YAML。
- **范围**：`/reports config restore [latest|<编号>]` 与 Web「配置」页按钮；恢复前再自动备份一次；破坏性二次确认；恢复完成自动 reload；保留 YAML 注释、行尾注释与键顺序。
- **验收**：
  - 单测覆盖「弄脏当前配置 → 恢复 → 逐 key 校验」与「恢复失败原文件不变」。
  - 备份编号与目录解析拒绝绝对路径与 `..`（沿用现有路径校验）。
  - 恢复动作写异步审计，权限复用 `reportdesk.config`。

### R3 · 头颅右键举报入口（1.1.x，P2，增强层）

> **状态**：✅ 已于 1.8.0 交付。证据：`ReportEntryHeadListener`（仅 `InventoryClickEvent` 右键，第一行判断 `gui.report-entry-head.enabled`，默认 `false` 时不注册监听器）；PDC 标记 `reportdesk:report_entry_head`（BYTE=1），点击复用 `GuiService#beginReport` → `ReportService.submit` 共享冷却/限流/校验；文案键 `report.head-entry-gui-disabled` 同步至 12 个语言包；回归测试 `ReportEntryHeadTest`（3）。

- **动机**：举报不应只有命令一种入口；同时要避免「发放特殊物品」带来的复制与管理成本。
- **范围**：右键带有明确 meta 标记的头颅/物品时打开目标选择；复用 `ReportService.submit`，与 `/report` 共享冷却、限流与校验；独立开关 `gui.report-entry-head.enabled`（默认 `false`）。
- **验收**：
  - 仅使用 `InventoryClickEvent`，不注册高频事件；开关关闭时不注册监听器。
  - 复制物品不能绕过冷却与目标校验；入口关闭时行为与未安装该功能完全一致。
  - 新增文案键同步进入 `MessageKeys` 与全部 12 个 `lang/*.yml`，`MessagesTest` 全绿。

### R4 · 轨迹字段增强与 JSON 导出（1.1.x，P2，增强层）

> **状态**：✅ 已于 1.9.0 交付。证据：`evidence.movement.extra-fields.enabled`（默认 `false`，独立有界队列存储 `yaw` / `pitch` / `velocity`，默认 `MoveSample` 字段与内存占用不变）；`/reports evidence export-movement <player>` 异步导出 JSON 至 `data/export/movement-*.json`，复用 `reportdesk.evidence` 权限与 `evidence.retention-days` 保留策略；`MovementExport.parse()` 对缺失/损坏文件返回空文档且导出不含明文 IP；回归测试 `MovementExportTest`（3）与 `MovementExportStorageTest`（3）。

- **动机**：当前 `MoveSample` 仅记录时间、世界与 xyz/isOnGround，不足以支撑外部工具做行为分析。
- **范围**：可选增加 `yaw` / `pitch` / `velocity`（默认关，独立开关）；轨迹数据异步导出 JSON 到导出目录，复用证据权限与保留策略。
- **验收**：默认采样字段与内存占用不变；主线程零 IO；文件缺失或损坏时返回空而不抛异常；导出内容不含明文 IP 等敏感字段。
- **已明确不做**：GUI 内「准星 + 路径」逐帧回放——54 格静态 GUI 承载不了连续动画，且违反主线程约束；可视化交给外部工具。

### R5 · 数据迁移框架（条件触发，不提前排期）

- **触发条件**：出现第一个需要**删除字段、改变字段语义或升级 `schema` v2 → v3** 的需求时立即启动；当前的「新字段带默认值」约定（v1 → v2 已验证）继续沿用，不提前造框架。
- **范围**：`reports.json` 的 `schema` 驱动注册式迁移链；每步幂等、可单测；迁移前备份到 `backups/pre-migrate-*`；失败回滚且插件保持可用。
- **验收**：`FileStorageTest` 覆盖 v1/v2/v3 fixture 回放；备份保留数量与超时参数进 `config.yml`；迁移过程不阻塞主线程。

### R6 · Web 控制台精细化（1.2.0，P2）

> **状态**：✅ 已于 1.10.0 交付。证据：`AuditQuery` + `AuditStorage#query` 与 `GET /api/audit` 支持时间范围/操作人/角色/动作/关键字服务端多维筛选分页；`GET /api/sessions` + `POST /api/sessions/revoke` 提供非密会话视图与吊销（禁止自吊销，写 `WEB_SESSION_REVOKE` 审计）；`WebTaskRegistry` + `GET /api/tasks` 与 `tasks` SSE 事件回显导出/维护任务状态（容量由 `web-api.task-history-limit` 控制，默认 50）；`GET /api/metrics` 复用 `HealthMetricsService#snapshot()` 与 R1 的 24 小时窗口/SLA 逾期口径/TTL 缓存；受限账号对无权限面板独立降级；默认绑定 `127.0.0.1` 与限流参数保持不变；`docs/08`、`docs/06` 同步；新增 15 个回归测试，全量 603 测试通过。

- **动机**：高负载服需要更快定位问题举报，且需要看到异步任务的真实结果。
- **范围**：审计按时间/操作者/动作多维筛选；会话管理视图；导出与维护任务的状态反馈；沿用 R1 的指标口径展示健康度。
- **验收**：HTTP 端点变更同步写入 `docs/08-web-console.md`；受限账号访问无权限接口时界面自动降级而非整体 403；默认仍只绑定 `127.0.0.1`，限流参数继续从 `config.yml` 读取。
- **边界**：不拆出独立前端工程、不引入前端构建链，控制台继续随 Jar 发布。

### R7 · 本地化与可访问性（1.2.0，P2）

> **状态**：✅ 已于 1.11.0 交付。证据：`docs/10` 新增繁简回退规则表、语言包贡献/校验流程与「不新增私有语言键」约束；`LanguageFallbackRulesTest`（4）固化繁体/简体归一化、Web 与游戏内一致性及玩家语言探测零主线程文件 IO；Web 控制台提升深浅主题 `--text-2`/`--text-3` 对比度至 WCAG AA，统一 `:focus-visible` 焦点环、导航 `aria-current`、对话框焦点移入/恢复/Tab 循环与 `prefers-reduced-motion`；R6 新增的 35 条界面文案同步至 12 个 `web.*` 字典；`WebR7AccessibilityTest`（4）守护上述约束，`MessagesTest` 与 `WebPanelI18nTest` 全语言结构校验通过，全量 611 测试通过。

- **动机**：12 种语言已覆盖主要人群，但贡献流程与界面可访问性仍可改善。
- **范围**：语言包贡献与校验流程文档化；繁体/简体回退规则固化；Web 控制台提升对比度与键盘可操作性；不新增私有语言键。
- **验收**：语言包键覆盖完整，`MessagesTest` 的全语言结构校验通过；玩家语言探测不在主线程读文件；界面改动不破坏现有浅色/深色主题。

### R8 · 开发者契约守护与示例（1.1.0，P1）

> **状态**：✅ 已于 1.6.0 交付。证据：`examples/sample-integration/` 独立 Gradle 子项目（随 `./gradlew test build` 编译并产出 `ReportDeskSampleIntegration-1.6.0.jar`，覆盖获取 API/只读查询/异步写入/SPI 注册/事件监听五类接触点）；`ApiSurfaceGuardTest` 新增 `sampleIntegrationPluginShipsAndTouchesOnlyThePublicSurface`；`docs/09` 新增 §9.8 线程与失败处理注意事项；`API_VERSION` 保持 `1.0`。

- **动机**：API 表面已有守护测试与完整文档，但缺少一个可编译的最小集成示例，第三方常直接依赖内部实现类。
- **范围**：随仓库提供最小示例插件（获取 API、只读查询、异步写入、注册一个 SPI、监听一个事件）；补充 `docs/09` 的线程与失败处理注意事项；扩展 `ApiSurfaceGuardTest` 覆盖新增契约。
- **验收**：示例随 `./gradlew test build` 编译通过；`API_VERSION` 在 1.x 内不变；事件取消与 `ActionResult` 失败路径有回归测试。

---

## 6. 技术债与工程健康（与版本条目并行）

| 编号 | 现状（2026-12-12 实测） | 目标 | 约束 |
| --- | --- | --- | --- |
| E1 | `GuiService.java` 约 6000 行 | 按「玩家流程 / 管理流程 / 配置与增强面板」拆分，主文件降到 2000 行以内 | ✅ 已于 1.12.0 交付：`GuiService.java` 降至 1423 行，拆出 5 个协作类；逐方法体与原始实现 token 级等价；`GuiSplitStructureTest`（3）与 `GuiBinaryCompatibilityTest` 全绿 |
| E2 | `ReportsCommand.java` 约 2800 行 | 每个子命令一个 handler，统一参数校验、权限、限流入口 | ✅ 已于 1.13.0 交付：主文件 3482 → 376 行，拆出共享支撑基类与 6 组子命令处理器；权限/限流/校验统一经 `ReportsCommandSupport`，共享同一冷却表；`ReportsCommandSplitTest`（4）全绿 |
| E3 | 已有约 70 个测试类 | 持续补齐高价值回归：WAL 损坏恢复、Folia 调度、`InventoryView` 兼容、Web 权限矩阵、更新检查降级 | ✅ 已于 1.14.0 交付本轮基线：新增 5 个测试类共 14 个回归/基准用例（主线程 IO 字节码边界、WAL 截断与损坏行恢复、Web 权限矩阵、Folia/更新检查降级、5000 条举报内存性能基准）；全量 632 测试通过，所有断言有实值校验 |

> 技术债不单独发布。每次重构只做一件可独立回滚的事，并在 `CHANGELOG.md` 以 `Changed` 分类记录。

---

## 7. 明确不做（保持边界）

- **不引入数据库**：存储继续走 WAL + JSON 快照，保留「拷一个目录就能迁移」的运维特性。
- **不引入跨服数据库型集中存储**：默认单服内闭环；群组服跨服同步仅通过可选开启的 `network.enabled` 与共享目录追加式日志实现（见 `docs/13-network.md`），仍不引入 MySQL/Redis。
- **不自动处罚**：自动检测只报告或提醒，处罚必须由管理员结案后按 `punishments` / `post-process` 模板执行。
- **不做 1.20 以下兼容**：`api-version` 锁 `'1.20'`，不下探。
- **不做 GUI 逐帧动画回放**：见 R4。
- **不做独立前端仓库与构建链**：Web 控制台继续作为 Jar 内嵌资源发布。
- **不做语言文件监听热加载**：`/reports reload` 已覆盖需求，文件监听在 Windows 上不可靠。
- **不做「管理发放举报按钮物品」**：成本高、可复制，收益边际。

---

## 8. 风险与缓解

| 风险 | 影响 | 缓解措施 |
| --- | --- | --- |
| 服务端核心持续演进（Paper 1.21 起 `InventoryView` 改为接口） | GUI 在升级后崩溃 | 统一用 `InventoryEvent#getInventory()`；`GuiBinaryCompatibilityTest` 守护；升级前在 Paper 1.21.11 测试服回归 |
| Folia 区域线程语义 | 跨区域调度违规、数据竞争 | 反射探测区域调度器；写操作统一回主线程/区域线程；主线程零 IO 由 E3 测试守护 |
| 增强层长期开启后的性能与内存 | 高频采样拖慢服务器 | 全部默认关；入口单次开关短路；采样队列有界且阈值进配置；关闭路径可测 |
| Web 控制台暴露到公网 | 越权访问与数据泄露 | 默认 `127.0.0.1`；固定账号 + HTTPS 反代 + IP 限制；Bearer token 不进 URL；Turnstile fail-closed；限流参数进配置 |
| 数据文件长期增长 | 启动与合并变慢 | WAL 压缩条数/间隔、备份数量、审计保留天数与大小上限均在 `config.yml`；R1 提供可视化观测 |
| 社区需求超出边界 | 范围失控、质量下降 | 第 7 节「明确不做」作为评审清单；新增条目必须有动机、验收标准和配置开关 |

---

## 9. 里程碑与出口条件

| 里程碑 | 范围 | 出口条件 |
| --- | --- | --- |
| M0 · 基线 | v1.0.0 已发布 | 已完成：核心流程、Web、API、12 语言、增强层与异步存储全绿 |
| M1 · 可观测与契约（1.1.0） | R1、R8、E1/E2 第一阶段 | 两条命令口径一致；示例工程随构建编译；`./gradlew test build` 全绿 |
| M2 · 入口与数据（1.1.x） | R2、R3、R4 | 三项均可独立开关；默认关闭时行为零变化；12 语言同步 |
| M3 · 平台与体验（1.2.0） | R6、R7 | Web 权限矩阵与语言结构校验全绿；文档同步更新 |
| 条件里程碑 | R5 | 仅在破坏性 schema 变更触发时启动，先迁移后改模型 |

> **完成定义（DoD）**：功能与测试完成 → `./gradlew test build` 通过 → `CHANGELOG.md` 追加记录 → `git commit` 并推送 → 新 Jar 部署到 Paper 1.21.11 测试服实测。删除测试服插件数据目录或旧版 Jar 前，先确认服务器未运行并征得用户同意。

---

## 10. 维护约定

1. 状态变化只改条目前缀，并在对应条目下补一行证据（类名、测试名或提交号）；未验证的完成不得标 ✅。
2. 新增条目必须写清**动机、范围、验收、依赖**；无法写出验收标准的想法先放进讨论，不进路线图。
3. 版本发布后，把已交付条目从总览表移入第 2 节「当前基线」，并在 `CHANGELOG.md` 留痕；本文件始终只描述未来工作。
4. 路线图变更同代码变更一样遵循 `AGENTS.md`：测试通过 → 更新日志 → 提交推送，工作树不得残留未提交改动。
5. 任何条目与 `AGENTS.md` 红线冲突时，以 `AGENTS.md` 为准并直接修改本文件。

### 修订记录

| 日期 | 修订 | 说明 |
| --- | --- | --- |
| 2027-01-01 | R1 标记 ✅ | `/reports metrics` 于 1.5.0 交付：异步聚合、TTL 缓存进配置、口径复用既有统计，测试全绿。 |
| 2027-01-01 | R8 标记 ✅ | 示例插件工程于 1.6.0 交付：`examples/sample-integration` 子项目随主构建编译，`ApiSurfaceGuardTest` 守护契约，`docs/09` 补线程与失败处理。 |
| 2027-01-01 | R2 标记 ✅ | 配置备份恢复于 1.7.0 交付：命令 + Web 双入口、二次确认、自动备份与重载、路径校验、异步审计与 9 个回归测试。 |
| 2027-01-01 | R3 标记 ✅ | 标记物品右键入口于 1.8.0 交付：默认关、仅 InventoryClickEvent、复用 GUI/ReportService 校验，3 个回归测试。 |
| 2027-01-01 | E3 标记 ✅ | 回归与性能基准于 1.14.0 交付本轮基线：主线程 IO 字节码边界、WAL 截断/损坏行恢复、Web 权限矩阵、Folia/更新检查降级守卫与 5000 条举报内存基准，新增 5 类 14 个测试。 |
| 2027-01-01 | E2 标记 ✅ | `ReportsCommand` 拆分于 1.13.0 交付：主文件 3482 → 376 行，拆出 `ReportsCommandSupport` 与 6 个职责处理器；统一权限/限流/参数校验入口且共享冷却表，逐类方法体 token 级等价，`ReportsCommandSplitTest`（4）守护。 |
| 2027-01-01 | E1 标记 ✅ | `GuiService` 拆分于 1.12.0 交付：主文件 5969 → 1423 行，拆出玩家举报、管理队列、管理详情、玩家历史与后处理 5 个协作类；公开方法面与逐方法体语义不变，`GuiSplitStructureTest`（3）守护规模、公开签名与 1.20/1.21 二进制兼容。 |
| 2027-01-01 | R7 标记 ✅ | 本地化与可访问性于 1.11.0 交付：繁简回退固化、贡献与校验文档化、对比度与键盘焦点增强、35 条界面文案同步 12 语言，8 个回归测试。 |
| 2027-01-01 | R6 标记 ✅ | Web 控制台精细化于 1.10.0 交付：审计多维筛选、会话管理、任务状态回显、R1 同源健康度与受限账号降级，15 个回归测试。 |
| 2027-01-01 | R4 标记 ✅ | 轨迹扩展字段与 JSON 导出于 1.9.0 交付：默认关独立队列、异步导出、复用证据权限与保留策略，6 个回归测试。 |
| 2026-12-12 | 全文重写 | 对齐 v1.0.0 实际交付状态；删除已交付条目与过时表述（如「不做网页管理面板」「BStats 默认关」）；改为按版本/优先级组织，并为每项补充验收与边界。 |
