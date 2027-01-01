# 06 · 配置参考

所有业务阈值集中在 `plugins/ReportDesk/config.yml`。`ConfigLoader` 对缺失或非法的值回退到默认值并在控制台告警；代码中不硬编码业务魔法数。增强层功能默认全部关闭。

本章按 `config.yml` 的分区逐一说明。字段名与默认值以源码和默认文件为准。

## 6.1 根级与遥测、更新

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `server-name` | `A Minecraft Server` | 展示、审计与 Webhook 中使用的服务器名 |
| `language` | `zh_CN` | 默认语言；玩家语言无法识别时回退到此值 |
| `metrics.enabled` | `true` | bStats 总开关；关闭时不创建客户端、无网络请求 |
| `metrics.service-id` | `0` | bStats 插件 ID；`0` 表示未注册，即使 enabled 也不上报 |
| `metrics.health-cache-ttl-seconds` | `60` | `/reports metrics` 聚合结果缓存秒数（0-86400）；`0` 表示每次重新聚合 |
| `update-check.enabled` | `true` | 开服后台检查更新 |
| `update-check.endpoint` | GitHub Releases latest API | 版本信息地址；也接受返回 JSON（含 `version`）或纯文本版本号的端点 |
| `update-check.timeout-seconds` | `5` | 后台请求超时，不影响启动 |
| `update-check.notify-admins` | `true` | 发现新版本时管理员进服提醒一次 |

## 6.2 语言检测 `language-detection`

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `per-player-enabled` | `true` | 按玩家客户端语言逐人渲染（增强层，默认开） |
| `detect-java` | `true` | 是否探测 Java 客户端语言；`false` 时 Java 玩家一律用默认语言。基岩玩家语言始终探测 |

支持 12 种语言：`zh_CN`、`zh_TW`、`en_US`、`pt_BR`、`es_ES`、`ru_RU`、`de_DE`、`fr_FR`、`tr_TR`、`pl_PL`、`ja_JP`、`ko_KR`。

## 6.3 存储 `storage`

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `directory` | `data` | 数据目录（相对插件数据目录）；修改后需重启 |
| `backup-on-save` | `true` | 合并快照前备份 `reports.json` |
| `max-backups` | `5` | 最多保留备份数 |
| `backup-interval-minutes` | `60` | 两次备份最小间隔 |
| `shutdown-timeout-seconds` | `5` | 关闭时等待异步写入的最长时间 |
| `compact-after-entries` | `50` | WAL 累计多少条后合并进快照 |
| `compact-interval-minutes` | `360` | 两次合并的最大间隔；`0` 表示只按条数合并 |
| `wal-fsync-mode` | `always` | WAL 落盘策略：`always` 每次追加 fsync、`interval` 按间隔 fsync、`off` 仅依赖系统刷盘；修改后需重启 |
| `wal-fsync-interval-millis` | `1000` | `wal-fsync-mode=interval` 时两次 fsync 的最小间隔；`0` 表示每次追加都 fsync |

## 6.4 举报限制 `limits`

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `command-cooldown-millis` | `1000` | 同一玩家两次 `/report` 的最小间隔 |
| `cooldown-seconds` | `60` | 举报冷却；`0` 关闭 |
| `daily-limit` | `10` | 每日举报上限；`0` 不限 |
| `same-target-interval-seconds` | `300` | 对同一目标重复举报间隔；`0` 关闭 |
| `duplicate-window-seconds` | `600` | 同一举报人+目标视为重复的时间窗；`0` 关闭 |
| `max-open-per-target` | `3` | 单目标最多同时存在的未结举报；`0` 不限 |
| `min-account-age-minutes` | `0` | 举报人最低账号注册时长；`0` 关闭 |
| `block-self-report` | `true` | 禁止举报自己 |
| `allow-offline-target` | `true` | 允许举报离线玩家 |
| `require-target-online` | `false` | 强制目标在线（优先于上一项） |
| `bypass-permission` | `reportdesk.bypass.limits` | 拥有者不受冷却/上限/间隔限制 |

