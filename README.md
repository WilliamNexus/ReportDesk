<div align="center">

<img src="icon/ReportDesk.png" alt="ReportDesk" width="180" />

# ReportDesk

**面向 Minecraft 服务器的举报中心：玩家举报、管理员受理、证据留存与现代化管理后台，一个 Jar 全部搞定。**

*An all-in-one player reporting desk for Minecraft servers — in-game GUI, staff workflow, async storage, audit trail, optional evidence layer, and a browser console in a single jar.*

[![License: GPL-3.0-only](https://img.shields.io/badge/License-GPL--3.0--only-blue.svg)](LICENSE)
[![Java](https://img.shields.io/badge/Java-17%2B-orange.svg)](build.gradle.kts)
[![Minecraft](https://img.shields.io/badge/Minecraft-1.20%2B-green.svg)](src/main/resources/paper-plugin.yml)
[![Folia](https://img.shields.io/badge/Folia-supported-purple.svg)](src/main/resources/paper-plugin.yml)

[快速开始](#快速开始) · [功能总览](#功能总览) · [命令与权限](#命令与权限) · [配置](#配置) · [Web 控制台](#web-控制台) · [开发者 API](#开发者-api) · [常见问题](#常见问题)

</div>

---

## 目录

- [为什么选择 ReportDesk](#为什么选择-reportdesk)
- [兼容性](#兼容性)
- [快速开始](#快速开始)
  - [安装](#安装)
  - [首次启动](#首次启动)
  - [玩家举报流程](#玩家举报流程)
  - [管理员受理流程](#管理员受理流程)
- [功能总览](#功能总览)
  - [举报与受理](#举报与受理)
  - [通知与关注](#通知与关注)
  - [数据、审计与统计](#数据审计与统计)
  - [增强层（默认关闭）](#增强层默认关闭)
- [命令与权限](#命令与权限)
  - [玩家命令](#玩家命令)
  - [管理员命令](#管理员命令)
  - [权限节点](#权限节点)
- [配置](#配置)
  - [配置分区速查](#配置分区速查)
  - [在线编辑与热重载](#在线编辑与热重载)
  - [举报分类](#举报分类)
- [Web 控制台](#web-控制台)
  - [启用与登录](#启用与登录)
  - [界面功能](#界面功能)
  - [账号与安全](#账号与安全)
  - [HTTP API](#http-api)
- [开发者 API](#开发者-api)
  - [获取 API 实例](#获取-api-实例)
  - [只读查询](#只读查询)
  - [写入操作](#写入操作)
  - [扩展点 SPI](#扩展点-spi)
  - [事件](#事件)
  - [线程模型](#线程模型)
- [架构与设计约束](#架构与设计约束)
- [从源码构建](#从源码构建)
- [常见问题](#常见问题)
- [许可证](#许可证)

---

## 为什么选择 ReportDesk

举报系统的难点从来不是「做一个表单」，而是**在不拖慢服务器的前提下，让每一条举报都有一个可追溯的结局**。ReportDesk 围绕这一点设计：

- **零配置即可用**：放入 `plugins/` 重启后，`/report` 与 Web 控制台立即可用；首次启动会生成临时管理员账号并在控制台醒目提示。
- **主线程安全**：所有文件与审计写入都异步执行；Bukkit 状态的读写调度回主线程；Folia 下按区域线程调度。
- **默认克制**：证据采集、轨迹记录、自动检测、联动处罚等增强功能**全部默认关闭**，关闭路径只做一次开关判断，不注册高频监听器。
- **可扩展**：稳定的 `com.reportdesk.api` 接口、12 个事件与 6 类 SPI，方便其它插件接入，而不依赖内部实现类。
- **多语言**：内置 12 种语言，可按玩家客户端语言逐人渲染界面。
- **单 Jar 分发**：Adventure、Gson、bStats 均已重定位并打包，无需额外依赖。

## 兼容性

| 项目 | 要求 / 支持 |
| --- | --- |
| Java | 17 或更高（编译目标 Java 17） |
| 服务端 | Spigot、Paper、Purpur、Leaves、Folia（1.20+） |
| API 版本 | `1.20`（[paper-plugin.yml](src/main/resources/paper-plugin.yml) 与 [plugin.yml](src/main/resources/plugin.yml) 一致） |
| 编译依赖 | Spigot API 1.20.1（仅编译期，运行时由服务端提供） |
| 可选集成 | Geyser + Floodgate（基岩版原生表单，需手动开启增强层） |
| Java 原生表单（可选） | 客户端 Minecraft Java 1.21.6+（协议 771+）且服务端为提供 Dialog API 的 Paper 系核心（Paper 1.21.7+；Paper 1.21.6 服务端无 Dialog API，自动回退原 GUI）；`native-forms.enabled` 默认关闭 |

> Paper 系列核心从 `paper-plugin.yml` 读取元数据，Spigot 读取 `plugin.yml`；命令在两者下均通过 descriptors 或运行时 `CommandMap` 回退注册。

---

## 快速开始

### 安装

1. 从 [Releases](https://github.com/WilliamNexus/ReportDesk/releases) 下载最新的 `ReportDesk-<版本>.jar`。
2. 将 Jar 放入服务端的 `plugins/` 目录。
3. 重启服务端。首次启动会在 `plugins/ReportDesk/` 下生成 `config.yml`、`lang/`、`data/` 等文件。
4. 修改配置后执行 `/reports reload`；`/reports update` 可手动检查新版本（开服时也会自动检查一次）。

### 首次启动

若 `web-api.accounts` 为空，插件会自动生成临时管理员账号，并通过三种渠道提醒：

- 控制台输出醒目的 `ACTION REQUIRED` 横幅，包含用户名、密码与控制台地址；
- 管理员（OP 或 `reportdesk.admin`）进服时的聊天提醒；
- 文件 `plugins/ReportDesk/web-console-credentials.txt`（异步写入）。

打开横幅中的地址（默认 `http://localhost:8888/`）即可登录。要设置永久账号，请在 `config.yml` 的 `web-api.accounts` 中写入 SHA-256 密码摘要与权限列表；配置生效后临时账号会被替换。

> 仅在 localhost 使用时可保持 `bind: 127.0.0.1`。若改为 `0.0.0.0` 暴露到局域网/公网，请务必先配置固定账号，并自行设置防火墙与反向代理。

### 玩家举报流程

1. 玩家执行 `/report` 打开举报面板；
2. 选择目标玩家 → 选择分类 → 填写详情 → 提交；
3. 也可直接快捷提交：`/report <玩家> <分类> <详情>`；
4. 使用 `/report status`、`/report view <id>` 查看进度，`/report reply <id> <内容>` 与管理员对话。

系统内置冷却、每日上限、同目标间隔、重复窗口、最短详情长度、屏蔽词等校验，违规输入会被明确拒绝。

### 管理员受理流程

1. `/reports` 或 `/reports menu` 打开管理台，认领（claim）举报；
2. 查看证据、备注、与玩家对话；
3. 结案为「成立 / 不成立 / 重复」，可附带备注；
4. `/reports stats` 查看统计，`/reports audit` 查看审计记录。

---

## 功能总览

### 举报与受理

- **图形界面 + 命令双通道**：玩家面板和管理台均使用 Inventory GUI，聊天输入支持取消与超时。
- **分类可配置**：内置作弊、聊天违规、破坏/偷窃、广告、漏洞利用、不当内容、其它 7 类；可自行增删分类、别名、图标、严重度。
- **状态流转**：OPEN → CLAIMED → RESOLVED / REJECTED / DUPLICATE / AUTO-CLOSED，支持重开与删除。
- **举报对话**：玩家与管理员可在举报下互发回复，离线通知暂存并在上线后补发。
- **优先级与 SLA**：按分类严重度、重复违规目标等维度提升优先级；超时提醒在线管理员（每举报仅一次）。
- **批量操作**：`/reports bulk close`、`/reports bulk export`，单次处理上限由 `reports.bulk-max` 控制。
- **基岩版表单**：开启 `bedrock-forms.enabled` 后，Geyser/Floodgate 玩家可使用原生表单，Java 玩家不受影响。
- **Java 1.21.6+ 原生自定义表单**：开启 `native-forms.enabled` 后，满足条件的客户端可使用官方原生对话框自定义表单（文本/多行输入、分类下拉）提交举报、查看历史与管理队列；采用纯反射桥接，不支持的环境自动回退箱子 GUI。详见 [docs/14-native-forms.md](docs/14-native-forms.md)。

### 通知与关注

- 新举报通知拥有 `reportdesk.notify` 权限的在线管理员，可伴随提示音。
- 举报人状态变更通知支持离线队列；被举报人结案通知可开关。
- `/reports watch <玩家>` 关注玩家，其新举报会提醒关注者。
- Discord Webhook 异步推送，支持重试、失败告警与独立分流地址。
- SLA 周报可周期推送至 Webhook（默认关闭）。

### 数据、审计与统计

- **异步持久化**：日常增量追加 `reports.log`，按条数/时间合并回 `reports.json`；保存前可备份并限制备份数量。
- **操作日志**：管理员、玩家与系统操作统一异步写入，支持按角色筛选，并按保留天数与总大小清理。
- **统计与趋势**：`/reports stats` 展示总量、热门目标、处理量 Top、新建/结案趋势；Web 控制台提供仪表盘与 SLA 概览。
- **CSV 导出**：支持单条与批量导出，写入前对公式注入字符做转义处理。
- **IP 哈希**：可选的加盐哈希用于封禁溯源，仅存哈希、不落明文 IP（默认关闭）。

### 增强层（默认关闭）

| 功能 | 配置项 | 说明 |
| --- | --- | --- |
| 证据采集 | `evidence.enabled` | 提交时采集在线目标快照（位置、模式、血量、物品栏、聊天、Ping） |
| 方块破坏采样 | `evidence.block-break.enabled` | 仅开启后注册 `BlockBreakEvent`，轻量入队、异步落盘 |
| 轨迹采样 | `evidence.movement.enabled` | 仅开启后注册 `PlayerMoveEvent`，第一行判断开关立即返回 |
| 自动检测 | `evidence.auto-detect.enabled` | 高频破坏/刷屏检测，只生成报告或提醒，绝不自动处罚 |
| 联动处罚 | `punishments.enabled` | 结案时执行命令，占位符可玩家/分类/原因/处理人 |
| 结案后处理面板 | `post-process.enabled` | 人工确认的处罚/奖励模板，与自动联动相互独立 |
| 智能优先级 | `smart-priority.enabled` | 五维加权评分，可提升优先级或标记垃圾举报 |
| SLA 周报 | `notifications.sla.weekly-enabled` | 周期推送超时统计摘要 |
| Java 原生自定义表单 | `native-forms.enabled` | Java 1.21.6+ 客户端官方 Dialog 举报表单、历史与管理队列（需服务端 Paper 1.21.7+ Dialog API） |

### 群组服支持（默认关闭）

开启 `network.enabled: true` 后，可在 Velocity / BungeeCord 代理下让多个子服共享举报副本（代理端无需安装额外插件，也不依赖数据库）：

- 各子服保留本地文件存储，仅往共享目录写自己专属的同步日志，避免多服共用 WAL 丢数据；HMAC-SHA256 全量验签 + 最后写入者胜出与删除墓碑防复活。
- 支持跨服在线名单与 `/reports network find` 查询、跨服在线目标判定（补全 `targetServer`）、跨服玩家通知与全群 ACK 确认。
- 支持 `/reports tp` 跨服切服传送（`Connect` + 目标子服权限二次复核）和跨服联动处罚路由（只执行目标机本地配置的处罚模板）。
- 支持证据同步、`/reports network [status|nodes|find|sync]` 状态与运维命令、定时维护单节点委派。

完整部署说明见 [docs/13-network.md](docs/13-network.md)。

> 设计红线：增强功能默认 `false`；关闭时入口处一次判断直接返回，不读配置、不调度异步任务、不注册高频监听器。所有业务阈值都在 `config.yml`，代码中无业务魔法数。

---

## 命令与权限

### 玩家命令

| 命令 | 说明 |
| --- | --- |
| `/report` | 打开举报 GUI；无 GUI 权限时给出提示 |
| `/report <玩家>` | 进入分类选择 |
| `/report <玩家> <分类> <详情>` | 直接提交（分类支持别名） |
| `/report status` / `list` | 查看自己提交的举报 |
| `/report history [状态] [页]` | 分页查看举报历史与统计 |
| `/report view <id>` / `info` | 查看单条举报详情 |
| `/report reply <id> <内容>` | 回复举报对话 |
| `/report replies <id> [页]` / `thread` | 查看对话记录 |
| `/report cancel` | 取消当前聊天输入 |
| `/report native [玩家\|list]` | 显式打开 Java 原生自定义表单（别名 `form`、`dialog`；需 `native-forms.enabled` 与兼容环境） |

别名：`/rdreport`、`/jb`。

### 管理员命令

`/reports`（别名 `/reportdesk`、`/rd`）常用子命令：

| 子命令 | 说明 |
| --- | --- |
| `help` | 查看完整帮助 |
| `menu` | 打开管理 GUI |
| `list [筛选] [页]` | 举报列表与筛选（状态、排序、智能分） |
| `claim` / `release` | 认领 / 释放举报 |
| `assign <id> <管理员>` / `transfer <id> <管理员>` | 指派 / 转派给在线管理员 |
| `close <id> <结论> [备注]` | 结案，结论：`resolved` / `rejected` / `duplicate` |
| `reopen <id>` / `delete <id>` | 重开 / 删除举报 |
| `note <id> <内容>` / `reply <id> <内容>` | 添加备注 / 回复 |
| `evidence <id>` | 查看证据 |
| `watch <玩家>` / `unwatch <玩家>` / `watching` | 关注 / 取消关注 / 列表 |
| `stats` / `audit [角色] [页]` | 统计 / 操作日志 |
| `export` / `bulk close` / `bulk export` | 导出与批量操作 |
| `purge [天数]` | 清理过期数据 |
| `config <list|get|set|reset>` | 游戏内查看/编辑配置 |
| `network [status|nodes|find|sync]` | 群组服状态、活跃节点、在线查询与手动同步（需 `network.enabled`） |
| `native [queue\|list\|view <id>\|help]` | Java 原生表单管理工作台（别名 `dialog`，需 `native-forms.enabled` 与兼容环境） |
| `reload` / `update` | 重载插件 / 检查更新 |
| `smart review [天数]` | 智能优先级准确率复盘（需开启增强层） |

### 权限节点

| 权限 | 默认 | 说明 |
| --- | --- | --- |
| `reportdesk.report` | true | 提交举报 |
| `reportdesk.admin` | op | 使用管理台 |
| `reportdesk.admin.close` | op | 结案 |
| `reportdesk.admin.assign` | op | 指派与转派 |
| `reportdesk.admin.delete` | op | 删除与清理 |
| `reportdesk.notify` | op | 接收新举报通知 |
| `reportdesk.evidence` | op | 读取证据 |
| `reportdesk.reload` | op | 重载插件 |
| `reportdesk.config` | op | 游戏内查看/编辑配置 |
| `reportdesk.watch` | op | 关注玩家 |
| `reportdesk.bypass.limits` | false | 绕过冷却与上限 |
| `reportdesk.bypass.evidence` | false | 免于证据采集 |

> Web 控制台使用独立的权限模型（`admin`、`close`、`assign`、`delete`、`config`、`watch`、`evidence`、`maintenance`），与游戏内权限互不影响。

---

## 配置

所有业务阈值集中在 `plugins/ReportDesk/config.yml`，缺失或非法的值会自动回退到默认值并在控制台告警。语言包位于 `lang/`，内置 `zh_CN`、`zh_TW`、`en_US`、`pt_BR`、`es_ES`、`ru_RU`、`de_DE`、`fr_FR`、`tr_TR`、`pl_PL`、`ja_JP`、`ko_KR` 共 12 种。

### 配置分区速查

| 分区 | 作用 |
| --- | --- |
| `language` / `language-detection` | 默认语言与按玩家客户端语言自动切换 |
| `storage` | 数据目录、备份、压缩与关闭等待 |
| `limits` | 命令冷却、举报冷却、每日上限、同目标间隔、重复窗口 |
| `reports` | 分页、自动关闭、保留天数、批量上限、优先级与 SLA、回复、聊天多选、分类 |
| `gui` | GUI 开关、填充、边框材质、音效、管理台二次确认 |
| `notifications` | 管理员/举报人/关注/广播/Webhook/SLA 周报 |
| `evidence` | 证据层、快照字段、方块/轨迹采样、自动检测 |
| `punishments` / `post-process` | 联动处罚与结案后处理面板 |
| `bedrock-forms` | 基岩版原生表单（需 Geyser + Floodgate） |
| `native-forms` | Java 1.21.6+ 原生自定义表单（需服务端 Paper 1.21.7+ Dialog API，默认关闭，详见 `docs/14-native-forms.md`） |
| `smart-priority` | 智能优先级权重与阈值 |
| `audit` / `config-editor` / `security` | 操作日志、在线配置、输入校验与 IP 哈希 |
| `metrics` | bStats 匿名遥测（ID 为 0 时不上报） |
| `update-check` | 开服自动检查更新与版本提醒 |
| `web-api` | Web 控制台端口、SSE、会话、账号、Turnstile |
| `network` | 群组服（Velocity / BungeeCord）共享日志同步、在线判定、跨服通知/传送/处罚路由（默认关闭，详见 `docs/13-network.md`） |

### 在线编辑与热重载

- 游戏内：`/reports config list`、`get <key>`、`set <key> <value>`、`reset <key>`（需 `reportdesk.config`）。
- Web 控制台「配置」页支持可视化编辑、搜索、备份与一键重载。
- 修改 `web-api` 相关键会安全重建 HTTP 服务，**不会让已登录会话失效**。
- `storage.directory` 等结构性配置需重启后生效。

### 举报分类

`reports.categories` 中每个键即分类 ID。可设置 `display`、`icon`（Bukkit Material）、`aliases`、`enabled`、`priority`、`severity` 与 `description`。语言包中 `categories.<id>.name` 优先于 `display`，因此多语言服请同步维护语言键。

---

## Web 控制台

### 启用与登录

- 默认 `web-api.enabled: true`，绑定 `127.0.0.1:8888`。
- 未配置账号时自动生成临时管理员 `admin`，密码见控制台横幅与 `web-console-credentials.txt`。
- 浏览器访问 `http://localhost:8888/`，输入用户名密码即可；登录 token 有效期由 `token-ttl-minutes` 控制（默认 480 分钟）。

### 界面功能

控制台内置单页应用，无需额外部署：

- **总览**：实时数据与待处理数量，SSE 推送新举报与状态变化。
- **AI 助手**：可选 LLM 智能体（默认关闭）；开启 `web-api.agent.enabled` 后即可用 `/help`、`/overview`、`/claim` 等斜杠命令直接管理举报与配置（无需模型）；再配置 `web-api.agent.base-url` 与 `model` 后支持自然语言下达任务。工具轨迹透明可展开，破坏性操作需二次确认，已执行的可逆更改支持在轨迹行直接点击「撤回」。
- **三档访问权限**：`readonly`（只读全站）、`operator`（常规举报处置）、`full`（完全访问），在 `web-api.accounts.<name>.tier` 配置，叠加于精细权限节点之上，覆盖整个 Web 控制台、AI 助手与命令模式；旧账号权限配置自动兼容推导。
- **举报队列**：筛选、认领、指派、结案、对话、证据、批量操作。
- **玩家目录**：按玩家聚合举报与被举报记录。
- **关注列表**：管理关注中的玩家。
- **数据分析**：统计、趋势与 SLA 概览。
- **审计**：管理操作记录（需 `admin` 权限）。
- **配置**：可视化在线编辑与热重载（需 `config` 权限）。
- **维护**：清理、备份、导出（需 `maintenance` 权限）。
- **账号**：查看当前会话与权限。

界面支持浅色/深色主题与多语言，语言文件由服务端下发。

### 账号与安全

在 `web-api.accounts` 中配置永久账号，密码使用 SHA-256 摘要，例如：

```yaml
web-api:
  accounts:
    admin:
      password-sha256: '240be518fabd2724ddb6f04eeb1da5967448d7e831c08c8fa822809f74c720a9'
      permissions: [admin, close, assign, delete, config, watch, evidence, maintenance]
```

可用权限：`admin`、`close`、`assign`、`delete`、`config`、`watch`、`evidence`、`maintenance`。

公网部署建议：

1. 将 `bind` 改为 `0.0.0.0` 前务必先配置固定账号，删除临时凭据文件；
2. 使用反向代理 + HTTPS，并限制来源 IP；若在反代后登录，须将反代 IP 加入 `trusted-proxy-ips`，否则所有用户将共享代理 IP 的登录失败计数；
3. 按需开启 Cloudflare Turnstile（`turnstile-enabled: true`），填好 site-key / secret-key；
4. 关注 `rate-limit-per-minute`、`login-limit-per-minute`、`login-user-limit-per-minute`、`max-body-bytes`、`max-sse-clients` 等限流项；登录失败同时按客户端 IP 与用户名计数。

### HTTP API

控制台自带的 HTTP 接口使用 Bearer token 鉴权，可用于自动化集成（路径前缀 `/api`）：

- 认证：`POST /api/login`、`POST /api/logout`、`GET /api/me`、`POST /api/stream-token`
- 数据：`GET /api/bootstrap`、`GET /api/snapshot`、`GET /api/reports`、`GET /api/reports/{id}`
- 操作：`POST /api/reports/{id}/claim|release|reopen|delete|close|assign|transfer|note|reply`、`POST /api/reports/bulk-close`
- 管理：`GET /api/players`、`GET|POST|DELETE /api/watchlist`、`GET /api/audit`、`GET|POST /api/config*`、`POST /api/maintenance/*`、`GET /api/export`
- 实时：`GET /api/events`（SSE）
- 运维：`GET /api/health`、`GET /api/i18n/languages`、`GET /api/i18n/{code}`

> HTTP 接口面向控制台自身，可能随 UI 演进调整。跨插件集成请使用下方稳定的 Java API。

---

## 开发者 API

`com.reportdesk.api` 是官方支持的稳定接口；`core` / `service` 等实现类可能在版本间变化，请勿直接依赖。当前 API 契约版本为 `1.0`（`ReportDeskAPI.API_VERSION`）。

### 获取 API 实例

优先通过 Bukkit `ServicesManager` 获取；未安装或未启用时返回空，不抛异常。

```java
import com.reportdesk.api.ReportDeskAPI;
import com.reportdesk.api.ReportDeskAPIProvider;

ReportDeskAPI api = ReportDeskAPIProvider.get().orElse(null);
if (api == null) {
    // ReportDesk 未安装 / 未启用
    return;
}
```

### 只读查询

`api.queries()` 基于内存索引，任意线程可调用，返回不可变快照：

```java
long open = api.queries().openReports().size();
var mine = api.queries().findByTarget("Notch");
var stats = api.queries().stats();
var categories = api.queries().categories();
```

可用方法：`findById`、`findByTarget`、`findByReporter`、`openReports`、`byStatus`、`filter`、`all`、`stats`、`categories`、`isReady`。

### 写入操作

`api.actions()` 的所有方法返回 `CompletableFuture<ActionResult>`，任意线程安全调用：主线程内联执行，其它线程自动调度回主线程。操作复用既有工作流，因此冷却、校验、审计、通知与生命周期事件与游戏内命令完全一致。

```java
api.actions().addNote(id, "MyPlugin", "Followed up from my plugin")
    .thenAccept(result -> {
        if (!result.success()) {
            getLogger().warning(result.status() + ": " + result.message());
        }
    });
```

可用操作：`submit`、`submitSystem`、`claim`、`close`、`reopen`、`addNote`、`addReply`、`release`、`delete`、`flush`。`ActionResult` 提供稳定的 `ActionStatus`（如 `RATE_LIMITED`、`DUPLICATE`、`NOT_FOUND`）、已本地化消息、原始 i18n key 与占位符。

### 扩展点 SPI

在自身插件的 `onEnable` 注册、`onDisable` 注销，按 `id()` 去重，抛异常的 provider 会被记录并跳过，不影响 ReportDesk。

```java
api.extensions().submitInterceptors().register(myInterceptor);
api.extensions().categoryProviders().register(myCategoryProvider);
api.extensions().evidenceProviders().register(myEvidenceProvider);
api.extensions().verdictAdvisors().register(myVerdictAdvisor);
api.extensions().notificationChannels().register(myNotificationChannel);
api.extensions().punishmentChannels().register(myPunishmentChannel);
```

- `SubmitInterceptor`：提交前否决或追加说明；
- `CategoryProvider`：以代码注册分类；
- `EvidenceProvider`：把事实转换成备注；
- `VerdictAdvisor`：只给建议，不自动处置；
- `NotificationChannel` / `PunishmentChannel`：自定义通知与处罚通道。

### 事件

所有事件在主线程同步触发，监听器异常被隔离。其中 `ReportPreSubmitEvent` 与 `ReportPreCloseEvent` 可取消。

`ReportSubmittedEvent`、`ReportClaimedEvent`、`ReportClosedEvent`、`ReportReopenedEvent`、`ReportDeletedEvent`、`ReportNoteAddedEvent`、`ReportReplyAddedEvent`、`ReportEvidenceCapturedEvent`、`ReportStatusChangedEvent`、`ReportBulkClosedEvent`、`ReportPreSubmitEvent`、`ReportPreCloseEvent`。

### 线程模型

- **查询**：只读内存快照，任意线程安全；
- **操作**：写入调度到主线程，Future 在主线程完成；
- **存储**：文件与审计写入异步执行，关闭时最多等待 `storage.shutdown-timeout-seconds`；
- **Folia**：使用服务端区域调度器；Paper/Spigot 使用主线程调度。

---

## 架构与设计约束

项目遵循以下硬性约定，贡献代码时请一并遵守：

1. `paper-plugin.yml` 的 `api-version` 固定 `'1.20'`。
2. 所有业务阈值写在 `config.yml`，代码中不得硬编码。
3. 基础举报流程不注册 `BlockBreakEvent`、`PlayerMoveEvent` 等高频事件；只有证据增强层按开关按需注册。
4. 增强功能默认关闭，关闭时入口一次判断立即返回。
5. 提交与管理操作必须有权限、限流与输入校验；管理员、玩家与系统操作统一写异步操作日志。
6. 主线程禁止文件/数据库 IO。
7. 每次变更执行 `./gradlew test build`，通过后再更新 `CHANGELOG.md`、提交并推送。

依赖打包方面：`net.kyori`（Adventure）、`com.google.gson`、`org.bstats` 均经 Shadow 重定位到 `com.reportdesk.libs.*`，避免与服务端或其它插件的类冲突；普通 jar 被禁用，发布产物为 shaded jar。

---

## 从源码构建

```bash
git clone https://github.com/WilliamNexus/ReportDesk.git
cd ReportDesk
./gradlew test build
```

产物：`build/libs/ReportDesk-<版本>.jar`（shadowJar，已重定位依赖）。要求 JDK 17+；测试使用 JUnit 5。

---

## 常见问题

**Q：启动后看不到 Web 控制台？**
确认 `web-api.enabled: true` 且端口未被占用；查看启动日志中的横幅与 `web/index.html is not bundled` 提示。访问地址请与 `web-api.bind` / `port` 一致。

**Q：登录成功但页面提示缺少权限或空白？**
受限账号只能看到被授权的数据；`audit`、`export` 等端点需要相应权限。受限账号登录时若部分接口返回 403，界面会自动降级而不阻断控制台。

**Q：修改配置后 Web 会话被登出？**
正常重载会复用会话与 token；凭据文件只在首次生成临时账号时写入。若切换为固定账号，临时全权会话会被主动撤销。

**其它插件如何接入？**
使用 `ReportDeskAPIProvider.get()`，勿依赖 `ReportDeskPlugin` 实例。API 对象在服务期内有效，重启后需重新获取。

**更新检查会下载或安装文件吗？**
不会。仅做一次轻量 GET 比较版本，只读取远端版本信息，不下载、不安装、不阻塞主线程；可用 `/reports update` 手动触发。

---

## 许可证

本项目采用 **GPL-3.0-only** 许可证，详见 [LICENSE](LICENSE)。

Copyright (C) 2026 William
