# 07 · 存储与数据管理

所有持久化都在专用单线程 executor 上异步执行，主线程只操作内存仓库。本章说明数据布局、写入机制、审计、证据、备份、导出与清理。

## 7.1 数据目录结构

启动后 `plugins/ReportDesk/` 下会形成：

```
plugins/ReportDesk/
├── config.yml                       # 主配置
├── lang/                            # 12 个语言文件
├── data/                            # storage.directory 指定，默认 data
│   ├── reports.json                 # 举报全量快照（schema v2）
│   ├── reports.log                  # 写前日志 WAL（合并后删除）
│   ├── pending-notices.json         # 离线通知暂存
│   ├── watchlist.json               # 关注列表
│   ├── evidence/                    # 证据快照（evidence-<id>.json）
│   │   └── evidence-<id>.json
│   ├── backups/                     # 快照与配置备份
│   │   ├── reports-<时间戳>.json
│   │   └── config-<时间戳>.yml
│   └── export/                      # CSV 导出
│       ├── reports-<时间戳>.csv
│       └── audit-export-<时间戳>.csv
├── audit/                           # 操作日志（独立于 data 目录）
│   └── audit-YYYY-MM-DD.log
└── web-console-credentials.txt      # 仅临时管理员账号时生成
```

`FileStorage` 的 `root` 为插件数据目录下 `storage.directory`（默认 `data`），其下再分 `evidence/`、`backups/`、`export/`；审计目录固定为插件数据目录下的 `audit/`。

## 7.2 举报持久化：WAL + 快照

核心设计：单条修改**不整文件重写**，而是追加一行到 `reports.log`（写前日志），达到阈值后合并进 `reports.json`。

- `saveReport(report)`：把紧凑 JSON 序列化为一行追加到 WAL。
- `deleteReport(id)`：追加删除标记 `{"op":"delete","id":N,"deletedAt":T}`（旧格式无 `deletedAt` 仍可回放）。
- `loadReports()`：读快照 + 回放 WAL，按 id 合并（普通对象为 upsert，`op` 标记为删除）。
- `compactReports()`：读快照、回放 WAL、原子写回快照、清空 WAL。
- 自动合并：每次追加后检查——`walEntriesSinceCompact >= compact-after-entries`（默认 50）或距上次合并 ≥ `compact-interval-minutes`（默认 360，0 表示只按条数）则合并。
- 关闭时 `shutdown()` 先排队一次最终合并，再等待 executor 完成（最多 `shutdown-timeout-seconds`）。

**可靠性细节**

- 写快照用「临时文件 + `force(true)` + `ATOMIC_MOVE`（不支持时回退普通 move）」，并尽力对目录执行 fsync，避免半写文件与掉电后目录项丢失。
- `reports.log` 由存储线程持有的长打开 `FileChannel` 追加，行尾统一为 `\n`；按 `storage.wal-fsync-mode`（`always` / `interval` / `off`）与 `storage.wal-fsync-interval-millis` 执行 `force(true)`，默认每次追加都 fsync，压缩或关闭前关闭通道并强制刷盘。
- 读取时跳过损坏/非法的行或条目并告警，不中断整体加载。
- 损坏快照保护：若 `reports.json` 存在但整体解析失败或含无效/损坏条目，立即把原始文件原样隔离为 `data/reports-corrupt-<时间戳>.json`（不受 `backup-interval-minutes` 节流），并暂停覆盖 `reports.json` 与删除 `reports.log`；期间单条写入仍可追加 WAL，管理员恢复快照并重启后自动解除。
- 读取 WAL 时丢弃末尾空白/截断行，崩溃导致的半行不会污染回放。
- `saveReports()` 按 `updatedAt` 合并全量快照与待回放 WAL：仅较新或同版本的 WAL 条目覆盖快照，避免旧 WAL 尾部把新快照回滚为旧状态；删除墓碑仅在快照版本严格晚于删除时间时才被覆盖。
- `reports.json` 兼容 schema v1 与 v2；未知版本按 v1 处理并告警。
- 若关闭超时未合并，WAL 保留在磁盘，下次启动重放——已确认的写入不丢。

**`reports.json` 结构**

```json
{
  "schema": 2,
  "savedAt": "2026-12-12T...Z",
  "reports": [ { ...Report... }, ... ]
}
```

`reports.log` 每行为一个紧凑的 `Report` 对象或删除标记。

## 7.3 操作日志

`AuditStorage` 是 append-only、按天分文件的异步统一操作日志，同时记录管理员、玩家、Web 后台与系统自动动作：

