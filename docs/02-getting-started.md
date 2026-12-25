# 02 · 快速上手

本页覆盖从拿到 Jar 到完成第一次举报与受理的最短路径。更细的项请见后续章节。

## 2.1 安装

1. 从项目的 Releases 页面下载最新的 `ReportDesk-<版本>.jar`（发布产物为 shaded jar）。
2. 将 Jar 放入服务端的 `plugins/` 目录。
   - 同一目录若残留旧版 Jar（例如不同版本号的文件），先删除旧文件，避免重复插件名导致加载失败。
3. 重启服务端。首次启动会在 `plugins/ReportDesk/` 下生成：
   - `config.yml`（默认配置）
   - `lang/`（12 个语言文件）
   - `data/`（举报数据、证据、备份、导出等，按需创建）
   - `audit/`（操作日志，按需创建）
   - `web-console-credentials.txt`（仅在使用临时管理员账号时异步生成）
4. 修改配置后执行 `/reports reload`；`/reports update` 可手动检查新版本（开服时也会自动检查一次）。

> 需要 Java 17+ 与 1.20+ 的服务端核心。兼容性详见 [01 项目概览](01-overview.md)。

## 2.2 首次启动与临时管理员账号

若 `web-api.accounts` 为空，插件会自动生成一个临时管理员账号（用户名 `admin`，随机密码，拥有全部 Web 权限），并通过三种渠道提醒：

- **控制台**：打印醒目的 `ACTION REQUIRED` 横幅，包含用户名、密码与控制台地址；
- **游戏内**：管理员（OP 或 `reportdesk.admin`）进服时收到聊天提醒；
- **文件**：`plugins/ReportDesk/web-console-credentials.txt`（异步写入，不阻塞启动）。

打开横幅中的地址（默认 `http://localhost:8888/`）即可登录。登录 token 有效期由 `web-api.token-ttl-minutes` 控制（默认 480 分钟）。

**设置永久账号**：在 `config.yml` 的 `web-api.accounts` 写入 SHA-256 密码摘要与权限列表。配置生效后临时账号会被替换，明文凭据文件会被主动删除。示例：

```yaml
web-api:
  accounts:
    admin:
      password-sha256: '240be518fabd2724ddb6f04eeb1da5967448d7e831c08c8fa822809f74c720a9'  # "admin123"，仅限测试
      permissions: [admin, close, assign, delete, config, watch, evidence, maintenance]
```

可用 Web 权限：`admin`、`close`、`assign`、`delete`、`config`、`watch`、`evidence`、`maintenance`。详见 [08 Web 控制台](08-web-console.md)。

> 安全提示：默认 `web-api.bind: 127.0.0.1` 仅本机可访问。改为 `0.0.0.0` 暴露到局域网/公网前，务必先配置固定账号、删除临时凭据文件，并自行配置防火墙与反向代理；必要时开启 Cloudflare Turnstile。

## 2.3 玩家举报流程

1. 玩家执行 `/report` 打开举报面板（Inventory GUI）；无 GUI 权限或 GUI 关闭时使用命令通道。
2. 选择目标玩家 → 选择分类 → 填写详情 → 提交。
   - 也可直接快捷提交：`/report <玩家> <分类> <详情>`（分类支持别名）。
3. 使用 `/report status`、`/report history [状态] [页]` 查看进度，`/report view <id>` 查看详情，`/report reply <id> <内容>` 与管理员对话。
4. 系统内置多重校验：命令冷却、举报冷却、每日上限、同目标间隔、重复窗口、单目标未结上限、最短/最长详情长度、屏蔽词、禁止自报、账号注册时长、玩家名格式。违规输入会被明确拒绝并给出原因。

> 若开启了聊天违规多选（`reports.chat-report.enabled`），玩家勾选聊天记录时可提交附带证据的举报。若开启基岩表单（`bedrock-forms.enabled`）且安装了 Geyser + Floodgate，基岩玩家使用原生表单，Java 玩家不受影响。

## 2.4 管理员受理流程

1. `/reports` 或 `/reports menu` 打开管理台（无参数且有 GUI 权限时直接打开）。
2. 查看举报列表与筛选（状态、排序、智能分、分类、优先级、超时）；`claim` 认领、`assign` 指派给在线管理员。
3. 查看详情、证据、备注，与玩家通过 `reply` 对话；必要时 `tp` 传送到目标（Folia 下按区域调度）。
4. 结案：`/reports close <id> <结论> [备注]`，结论为 `resolved` / `rejected` / `duplicate` / `insufficient`；可 `reopen` 重开、`delete` 删除。
5. `/reports stats [天数]` 查看统计，`/reports audit [all|staff|player|system|console|web] [页]` 查看操作日志；`/reports bulk close` 批量结案、`/reports export` 导出 CSV。

完整命令与权限见 [05 命令与权限](05-commands-permissions.md)。

## 2.5 升级与重载

- **热重载**：`/reports reload` 重新读取配置与语言、重建核心服务、按开关重注册证据监听器、重排后台任务、安全重建 Web 监听器（已登录会话不失效）。结构性配置（如 `storage.directory`）需重启才生效，重载时会给出警告。
- **游戏内在线编辑**：`/reports config list|get|set|reset <key> [value]`（需 `reportdesk.config`）。结构项（分类、处罚命令列表、屏蔽词）不在在线编辑范围内，需直接改文件。详见 [06 配置参考](06-configuration.md)。
- **更新检查**：开服时后台检查一次；`/reports update` 手动触发。仅比较远端版本信息（一次轻量 GET），**不下载、不安装**，不阻塞主线程。端点由 `update-check.endpoint` 配置。

## 2.6 最小可用配置清单

绝大多数场景无需改动默认配置。常见需要调整的几项：

| 配置项 | 何时调整 |
| --- | --- |
| `language` | 服务器默认显示语言（默认 `zh_CN`） |
| `web-api.bind` / `web-api.port` | 需要从非本机访问或端口冲突时 |
| `web-api.accounts` | 需要固定管理员账号时（强烈建议公网部署前设置） |
| `limits.cooldown-seconds` / `limits.daily-limit` | 调节防刷强度 |
| `reports.auto-close-days` / `reports.retention-days` | 调节自动关闭与数据保留周期 |
| `notifications.webhook.*` | 需要推送到 Discord 时 |
| `metrics.service-id` | 已在 bStats 注册插件 ID 后填写以启用匿名遥测 |

所有增强功能保持默认关闭即可获得安全、轻量的基础举报体验；需要时再按 [11 增强功能层](11-enhancements.md) 逐项开启。
