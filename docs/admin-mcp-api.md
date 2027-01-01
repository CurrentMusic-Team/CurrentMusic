# 后台管理 MCP（Streamable HTTP + OAuth 2.1）

CurrentMusic（流声音乐）提供远程 **后台管理 MCP Server**，基于标准 MCP **Streamable HTTP** 传输协议与 **OAuth 2.1 + PKCE（S256）+ RFC 7591 动态客户端注册**，复用 **CurrentStation 通行证** 与精细化后台权限体系（`cm_permissions`）。

管理员可在支持远程 HTTP MCP 与 OAuth 登录的 AI 客户端（如 Magpie、Claude、Cursor、VS Code、Codex 等）中直接通过浏览器完成登录授权，让 AI 协助管理站内公告、CurrentMusicX 新功能投票、查询运营统计与处理受控运维事务。

## 端点一览

| 用途 | 地址 |
| --- | --- |
| **MCP 主入口（推荐）** | `https://music.20110208.xyz/mcp` |
| **MCP API 前缀别名** | `https://music.20110208.xyz/cm/mcp` |
| **受保护资源元数据（RFC 9728）** | `/.well-known/oauth-protected-resource/mcp`（及 `/cm/mcp`、无后缀） |
| **授权服务器元数据（RFC 8414）** | `/.well-known/oauth-authorization-server`（及 `/cm/mcp`、`/.well-known/openid-configuration`） |
| **动态客户端注册（RFC 7591）** | `POST /cm/mcp/oauth/register` |
| **授权入口（跳转 Web 同意页）** | `GET /cm/mcp/oauth/authorize` |
| **令牌换取与刷新** | `POST /cm/mcp/oauth/token`（兼容 `application/x-www-form-urlencoded` 与 JSON） |
| **令牌撤销（RFC 7009）** | `POST /cm/passport/revoke` |

> 所有 OAuth 发现与 MCP 响应均返回 `Cache-Control: no-store`，避免多域名或 CDN 串缓存。

## OAuth 2.1 授权范围（Scope）

MCP 客户端仅允许申请以下 Scope，且每次调用工具时均会实时校验 **`OAuth Scope ∩ 管理员当前有效 cm_permissions`**。同意页默认勾选全部请求权限，管理员可在点击「同意授权」前取消不需要开放的写入权限。

| Scope | 说明 |
| --- | --- |
| `openid` / `profile` | 通行证标识与基本资料 |
| `offline_access` | 签发可轮换的刷新令牌（30 天有效） |
| `mcp.admin.read` | 只读查看运营概览、流量用量、公告、投票、客户端版本、用户、在线设备、捐赠、举报、服务事件、AI 状态与审计日志 |
| `mcp.admin.announcements` | 发布、编辑、置顶、下线和恢复站内客户端公告 |
| `mcp.admin.polls` | 创建、编辑、切换状态和记录 CurrentMusicX 新功能投票采纳结论 |
| `mcp.admin.status` | 起草、编辑、发布、更新、移除和恢复服务状态事件 |
| `mcp.admin.users` | 设置用户头衔与积分等级、强制下线及禁用或恢复账号（受角色层级保护） |
| `mcp.admin.ops` | 处理好友举报、调整与测试 AI 配置、管理落雪共享令牌及清理站点缓存 |

### 安全边界

- **仅接受管理员账号授权**：普通用户尝试授权 `mcp.admin.*` 返回 `403`；若管理员被降权或禁用，既有访问令牌与刷新令牌在下次校验时立即失效并被撤销。
- **拒绝非 MCP 令牌**：仅持有 `music.play` 等普通通行证 Scope 的令牌访问 `/mcp` 会被拒绝（`401`）。
- **强制 PKCE S256 与资源绑定**：所有 `mcp.admin.*` 授权必须使用 `S256` PKCE，可选支持 RFC 8707 `resource` 参数绑定受众。
- **高危操作默认排除**：为防误操作或提示词注入，角色权限变更（`admin`/`super`/`owner`/`policy.manage`）、重置用户密码、捐赠记录增删、私有反馈诊断 ZIP 与媒体附件下载**不通过 MCP 开放**，仍须在 Web 后台手动操作。
- **完整审计与一键撤回**：动态注册（`mcp.dcr`）与每次工具调用（`mcp.tool`）均写入 `passport_events` 审计表；管理员可随时在「设置 → 通行证授权管理」中查看并一键撤回授权。

## 工具清单

