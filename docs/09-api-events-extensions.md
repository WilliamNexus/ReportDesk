# 09 · 开发者 API、事件与扩展

`com.reportdesk.api` 是官方支持的**稳定接口**；`core` / `service` 等实现类可能在版本间变化，请勿直接依赖。当前 API 契约版本为 `ReportDeskAPI.API_VERSION`（`1.0`），可用于按能力分支。

## 9.1 获取 API 实例

优先通过 Bukkit `ServicesManager` 获取；未安装或未启用时返回空，不抛异常。不要缓存到重启之后。

```java
import com.reportdesk.api.ReportDeskAPI;
import com.reportdesk.api.ReportDeskAPIProvider;

ReportDeskAPI api = ReportDeskAPIProvider.get().orElse(null);
if (api == null) {
    return; // ReportDesk 未安装 / 未启用
}
```

也可直接通过 `ServicesManager#getRegistration(ReportDeskAPI.class)` 获取，两者返回同一对象。

## 9.2 只读查询 `queries()`

基于内存索引，**任意线程安全**，返回不可变快照；无文件/数据库 IO：

```java
long open    = api.queries().openReports().size();
var mine     = api.queries().findByTarget("Notch");
var byUser   = api.queries().findByReporter(uuid);
var stats    = api.queries().stats();
var cats     = api.queries().categories();
```

可用方法：`findById`、`findByTarget`、`findByReporter`、`openReports`、`byStatus`、`filter(ReportFilter)`、`all`、`stats`、`categories`、`isReady`。集合均为最新快照，想看新状态需重新调用。

## 9.3 写入操作 `actions()`

所有方法返回 `CompletableFuture<ActionResult>`，**任意线程安全**：

- 主线程调用：内联执行，Future 已完成；
- 其它线程调用：调度回主线程执行，Future 在主线程完成。

所有操作复用既有工作流，所以冷却、校验、审计、通知与生命周期事件与游戏内完全一致。

```java
api.actions().addNote(id, "MyPlugin", "Followed up from my plugin")
    .thenAccept(result -> {
        if (!result.success()) {
            getLogger().warning(result.status() + ": " + result.message());
        }
    });
```

可用操作：

| 方法 | 说明 |
| --- | --- |
| `submit(Player, target, category, detail)` | 玩家举报，与 `/report` 相同的校验与限流 |
| `submitSystem(target, category, detail)` | 系统举报（无举报人身份，绕过玩家限制） |
| `claim(id, Player)` / `claim(id, actorName)` | 认领 |
| `close(id, Verdict, Player, note)` / `close(id, Verdict, actorName, note)` | 结案 |
| `reopen(id, actorName)` | 重开 |
| `addNote(id, actorName, text)` | 内部备注 |
| `addReply(id, actorName, text, staff)` | 回复（`staff=true` 通知举报人） |
| `release(id, actorName)` | 释放认领 |
| `delete(id, actorName)` | 删除 |
| `flush()` | 把待写举报刷盘 |

`String actorName` 表示非玩家操作者（控制台/Web/其它插件），使用可识别名如 `"MyPlugin"`，会出现在操作日志。`ReportActions.CONSOLE_UUID` 为零 UUID 常量。

## 9.4 结果 `ActionResult` 与 `ActionStatus`

`ActionResult` 是 record，包含：

- `status`：稳定的 `ActionStatus`（机器可读）；
- `report()`：成功时的举报（Optional）；
- `message()`：服务端默认语言的、可直接展示给操作者的消息；
- `messageKey()`：原始 i18n 键；
- `placeholders()`：消息占位符（不可变 Map）。

`ActionStatus` 稳定取值：`SUCCESS`、`NOT_READY`、`INVALID_INPUT`、`INVALID_TARGET`、`INVALID_CATEGORY`、`CATEGORY_DISABLED`、`SELF_REPORT`、`TARGET_OFFLINE`、`DETAIL_PROBLEM`、`RATE_LIMITED`、`DUPLICATE`、`NOT_FOUND`、`CONFLICT`、`DISABLED`、`CANCELLED`、`ERROR`。

内部 `SubmitReason` 通过 `ActionStatus.from()` 映射：例如所有 `DETAIL_*` → `DETAIL_PROBLEM`，`COOLDOWN/DAILY_LIMIT/MAX_OPEN/ACCOUNT_TOO_YOUNG` → `RATE_LIMITED`，`SAME_TARGET/DUPLICATE` → `DUPLICATE`。

## 9.5 扩展点 SPI

注册在自己的 `onEnable`，`onDisable` 注销。注册表按 `id()` 去重，重复 id 被忽略；抛异常的 provider 会被记录并跳过，不影响 ReportDesk 或其它 provider。

