# 13 · 群组服（跨服）支持

ReportDesk 支持在 **Velocity / BungeeCord（Waterfall 等兼容 BungeeCord 插件消息协议的代理）** 下，让多个子服（Survival、SkyBlock、Minigames 等）共享举报数据、在线名单与跨服操作。

> 设计原则：**默认完全单服**。`network.enabled` 默认为 `false`，关闭时不创建同步目录、不读写任何网络日志文件、不注册插件消息通道、不调度任何同步任务。开启后也不引入 MySQL/MongoDB 等数据库，底层仍是本地 WAL + JSON 文件存储加共享目录中的追加式同步日志。

---

## 13.1 适用场景与前置条件

| 条件 | 要求 |
| --- | --- |
| 代理端 | Velocity 或 BungeeCord 及其分支；**代理端无需安装 ReportDesk 或任何额外插件** |
| 子服 | 每个子服都安装 ReportDesk **1.2.0+**，最低 `1.20`，`api-version` 保持 `'1.20'` |
| 共享存储 | 所有子服能读写同一个物理目录：单机多开用同一个绝对路径；多台物理机用 NFS / SMB 共享挂载目录 |
| 密钥 | 所有子服配置完全相同的 `network.secret`（16~256 字符强随机串） |
| 时钟 | 建议所有服务器开启 NTP 自动校时；`network.clock-skew-seconds` 控制允许的最大时钟偏差 |

---

## 13.2 数据模型与同步架构

### 为什么不直接共用 `reports.json` / `reports.log`

本地 `FileStorage` 使用「`reports.log` 增量 WAL → 定期合并进 `reports.json` → 清空 WAL」的机制。如果多个 JVM 直接共用一个 `storage.directory`，一个子服清空 WAL 时会把另一个子服尚未合并的增量一并清掉，导致丢数据。

群组服模式采用**本地完整副本 + 每节点追加式同步日志**的两层结构：

```text
子服 A (node-id: surv-1)                      子服 B (node-id: skyblock-1)
  本地 reports.json + reports.log               本地 reports.json + reports.log
         ▲   │ 保存成功后异步追加                         │ 异步轮询/实时唤醒后合并 ▼
         │   ▼                                           ▼   │
  <shared>/nodes/surv-1.log  ──────────────►  合并引擎（LWW + 墓碑 + 去重）
  <shared>/nodes/skyblock-1.log ◄──────────   心跳 / 通知 / 处罚 / 传送请求
```

- **各写各的文件**：`<shared>/nodes/<nodeId>.log` 只由该 `nodeId` 对应的子服追加和压缩。压缩时写出 `.log.tmp` 临时文件后用原子移动替换**本节点自己的文件**，绝不触碰其他子服的日志。
- **本地保留完整副本**：从其他子服合并来的新举报/更新会写进本地 `repository` 并通过 `storage().saveReport(...)` 异步落盘（不走 `persistReport` 发布钩子，因此**不会回环再发回群里**）。其他子服临时全部离线也不影响本服查询、受理已同步的举报。
- **轮询 + 插件消息加速**：
  - 后台按 `sync-interval-seconds` 周期轮询共享日志。
  - `plugin-messaging: true` 时，通过原生 `BungeeCord` 出站通道发送 `Forward` 包到内通道 `reportdesk:net`（Velocity 与 BungeeCord 原生支持转发此类插件消息），实时发送两类轻量消息：
    - `PING`（`SYNC_PING`）：通知对端立即触发一次异步 `poll`。
    - `HEARTBEAT`：携带本节点在线玩家列表、代理服务器名与展示服务器名。
  - 如果某个子服没有任何在线玩家可用来中转插件消息（插件消息必须依附一个在线玩家连接发送），**只是失去实时加速**，共享日志轮询依然保证最终一致。
- **只消费完整行 + 单调序号去重**：读取端按字节偏移只推进到最后一个换行符 `\n`，对端正在写入的半截尾行不会被误读；对端压缩后文件缩小则自动从 0 重读，并靠每个来源节点严格递增的 `seq` 跳过已处理事件。压缩绝不重置 `seq`。

### 冲突合并规则