## 6.5 举报主体 `reports`

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `text-page-size` | `10` | 文本列表每页条数 |
| `gui-page-size` | `28` | 管理 GUI 每页条数（上限/推荐 28） |
| `auto-close-enabled` | `true` | 自动关闭超时未处理举报 |
| `auto-close-days` | `14` | 超过多少天未处理自动关闭 |
| `retention-days` | `90` | 已结举报保留天数；`0` 永久 |
| `maintenance-interval-minutes` | `30` | 维护任务间隔 |
| `stats-top-targets` | `3` | 统计展示的热门目标数 |
| `staff-stats-top` | `5` | 统计展示的处理量 Top 管理员数 |
| `default-category` | `other` | 默认分类 ID |
| `bulk-max` | `50` | 单次批量操作上限，防误操作 |
| `stats-trend-days` | `7` | 趋势图天数 |

### 优先级与 SLA `reports.priority`

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `enabled` | `true` | 启用优先级与超时提醒；关闭后所有举报用分类默认优先级 |
| `repeat-offender-threshold` | `3` | 目标未结数达到多少时提升优先级；`0` 关闭 |
| `repeat-offender-level` | `high` | 提升到的级别：`low/normal/high/urgent` |
| `overdue-check-minutes` | `15` | 超时检查间隔 |
| `overdue-alert-enabled` | `true` | 超时提醒在线管理员（每条仅一次） |
| `sla-hours.urgent` / `high` / `normal` / `low` | `2` / `6` / `24` / `72` | 各优先级处理时限；`0` 不追踪超时 |

### 对话 `reports.replies`

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `enabled` | `true` | 启用举报对话 |
| `allow-player-replies` | `true` | 允许举报人回复自己的举报 |
| `max-length` | `300` | 单条回复最大长度 |
| `max-per-report` | `50` | 每条举报最多回复数 |
| `notify` | `true` | 新回复时通知对方 |

### 聊天多选 `reports.chat-report`（增强层）

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `enabled` | `false` | 启用聊天记录多选举报 |
| `category` | `chat` | 触发选择器的分类 ID 或别名 |
| `max-selected` | `5` | 一次最多勾选的聊天条数 |

> 需同时开启 `evidence.enabled`、`evidence.capture-on-report` 与 `evidence.capture.chat-log` 才有聊天记录可选。

### 举报分类 `reports.categories`

键名即分类 ID，可自行增删。每项字段：

- `display`：显示名兜底；语言包中 `categories.<ID>.name` 优先。
- `icon`：Bukkit Material 名。
- `aliases`：命令别名列表。
- `enabled`：是否启用。
- `priority`：展示排序权重（越大越靠前）。
- `severity`：严重度，映射到默认优先级：`high`→HIGH、`normal`→NORMAL、`low`→LOW。
- `description`：描述行列表（语言包优先）。

内置 7 类：`cheating`、`chat`、`grief`、`advertising`、`bug`、`inappropriate`、`other`。结构项，仅通过文件编辑。

## 6.6 界面 `gui`

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `enabled` | `true` | GUI 总开关；关闭后只能用命令 |
| `fill-empty-slots` | `true` | 填充空白槽位 |
| `close-on-action` | `false` | 管理操作后自动关闭 GUI |
| `frame-border-material` | `LIGHT_BLUE_STAINED_GLASS_PANE` | 外圈边框材质 |
| `frame-panel-material` | `LIGHT_GRAY_STAINED_GLASS_PANE` | 内部背景材质 |
| `frame-corner-material` | `WHITE_STAINED_GLASS_PANE` | 四角材质 |
| `sounds.enabled` | `true` | GUI 音效 |
| `sounds.click` / `success` / `error` | `ui.button.click` / `entity.player.levelup` / `entity.villager.no` | 音效名 |
| `admin.enabled` | `true` | 管理台开关 |
| `admin.confirm-destructive` | `true` | 破坏性操作二次确认 |
| `report-entry-head.enabled` | `false` | 增强层：右键带 `reportdesk:report_entry_head` PDC 标记的物品打开目标选择；仅用 `InventoryClickEvent`，关闭时不注册监听器 |

无效材质名会在启动时告警并回退到默认玻璃材质。

## 6.7 通知 `notifications`

**管理员通知 `notifications.staff`**：`enabled=true`、`permission=reportdesk.notify`、`sound-enabled=true`、`sound=block.note_block.pling`。

**举报人通知 `notifications.reporter`**：

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `enabled` | `true` | 状态变化时通知举报人 |
| `queue-offline` | `true` | 离线通知暂存，上线补发 |
| `max-queued` | `20` | 每位玩家最多暂存数（超出丢最旧） |
| `queue-retention-days` | `30` | 暂存保留天数；`0` 永久 |
| `notify-target-on-close` | `true` | 结案时通知被举报人 |

