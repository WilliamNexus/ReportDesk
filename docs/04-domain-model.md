# 04 · 领域模型与状态机

`core` 包内的类型是整个插件的数据骨架。`Report` 是不可变 record，所有状态变更都通过 `with*` 方法生成副本，服务层负责把副本写回仓库与存储。

## 4.1 Report 模型

`com.reportdesk.core.Report` 是一个 record，主要字段分组如下：

| 分组 | 字段 |
| --- | --- |
| 身份 | `id`、`reporterId`、`reporterName`、`targetId`、`targetName` |
| 内容 | `category`、`detail`、`server`、`reportedFrom` |
| 状态 | `status`、`verdict`、`closeNote` |
| 时间 | `createdAt`、`updatedAt`、`closedAt` |
| 认领 | `claimedBy`、`claimedByName`、`claimedAt` |
| 结案人 | `closedBy`、`closedByName` |
| 对话 | `replies`（`List<ReportReply>`）、`reporterReadAt` |
| 备注 | `notes`（`List<ReportNote>`） |
| 证据 | `evidence`（`EvidenceMeta`） |
| 聊天多选 | `chatSelections`（`List<ReportChatSelection>`） |
| 优先级/SLA | `priority`、`slaDueAt`、`slaAlertedAt` |
| 智能分 | `smartScore` |
| 溯源 | `systemGenerated`、`ipHash` |

**构造归一化**：构造器把可空字段收敛为安全值（`""` / `List.of()` / `UUID(0,0)` / `EvidenceMeta.none()` / `ReportPriority.NORMAL`），时间戳取 `max(0, …)`。旧版文件缺少 `reportedFrom` / `ipHash` 时由 Gson 读为 `null`，保持为空串，向后兼容。

**`with*` 系列方法**（均返回新实例）：

- `withStatus`、`withClaim`、`withClaimReleased`、`withTransfer`（转派保留原 `claimedAt`，SLA 时间线不中断）、`withClosed`、`withReopened`、`withNote`、`withEvidence`、`withPriority`、`withSlaAlerted`、`withReply`、`withReporterReadAt`、`withChatSelections`、`withSmartScore`。
- 除 `withSlaAlerted` / `withReporterReadAt` / `withSmartScore` 外，多数方法会更新 `updatedAt`；这几个例外不改变文本检索字段。

**查询辅助**：`isOpen()` / `isTerminal()` / `isClaimed()` / `isOverdue(now)`、`unreadReplies()`（统计 `reporterReadAt` 之后的管理员回复）、`lastReply()`、`matchesQuery(query[, cachedFields])`。`searchFields()` 定义文本检索覆盖的字段（目标名、举报人名、分类、详情、认领/结案人、结论、优先级、id 与 `#id`），并小写化以支持大小写无关搜索。

## 4.2 状态机

`ReportStatus` 六个状态：

```
                    claim / assign              close(resolved/rejected/duplicate)
   OPEN ─────────────────────────► CLAIMED ──────────────────────────────► 终态
    │                                  │                                   │
    │ release                          │ transfer（保留 claimedAt）          │ reopen
    ◄──────────────────────────────────┘                                   ▼
    │                                                                    OPEN
    └────────────── auto-close（维护任务，超过 auto-close-days）─────────► AUTO_CLOSED
```

- 开放态：`OPEN`、`CLAIMED`（`isOpen() == true`）。
- 终态：`RESOLVED`、`REJECTED`、`DUPLICATE`、`AUTO_CLOSED`（`isTerminal() == true`）。
- `parse(value, fallback)` 把连字符归一为下划线、大小写无关（`auto-closed` → `AUTO_CLOSED`）。

## 4.3 结论 Verdict

`Verdict` 枚举与状态的映射：

| Verdict | 对应状态 | 备注 |
| --- | --- | --- |
| `RESOLVED` | `RESOLVED` | 成立；支持 `成立 / accept / true` 等别名 |
| `REJECTED` | `REJECTED` | 不成立；支持 `不成立 / reject / false` |
| `DUPLICATE` | `DUPLICATE` | 重复；支持 `重复 / dup` |
| `INSUFFICIENT` | `REJECTED` | 证据不足：状态为 `REJECTED`，但 `verdict` 标签独立，支持 `证据不足` |
| `AUTO_CLOSED` | `AUTO_CLOSED` | 自动关闭；命令结案时禁止手动使用该值 |

`messageKey()` 生成 `verdict.<小写连字符>` 形式的 i18n 键。

## 4.4 优先级与 SLA

`ReportPriority`：`LOW(0)` < `NORMAL(1)` < `HIGH(2)` < `URGENT(3)`。优先级随举报一起持久化，配置变更后排序不漂移。

`PriorityPolicy`（纯逻辑）把「分类严重度 + 目标未结数」解析为有效优先级与 SLA 截止时间：

- 若 `enabled=false`，直接返回分类严重度（SLA 为 0）。
- 若某目标的未结数 ≥ `repeat-offender-threshold` 且提升级别权重更高，则提升到 `repeat-offender-level`。
- `dueAt()` = `createdAt + slaHours * 3600000`，某优先级小时数为 0 表示不追踪。

`Report#isOverdue(now)`：`!terminal && slaDueAt>0 && now>slaDueAt`。超时告警每条举报只发一次（通过 `slaAlertedAt` 标记）。

## 4.5 智能优先级（增强层）

`SmartPriorityPolicy` 对每条举报计算 0–100 分，五个维度全部来自 `smart-priority` 配置：