- **更新（`UPSERT`）**：按 `Report.updatedAt` **最后写入者胜出（LWW）**；若 `updatedAt` 完全相同，按来源节点 ID 字典序较大者胜出，保证所有节点最终收敛到同一结果。
- **删除（`DELETE` 墓碑）**：删除以墓碑形式在日志中保留 `tombstone-retention-hours`（默认 168 小时）。墓碑无条件压制同 ID 的迟到 `UPSERT` 并移除本地副本。举报 ID 永不复用，因此旧数据不会「复活」。
- **跨服防碰撞 ID**：网络模式激活期间，`ReportRepository` 的 ID 生成器切换为 `NetworkIdGenerator`：
  - 高 32 位存 `nodeId` 哈希的低 20 位节点前缀，低 32 位为本地递增序号。
  - 生成的 ID 是小于 `2^52` 的正 `long`，可安全用于 Web 前端与 JSON。
  - 启动时扫描同前缀已有最大序号并避开仓库已占用 ID；关闭网络模式后立即恢复原来的顺序 ID 计数器。

### 跨服与 Web 展示字段

`Report` 新增第 34 个字段 `targetServer`（目标所在服务器展示名，缺省为 `""`）：

- 目标在本服在线时取本机 `server-name`；目标在其他子服在线时取远端心跳携带的服务器展示名。
- 兼容旧 `reports.json`：缺少 `targetServer` 字段的历史 JSON 读取后为 `""`；详情文本、GUI 详情 Lore 与 Web API（`targetServer`）会展示或回退到原 `server` 字段。
- 12 种内置语言包均已补齐新增消息键，未翻译的 GUI 配置标签自动回退英文。

---

## 13.3 部署步骤

### 1. 选择一个所有子服都能访问的共享目录

- **同一台机器多开子服**：填写绝对路径最稳妥，例如 `/srv/mc/shared/reportdesk-sync`（Windows 如 `D:/MC/shared/reportdesk-sync`）。
- **多台物理机 / 容器**：把同一个 NFS / SMB 挂载点映射到各容器相同路径（或分别填写各自挂载后的绝对路径）。

> 注意：`shared-directory` 禁止包含 `..`。如果填写相对路径（如默认的 `network-sync`），它会相对于**每个子服各自的插件数据目录**（`plugins/ReportDesk/network-sync`）解析。单机多开时不同子服的插件目录互不相同，**必须改成共同绝对路径**（或给相对路径建软链接指向同一处）才会真正互通。

### 2. 在每个子服的 `config.yml` 中配置 `network`

子服 A 示例：

```yaml
server-name: '生存服'
network:
  enabled: true
  node-id: 'surv-1'
  proxy-server-name: 'survival'
  secret: '替换为openssl-rand-hex-32生成的64位十六进制串'
  shared-directory: '/srv/mc/shared/reportdesk-sync'
```

子服 B 示例：

```yaml
server-name: '空岛服'
network:
  enabled: true
  node-id: 'skyblock-1'
  proxy-server-name: 'skyblock'
  secret: '与子服A完全相同的密钥'
  shared-directory: '/srv/mc/shared/reportdesk-sync'
```

关键约束：

- `node-id`：群组内**每个子服必须唯一**（1~32 位字母/数字/下划线/短横线）。若留空会根据 `server-name` 自动生成——如果多个子服的 `server-name` 相同，留空会撞车，此时必须显式指定不同的 `node-id`。
- `proxy-server-name`：必须与代理端配置中的服务器名一致（Velocity 的 `velocity.toml` `[servers]` 键名，或 BungeeCord `config.yml` 的 `servers` 键名），跨服 `/reports tp` 的 `Connect` 切服依赖它。
- `secret`：所有子服完全一致，长度 16~256。开启 `enabled: true` 但密钥为空、过短或超长时，插件会打印警告并将网络层**强制保持关闭（fail-closed）**。

### 3. 重启或热重载

修改 `config.yml` 后执行 `/reports reload`，或在游戏内用 `/reports config set network.<key> <value>` 修改已注册的 23 个标量键（`network.secret` 因安全原因不进入在线配置编辑器，只能改文件）。热重载会先停掉旧网络运行时并在初始数据加载完成后按新配置重新启动。

### 4. 验证联通

使用群组服专用命令验证联通状态：

- `/reports network status`：查看本节点 ID、共享目录、同步间隔、插件消息状态、活跃节点数、跨服在线人数、待投递通知与最近同步时间。
- `/reports network nodes`：列出所有活跃远端节点的心跳、在线人数与最近心跳距今秒数。
- 在子服 B 用另一个账号上线，然后在子服 A 执行 `/reports network find <玩家名>` 确认能找到其所在子服。

---

## 13.4 功能行为详解

