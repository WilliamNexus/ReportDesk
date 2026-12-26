# 14 Java 原生自定义表单（1.21.6+ Dialog）支持

本篇介绍 ReportDesk 对 Minecraft Java Edition **1.21.6 新增的官方自定义对话框 / 表单系统（Dialogs / Custom Forms）** 的适配。它使用客户端原生的对话框界面（文本输入框、多行输入框、下拉单选框、多列按钮等），不是箱子 Inventory GUI，也不是基岩版的 Cumulus 表单。

本功能属于**增强层**，总开关 `native-forms.enabled` **默认 `false`**。关闭时所有入口第一行只做一次布尔判断并立即返回，不读取配置、不访问仓库、不注册任何额外监听器，原有 `/report` 与 `/reports` 流程完全不变。

---

## 14.1 支持矩阵与自动回退

原生表单需要「客户端能渲染 Dialog 协议包」且「服务端能构造并发送 Dialog」两个条件同时满足：

| 维度 | 要求 | 说明 |
| --- | --- | --- |
| 客户端 | Minecraft **Java Edition 1.21.6+**（默认最低协议号 `771`） | 协议号 `771` 对应 1.21.6；阈值可通过 `native-forms.min-client-protocol` 调整 |
| 服务端 API | **Paper 系服务端 `io.papermc.paper.dialog` API（Paper / Purpur 等 1.21.7+）** | 官方 `Dialog` / `DialogInput` API 在 **Paper 1.21.7** 才加入 Paper API |
| 特别注意：Paper 1.21.6 服务端 | **不支持原生 API，自动回退** | 1.21.6 客户端虽然支持原生对话框，但 Paper **1.21.6** 的 `paper-api` 尚未提供 `Dialog` 类；因此需 1.21.7+ 服务端核心 |
| Spigot / Paper 1.20~1.21.6 核心 | 不支持，自动回退 | 插件启动时反射探测，桥报告 `available=false`，原箱子 GUI 与文本命令照常工作 |
| 跨版本客户端（ViaVersion / 代理） | 支持协议探测 | 装有 ViaVersion 时优先调用 ViaVersion API `getPlayerVersion`；否则调用 Paper `Player.getProtocolVersion()` |
| 插件描述符兼容基线 | `api-version: '1.20'` 保持不变 | 不支持原生表单的环境与玩家仍可正常加载与使用本插件 |

### 自动回退规则

开启 `native-forms.enabled: true` 后：

- 满足条件（Paper 1.21.7+ API + 客户端协议达标）的玩家：
  - `/report`（无参数）和 `/report <玩家>`（单参数且 GUI 开启时）优先打开**原生举报自定义表单**。
  - `/report status` / `/report list` 优先打开**原生「我的举报」分页表单**。
  - `/reports menu` 优先打开**原生管理队列表单**；`/reports view <id>` 优先打开**原生举报处理详情表单**。
- 不满足条件（旧版客户端、无 Dialog API 的服务端核心、未开启开关、无 `reportdesk.report` 权限）的玩家：`open*` 方法返回 `false`，自动落回原 Inventory GUI 或文本列表。
- 显式命令 `/report native` 与 `/reports native` 在不支持的环境**不会静默打开箱子 GUI**，而是直接发送 `nativeform.disabled` 或 `nativeform.unavailable` 提示，方便玩家和管理员明确原因。

---

## 14.2 为什么使用纯反射桥接（兼容性设计）

ReportDesk 编译基线是 **Spigot API 1.20.1**，且插件将 Adventure（`net.kyori`）重定位打包为 `com.reportdesk.libs.kyori` 以兼容多核心。如果直接 `import io.papermc.paper.dialog.*` 或 Paper 的 `net.kyori.adventure.text.Component`：

1. 在 Spigot 1.20.1 / Paper 1.20 上加载类时会出现 `NoClassDefFoundError`；
2. 即使在 Paper 1.21.7+ 上，混入插件自带重定位的 `Component` 与服务端原生 `Component` 也会引发类型不匹配（`ClassCastException` / `NoSuchMethodError`）。

因此 `NativeDialogBridge` 采用**纯反射调用**：

