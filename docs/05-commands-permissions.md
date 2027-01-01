# 05 · 命令与权限

两条命令在 `plugin.yml` 中声明，并在 Paper/Folia 下由 `CommandRegistrar` 注册（含别名与运行时 `CommandMap` 回退）：

- `/report`，别名 `/rdreport`、`/jb`
- `/reports`，别名 `/reportdesk`、`/rd`

两条命令都实现了 `TabCompleter`，提供子命令、玩家名、举报 id、分类、配置键与取值补全。

## 5.1 玩家命令 `/report`

需 `reportdesk.report`（默认 true）。仅玩家可用；控制台执行会收到「仅玩家可用」提示。

| 用法 | 说明 |
| --- | --- |
| `/report` | 打开举报 GUI（开启基岩表单时基岩玩家打开原生表单；开启 `native-forms` 且客户端/服务端满足原生 Dialog 要求时打开 Java 原生自定义表单） |
| `/report <玩家>` | 进入分类选择（GUI 关闭时用默认分类直接提交空详情；开启 `native-forms` 且支持时优先原生举报表单） |
| `/report <玩家> <分类> <详情...>` | 直接提交；分类可用 ID 或别名，未识别时当作默认分类并把第二个参数并入详情 |
| `/report help` / `?` | 帮助（含 `/report native` 提示） |
| `/report status` / `list [页]` | 查看自己提交的举报（基岩玩家打开基岩历史表单；开启 `native-forms` 且支持时打开 Java 原生历史表单） |
| `/report history [all\|状态] [页]` | 分页查看自己的历史与统计；`history view\|info <id>` 查看单条 |
| `/report view <id>` / `info` | 查看自己的单条举报详情（仅举报人本人） |
| `/report reply <id> <内容...>` | 回复自己的举报对话 |
| `/report replies <id> [页]` / `thread` | 查看对话记录并标记为已读 |
| `/report cancel` | 取消当前聊天输入并清理 GUI 状态 |
| `/report native [玩家\|list] [页]`（别名 `form`、`dialog`） | 显式打开 Java 原生自定义表单（默认举报表单，`list` 打开我的举报分页表单）；需 `native-forms.enabled=true`、Paper 1.21.7+ API 与 Java 1.21.6+ 客户端，不满足时直接给出提示而不打开箱子 GUI |

- 历史状态 token：`open`、`claimed`、`resolved`、`rejected`、`duplicate`、`auto-closed`。
- `/report` 与 `/report reply` 各有独立的命令冷却（复用 `limits.command-cooldown-millis`），二者互不阻塞。
- 所有查询操作先检查 `repository.isReady()`，未就绪返回「加载中」。

## 5.2 管理员命令 `/reports`

需 `reportdesk.admin`（默认 op）。无参数且有 GUI 权限时打开管理台，否则显示帮助。

| 子命令 | 说明 | 主要权限 |
| --- | --- | --- |
| `help` | 完整帮助 | `reportdesk.admin` |
| `menu` / `gui` / `admin` | 打开管理 GUI（基岩管理员打开基岩队列表单；开启 `native-forms` 且支持时 Java 管理员打开原生队列） | `reportdesk.admin` |
| `list [筛选] [页]` | 举报列表与筛选/排序 | `reportdesk.admin` |
| `search <关键字...>` | 文本搜索（标题、详情、玩家、id 等字段） | `reportdesk.admin` |
| `view <id>` / `info` | 查看详情（GUI 或文本；开启 `native-forms` 且支持时打开原生处理详情表单） | `reportdesk.admin` |
| `claim <id>` | 认领未结举报 | `reportdesk.admin` |
| `release <id>` | 释放认领，回到 OPEN | `reportdesk.admin` |
| `assign <id> <管理员>` | 指派给在线管理员（幂等） | `reportdesk.admin.assign` |
| `transfer <id> <管理员>` | 转派认领（保留原认领时间；非认领者需 close 权限覆盖） | `reportdesk.admin.assign`（+ close 覆盖） |
| `close <id> <结论> [备注...]` | 结案；结论 `resolved/rejected/duplicate/insufficient` | `reportdesk.admin.close` |
| `reopen <id>` | 重开为 OPEN | `reportdesk.admin.close` |
| `tp <id>` | 传送到被举报玩家（Folia 区域安全；开启 `network.cross-server-teleport` 且目标在其他子服在线时先跨服切换再传送） | `reportdesk.admin` |
| `evidence <id>` | 异步读取并展示证据（需证据层开启） | `reportdesk.evidence` |
| `evidence export-movement <玩家>` | 异步导出在线玩家的有界轨迹采样为 JSON（需 `evidence.movement.enabled`；复用证据权限与保留策略） | `reportdesk.evidence` |
| `note <id> <内容...>` | 添加内部备注 | `reportdesk.admin` |
| `reply <id> <内容...>` | 以管理员身份回复 | `reportdesk.admin` |
| `replies <id> [页]` / `thread` | 查看对话记录 | `reportdesk.admin` |
| `delete <id>` | 删除举报 | `reportdesk.admin.delete` |
| `purge [天数]` | 清理过期数据（默认用 `reports.retention-days`） | `reportdesk.admin.delete` |
| `overdue [页]` | 超时举报列表（按优先级排序） | `reportdesk.admin` |
| `sla [天数]` | SLA 超时报告（按优先级/分类/管理员） | `reportdesk.admin` |
| `metrics` | 只读运行指标：近 24h 提交/关闭数、进行中/逾期数、存储与备份占用、审计行数、关注目标数（结果按 `metrics.health-cache-ttl-seconds` 缓存，主线程零 IO） | `reportdesk.admin` |
| `smart review [天数]` | 智能优先级复盘（需开启增强层） | `reportdesk.admin` |
| `bulk close <结论> <id...>` | 批量结案，受 `reports.bulk-max` 限制 | `reportdesk.admin.delete` |
| `bulk export [状态\|overdue]` | 批量导出 CSV | `reportdesk.admin` |
| `stats [天数 1-90]` | 统计面板与趋势 | `reportdesk.admin` |
| `export` | 导出全部举报为 CSV | `reportdesk.admin` |
| `audit [all\|staff\|player\|system\|console\|web] [页]` | 操作日志分页与角色筛选（别名 `log` / `activity`） | `reportdesk.admin` |
| `audit search <关键字...>` | 操作日志搜索 | `reportdesk.admin` |
| `audit export` | 操作日志导出 CSV（含 `actor_type` 列） | `reportdesk.admin` |
| `reload` | 重载插件 | `reportdesk.reload` |
| `update` | 手动检查更新 | `reportdesk.admin` |
| `config <list\|get\|set\|reset\|restore> [key\|backup] [value...]` | 在线查看/编辑配置与备份恢复 | `reportdesk.config` |
| `watch <玩家>` / `unwatch <玩家>` / `watching [页]` | 关注玩家 / 取消 / 列表 | `reportdesk.watch` |
| `network [status\|nodes\|find <玩家>\|sync]`（别名 `net`） | 群组服状态、活跃节点列表、跨服在线玩家查询与手动触发异步同步；需 `network.enabled: true`（`find` 在关闭时也可查本服在线玩家） | `reportdesk.admin` |
| `native [queue [页]\|list\|view <id>\|help]`（别名 `dialog`） | Java 原生表单管理工作台：未结队列分页、全部举报队列、按编号打开原生详情与操作表单（认领/释放/结案多选+备注表单/重开/回复）；需 `native-forms.enabled: true`、Paper 1.21.7+ Dialog API 与 Java 1.21.6+ 客户端；结案/重开另需 `reportdesk.admin.close` | `reportdesk.admin` |