### 跨服在线判定与跨服举报目标

当 `cross-server-online-check: true`（默认）且网络层激活时，`ReportService` 在本地找不到在线目标玩家会查找远端活跃心跳名单：

- 远端在线则视为「目标在线」，自动补全目标 UUID 与 `targetServer`，因此 `limits.require-target-online: true` 或 `limits.allow-offline-target: false` 对「只在其他子服在线」的玩家同样放行。
- 本地与远端都不在线时，仍按 `limits.allow-offline-target` 原有规则处理。

### 跨服新举报提醒

其他子服首次同步到本服的新举报（`OPEN` 且本地之前不存在），若 `network.staff-notifications: true` 且 `notifications.staff-enabled` 开启，会向本服持有通知权限的在线管理员发送一次新举报提醒；**不会在其他子服重复触发 Webhook**（Webhook 只在举报提交的子服触发）。

### 跨服玩家通知与全群确认（ACK）

举报人不在受理子服在线时，`NotificationService` 会把状态变更/回复通知作为 `NOTICE` 事件写入共享日志，而不是只存进本服本地离线队列：

- 玩家当前在哪个子服在线，就由哪个子服投递（通过 `taskScheduler.forPlayer` 适配 Folia 实体调度），投递成功后本地标记完成并向全群广播 `ACK` 移除该通知。
- 若通知写入时玩家不在线，会暂存在合并器中直到 `notice-retention-hours`（默认 24 小时）过期；玩家登录任意一个已开启网络层的子服都会被投递。
- 每个子服也会轮询**自己写入的日志**，以消费自己创建但玩家之后回到本节点才投递的 `NOTICE`（合并器只对自己的 `NOTICE` / `ACK` 放行，忽略自身其余类型回声，防止状态/处罚自我重复）。
- 本地已投递/已确认 ID 有界缓存（`max-dedup-entries`）确保压缩日志里残留的旧 `NOTICE` 以及乱序「先到 ACK、后到 NOTICE」都不会造成重复投递。`network.player-notices: false` 时回退为原来的本服离线通知队列。

### 跨服传送（`/reports tp <id>`）

前提：`network.cross-server-teleport: true`，管理员拥有 `reportdesk.admin` 权限。

1. 本服执行 `tp` 时若目标不在本服，但远端心跳显示其在线，插件向共享日志写入一条持久化 `TP_REQUEST`（指定目标 `nodeId`、管理员 UUID/名称、目标 UUID/名称、举报 ID），并立即通过代理插件消息向管理员发送 `Connect <目标 proxy-server-name>`。
2. 代理把管理员切到目标子服后，目标子服的周期同步（或 `SYNC_PING` 实时唤醒）读到该 `TP_REQUEST`。
3. 目标子服在主线程/实体调度器上再次校验：
   - 管理员已在目标子服上线，且仍持有 `reportdesk.admin` 权限（否则取消该请求并写审计）；
   - 目标玩家当前在目标子服在线（未在线则保留到 `teleport-timeout-seconds` 超时后自动丢弃）；
   - 先同步调用 `completeTeleport` 从队列摘除，再执行传送，防止并发重复。
4. 传送使用 `taskScheduler.forPlayer` 两段读取目标位置后执行（兼容 Folia），向管理员发送成功提示并写异步操作日志。

### 跨服联动处罚路由（`network.punish-routing`）

前置：仅当 `punishments.enabled: true`（默认 `false`）时联动处罚层才会工作；网络开关本身不会开启处罚。

| `punish-routing` | 行为 |
| --- | --- |
| `local`（默认） | 在管理员结案所在的子服本地执行一次（与单机完全一致），不发送跨服处罚事件 |
| `target-server` | 若被处罚目标当前在其他子服在线，把处罚任务路由到目标所在子服执行，本机不执行；若目标不在远端在线则回退本机执行 |
| `all` | 本机执行一次，同时向全群广播，其他每个活跃子服各执行一次（适用于未做全群数据同步的封禁/禁言插件） |

安全与幂等保障：

