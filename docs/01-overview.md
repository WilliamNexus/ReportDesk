# 01 · 项目概览

## 1.1 项目定位

举报系统的难点通常不在「做一个表单」，而在于**在不拖慢服务器的前提下，让每一条举报都有可追溯的结局**。ReportDesk 围绕这一目标设计，把玩家举报、管理员受理、证据留存、审计追踪与浏览器管理后台整合进单个 Jar。

它既可作为开箱即用的小型服举报工具（零配置即可运行），也可作为大型服务器的治理基础设施（异步存储、审计、SLA、统计、Webhook、公共 API 与扩展点）。

## 1.2 核心特性

- **零配置即可用**：放入 `plugins/` 重启后，`/report` 与 Web 控制台立即可用；首次启动生成临时管理员账号并在控制台醒目提示。
- **主线程安全**：所有文件与审计写入在专用异步执行器上完成；Bukkit 状态读写回到主线程/区域线程；Folia 下按区域调度。
- **默认克制**：证据采集、轨迹记录、自动检测、联动处罚、智能优先级、结案后处理、基岩表单等增强功能**全部默认关闭**；关闭时入口一次判断即返回,不注册高频监听器。
- **可扩展**：稳定的 `com.reportdesk.api` 接口、12 个生命周期事件与 6 类 SPI,其它插件可接入而不依赖内部实现类。
- **多语言**：内置 12 种语言，可按玩家客户端语言逐人渲染界面；Web 控制台使用同一套语言包的字典。
- **单 Jar 分发**：Adventure、Gson、bStats 均经 Shadow 重定位到 `com.reportdesk.libs.*`，无需额外依赖。

## 04/03 附注：稳定性与可追溯性

- 举报记录采用**写前日志（WAL）+ 全量快照**：单条修改只追加一行 `reports.log`，到达阈值或时间间隔后合并回 `reports.json`，原子落盘，崩溃后重放未合并日志不丢数据。
- 管理员、玩家与系统操作统一写入**异步操作日志**（按天分文件），支持按角色筛选，并按保留天数与总大小清理。
- 数据可靠性优先：写入原子化（临时文件 + move）、损坏条目跳过而非中断、关闭时排队最后一次压缩。

## 1.3 兼容性矩阵

| 项目 | 要求 / 支持 |
| --- | --- |
| Java 运行时 | Java 17 或更高（编译目标 `release 17`） |
| 服务端核心 | Spigot、Paper、Purpur、Leaves、Folia（1.20+） |
| API 版本 | `1.20`（`paper-plugin.yml` 与 `plugin.yml` 一致） |
| 编译依赖 | Spigot API `1.20.1-R0.1-SNAPSHOT`（compileOnly，运行时由服务端提供） |
| 测试框架 | JUnit 5（`junit-bom 5.11.4`） |
| 构建插件 | Shadow（`com.gradleup.shadow` 9.6.1） |
| Folia | `folia-supported: true`，通过反射适配区域线程 |
| 可选集成 | Geyser + Floodgate（基岩版原生表单，需手动开启）、Cloudflare Turnstile（登录人机校验） |

**核心选择说明**

- 以 Spigot 1.20.1 API 作为最低公分母编译，保证不会混入仅在更新版本才存在的调用；`api-version: '1.20'` 让 1.20 及以上的服务端都能加载。
- Paper 系核心（Paper / Folia / Purpur / Leaves）读取 `paper-plugin.yml`；Leaves 未带 `leaves-plugin.json` 时回退到本文件。Spigot 读取 `plugin.yml`。命令另有一套运行时 `CommandMap` 回退，保证别名在两种核心下都生效。
- Folia 支持完全通过反射探测，没有编译期 Folia 依赖，普通 Paper 上行为一致（详见 [03 系统架构](03-architecture.md)）。

## 1.4 技术栈与依赖