- 文件：`audit/audit-YYYY-MM-DD.log`，每行一条 `AuditEntry`（时间戳、操作者 UUID、操作者名、动作、举报 id、详情、角色类型 `STAFF/PLAYER/CONSOLE/WEB/SYSTEM/UNKNOWN`）。升级前的 6 列历史日志仍可读取并按动作推断角色。
- 入口：`plugin.audit()` / `logStaff()` / `auditActor()` / `logWeb()` / `logPlayer()` / `logPlayerView()` / `logPlayerRejected()` / `logSystem()`；`audit.enabled=false` 或对应角色开关关闭时直接返回，不写盘；详情按 `audit.detail-max-chars` 截断。
- `readPageInfo(page, size, filter)`：倒序读文件、反转后分页，返回总页数供 GUI 渲染；最多读 1 万行，可按角色类型过滤。
- `search(keyword, limit, filter)`：不区分大小写子串匹配，倒序扫描，命中足够即停。
- 清理：`purgeExpired(staffCutoff, playerCutoff)` 按行区分保留期（`audit.retention-days` 与 `audit.player-retention-days`）重写或删除过期文件；`purgeBefore(cutoff)` 按文件最后修改时间删文件；`purgeOverSize(maxBytes)` 在超过 `audit.max-size-mb` 时从最旧文件删起。
- `exportCsv(dir, filter)`：按时间倒序写带 BOM 的 CSV（`timestamp,actor,action,report_id,detail,actor_type`）。
- 专用单线程 executor 保证追加顺序；关闭时 `awaitTermination`。

CSV 单元格做公式注入防护：把首字符为 `= + - @` 或 tab 的单元格前置单引号，并压平 CR/LF，防止 Excel/LibreOffice 将其当作公式。

## 7.4 证据快照

仅在证据层开启且开启采集时生成：

- 文件：`data/evidence/evidence-<reportId>.json`，结构 `{"schema":2,"evidence":{...}}`。
- `Evidence` record 包含：目标 UUID/名字、是否在线、世界与坐标、朝向、游戏模式、血量/饱食度/等级、Ping、物品栏、盔甲、聊天样本、方块破坏样本、轨迹样本、服务器名。
- 落盘在存储 executor 上；主线程只构建不可变实例。
- `retention-days`（默认 30，`0` 永久）控制 `purgeEvidenceBefore` 清理。
- `EvidenceMeta`（存在举报里）只是是否有证据的轻量标记；完整内容单独读取（Web/GUI/命令按权限加载）。

## 7.5 离线通知与关注列表

- `pending-notices.json`：举报人离线时的状态变更通知；加载时跳过无效项；`max-queued`、`queue-retention-days` 控制上限与保留。
- `watchlist.json`：每位管理员的关注目标（保留规范显示名，匹配时大小写无关）；每次加载/保存走异步存储。

## 7.6 备份与轮转

- 快照备份：每次压缩写 `reports.json` 前，若 `storage.backup-on-save=true` 且距上次备份 ≥ `backup-interval-minutes`，复制到 `backups/reports-<时间戳>.json`，并按 `max-backups` 轮转（按文件名倒序删除多余）。
- 配置备份：`config-editor` 写回前按 `config-editor.backup-on-save` 备份为 `backups/config-<时间戳>.yml`，按 `max-backups` 轮转。
- `purgeBackups()` 清理全部 `.json` 备份（维护/Web 维护入口）。

## 7.7 CSV 导出

- 举报导出 `CsvExporter.toCsv()`：列顺序为 `id,created_at,status,category,target,reporter,claimed_by,closed_by,verdict,detail,notes,reported_from,ip_hash`。
- 文件带 UTF-8 BOM，便于 Excel 正确识别中文。
- 批量导出受 `reports.bulk-max` 限制；`/reports export` 与 Web `/api/export` 导出全部快照（后者需 `maintenance` 权限，因为包含 IP 哈希）。
- 审计导出见 7.3。

## 7.8 保留与清理策略汇总

| 数据 | 清理依据 | 配置项 |
| --- | --- | --- |
| 未结举报 | 超过天数自动关闭（非删除） | `reports.auto-close-days` |
| 已结举报 | 保留天数 | `reports.retention-days` |
| 证据 | 保留天数 | `evidence.retention-days` |
| 审计 | 保留天数 + 总大小上限 | `audit.retention-days` / `max-size-mb` |
| 离线通知 | 暂存上限 + 保留天数 | `notifications.reporter.max-queued` / `queue-retention-days` |
| 备份 | 数量上限 | `storage.max-backups` / `config-editor.max-backups` |

维护任务周期性执行自动关闭与清理；`/reports purge [天数]` 与 Web 维护入口可手动触发。所有清理都在异步线程完成，结果回调回主线程反馈。
