# ReportDesk 项目文档

> 本目录是 ReportDesk 的**技术文档手册**，面向服主、管理员、运维人员与二次开发者。
> 全部内容基于当前源码、插件描述符、默认配置与资源文件编写，力求与代码行为一致。

ReportDesk 是一个面向 Minecraft 服务器的举报中心插件：在一个 Jar 内提供玩家举报 GUI、管理员受理工作流、异步持久化、操作日志、可选的证据采集层，以及基于浏览器的现代化管理后台。

- 项目主页与用户向简介：见仓库根目录的 `README.md`
- 许可证：GPL-3.0-only（见 `LICENSE`）
- 当前版本号：以 `build.gradle.kts` 与 `paper-plugin.yml` / `plugin.yml` 为准
- 开发者 API 契约版本：`com.reportdesk.api.ReportDeskAPI#API_VERSION`（当前为 `1.0`）

---

## 文档目录

| 编号 | 文档 | 主要内容 |
| --- | --- | --- |
| 01 | [项目概览](01-overview.md) | 定位、核心特性、兼容性矩阵、技术栈、包结构地图、设计红线 |
| 02 | [快速上手](02-getting-started.md) | 安装、首次启动、临时管理员账号、玩家与管理员基础流程、升级与重载 |
| 03 | [系统架构](03-architecture.md) | 分层结构、服务装配、生命周期、线程模型、Folia 适配、后台任务 |
| 04 | [领域模型与状态机](04-domain-model.md) | `Report` 模型、状态/结论/优先级枚举、仓库索引、限流、优先级与 SLA |
| 05 | [命令与权限](05-commands-permissions.md) | `/report` 与 `/reports` 全部子命令、参数、权限节点与校验规则 |
| 06 | [配置参考](06-configuration.md) | `config.yml` 全部分区逐项说明、默认值、在线编辑与热重载 |
| 07 | [存储与数据管理](07-storage-and-data.md) | WAL + 快照机制、操作日志、证据、备份、导出、保留与清理、文件格式 |
| 08 | [Web 控制台与 HTTP API](08-web-console.md) | 启用与登录、界面、账号与权限、完整端点清单、SSE、安全机制 |
| 09 | [开发者 API、事件与扩展](09-api-events-extensions.md) | `com.reportdesk.api`、查询/写入/结果、`ActionStatus`、12 个事件、6 类 SPI |
| 10 | [国际化](10-internationalization.md) | 消息引擎、语言包、按玩家语言渲染、新增语言、Web 字典 |
| 11 | [增强功能层](11-enhancements.md) | 证据采集、自动检测、联动处罚、结案后处理、智能优先级、SLA 周报、基岩表单 |
| 12 | [开发指南](12-development-guide.md) | 源码构建、测试、编码约定、硬性约束、变更流程、目录结构 |
| 13 | [群组服支持](13-network.md) | Velocity / BungeeCord 跨服同步架构、共享日志合并、跨服通知/传送/处罚路由、`network` 配置与安全模型 |
| 14 | [Java 原生自定义表单](14-native-forms.md) | Java 1.21.6+ 客户端官方 Dialog 表单、Paper 1.21.7+ API 反射桥、支持矩阵、自动回退、`native-forms` 配置与安全模型 |

---

## 按角色阅读

- **服主 / 运维**：[01 概览](01-overview.md) → [02 快速上手](02-getting-started.md) → [06 配置](06-configuration.md) → [08 Web 控制台](08-web-console.md) → [11 增强层](11-enhancements.md)
- **游戏内管理员**：[02 快速上手](02-getting-started.md) → [05 命令与权限](05-commands-permissions.md)
- **插件开发者**：[03 架构](03-architecture.md) → [04 领域模型](04-domain-model.md) → [09 API/事件/扩展](09-api-events-extensions.md)
- **贡献者**：先读根目录下的 `AGENTS.md`（强制开发约束），再读 [12 开发指南](12-development-guide.md)

---

## 文档约定

- 路径如 `plugins/ReportDesk/config.yml` 均相对服务端根目录。
- 配置项以反引号标注，例如 `limits.cooldown-seconds`。
- 权限节点以反引号标注，例如 `reportdesk.admin`。
- Java 类型与类名使用代码格式，例如 `ReportService`、`ReportStatus`。
- 标注「增强层」的功能默认关闭，开启方式见对应章节与 [11 增强功能层](11-enhancements.md)。
- 群组服（Velocity / BungeeCord 多子服联动）默认关闭（`network.enabled: false`），部署与配置说明见 [13 群组服支持](13-network.md)。
- Java 1.21.6+ 原生自定义表单默认关闭（`native-forms.enabled: false`），需 Paper 1.21.7+ Dialog API 服务端核心，说明见 [14 Java 原生自定义表单](14-native-forms.md)。

> 注意：插件遵循 `AGENTS.md` 中的强制开发约束（例如 `api-version` 固定为 `'1.20'`、业务阈值全部进 `config.yml`、主线程禁止 IO）。修改源码前请先阅读 [12 开发指南](12-development-guide.md) 与仓库根目录的 `AGENTS.md`。