- 方法签名与字段中**只出现 JDK 类型、`org.bukkit.entity.Player` 和插件自身的纯模型类**，不出现任何 Paper 或 `net.kyori` 类型。
- 所有 Paper / Adventure 类均通过 `Class.forName` 从服务端父类加载器解析，按钮回调通过 JDK `Proxy.newProxyInstance` 动态实现 `DialogActionCallback` 接口。
- 文本通过服务端原生 `MiniMessage.miniMessage().deserialize(...)` 生成 Paper 原生 `Component`，展示调用 `Audience.showDialog(DialogLike)`。
- 构造对话框使用官方内联注册表写法 `Dialog.create(builder -> builder.empty().base(...).type(...))`；输入、按钮、多行参数与回调 Options 的方法签名均已对照 Paper 1.21.7 `paper-api` 字节码核实。

---

## 14.3 提供的表单与流程

### 14.3.1 玩家：原生举报自定义表单（Custom Form）

包含三个原生控件：

1. `target`（文本输入）：被举报玩家名，预填 `/report <玩家>` 的目标名，最长 16 字符。
2. `category`（下拉单选 `single_option`）：显示所有已启用分类（按分类优先级降序、ID 字典序排序），显示本地化分类名；默认选中 `defaultCategory`（不可用时选第一个启用分类）。
3. `detail`（多行或单行文本输入）：长度上限取 `min(native-forms.input-max-chars, security.detail-max-length)`；开启 `multiline-detail` 时附带行数 `detail-max-lines` 与像素高度 `detail-height`。

提交与交互行为：

- 点击**提交**后，服务端先检查权限 `reportdesk.report`、一次性表单令牌与 `submit-cooldown-millis` 冷却，再调用 `plugin.reportService().submit(..., "native-form")`。所有限流（冷却秒数、每日上限、同目标间隔、防自举报、屏蔽词与详情长度校验）与正常聊天/GUI 提交完全一致。
- **提交失败**（例如目标格式错误、详情过短、触发限流）：把具体原因发回玩家聊天栏，并**带着玩家刚填写的目标、分类与详情重新打开表单**（同时生成全新的一次性令牌，允许玩家修改后再次提交）。
- **提交成功**：聊天栏发送标准成功消息，同时弹出「举报已提交」确认框，内含「查看我的举报」按钮。
- **取消 / Esc 关闭**：点击取消按钮关闭对话框并在聊天栏提示已取消；Esc 或右上角关闭由原生 `canCloseWithEscape` 直接处理。

### 14.3.2 玩家：我的举报分页列表、详情与回复

- `openHistoryForm`：强制在服务端附加 `ReportFilter.withReporter(玩家UUID)`，玩家无法通过任何输入看到他人举报。
- 列表按 `list-page-size` 分页，按钮显示 `#编号 目标玩家 [状态]`，tooltip 显示分类；自动按 `Page.hasPrevious()` / `Page.hasNext()` 显示「上一页 / 下一页」。
- 点击条目进入详情：展示目标、分类、状态、结论、结案备注（如有）、提交时间与详情摘要（受 `body-max-chars` 截断保护），并自动 `markReporterRead`。
- 当 `reports.replies.enabled` 与 `allow-player-replies` 开启时显示「回复」按钮，打开原生回复输入表单；提交复用 `ReportService.addReply` 并重新校验举报归属。点击条目时也会再次核对 `reporterId` 归属。

### 14.3.3 管理员：队列、详情与结案自定义表单

需 `reportdesk.admin`（结案与重开另需 `reportdesk.admin.close`）：

- **管理队列**：默认列出 `unclosed` 未结举报并分页；按钮打开最新状态的详情（点击时从仓库重新 `get(reportId)`）。
- **举报详情表单**：正文展示目标、举报人、分类、状态、优先级、认领人（如有）、结论、结案备注、目标所在子服（群组服场景）、提交时间、证据摘要与详情。提供上下文相关的操作按钮：
  - `OPEN`：认领（`claim`）
  - `CLAIMED`：释放认领（`release`）
  - 未终态 + `reportdesk.admin.close`：结案（打开结案自定义表单）
  - 终态 + `reportdesk.admin.close`：重新打开（`reopen`）
  - 开启回复功能时：以管理员身份回复
  - 「聊天栏输出完整详情」（调用 `plugin.view().sendInfo` 输出完整含备注/证据的信息）与「返回队列」。