- 共享日志与插件消息中**绝不传输命令字符串**，只传 `reportId`、枚举 `verdict`（反序列化严格校验枚举名）、`staff` 名称和 `targetNode`。
- 执行节点只读取**它自己 `config.yml`** 里的 `punishments.resolved-commands` / `rejected-commands` 模板；远端触发的执行**不会调用第三方 `punishmentChannelRegistry`** 扩展通道，避免外部接口被调用多次。
- 超过 `punish-retention-seconds`（默认 120 秒）的过期 `PUNISH` 事件不再执行，防止离线很久的子服上线后补执行过时处罚。
- 每个子服在本地数据目录维护持久化回执文件 `network-punish-receipts.log`（异步先落盘回执再执行命令），即使执行节点在处罚后 120 秒内重启，也不会因重新读取压缩日志而重复执行同一条处罚。

### 证据同步（`network.sync-evidence`）

当 `sync-evidence: true`（默认）且举报带有采集到的证据元数据时：

- 本地举报保存后异步把证据 JSON 以 `evidence-<reportId>.json.<nodeId>.tmp` 临时文件写入共享目录 `evidence/` 再原子移动为 `evidence-<reportId>.json`（避免半截文件被其他节点读到）。
- 其他子服合并到带证据的 `UPSERT` 时，异步从共享 `evidence/` 拉取并原子写入本地证据目录，保证跨服 `/reports evidence <id>` 和 Web 证据页可用。

### 定时维护单节点委派（`network.maintenance-node`）

群组内所有子服共享举报副本后，如果每个子服都执行自动关闭、过期数据清理、SLA 超时提醒和 SLA 周报推送，会造成重复扫描与重复 Webhook 推送。把 `maintenance-node` 填成其中一个子服的 `node-id`（不区分大小写），就只有该子服执行这三类定时维护；留空则维持每个子服各自执行（与单机行为一致）。

---

## 13.5 命令参考

`/reports network`（别名 `/reports net`）要求权限 `reportdesk.admin`：

| 子命令 | 说明 |
| --- | --- |
| `status`（默认，别名 `info`） | 查看网络开关、节点 ID、代理名、共享目录、同步间隔、插件消息状态与合并统计 |
| `nodes` | 列出活跃远端节点及在线人数、最近心跳时间（最多显示前 `reports.text-page-size` 个） |
| `find <玩家>`（别名 `where`） | 查找玩家在线的远端子服或本服；受管理操作冷却限流并写异步审计 `NETWORK_FIND` |
| `sync` | 手动触发一次立即异步轮询同步；受限流保护并写异步审计 `NETWORK_SYNC` |

其他集成：

- `/reports tp <id>`：在 `cross-server-teleport` 开启时自动尝试跨服传送。
- `/reports help` 新增 `help-network` 帮助条目；管理 GUI 在线配置新增 `network` 分区（23 个标量键，全部支持热重载）。

---

## 13.6 `network` 配置项全表

所有键位于 `config.yml` 的 `network:` 下，由 `ConfigLoader` 校验非法值并告警回退；数值超界自动钳制到安全范围。

| 键 | 默认值 | 合法范围 / 取值 | 说明 |
| --- | --- | --- | --- |
| `enabled` | `false` | `true`/`false` | 群组服总开关；密钥无效时强制为 `false` |
| `node-id` | `''`（按 `server-name` 生成） | `^[A-Za-z0-9_-]{1,32}$` | 节点唯一 ID（比较/文件名时忽略大小写） |
| `proxy-server-name` | `''`（按 `server-name` 清洗） | `^[A-Za-z0-9_.-]{1,64}$` | 代理配置中的服务器名，用于 `Connect` |
| `secret` | `''` | 16~256 字符 | HMAC-SHA256 密钥；不进入 `ConfigKeys` 与聊天回显 |
| `shared-directory` | `'network-sync'` | 非空且不含 `..` | 共享目录；相对路径基于插件数据目录 |
| `sync-interval-seconds` | `5` | 1~300 | 后台轮询共享日志间隔（秒） |
| `heartbeat-interval-seconds` | `15` | 5~600 | 写日志心跳间隔（秒） |
| `node-offline-seconds` | `60` | 15~3600 | 心跳超过该秒数视为节点离线（按本地接收时间计，抗时钟偏差） |
| `clock-skew-seconds` | `120` | 10~3600 | 实时消息与任务时间戳允许的最大时钟偏差（秒） |
| `cross-server-online-check` | `true` | 布尔 | 把远端在线玩家视为在线以通过目标在线限制 |
| `staff-notifications` | `true` | 布尔 | 收到远端新举报时在本服提醒在线管理员 |
| `player-notices` | `true` | 布尔 | 启用跨服玩家通知队列与 ACK 确认 |
| `punish-routing` | `'local'` | `local` / `target-server` / `all` | 联动处罚执行位置路由 |
| `cross-server-teleport` | `true` | 布尔 | 允许 `/reports tp` 跨服切换并传送 |
| `teleport-timeout-seconds` | `60` | 5~600 | 跨服传送请求最长等待秒数 |
| `punish-retention-seconds` | `120` | 10~3600 | 跨服处罚任务最长有效秒数（含重启回执去重窗口） |
| `plugin-messaging` | `true` | 布尔 | 启用 BungeeCord/Velocity 插件消息实时加速（关闭则纯轮询） |
| `sync-evidence` | `true` | 布尔 | 同步证据 JSON 到共享目录并在其他节点拉取 |
| `maintenance-node` | `''`（各服都执行） | `node-id` 格式 | 定时维护（自动关闭/清理、超时提醒、SLA 周报）专属执行节点 |
| `compact-after-events` | `500` | 50~100000 | 追加多少条事件后自动压缩自身日志 |
| `max-journal-size-mb` | `16` | 2~1024 | 自身日志文件超过该 MB 时触发压缩 |
| `tombstone-retention-hours` | `168` | 1~8760 | 删除墓碑保留小时数 |
| `notice-retention-hours` | `24` | 1~720 | 未投递跨服玩家通知最长保留小时数 |
| `max-dedup-entries` | `20000` | 1000~200000 | 事件幂等去重缓存上限条数 |

