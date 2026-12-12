# 12 · 开发指南

本章面向贡献者与二次开发者。开始修改前，请**先阅读仓库根目录的 `AGENTS.md`**——它是强制规范，违反任一条视为任务未完成。

## 12.1 源码构建

环境要求：JDK 17+。

```bash
git clone https://github.com/WilliamNexus/ReportDesk.git
cd ReportDesk
./gradlew test build
```

产物：`build/libs/ReportDesk-<版本>.jar`（shadowJar，已重定位依赖，无 classifier）。

构建要点：

- `sourceCompatibility` / `targetCompatibility` 均为 Java 17，`options.release = 17`，UTF-8 编码，开启 `-Xlint:deprecation` / `-Xlint:unchecked`。
- 发布产物为 shaded jar，重定位 `net.kyori` → `com.reportdesk.libs.kyori`、`com.google.gson` → `com.reportdesk.libs.gson`、`org.bstats` → `com.reportdesk.libs.bstats`，并 `mergeServiceFiles()`。
- 普通 jar 被禁用；`Implementation-Version` 写入 manifest。
- 依赖仓库：Maven Central 与 Spigot snapshots（仅编译期）。

## 12.2 测试

```bash
./gradlew test        # 仅测试
./gradlew build       # 编译 + 测试 + 打包
./gradlew test build  # 固定命令，报告结果前必须执行
```

- 测试框架 JUnit 5（`useJUnitPlatform()`），约 70 个测试类，覆盖 `config`、`core`、`service`、`storage`、`web`、`api`、`gui`、`i18n` 等包。
- `core` 层为无 Bukkit 依赖的纯 Java，配合 `Clock` 注入（`MutableClock`）可确定性测试限流、优先级、状态机等。
- 兼容性守护测试：`GuiBinaryCompatibilityTest` 守护 Paper 1.21 把 `InventoryView` 从抽象类改为接口带来的二进制兼容坑（统一用 `InventoryEvent#getInventory()`）；`ApiSurfaceGuardTest` 守护 API 表面。
- 约定：**构建或测试失败必须定位修复到通过，不允许隐瞒或跳过**。

## 12.3 强制开发约束（红线）

1. `paper-plugin.yml` 的 `api-version` 固定 `'1.20'`；禁止擅自提高。
2. 所有业务阈值写在 `config.yml`，代码中不得硬编码；须提供默认值与非法值回退。
3. 基础举报功能不注册高频事件；只有证据增强层按开关注册 `BlockBreakEvent`，且只做轻量入队。
4. `PlayerMoveEvent` 默认不注册；启用时监听器第一行判断开关立即返回。
5. 增强功能默认 `false`；关闭路径只做一次开关判断。
6. 提交与管理操作必须有权限、限流、输入校验；管理操作写异步审计。
7. 主线程禁止文件/数据库 IO；Bukkit 状态写回主线程/区域线程。
8. 固定执行 `./gradlew test build` 后再报告。
9. 开发前、完成后、彻底完成时强制 Git 提交备份；完成时工作树干净并推送。
10. 每完成任一功能变更必须在 `CHANGELOG.md` 追加日志（版本号、日期、中英文概述、分类更新一览），与变更同批提交。

## 12.4 固定执行顺序

1. `git commit` 保存开始前稳定状态；
2. 执行变更（批量脚本前先备份代码）；
3. `./gradlew test build`，失败则修复至通过；
4. 更新 `CHANGELOG.md`；
5. `git commit` 锁定成果；
6. 确认工作树干净并推送远端。

## 12.5 编码约定

- **领域逻辑下沉**：可脱离 Bukkit 的判定（校验、限流、评分、状态转换）放入 `core` 纯类，Bukkit 层只负责采集状态与编排；这样既安全又可单测。
- **不可变模型**：`Report` 等用 record + `with*` 副本；列表用 `List.copyOf`。
- **异步优先**：任何文件/网络 IO 都返回 `CompletableFuture`，回调在主线程消费（`runOnMain`）；存储各有单线程 executor。
- **配置驱动**：新增阈值先在 `ConfigLoader` / `PluginConfig` 增加字段与默认值，再在 `ConfigKeys` 注册可编辑键（若需在线编辑）。
- **消息集中**：玩家可见文案放 `lang/*.yml` 与 `MessageKeys`，不写死字符串；颜色用 MiniMessage 标签（避免不被 Java 客户端支持的标签）。
- **事件隔离**：触发事件的监听器异常被隔离，不影响主流程；可取消事件仅 `ReportPreSubmitEvent` / `ReportPreCloseEvent`。
- **Folia 安全**：涉及实体/世界状态的任务用 `TaskScheduler.forPlayer/forEntity`；不要在非拥有线程调用 Bukkit API。

## 12.6 常见兼容性坑

- **Paper 1.21 `InventoryView` 从 abstract class 改为 interface**：插件不能对 `getView().getTopInventory()` 生成 invokevirtual，统一用 `InventoryEvent#getInventory()`；由 `GuiBinaryCompatibilityTest` 守护。
- **资源路径**：`JavaPlugin#getResource` 委托给 `PluginClassLoader#getResource`，资源名不要以 `/` 开头（如 `web/index.html`）；`Class#getResourceAsStream` 接受前导 `/`，测试与运行时行为不同，需注意。
- **bStats 必须重定位**：未重定位时 bStats 拒绝启动，且会与自带的其它插件 bStats 冲突。
- **Web 会话与重载**：重建 `WebApiServer` 时复用 `WebAuth`，否则重载会登出用户；延迟 20 tick 重建以免打断在途 HTTP 响应。
- **Gson 新字段兼容**：新增 `Report` 字段时，旧文件读为 `null`，构造器需给出安全默认值。

## 12.7 目录结构速查

```
ReportDesk/
├── build.gradle.kts / settings.gradle.kts / gradle.properties
├── gradlew / gradlew.bat / gradle/
├── src/
│   ├── main/
│   │   ├── java/com/reportdesk/{api,api.impl,config,core,event,command,gui,
│   │   │                        listener,service,storage,web,webhook,i18n,util}
│   │   └── resources/
│   │       ├── config.yml
│   │       ├── paper-plugin.yml / plugin.yml
│   │       ├── lang/*.yml          (12 种语言)
│   │       └── web/index.html      (控制台单页应用)
│   └── test/java/com/reportdesk/... (约 70 个测试类)
├── docs/                            (本手册)
├── icon/ / build/ / .gradle/
├── AGENTS.md                        (强制开发约束)
├── LICENSE / README.md / CHANGELOG.md
└── .workbuddy-ai/                   (本地助手数据，已被 .gitignore 忽略)
```

## 12.8 测试服部署流程（项目约定）

按项目长期约定，每次改完插件后：

1. 构建 jar：`D:\MC\Server\plugins\ReportDesk\build\libs\ReportDesk-<版本>.jar`；
2. 部署到测试服：`D:\MC\Server\测试服\1.21.11\paper\plugins\`；
3. 删除同目录残留的旧版 jar（避免重复插件名加载失败）；
4. 开服前删除旧的数据目录 `plugins\ReportDesk`，从干净配置开始测试（服务器运行时不要删数据目录；删除前先列出路径并确认）。

> 注意：部署涉及服务器目录与数据删除，操作前务必确认路径与服务器状态。