- **结案自定义表单（Custom Form）**：包含 `verdict` 下拉单选（固定服务端白名单 `RESOLVED` / `REJECTED` / `DUPLICATE` / `INSUFFICIENT`，显示本地化结论名）与 `note` 多行备注输入（长度取 `min(input-max-chars, note-max-length)`）。确认结案时二次校验 `reportdesk.admin.close`、消费一次性令牌、严格匹配枚举后调用 `ReportService.close`。

---

## 14.4 命令速查

### 玩家命令（需 `reportdesk.report`）

| 命令 | 行为 |
| --- | --- |
| `/report`（无参） | 开关开启且客户端/服务端支持时打开原生举报表单；否则回退箱子 GUI |
| `/report <玩家>` | 开关开启且支持时带预填目标打开原生举报表单；否则走原分类 GUI |
| `/report status` / `/report list [页]` | 支持时打开原生「我的举报」分页表单；否则回退基岩表单 / 文本列表 |
| `/report native [玩家\|list] [页]`（别名 `form`、`dialog`） | 显式尝试原生表单：`list` 打开我的举报原生列表，其他参数作为预填被举报玩家名。开关关闭或不兼容时直接发送明确提示 |

### 管理员命令（需 `reportdesk.admin`）

| 命令 | 行为 |
| --- | --- |
| `/reports native` 或 `/reports native queue [页]` | 打开未结举报原生队列（别名 `/reports dialog`） |
| `/reports native list` | 打开全部举报的原生队列 |
| `/reports native view <id>`（别名 `info`、`detail`） | 打开指定编号举报的原生处理详情表单 |
| `/reports native help` | 在聊天栏显示原生管理命令提示 |
| `/reports menu` / `/reports view <id>` | 开关开启且客户端支持时优先使用原生表单，否则回退箱子 GUI 或文本详情 |

Tab 补全已包含 `/report native` 与 `/reports native` 的子参数和举报编号。

---

## 14.5 配置参考 `native-forms`

所有 13 个键都是标量（`BOOLEAN` / `INTEGER`），全部注册在 `ConfigKeys` 中，支持 `/reports config set native-forms.<key> <value>`、GUI 在线配置与热重载（下次打开表单时生效，无需重启）：

| 键 | 默认值 | 允许范围 | 说明 |
| --- | --- | --- | --- |
| `enabled` | `false` | `true` / `false` | 总开关；关闭时所有入口第一行布尔判断直接返回 |
| `callback-lifetime-minutes` | `15` | 1~120 | 按钮 `customClick` 回调 `lifetime`（分钟） |
| `callback-max-uses` | `8` | 1~64 | 单个回调 `uses` 上限；配合服务端一次性令牌防双击 |
| `submit-cooldown-millis` | `1500` | 200~10000 | 每玩家表单提交内存冷却（毫秒） |
| `min-client-protocol` | `771` | 1~5000 | 客户端最低协议号，默认 771（Minecraft 1.21.6） |
| `text-input-width` | `320` | 100~1024 | 文本/下拉输入框宽度（像素），并参与按钮宽度计算 |
| `input-max-chars` | `256` | 16~1024 | 输入控件最大字符数上限（与业务长度限制取较小值） |
| `multiline-detail` | `true` | `true` / `false` | 详情、结案备注、回复是否使用多行输入框 |
| `detail-max-lines` | `4` | 1~32 | 多行输入框最大行数（初始文本也会限制行数防止客户端拒收） |
| `detail-height` | `72` | 32~512 | 多行输入框像素高度 |
| `body-max-chars` | `600` | 100~2000 | 对话框正文详情/备注摘要最大显示字符数 |
| `menu-columns` | `2` | 1~6 | `multiAction` 菜单按钮列数 |
| `list-page-size` | `8` | 1~24 | 「我的举报」与管理队列原生列表每页条目数 |

非法数值由 `ConfigLoader.integer` 钳制到范围边界并输出警告；`PluginConfig.NativeForms` 紧凑构造器也做二次防御性钳制。`ReportDeskPlugin.ensureConfigDefaults` 会在启动/重载时为旧版 `config.yml` 自动补齐缺失的 `native-forms` 键而不覆盖已有设置。

---

## 14.6 安全模型与防滥用设计