---

## 13.7 安全模型与性能边界

- **HMAC-SHA256 全量验签**：日志中的每条信封与每条实时内部插件消息都必须携带合法 HMAC 签名（密钥为 `network.secret`），采用常量时间比较；验签失败不计入序号推进，伪造坏行不会阻塞后续合法高序号事件。
- **日志文件归属校验**：从 `nodes/<x>.log` 读到的信封 `origin` 必须与文件名 `<x>` 一致，防止往别人文件里塞伪造来源的事件。
- **实时消息防护**：入口第一行检查 `activeForLiveMessages()`；限制单包最大 32767 字节，忽略自身来源 `origin`，检查 `clock-skew-seconds` 时间窗，并用有界 LRU 去重 envelope ID 防重放。
- **插件消息格式**：出站走原生 `BungeeCord` 通道 `Forward` 子命令（转发到 `reportdesk:net`），跨服切服使用标准 `Connect` 子命令；不为 `PlayerMoveEvent`、`BlockBreakEvent` 新增任何监听器，上下线钩子复用已有的 `PlayerSessionListener`。
- **主线程零 IO**：共享日志、回执文件、证据复制与本地报告落盘全部在后台线程执行；远端合并写库不经过发布钩子，避免广播风暴。
- **维护与更新隔离**：远端合并只写仓库和本地存储，不重复触发 Webhook、不重复调用处罚 SPI 通道；定时维护可用 `maintenance-node` 收敛到单节点。

---

## 13.8 故障排查

| 现象 | 常见原因与处理 |
| --- | --- |
| 开启 `enabled: true` 但 `status` 提示未启用 | 检查控制台是否有 `network.secret` 告警；密钥不足 16 位或超过 256 位会自动禁用，属预期的 fail-closed 行为 |
| 两个子服互相看不到心跳 | ① 检查两边 `shared-directory` 解析后是否指向**同一个物理目录**（相对路径会落在各自 `plugins/ReportDesk/` 下）；② `node-id` 是否不同；③ `secret` 是否完全一致 |
| `network find` 找不到已知在线玩家 | 对方所在节点的 `network.enabled` 是否开启；对方心跳是否超过 `node-offline-seconds`；多机挂载共享盘是否存在严重缓存延迟 |
| 日志里出现签名拒绝或偶发忽略 | 确认所有子服 ReportDesk 版本一致、`secret` 一致；检查服务器 NTP 时间是否偏差超过 `clock-skew-seconds` |
| `/reports tp` 只提示未跳转 | 检查两边 `proxy-server-name` 是否与代理端 `servers` 配置中的名字逐字一致；检查目标子服是否在 `teleport-timeout-seconds` 内收到了日志（可先执行 `/reports network sync` 排除轮询延迟）；无代理环境（纯单机）不支持 `Connect` 切服 |
| 跨服处罚没有执行 | 确认执行目标子服的 `punishments.enabled` 也是 `true` 且对应结论的命令模板非空；远端节点只看 `punishments.*-commands` 本地模板，且 `punish-routing` 需为非 `local` |
