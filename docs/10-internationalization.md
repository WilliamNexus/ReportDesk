# 10 · 国际化

ReportDesk 内置 12 种语言，消息引擎基于 Adventure MiniMessage，支持按玩家客户端语言逐人渲染，且所有语言在启动时异步预热，玩家首次操作不触发文件 IO。

## 10.1 支持的语言

`zh_CN`、`zh_TW`、`en_US`、`pt_BR`、`es_ES`、`ru_RU`、`de_DE`、`fr_FR`、`tr_TR`、`pl_PL`、`ja_JP`、`ko_KR`。

语言文件位于 `plugins/ReportDesk/lang/<code>.yml`，首次启动由 `saveDefaultResources()` 从 Jar 内 `lang/` 释放（已存在的文件不覆盖，保留管理员的自定义翻译）。缺失所选语言时回退到 `en_US.yml`。

## 10.2 消息引擎 Messages

`i18n.Messages` 加载一个主语言文件与一个回退文件，提供：

| 方法 | 用途 |
| --- | --- |
| `raw(key)` / `rawList(key)` | 原始模板字符串 / 字符串列表 |
| `component(key[, placeholders])` | 渲染为 Adventure Component（MiniMessage） |
| `prefixed(key, placeholders)` | 带插件前缀的组件（转字符串后发送给玩家） |
| `plain(key[, placeholders])` | 纯文本版本（去掉格式） |
| `components(key[, placeholders])` | 组件列表（多行消息） |
| `render(template, placeholders)` | 渲染任意模板 |
| `categoryName(id)` / `categoryDescription(id)` | 分类的本地化名称/描述（`categories.<id>.name` / `.description`） |
| `dateFormatter()` / `absoluteFormatter()` | 按语言本地化的日期格式化 |

占位符以 Map 传入（如 `id`、`player`、`target`、`limit`、`min`、`max`、`reason` 等）。所有消息键集中在 `MessageKeys`（数百个常量），避免散落的字符串字面量。

> 早期版本曾使用不被 Java 客户端支持的 `light_blue` 前缀标签，现已改为 `aqua`，保证 Java 客户端渲染为颜色而非字面标签。

## 10.3 按玩家语言渲染

- `language-detection.per-player-enabled`（默认 `true`）开启时，每个玩家按客户端语言看到自己的界面。
- `PlayerLanguageResolver` 分层探测：
  1. 基岩玩家（Floodgate API）的 locale——始终探测；
  2. Java 玩家 `Player#getLocale()`（稳定 API）；
  3. 回退到反射探测 player handle（`clientInformation.language()` / `locale` / connection），兼容不同 MC 版本的字段迁移。
- 映射为纯函数 `mapToSupportedLanguage(tag)`：BCP47 与 Java locale 标签均可归一化；`zh` 的繁体变体（`TW/HK/MO/HANT`）映射到 `zh_TW`，其余中文映射 `zh_CN`；不受支持返回 `null` 回退默认语言。
- 探测结果按玩家缓存；同一玩家两次探测间隔有 ~2 秒节流（性能保护，不是业务规则）；玩家切换语言后下一次菜单/命令即纠正。
- `reportDeskPlugin.messagesFor(sender)`：玩家且开启检测时返回其语言的缓存，否则（控制台、不支持、未识别、检测关闭）返回服务器默认语言。

**预热机制**：`warmLanguageCache()` 在后台线程加载全部 12 种语言到 `ConcurrentHashMap`；重载默认语言时重新预热。读取单个文件失败只留下缺失项，查询时回退默认语言。

## 10.4 Web 控制台字典