**关注 `notifications.watchlist`**：`enabled=true`、`max-targets=20`、`notify-on-report=true`。

其他：

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `assign-notify-enabled` | `true` | 指派/转派定向提醒（仅在 staff 广播关闭时补发） |
| `broadcast.enabled` | `false` | 全服广播新举报（默认关，避免刷屏） |
| `sla.weekly-enabled` | `false` | SLA 周报（增强层） |
| `sla.interval-hours` | `168` | 周报推送间隔 |

**Webhook `notifications.webhook`**：

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `enabled` | `false` | Discord Webhook 总开关（异步发送） |
| `url` | 空 | Webhook 地址 |
| `timeout-seconds` | `5` | 超时 |
| `username` / `avatar-url` | `ReportDesk` / 空 | 展示名与头像 |
| `events.created` / `claimed` / `closed` | `true` / `true` / `true` | 推送哪些事件 |
| `retry-count` | `2` | 失败重试次数（指数退避） |
| `retry-base-seconds` | `5` | 重试基础间隔 |
| `failure-alert-enabled` | `true` | 重试耗尽后站内告警管理员 |
| `secondary-url` | 空 | 第二地址；SLA 摘要与失败告警分流至此 |
| `sla-events-enabled` | `true` | 向 Webhook 发送 SLA 超期摘要 |

## 6.8 证据 `evidence`（增强层，默认关闭）

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `enabled` | `false` | 证据层总开关 |
| `capture-on-report` | `true` | 提交时采集在线目标快照 |
| `retention-days` | `30` | 证据保留天数；`0` 永久 |
| `chat-log-size` | `20` | 每玩家保留聊天条数 |
| `chat-max-length` | `256` | 单条聊天最大字符数 |
| `capture.location` / `game-mode` / `health` / `inventory` / `chat-log` / `ping` | `true` | 快照字段开关 |
| `capture.inventory-max-items` | `41` | 最多记录的物品栏槽位 |
| `capture.display-name-max-length` | `80` | 物品显示名最大字符 |

采样与检测子项见 [11 增强功能层](11-enhancements.md)。

## 6.9 处罚与后处理（增强层）

`punishments`（默认关闭）：`enabled=false`、`resolved-commands=[]`、`rejected-commands=[]`。结案为成立/不成立时执行命令，占位符 `%player% %reason% %id% %staff% %verdict%`。

`post-process`（默认关闭）：`enabled=false`、`punishment-commands=[]`、`reward-commands=[]`、`max-per-command=200`。结案为成立后弹出人工确认面板。占位符额外支持 `%reporter% %category%`。与自动联动处罚相互独立。

## 6.10 基岩表单 `bedrock-forms`（增强层）

`enabled=false`。开启后 Geyser + Floodgate 玩家使用原生表单；未安装时反射探测降级为不可用，不影响 Java 玩家。

## 6.11 智能优先级 `smart-priority`（增强层）

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `enabled` | `false` | 总开关 |
| `weights.reporter-credibility` | `30` | 举报人信誉权重 |
| `weights.target-history` | `20` | 目标历史权重 |
| `weights.detail-quality` | `25` | 详情质量权重 |
| `weights.chat-evidence` | `10` | 聊天证据权重 |
| `weights.category-severity` | `15` | 分类严重度权重 |
| `thresholds.urgent-score` | `90` | ≥ 提升为紧急 |
| `thresholds.high-score` | `70` | ≥ 至少提升到高 |
| `thresholds.garbage-score` | `30` | ≤ 按垃圾处理 |
| `garbage-action` | `flag` | `flag` / `demote` / `auto-close` |

加载时强制 `garbage ≤ high ≤ urgent`。

## 6.12 审计、配置编辑器与安全

**审计 `audit`**：`enabled=true`、`retention-days=180`、`page-size=10`、`max-size-mb=0`（不限，只按天数保留）。

**在线配置 `config-editor`**：`enabled=true`、`backup-on-save=true`、`max-backups=5`、`max-value-length=256`。

