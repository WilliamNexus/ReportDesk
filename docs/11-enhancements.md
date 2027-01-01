# 11 · 增强功能层

增强层全部默认关闭，遵循统一红线：**关闭时入口一次判断直接返回，不读配置、不调度异步任务、不注册高频监听器**；开启后才按各自开关工作。所有阈值来自 `config.yml`。

## 11.1 证据采集 `evidence`

- `evidence.enabled`（默认 `false`）：证据层总开关。关闭时 `applyEvidenceListeners()` 直接返回，不注册任何证据监听器。
- `capture-on-report`（随层开启后默认 `true`）：提交时采集在线目标快照，字段由 `evidence.capture.*` 决定（位置、游戏模式、血量、物品栏、聊天、Ping，各有独立开关与上限）。
- `retention-days`（默认 30）：证据文件保留天数，`0` 永久。
- 快照写入 `data/evidence/evidence-<id>.json`，在存储 executor 上异步落盘。采集到证据时触发 `ReportEvidenceCapturedEvent`。
- `reportdesk.bypass.evidence` 权限可让特定玩家免于被采集。

## 11.2 方块破坏采样 `evidence.block-break`

- `enabled`（默认 `false`）：仅开启后才注册 `BlockBreakEvent`；事件内只做轻量采集与内存入队，不落盘。
- `max-per-player`（默认 100）：每玩家内存样本上限。
- 样本进入 `Evidence.blockBreaks`，随证据快照异步落盘。

## 11.3 轨迹采样 `evidence.movement`

- `enabled`（默认 `false`）：仅开启后才注册 `PlayerMoveEvent`；监听器**第一行判断开关**，`false` 立即返回，不做任何计算。
- `min-interval-ticks`（默认 20）：采样最小间隔。
- `max-samples`（默认 60）：每玩家样本上限。
- `extra-fields.enabled`（默认 `false`）：独立增强子开关。开启后在**独立有界队列**额外采集 `yaw` / `pitch` / `velocity`，用于 `/reports evidence export-movement <player>` 导出 JSON 给外部工具做可视化；关闭时默认 `MoveSample` 的六个字段与每样本内存占用完全不变。
- **JSON 导出**：`/reports evidence export-movement <player>` 复用 `reportdesk.evidence` 权限、`max-samples` 内存上限与 `evidence.retention-days` 保留策略（导出文件写入 `data/export/movement-<player>-<timestamp>.json`，过期随证据清理一并删除）。异步写入、主线程零 IO；文件缺失或损坏时解析返回空而不抛异常。导出仅含目标名、时间戳、坐标与可选朝向/速度，不含明文 IP、举报人身份或聊天内容；`MovementExport.parse()` 严格校验 schema。

## 11.4 自动检测 `evidence.auto-detect`

默认关闭，且仅当 `evidence.enabled` 且（`block-break.enabled` 或 `chat-spam-enabled`）时才注册异步检测任务。

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `enabled` | `false` | 总开关 |
| `check-interval-seconds` | `5` | 检测任务间隔 |
| `window-seconds` | `10` | 统计窗口 |
| `block-break-threshold` | `40` | 窗口内破坏次数触发阈值 |
| `cooldown-seconds` | `300` | 同一目标两次自动报告的最小间隔 |
| `create-report` | `true` | 触发时生成系统举报；`false` 时只通知管理员 |
| `notify-staff` | `true` | 通知在线管理员 |
| `chat-spam-enabled` | `false` | 高频聊天/刷屏检测（独立增强开关） |
| `chat-spam-threshold` | `60` | 窗口内消息数阈值 |

> 设计红线：自动检测**只生成报告或提醒，绝不自动处罚**。

## 11.5 联动处罚 `punishments`

- `enabled`（默认 `false`）：关闭时不执行任何命令。
- `resolved-commands`：举报判定成立时执行的命令列表（不含前导 `/`）。
- `rejected-commands`：判定不成立时执行的命令列表。
- 占位符：`%player% %reason% %id% %staff% %verdict%`。
- 通过 `PunishmentService` 执行，并支持 `PunishmentChannel` SPI 自定义通道。

## 11.6 结案后处理面板 `post-process`

- `enabled`（默认 `false`）：关闭时结案后不弹面板，行为与基础版一致。
- 管理员把举报判定为 `RESOLVED` 后弹出面板：处罚区（对被举报玩家）、奖励区（对举报玩家）、以及跳过。
- `punishment-commands` / `reward-commands`：模板列表；`max-per-command=200`（超长截断，非法值回退）。
- 占位符：`%player% %reporter% %reason% %id% %staff% %verdict% %category%`。
- 与自动联动处罚**相互独立**：`punishments` 是「关单即自动执行」，此处是「关单后人工确认」。命令列表为结构项，不进在线配置编辑器，只有总开关可热切换。

## 11.7 智能优先级 `smart-priority`

- `enabled`（默认 `false`）：关闭时提交流程不做任何额外计算。
- 五维加权评分（0–100）与阈值见 [04 领域模型与状态机](04-domain-model.md) 与 [06 配置参考](06-configuration.md)。
- `garbage-action`：
  - `flag`：只标记分数（队列与详情页可见），不改变优先级；
  - `demote`：强制降为低优先级；
  - `auto-close`：按「证据不足」自动关闭并写操作日志。