- `web.WebI18n` 从 Jar 内打包的 12 种语言文件加载 `web.*` 前缀的字典（不可变，启动时一次）。
- 登录界面语言选择器在会话建立前即可用：`GET /api/i18n/languages` 与 `GET /api/i18n/{code}` 只暴露打包的翻译字符串，并校验 code（禁止 `/`、`\`、..）防目录穿越。
- `languagePayload` 返回语言列表与默认语言；`dictionaryPayload` 返回指定语言的扁平键值字典。
- 控制台界面据此实现浅色/深色主题与多语言切换。

## 10.5 繁简与回退规则（固化）

客户端语言标签先由 `PlayerLanguageResolver.mapToSupportedLanguage(tag)` 纯函数归一化（BCP47 `zh-TW` 与 Java `zh_TW` 等价），Web 控制台通过 `WebI18n.normalize(tag)` 复用同一函数，保证游戏内与网页端判定一致：

| 客户端标签 | 解析结果 | 说明 |
| --- | --- | --- |
| `zh_TW`、`zh-Hant`、`zh-Hant-TW`、`zh_HK`、`zh-HK`、`zh_MO`、`zh-MO` | `zh_TW` | 扫描**所有**子标签，命中 `TW` / `HK` / `MO` / `HANT` 即判为繁体 |
| `zh`、`zh_CN`、`zh-CN`、`zh_Hans`、`zh_SG` | `zh_CN` | 其余中文统一归为简体 |
| `en-*`、`pt-*`、`es-*`、`ru-*`、`de-*`、`fr-*`、`tr-*`、`pl-*`、`ja-*`、`ko-*` | 对应内置语言 | 仅按主语言子标签映射到 `en_US` / `pt_BR` / … |
| 空标签、未知语言、非法路径 | `null` / `zh_CN` | 游戏内回退服务器默认语言；Web 端点回退 `zh_CN` 并拒绝 `/`、`\`、`..` |

回退链（游戏内）：`PlayerLanguageResolver.resolveIfStale`（内存缓存 + 2 秒节流探测，不读文件） → `messagesFor` 取 `languageCache` → 预热失败或不支持时返回服务器默认 `Messages` → `Messages.load(primary, en_US)` 补齐缺失键。全部 12 个语言文件在启动时通过 `warmLanguageCache()` 的 `Bukkit.getScheduler().runTaskAsynchronously` 于**异步任务**预热，玩家语言探测与渲染全程不在主线程读文件；`/reports reload` 会重新异步预热。

## 10.6 语言包贡献与校验流程

**不新增私有语言键**：面向玩家/管理员的插件文案必须在 `MessageKeys` 注册并同步至全部 12 个 `lang/*.yml`；Web 控制台的源文案保留在 `web/index.html` 中，并在全部 12 个 `lang/*.yml` 的 `web.` 段提供对应译文（键即简体中文原文，供浏览器按文本节点查找）。

新增内置语言的步骤：

1. 复制 `src/main/resources/lang/en_US.yml` 为 `<code>.yml`（如 `xx_YY.yml`），保持 YAML 嵌套结构与 `config-editor` 段的显示名/帮助完整。
2. 翻译所有消息键与 `web.*` 文案；保留 `%id%` / `{id}` 占位符与 MiniMessage 标签（`<gray>`、`<click:...>` 等），不得以本地标点或语序破坏标签闭合。
3. 在 `PlayerLanguageResolver.SUPPORTED`、`TAG_TO_LANGUAGE`、`WebI18n.LANGUAGES` 及 `ReportDeskPlugin#saveDefaultResources()` 登记新语言代码；若新增繁体变体，在 `mapToSupportedLanguage` 的繁体子标签判断中补充。
4. 运行固定校验命令 `./gradlew test build`。关键守护测试：
   - `i18n/MessagesTest#bundledLanguageFilesContainEveryMessageKey`：12 个语言包覆盖 `MessageKeys` 全部键；
   - `i18n/MessagesTest#everyBundledLanguageHasALeakFreePrefix`：前缀 MiniMessage 标签不泄漏；
   - `i18n/PlayerLanguageResolverTest`、`i18n/ClientLanguageHealingTest`、`i18n/LanguageFallbackRulesTest`：繁简归一化、未知标签回退与探测缓存；
   - `web/WebPanelI18nTest`：字典键与控制台源文案一致、语言选择器与 i18n 运行时就位；
   - `web/WebI18nTest`、`web/WebR7AccessibilityTest`：Web 字典完整性与控制台无障碍/主题约束。
5. 按 `AGENTS.md` 顺序同步更新 `CHANGELOG.md` 后提交推送。

仅定制现有语言文案：直接编辑 `lang/<code>.yml`，执行 `/reports reload` 生效（重载会重新异步预热缓存；已存在的文件不会被 Jar 覆盖）。

## 10.7 Web 控制台可访问性

- **对比度**：深色主题 `--text-2:#b6c5d8` / `--text-3:#8b9db5`，浅色主题 `--text-2:#3b4f68` / `--text-3:#52657d`，在各自面板底色上满足 WCAG AA 正文对比度；浅色/深色主题变量共用，不另起私有配色。
- **键盘焦点**：所有按钮、输入框、下拉框与导航项具备 `:focus-visible` 高对比焦点环（`--accent` + `--ring`）；当前导航项标记 `aria-current="page"`，弹窗/详情抽屉具备 `role="dialog"` / `aria-modal`、打开时移入焦点、关闭时恢复原焦点，Tab 在对话框内循环；`/` 聚焦全局搜索，`Esc` 逐层关闭弹窗、抽屉、侧栏与通知；`aria-live="polite"` 播报 toast。
- **动效偏好**：`prefers-reduced-motion: reduce` 下关闭动画与过渡，不影响功能。
- **约束**：界面改动不得破坏既有浅色/深色主题，也不得向语言包引入私有键；相关约束由 `web/WebR7AccessibilityTest` 守护。
