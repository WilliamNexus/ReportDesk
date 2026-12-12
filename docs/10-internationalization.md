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

## 10.5 新增或定制语言

1. 复制 `src/main/resources/lang/en_US.yml` 为新的 `<code>.yml`（如 `xx_YY.yml`）。
2. 翻译其中的消息键，保留占位符（`{id}` 等）与 MiniMessage 标签结构。
3. 若要让按玩家语言检测识别，还需在 `PlayerLanguageResolver.SUPPORTED` 与 `TAG_TO_LANGUAGE` 中登记该语言（源码改动），并在 `ReportDeskPlugin#saveDefaultResources()` 中增加释放条目。
4. 若要让 Web 控制台识别，还需在 `WebI18n` 的 `LANGUAGES` / `CODES` 中登记。
5. 运行 `./gradlew test build` 验证（相关测试见 `i18n/MessagesTest`、`PlayerLanguageResolverTest`、`ClientLanguageHealingTest`、`web/WebPanelI18nTest` 等）。

仅定制现有语言的文案：直接编辑 `lang/<code>.yml`，执行 `/reports reload` 即可生效（重载会重新预热缓存）。