| 维度 | 含义 |
| --- | --- |
| 举报人信誉 | 历史举报中被确认的比例；新玩家取中性 0.5 |
| 目标历史 | 目标历史确认数（每条 +0.25）与未结数（每条 +0.1），上限 1.0 |
| 详情质量 | 长度（60%）+ 字符多样性（40%）；低于最短长度封顶 0.2，打击灌水 |
| 聊天证据 | 选中聊天数 / `max-selected`，上限 1.0 |
| 分类严重度 | 分类 `severity` 映射到 0–1 |

权重和为 0 时退化为无权重平均。分数 ≤ `garbage-score` 视为垃圾举报，按 `garbage-action`（`flag` / `demote` / `auto-close`）处理。详见 [11 增强功能层](11-enhancements.md)。

## 4.6 仓库索引 ReportRepository

线程安全的内存索引（`ConcurrentHashMap`），GUI/命令/Web 的所有读都命中它，不碰磁盘：

- 主键 `reports: Map<Long, Report>`，`nextId` 原子自增；`seed` 后用加载到的最大 id 推进。
- 二级索引：`openByTarget`（按小写目标名分组的未结 id 集合）让 `countOpenForTarget` / `findOpenDuplicate` 只扫描单个目标；`totalByTarget` 让 `countForTarget` 成为一次查表；`openCounter` 让 `openCount()` 为 O(1)。
- 查询字段缓存：按 id 缓存小写检索字段，以 `updatedAt` 为版本；状态未变时文本查询零小写开销。
- `all()` 返回排序后的完整副本；`snapshot()` 返回未排序副本，供遍历/统计/维护使用（避免多余的复制+排序）。
- `page(filter, page, size)` / `filter(filter)` 支持组合筛选。

## 4.7 提交流水线 ReportSubmissionService

`submit(SubmitRequest)` 为 `synchronized` 纯逻辑，按顺序校验，任何一步失败返回带原因的 `SubmitResult`：

1. `NOT_READY`：仓库未加载完成（系统举报例外）。
2. `INVALID_TARGET`：目标名归一化 + 格式校验失败。
3. `CATEGORY_UNKNOWN` / `CATEGORY_DISABLED`：分类不存在或未启用。
4. `SELF_REPORT`：自报（按 UUID 或名字比对，可配置关闭）。
5. `REQUIRES_ONLINE` / `OFFLINE_DISABLED`：目标在线要求。
6. `ACCOUNT_TOO_YOUNG`：举报人账号注册时长不足。
7. 详情校验：`DETAIL_EMPTY` / `TOO_SHORT` / `TOO_LONG` / `BLOCKED` / `ILLEGAL`（含屏蔽词与非法字符；若启用了聊天多选，空详情但有勾选可放行）。
8. 限流 `RateLimiter.check`：`COOLDOWN` / `DAILY_LIMIT` / `SAME_TARGET` / `DUPLICATE` / `MAX_OPEN`。
9. 通过则分配 id、构造 `Report`（状态 `OPEN`、优先级 `NORMAL`）、加入仓库并记录限流状态。

`SubmitReason` 通过 `ActionStatus.from()` 映射到稳定的 API 结果码（例如 `DETAIL_*` → `DETAIL_PROBLEM`，`COOLDOWN/DAILY_LIMIT/MAX_OPEN` → `RATE_LIMITED`）。

## 4.8 限流器 RateLimiter

纯内存、带 `Clock`（测试可注入），不使用存储：

- `check()` 依次判断冷却、每日上限、同目标间隔、重复窗口（查仓库 `findOpenDuplicate`）、单目标未结上限。
- `record()` 记录提交时间、目标时间与当日计数。
- `seed()` 用加载的举报重建冷却/每日状态；`prune()` 清理不再影响判定的旧时间戳，避免内存随服务器运行无限增长。
- 判定与记录都用本地时区日期计算每日上限。

## 4.9 输入校验 InputValidator

`security.*` 配置驱动，负责玩家名与详情校验：

- 玩家名：正则 `security.player-name-pattern`（默认 `^[A-Za-z0-9_]{3,16}$`）；提供归一化。
- 详情：最短/最长长度（`security.detail-min-length` / `max-length`）、是否必填、颜色代码开关、屏蔽词（不区分大小写）。
- 查询：`/reports search` 的关键字校验。
- 备注：长度上限 `security.note-max-length`、数量上限 `security.max-notes-per-report`。

## 4.10 统计与报告类型

| 类型 | 用途 |
| --- | --- |
| `Page<T>` | 通用分页（items/page/totalPages） |
| `ReportStats` | 聚合计数：总量、按状态、热门目标、处理量 Top |
| `TrendStats` | 新建/结案趋势（按天） |
| `SlaStats` | 超时统计，按优先级/分类/管理员三个维度，含平均超时时长 |
| `SmartReviewStats` | 智能分复盘：精确率、召回率、标记率、分数桶 |
| `PlayerSummary` | 按玩家聚合的举报/被举报概况 |
| `BulkClosePlan` | 批量结案的预计算计划（上限 `reports.bulk-max`） |
| `PendingNotice` | 离线通知暂存项（含过期校验） |
| `WatchEntry` | 关注条目 |
| `AuditEntry` | 审计条目（可序列化为单行文本并反解析） |

统计全部基于单次仓库快照的内存聚合，主线程无存储 IO；命令与 Web 复用同一批统计类型。