```java
api.extensions().submitInterceptors().register(myInterceptor);
api.extensions().categoryProviders().register(myCategoryProvider);
api.extensions().evidenceProviders().register(myEvidenceProvider);
api.extensions().verdictAdvisors().register(myVerdictAdvisor);
api.extensions().notificationChannels().register(myNotificationChannel);
api.extensions().punishmentChannels().register(myPunishmentChannel);
```

| SPI | 关键方法 | 用途 |
| --- | --- | --- |
| `SubmitInterceptor` | `beforeSubmit(Context)` → `Decision` | 提交前否决（`Decision.deny`）或追加说明（`Decision.allow(note)`）。Context 含举报人/目标/分类/详情/来源 |
| `CategoryProvider` | `categories()` → `Collection<ReportCategory>` | 以代码注册分类 |
| `EvidenceProvider` | `facts(Report)` → `List<Map.Entry<String,String>>` | 把事实转换成证据备注 |
| `VerdictAdvisor` | `suggest(Report)` → `Optional<Suggestion>` | 只给建议（`Suggestion(Verdict, reason)`），不自动处置 |
| `NotificationChannel` | `onCreated/onClaimed/onClosed/onReopened` | 自定义通知通道 |
| `PunishmentChannel` | `onPunished(report, verdict, staffName)` | 自定义处罚通道 |

## 9.6 生命周期事件

12 个事件在主线程同步触发，监听器异常被隔离：

| 事件 | 携带数据 | 可取消 |
| --- | --- | --- |
| `ReportPreSubmitEvent` | 举报人/目标/分类/详情 | 是 |
| `ReportSubmittedEvent` | report、reporterId、source | 否 |
| `ReportClaimedEvent` | report、staffId、staffName | 否 |
| `ReportStatusChangedEvent` | report、from、to | 否 |
| `ReportPreCloseEvent` | report、verdict、staffId、staffName、note | 是 |
| `ReportClosedEvent` | report、verdict、staffId、staffName | 否 |
| `ReportReopenedEvent` | report、staffId、staffName | 否 |
| `ReportDeletedEvent` | report、staffName | 否 |
| `ReportNoteAddedEvent` | report、note | 否 |
| `ReportReplyAddedEvent` | report、reply | 否 |
| `ReportEvidenceCapturedEvent` | report、evidence | 否 |
| `ReportBulkClosedEvent` | closed、verdict、staffName、closedCount/skippedCount/missingCount | 否 |

`ReportPreSubmitEvent` 与 `ReportPreCloseEvent` 实现 `Cancellable`：取消后提交/结案被中止。`ReportSubmittedEvent.source` 标识来源（`command` / `gui` / `auto` 等）。

## 9.7 线程模型小结

- 查询：只读内存快照，任意线程。
- 操作：写入调度到主线程，Future 在主线程完成。
- 存储：文件/审计写入异步；关闭时最多等待 `storage.shutdown-timeout-seconds`。
- Folia：实体相关任务路由到区域线程；Paper/Spigot 使用主线程。

详见 [03 系统架构](03-architecture.md)。

## 9.8 可编译示例插件与失败处理注意事项

仓库内附带一个可随 `./gradlew test build` 一起编译的最小示例插件：

- 工程路径：`examples/sample-integration/`（独立 Gradle 子项目，产物在 `examples/sample-integration/build/libs/ReportDeskSampleIntegration-*.jar`）。
- 入口类：`com.reportdesk.example.SampleIntegrationPlugin`；`plugin.yml` 声明 `depend: [ReportDesk]`。
- 覆盖五类接触点：获取 API（`ReportDeskAPIProvider.get()` + 未就绪重试）、只读查询（`/samplestats`）、异步写入与失败处理（`/samplenote`）、注册一个 `SubmitInterceptor` SPI（`onEnable` 注册 / `onDisable` 注销）、监听 `ReportSubmittedEvent`。
- `ApiSurfaceGuardTest` 守护：示例必须存在于仓库且只允许 import `com.reportdesk.api.*` 与 `com.reportdesk.event.*`，防止示例引导第三方直接依赖内部实现类。

第三方集成的线程与失败处理注意事项：

1. **不要缓存 API 实例跨重启**；每次 `onEnable` 重新解析。`depend` 只保证类加载顺序，不保证 ReportDesk 的异步启动加载已完成——示例用「首 tick 重试 + `isReady()` 判断」处理这个窗口。
2. **写入调用必须处理失败路径**：`ActionResult.status() != SUCCESS` 与 future 的异常完成（`whenComplete` 的 throwable）都要兜底，不要只假设成功。
3. **SPI 实现要快且无 IO**：`SubmitInterceptor` 在主线程调用，抛出异常会被隔离为「允许」，但不应依赖该行为。
4. **注册与注销成对出现**：按 `id()` 注册，`onDisable` 注销；重复 `id` 的注册会被忽略。
5. **事件监听遵循 Bukkit 常规**：生命周期事件在主线程触发；监听器内不要做阻塞 IO。