| 依赖 | 用途 | 分发方式 |
| --- | --- | --- |
| `org.spigotmc:spigot-api:1.20.1` | Bukkit/Spigot API | compileOnly（服务端提供） |
| `net.kyori:adventure-text-minimessage:4.23.0` | MiniMessage 富文本消息 | 打包并重定位到 `com.reportdesk.libs.kyori` |
| `adventure-text-serializer-legacy` / `-plain` | 旧版颜色码 / 纯文本序列化 | 同上 |
| `com.google.code.gson:gson:2.11.0` | 举报/证据 JSON 序列化 | 重定位到 `com.reportdesk.libs.gson` |
| `org.bstats:bstats-bukkit:3.2.1` | 匿名遥测 | 重定位到 `com.reportdesk.libs.bstats` |

- 重定位避免与服务端或其它插件自带的 Adventure / Gson / bStats 冲突。
- 普通 jar 被禁用（`tasks.jar { enabled = false }`），发布产物是 shaded jar（无 classifier）。
- bStats 的 `service-id` 默认为 `0`（未注册则不上报），可在 `plugins/bStats/config.yml` 全局关闭。

## 1.5 包结构地图

源码位于 `src/main/java/com/reportdesk/`，按职责分层：

| 包 | 职责 |
| --- | --- |
| `com.reportdesk` | 入口 `ReportDeskPlugin`，服务装配、生命周期、重载、审计门面 |
| `api` | 对外稳定接口：`ReportDeskAPI`、`ReportQueries`、`ReportActions`、`ActionResult`、`ActionStatus`、`ExtensionRegistries` 及各 SPI |
| `api.impl` | API 实现 `ReportDeskApiImpl` |
| `config` | 配置加载与校验：`ConfigLoader`、`PluginConfig`、`ConfigKeys`、`ConfigKey`、`ConfigLabels`、`ConfigPresets`、配置源抽象 |
| `core` | 纯领域逻辑：`Report`、状态/结论/优先级枚举、`ReportRepository`、`ReportSubmissionService`、`RateLimiter`、`InputValidator`、策略与统计 |
| `event` | 12 个 Bukkit 生命周期事件 |
| `command` | `/report`、`/reports` 命令及命令注册器 |
| `gui` | Inventory GUI（`GuiService`、`AdminGuiService`、`GuiClickListener` 等） |
| `listener` | 聊天输入、会话、以及三种可选证据监听器 |
| `service` | 业务服务：通知、Webhook、处罚、后处理、维护、统计、观察名单、更新检查、自动检测、配置编辑、基岩表单、通道注册表 |
| `storage` | `FileStorage`（WAL + 快照）、`AuditStorage`、`CsvExporter` |
| `web` | 内置 HTTP 服务器、鉴权、SSE、DTO、i18n 字典、引导提示 |
| `webhook` | Webhook 负载构建 |
| `i18n` | 消息引擎、消息键、按玩家语言解析 |
| `util` | 调度适配、版本比较、IP 哈希、时间文本、核心探测 |

测试位于 `src/test/java/`，与源码包结构对应，共约 70 个测试类。

## 1.6 设计红线（摘要）

以下为强制约束的完整摘要，详见仓库根目录 `AGENTS.md` 与 [12 开发指南](12-development-guide.md)：

1. `paper-plugin.yml` 的 `api-version` 固定为 `'1.20'`。
2. 所有业务阈值写在 `config.yml`，代码中不得硬编码业务魔法数。
3. 基础举报流程不注册 `BlockBreakEvent` / `PlayerMoveEvent` 等高频事件；仅证据增强层按开关按需注册。
4. `PlayerMoveEvent` 默认不注册；启用时监听器第一行判断开关并立即返回。
5. 增强层功能默认 `false`，关闭路径只做一次开关判断。
6. 提交与管理操作必须有权限、限流与输入校验；管理操作写异步审计。
7. 主线程禁止文件与数据库 IO。
8. 固定执行 `./gradlew test build`，通过后方可提交。
9. 开始前后与完成时强制 Git 提交备份。
10. 每完成任一功能变更必须在 `CHANGELOG.md` 追加日志并同批提交。