**安全 `security`**：

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `admin-cooldown-millis` | `300` | 管理操作限流 |
| `pending-timeout-seconds` | `120` | GUI 聊天输入超时 |
| `detail-min-length` / `detail-max-length` | `2` / `200` | 详情长度 |
| `note-max-length` | `500` | 备注最大长度 |
| `max-notes-per-report` | `20` | 每举报备注上限 |
| `detail-required` | `false` | 是否强制填详情 |
| `allow-color-codes` | `false` | 是否允许 § 颜色码 |
| `player-name-pattern` | `^[A-Za-z0-9_]{3,16}$` | 玩家名校验正则 |
| `blocked-words` | `[]` | 屏蔽词（不区分大小写） |
| `ip-hash-enabled` | `false` | 采集举报人 IP 加盐哈希 |
| `ip-hash-salt` | 空 | IP 哈希盐值（修改后新举报哈希变化） |

## 6.13 Web 控制台 `web-api`

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `enabled` | `true` | 控制台总开关 |
| `bind` | `127.0.0.1` | 绑定地址；`0.0.0.0` 暴露到所有网卡 |
| `port` | `8888` | 监听端口 |
| `sse-enabled` | `true` | SSE 实时推送 |
| `sse-heartbeat-seconds` | `25` | SSE 心跳间隔 |
| `max-sse-clients` | `25` | 同时连接上限 |
| `token-ttl-minutes` | `480` | 登录 token 有效期 |
| `rate-limit-per-minute` | `120` | 单会话每分钟请求数 |
| `login-limit-per-minute` | `10` | 单个来源客户端 IP 每分钟登录失败数 |
| `login-user-limit-per-minute` | `10` | 单个用户名每分钟登录失败数（防分布式撞库） |
| `trusted-proxy-ips` | `''` | 受信任反向代理 IP 列表（逗号分隔，仅 IP 字面量；留空不信任 `X-Forwarded-For`） |
| `max-body-bytes` | `65536` | 请求体最大字节 |
| `page-size` | `20` | 接口默认分页大小 |
| `snapshot-limit` | `1000` | 仪表盘一次拉取上限 |
| `task-history-limit` | `50` | 内存保留的导出/维护任务状态条数（1–500） |
| `turnstile-enabled` | `false` | Cloudflare Turnstile 人机校验 |
| `turnstile-site-key` / `turnstile-secret-key` | 空 / 空 | 公有/私有 key；开启后 secret 为空则登录 fail-closed |
| `accounts` | `{}` | 浏览器账号；空则生成临时管理员 |

各值在 `WebApiConfig` 中被钳制到安全范围（例如端口 1–65535、token 1–10080 分钟、body 512–4194304 字节），损坏的配置不会打开无界端口或接受无限请求。详见 [08 Web 控制台](08-web-console.md)。

## 6.14 群组服 `network`

用于 Velocity / BungeeCord 代理下多个子服之间的可选联动，**默认整体关闭**（`enabled: false`），不引入数据库。完整的共享日志架构、HMAC 安全模型、部署步骤与故障排查见 [13 群组服支持](13-network.md)。

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `enabled` | `false` | 群组服总开关；`secret` 长度不在 16~256 时强制保持 `false`（fail-closed） |
| `node-id` | `''`（按 `server-name` 生成） | 本节点唯一标识（1~32 位字母/数字/`_`/`-`），群组内不可重复 |
| `proxy-server-name` | `''`（按 `server-name` 清洗） | 代理端配置中的服务器名（用于 `Connect` 跨服切服） |
| `secret` | `''` | 共享 HMAC-SHA256 密钥（16~256 字符）；**不进入 `ConfigKeys`**，不可在聊天/GUI 中查看或编辑 |
| `shared-directory` | `'network-sync'` | 共享同步目录；禁止 `..`，相对路径基于各子服 `plugins/ReportDesk/` 解析，多子服互通应填共同绝对路径或挂载点 |
| `sync-interval-seconds` | `5` | 后台轮询共享日志间隔（1~300 秒） |
| `heartbeat-interval-seconds` | `15` | 写节点心跳间隔（5~600 秒） |
| `node-offline-seconds` | `60` | 超过多少秒无心跳视为节点离线（15~3600） |
| `clock-skew-seconds` | `120` | 插件消息与任务时间戳允许的最大时钟偏差（10~3600 秒） |
| `cross-server-online-check` | `true` | 跨服在线目标识别（补全 UUID 与 `targetServer`，联动 `limits.require-target-online` / `allow-offline-target`） |
| `staff-notifications` | `true` | 收到远端同步来的新举报时在本服提醒在线管理员 |
| `player-notices` | `true` | 启用跨服玩家通知队列与全群 ACK 确认 |
| `punish-routing` | `'local'` | `local` / `target-server` / `all`；需 `punishments.enabled: true` 才生效 |
| `cross-server-teleport` | `true` | `/reports tp` 跨服切服并自动传送 |
| `teleport-timeout-seconds` | `60` | 跨服传送请求最长等待时间（5~600 秒） |
| `punish-retention-seconds` | `120` | 跨服处罚任务有效期（10~3600 秒），过期离线节点不再补执行 |
| `plugin-messaging` | `true` | BungeeCord / Velocity 插件消息实时唤醒与心跳加速；关闭后仅靠共享日志轮询 |
| `sync-evidence` | `true` | 在共享目录同步并拉取证据 JSON |
| `maintenance-node` | `''` | 定时维护（自动关闭/保留清理、SLA 超时提醒、SLA 周报）专属执行 `node-id`；留空各子服都执行 |
| `compact-after-events` | `500` | 追加多少条事件后压缩本节点日志（50~100000） |
| `max-journal-size-mb` | `16` | 本节点日志超过多少 MB 触发压缩（2~1024） |
| `tombstone-retention-hours` | `168` | 删除墓碑保留小时数（1~8760） |
| `notice-retention-hours` | `24` | 未投递跨服通知保留小时数（1~720） |
| `max-dedup-entries` | `20000` | 跨服幂等去重缓存最大条数（1000~200000） |