- 复盘命令 `/reports smart review [天数]`：只读聚合，输出精确率、召回率、标记率与分数桶直方图；关闭时一次判断即返回提示，不计算。

## 11.8 SLA 与通知增强

- `reports.priority.enabled`（默认 `true`）：优先级与 SLA 追踪；超时提醒每条仅一次。
- `notifications.sla.weekly-enabled`（默认 `false`）：SLA 周报，`interval-hours=168`，周期推送超时统计摘要到 Webhook（可经 `secondary-url` 分流）。
- Webhook：`notifications.webhook.enabled`（默认 `false`），异步发送、指数退避重试、失败告警。

## 11.9 基岩版原生表单 `bedrock-forms`

- `enabled`（默认 `false`）：开启后，通过 Geyser + Floodgate 的基岩客户端可用原生表单提交举报、查看历史与管理队列；Java 玩家继续使用 Inventory GUI。
- 依赖 GeyserMC 与 Floodgate；`BedrockFormBridge` 启动时反射探测后端，未安装时报告 `unavailable`，所有调用 no-op，不影响 Java 玩家，也不会让插件加载失败。
- 基岩玩家语言由 Floodgate locale 探测（不受 `language-detection.detect-java` 影响）。

## 11.10 聊天违规多选 `reports.chat-report`

- `enabled`（默认 `false`）：开启后，使用指定分类（`category`）举报时可勾选多条聊天记录一并提交。
- 前置：`evidence.enabled`、`evidence.capture-on-report`、`evidence.capture.chat-log` 均为开启。
- `max-selected`（默认 5）：一次最多勾选条数；提交后详情为空但有勾选时仍可放行。
- 勾选内容存入 `Report.chatSelections`，也参与智能优先级的「聊天证据」维度评分。

## 11.11 IP 哈希 `security.ip-hash-enabled`

- 默认关闭。开启时对举报人 IP 做**加盐哈希**（盐 `security.ip-hash-salt`）用于封禁溯源，**只存哈希、绝不落明文 IP**。
- 哈希值存入 `Report.ipHash`，会随 CSV 导出（因此 Web `/api/export` 需 `maintenance` 权限）。
- 修改盐值后新举报的哈希随之变化，与旧哈希不再可比。

## 11.12 Java 原生自定义表单 `native-forms`

- `enabled`（默认 `false`）：开启后，满足要求的 Java Edition 1.21.6+ 客户端可使用官方原生对话框（文本/多行输入、分类下拉、多列按钮）提交举报、查看历史与回复、处理管理队列与结案；其他客户端回退原 Inventory GUI / 文本视图。
- 支持矩阵：客户端需 Java **1.21.6+**（协议 `>= min-client-protocol`，默认 771）；服务端需 **Paper 系 1.21.7+**（提供 `io.papermc.paper.dialog` API；Paper 1.21.6 服务端尚无该 API）。插件用纯反射桥 `NativeDialogBridge` 调用服务端原生 Dialog 与 MiniMessage，不在字节码签名中链接 Paper/Kyori 类，因此 Spigot 1.20.1 与低版本 Paper 仍可正常加载。
- 回调安全：按钮闭包在服务端绑定动作；权限/举报归属二次复核，下拉值白名单映射，一次性表单令牌 + 可配置提交冷却防双击；动态文本统一做 MiniMessage 转义。持久化与审计全部复用 `ReportService`（异步）。
- 命令：`/report native [玩家|list]` 与 `/reports native [queue|list|view <id>|help]`。完整说明见 [14 Java 原生自定义表单](14-native-forms.md)。

## 11.13 标记物品举报入口 `gui.report-entry-head.enabled`

- `enabled`（默认 `false`）：开启后，右键带有明确 meta 标记的头颅/任意物品可打开举报目标选择，后续流程与 `/report` 完全一致（复用 `ReportService.submit` 的冷却、限流与输入校验）。
- **标记方式**：物品 `PersistentDataContainer` 中设置 namespaced key `reportdesk:report_entry_head`（命名空间为插件 id `reportdesk`），类型 `BYTE`，值 `1`。服务端可用命令方块、数据包或任意 NBT/PDC 工具为头颅或普通物品打标；插件不发放专用物品（见边界「不做管理发放举报按钮物品」）。
- **事件约束**：仅使用 `InventoryClickEvent`（右键 `RIGHT` / `SHIFT_RIGHT`），不注册 `PlayerInteractEvent`、`BlockBreakEvent`、`PlayerMoveEvent` 等事件；开关为 `false` 时不注册监听器，监听器处理函数第一行即判断开关。
- **复制安全**：物品可被复制，但复制不带来任何额外权限或次数；点击仅打开标准 GUI，冷却、每日上限、目标与理由校验全部由 `ReportService` 统一执行；点击时取消原物品点击事件以避免误操作。

## 11.14 开启增强层的建议顺序

1. 先确认基础流程稳定、异步存储正常；
2. 逐项开启，每次只开一个功能并观察 TPS 与日志；
3. 高频事件相关（方块破坏、轨迹、自动检测）最后开，并收紧阈值；
4. 所有增强保持独立开关，出现问题可单独关闭，不影响基础举报。