**筛选 token（`list`）**：`all`、`mine`（自己认领）、`oldest`、`newest`、`priority`、`smart`、`overdue`、`priority:<low|normal|high|urgent>`、`cat:<分类ID>`、任意状态名，以及页号。

**`config` 用法**：

- `config list [查询] [页]`：分页列出可编辑的标量键。
- `config get <key>`：显示当前值、默认值、类型，结构性键会提示需重启。
- `config set <key> <value>` / `config reset <key>`：异步写入并热应用；结构项与不在 `ConfigKeys` 注册表中的键无法在线编辑。
- `config restore [latest\|编号\|备份名] [confirm]`：从 `backups/config-*.yml` 恢复配置；无参列出备份，`confirm` 二次确认；恢复前自动备份当前配置，恢复后自动 reload 并写 `CONFIG_RESTORE` 异步审计。

## 5.3 权限节点

在 `plugin.yml` 声明并由 `registerPermissions()` 兜底注册（`PermissionDefault`）：

| 权限 | 默认值 | 说明 |
| --- | --- | --- |
| `reportdesk.report` | `true` | 提交举报 |
| `reportdesk.admin` | `op` | 使用管理台与大部分管理命令 |
| `reportdesk.admin.close` | `op` | 结案、重开、转派覆盖 |
| `reportdesk.admin.assign` | `op` | 指派与转派 |
| `reportdesk.admin.delete` | `op` | 删除、批量结案、清理 |
| `reportdesk.notify` | `op` | 接收新举报通知（`notifications.staff.permission` 可改） |
| `reportdesk.evidence` | `op` | 读取证据 |
| `reportdesk.reload` | `op` | 重载插件 |
| `reportdesk.config` | `op` | 游戏内查看/编辑配置 |
| `reportdesk.watch` | `op` | 关注玩家 |
| `reportdesk.bypass.limits` | `false` | 绕过命令冷却、举报冷却、每日上限与同目标间隔 |
| `reportdesk.bypass.evidence` | `false` | 免于证据采集 |

> Web 控制台使用**独立的权限模型**（`admin`、`close`、`assign`、`delete`、`config`、`watch`、`evidence`、`maintenance`），与游戏内权限互不影响。详见 [08 Web 控制台](08-web-console.md)。

## 5.4 校验与限流

- 所有管理子命令先做权限检查（`require`/`hasPermission`），再做输入解析。
- `/report` 防刷：命令冷却 + 提交流水线的举报冷却/每日上限/同目标间隔/重复窗口/未结上限。
- 管理操作限流：`security.admin-cooldown-millis`（默认 300ms）；控制台等非玩家发送者不受每玩家冷却限制。
- 输入校验：目标名正则、详情长度与屏蔽词、备注长度、关键字、id 与页号解析失败都有明确提示。
- 管理员、玩家与系统操作统一写**异步操作日志**：管理侧通过 `plugin.audit(...)` / `auditActor(...)` / `logWeb(...)`，玩家侧通过 `logPlayer(...)` / `logPlayerView(...)` / `logPlayerRejected(...)`，系统自动化通过 `logSystem(...)`。各角色开关、查看类与被拒绝操作记录、详情长度上限均在 `audit.*` 配置中。
- 群组服子命令 `network` 的完整参数、跨服 `tp` 双端权限复核与 `network find` / `network sync` 审计说明见 [13 群组服支持](13-network.md)。