其中除 `secret` 外的 23 个标量键均已注册进 `ConfigKeys`，在线修改后通过 `NetworkService.reconfigure` 热生效。

## 6.15 Java 原生表单 `native-forms`（增强层，默认关闭）

用于 Minecraft Java **1.21.6+** 客户端的官方自定义对话框（Dialog / Custom Form）支持，需服务端提供 Paper Dialog API（**Paper 系 1.21.7+**；Paper 1.21.6 服务端本身尚无 `Dialog` API）。关闭或不兼容时自动回退箱子 GUI / 文本视图。完整支持矩阵、流程与安全设计见 [14 Java 原生自定义表单](14-native-forms.md)。

| 键 | 默认值 | 说明（范围） |
| --- | --- | --- |
| `enabled` | `false` | 总开关；关闭时所有入口第一行一次判断直接返回 |
| `callback-lifetime-minutes` | `15` | 按钮回调有效分钟数（1~120） |
| `callback-max-uses` | `8` | 回调最大触发次数（1~64；另有一次性令牌防双击） |
| `submit-cooldown-millis` | `1500` | 每玩家表单提交冷却毫秒（200~10000） |
| `min-client-protocol` | `771` | 最低客户端协议号（1~5000，默认 771 = 1.21.6） |
| `text-input-width` | `320` | 文本/下拉输入框宽度像素（100~1024） |
| `input-max-chars` | `256` | 文本控件字符上限（16~1024，另与业务长度取小） |
| `multiline-detail` | `true` | 详情/备注/回复是否用多行文本控件 |
| `detail-max-lines` | `4` | 多行输入最大行数（1~32） |
| `detail-height` | `72` | 多行输入框高度像素（32~512） |
| `body-max-chars` | `600` | 正文详情/备注摘要最大字符数（100~2000） |
| `menu-columns` | `2` | `multiAction` 菜单按钮列数（1~6） |
| `list-page-size` | `8` | 原生列表每页条目数（1~24） |

全部 13 个标量键已注册进 `ConfigKeys`，支持在线编辑并热重载。

## 6.16 在线编辑的键范围

`ConfigKeys` 注册了全部可在线查看/编辑的**标量**键（211 个）。结构项（分类、处罚命令列表、屏蔽词、`web-api.accounts`、`web-api.bind`）与敏感密钥（`network.secret`）不在其中，只能改文件。带 `restartRequired=true` 的键（`storage.*` 多项）在线修改后会提示需重启。

编辑流程：`/reports config set` → `ConfigKey.parse` 复用与文件加载相同的校验 → `ConfigEditService` 异步写回（保留注释、可选备份、轮转）→ 校验通过后热应用；被钳制或忽略的值会被拒绝而非静默写入。`web-api.*` 的编辑会延迟重建 HTTP 监听器，但不使会话失效。