1. **服务端闭包绑定按钮动作（不信任客户端动作名）**：`DialogAction.customClick` 回调在服务端直接闭包捕获对应按钮的业务逻辑，客户端点击只回传服务端按钮的签名回调引用与输入 payload。插件**从不读取客户端传来的命令字符串、动作名或分类显示文本来决定执行什么操作**。
2. **下拉值白名单映射**：分类字符串只有在服务端当前启用分类 ID 集合中才采纳（否则回退默认分类）；结案 verdict 只在固定的 4 个枚举内精确匹配（不匹配则拒绝并重开表单）。所有输入还会经过 `InputValidator` 与 `ReportService` 原有校验。
3. **回调内重新检查权限与归属**：Paper 回调线程触发后，业务处理统一经 `plugin.taskScheduler().forPlayer(playerUuid, ...)` 调度回玩家所在区域/主线程，重新确认玩家在线并检查 `reportdesk.report` / `reportdesk.admin` / `reportdesk.admin.close`；查看或回复「我的举报」时强制核对 `reporterId`。
4. **防双击与防连点**：每张表单实例生成唯一 UUID 令牌，状态变更按钮在消费令牌（`NativeFormGuards.tryConsume`）时仅成功一次；即使管理员把 `callback-max-uses` 调高，同一表单也不会重复提交两次举报。叠加 `submit-cooldown-millis` 冷却与 `ReportService` 自身的 `limits.*` 限流。玩家退出时复用 `PlayerSessionListener.onQuit` 清理其冷却记录，令牌缓存为固定上限 LRU（最多 8192 条），内存有界。
5. **MiniMessage 注入防护**：所有玩家昵称、详情文本、结案备注等动态内容在拼入对话框 MiniMessage 模板前统一经过 `NativeFormSupport.escapeMm` 转义（转义 `\` 与 `<`），玩家无法通过详情注入 `<click:run_command:...>`、`<open_url:...>` 等可点击或危险标签。lang 文件自身的可信标签（如 `<green>`、`<gray>`）正常保留。
6. **持久化与审计不绕过主流程**：所有提交、认领、释放、结案、重开与回复均调用 `ReportService`（内部异步持久化、异步写操作日志与活动日志），原生表单层本身不做文件 IO、不直接写库，也不新增 `PlayerMoveEvent` 等高频事件监听。

---

## 14.7 代码结构与故障排查

| 类 / 文件 | 职责 |
| --- | --- |
| `com.reportdesk.nativeform.NativeFormSpec` | 纯数据模型（`InputSpec`、`OptionSpec`、`ButtonSpec`、`DialogSpec`），无 Bukkit/Paper 依赖 |
| `com.reportdesk.nativeform.NativeFormSupport` | 协议号兼容判定、`escapeMm` MiniMessage 转义、长度截断与单行清洗 |
| `com.reportdesk.nativeform.NativeFormGuards` | 一次性令牌 LRU、原子提交冷却、`forget` / `pruneCooldowns` |
| `com.reportdesk.service.NativeDialogBridge` | 纯反射 Paper Dialog 构造与展示、`DialogActionCallback` JDK Proxy、ViaVersion / `getProtocolVersion` 协议探测 |
| `com.reportdesk.service.NativeFormService` | 玩家举报/历史/回复与管理队列/详情/结案业务编排、权限与归属复核、限流与回调接线 |
| `lang/*.yml` 顶层 `nativeform:` | 12 种语言全部内置本地化文案；`zh_CN` / `en_US` 另含 GUI 在线配置标签 |

### 常见问题排查

- **开启了 `native-forms.enabled: true`，但 `/report` 还是箱子界面？**
  检查三点：① 客户端是否为 1.21.6+；② 服务端是否为提供 Dialog API 的 Paper 系 **1.21.7+**（Paper 1.21.6 服务端本身没有 `Dialog` API）；③ 控制台启动日志是否显示 `Java native dialog bridge: available=true`。三者满足后无参 `/report` 会自动打开原生表单。
- **为什么显式 `/report native` 提示 `nativeform.unavailable`？**
  显式子命令刻意不静默回退箱子 GUI。若因网络代理转译导致协议号探测异常（ViaVersion 环境会优先用 ViaVersion 的协议号），可在 `native-forms` 中确认 `min-client-protocol` 设置。
- **点击按钮没反应或按钮过期？**
  按钮回调默认有效期 `callback-lifetime-minutes`（15 分钟），超过后 Paper 会拒绝执行过期回调，重新发送 `/report native` 即可。