| 分组 | 工具名称 | 所需 Scope | 说明 |
| --- | --- | --- | --- |
| 身份与概览 | `admin_get_me` | `mcp.admin.read` | 查看当前管理员角色、有效权限与 OAuth Scope |
| 身份与概览 | `admin_get_overview` | `mcp.admin.read` | 运营概览（用户、增长/播放趋势、角色与来源分布） |
| 身份与概览 | `admin_get_usage` | `mcp.admin.read` | API 调用与各平台歌曲流量聚合 |
| 身份与概览 | `admin_get_traffic` | `mcp.admin.read` | Nginx 出站流量快照 |
| 身份与概览 | `admin_get_clients` | `mcp.admin.read` | CurrentMusic 与 CurrentMusicX 版本与镜像状态 |
| 公告管理 | `announcements_list` | `mcp.admin.read` | 列出站内公告（含已下线与 `canEdit`） |
| 公告管理 | `announcement_create` | `mcp.admin.announcements` | 发布新公告 |
| 公告管理 | `announcement_update` | `mcp.admin.announcements` | 编辑公告（普通管理员仅限本人发布） |
| 公告管理 | `announcement_set_pinned` | `mcp.admin.announcements` | 置顶或取消置顶公告 |
| 公告管理 | `announcement_remove` | `mcp.admin.announcements` | 下线（软删除）公告 |
| 公告管理 | `announcement_restore` | `mcp.admin.announcements` | 恢复已下线公告 |
| 投票管理 | `polls_list` | `mcp.admin.read` | 筛选与分页查询 CurrentMusicX 投票 |
| 投票管理 | `poll_get` | `mcp.admin.read` | 单条投票详情（含 `revision`、版本分布与管理日志） |
| 投票管理 | `poll_list_votes` | `mcp.admin.read` | 当前有效票明细 |
| 投票管理 | `poll_list_records` | `mcp.admin.read` | 投票/改票/撤回完整历史流水 |
| 投票管理 | `poll_create` | `mcp.admin.polls` | 创建新功能投票 |
| 投票管理 | `poll_update` | `mcp.admin.polls` | 编辑投票信息（需 `revision` 乐观锁） |
| 投票管理 | `poll_set_status` | `mcp.admin.polls` | 变更投票状态（`draft`/`active`/`closed`/`archived`） |
| 投票管理 | `poll_set_decision` | `mcp.admin.polls` | 记录采纳结论（`pending`/`adopted`/`removed`/`iterating`） |
| 服务状态 | `status_events_list` | `mcp.admin.read` | 查询服务事件列表 |
| 服务状态 | `status_event_get` | `mcp.admin.read` | 查看事件详情与更新历史 |
| 服务状态 | `status_event_create_draft` | `mcp.admin.status` | 创建故障或维护事件草稿 |
| 服务状态 | `status_event_manage` | `mcp.admin.status` | 编辑、发布、更新进展、删除或恢复服务事件 |
| 账号与审计 | `users_list` | `mcp.admin.read` | 搜索/排序/分页查看用户列表 |
| 账号与审计 | `sessions_list` | `mcp.admin.read` | 查看在线设备会话（不含令牌明文） |
| 账号与审计 | `donations_list` | `mcp.admin.read` | 查看捐赠记录与统计 |
| 账号与审计 | `passport_audit_events` | `mcp.admin.read` | 查看通行证与 MCP 工具调用审计日志 |
| 账号与审计 | `user_set_title` | `mcp.admin.users` | 设置或清空用户头衔 |
| 账号与审计 | `user_set_progression` | `mcp.admin.users` | 调整用户积分与等级 |
| 账号与审计 | `user_kick_sessions` | `mcp.admin.users` | 强制下线指定用户 |
| 账号与审计 | `user_set_disabled` | `mcp.admin.users` | 禁用或恢复指定账号 |
| 运营维护 | `social_reports_list` | `mcp.admin.read` | 查看好友举报列表 |
| 运营维护 | `social_report_review` | `mcp.admin.ops` | 处理好友举报 |
| 运营维护 | `ai_status_get` | `mcp.admin.read` | 查看 AI 模型配置状态 |
| 运营维护 | `ai_history_list` | `mcp.admin.read` | 查看 AI 对话记录 |
| 运营维护 | `ai_settings_update` | `mcp.admin.ops` | 保存 z.ai 启用状态与思考强度 |
| 运营维护 | `ai_provider_test` | `mcp.admin.ops` | 测试 AI 模型连通性 |
| 运营维护 | `lx_shared_tokens_list` | `mcp.admin.read` | 查看落雪共享令牌清单 |
| 运营维护 | `lx_shared_token_manage` | `mcp.admin.ops` | 签发、撤销或删除落雪共享令牌 |
| 运营维护 | `system_cache_clear` | `mcp.admin.ops` | 清理站点缓存（`aux` / `all`） |

同时提供只读 MCP Resources：`cm://admin/me`、`cm://admin/overview`、`cm://admin/announcements`、`cm://admin/polls`、`cm://admin/clients`。

## 在 Magpie 中接入

1. 打开 Magpie → **资源库 → MCP 服务器**，新增服务器。
2. 填写名称（如 `currentmusic-admin`），运行方式选择 **HTTP**。
3. **URL** 填写：`https://music.20110208.xyz/mcp`（无需手填请求头，也无需手动创建 OAuth 应用）。
4. 点击 **登录**，浏览器会自动打开 CurrentMusic 授权确认页。
5. 登录管理员账号（支持密码、通行密钥、两步验证与密保），按需勾选权限后点击 **同意授权**。
6. 返回 Magpie 即可看到已连接并列出可用的后台管理工具。

> 若客户端不支持 RFC 7591 动态注册，也可由管理员在 `/developer` 或 `/station` 创建包含 `mcp.admin.*` Scope 的自定义 OAuth 应用，在 Magpie「使用自己的 OAuth 应用」中填入 `client_id`（公开客户端启用 PKCE）。
