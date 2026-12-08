# 管理接口

## GET /cm/admin/access/me

当前账号有效管理权限

**权限**：管理员 Bearer。

状态变更、权限覆盖与请求示例见[管理台服务事件与账号权限](guide-admin-status-access-api.md)。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/admin/access/me' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>cm_permissions.for_staff(me)</code> |

实现定位：`backend/cm_server.py:6391`。接口参数和返回条件均来自该路由分支。


## GET /cm/admin/access/users/{uid}

查看权限及审计记录

**权限**：站长或超管 Bearer。

状态变更、权限覆盖与请求示例见[管理台服务事件与账号权限](guide-admin-status-access-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `uid` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/admin/access/users/{uid}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

实现定位：`backend/cm_server.py:6396`。接口参数和返回条件均来自该路由分支。


## PUT /cm/admin/access/users/{uid}

更新账号权限覆盖

**权限**：站长或超管 Bearer。

状态变更、权限覆盖与请求示例见[管理台服务事件与账号权限](guide-admin-status-access-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `uid` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request PUT 'https://music.20110208.xyz/cm/admin/access/users/{uid}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

实现定位：`backend/cm_server.py:6396`。接口参数和返回条件均来自该路由分支。


## GET /cm/admin/ai

AI 管理：主模型与回退模型的配置状态（仅返回密钥是否已配置）

**权限**：管理员。

配置与响应字段见[CurrentMusicAI 管理接口](guide-currentmusic-ai.md#管理接口)。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/admin/ai' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>cm_ai.admin_status()</code> |

实现定位：`backend/cm_server.py:6431`。接口参数和返回条件均来自该路由分支。


## POST /cm/admin/ai

保存 z.ai 启用状态与思考强度 {enabled: boolean, effort: low|high|max}

**权限**：管理员。

配置与响应字段见[CurrentMusicAI 管理接口](guide-currentmusic-ai.md#管理接口)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| JSON body | `effort` | 未在 get 中指定 |
| JSON body | `enabled` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;请提供启用状态与有效的思考强度&#x27; |
| 400 | &#x27;需要 JSON 对象&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/admin/ai' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{"enabled": "<enabled>", "effort": "<effort>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>cm_ai.admin_status()</code> |

实现定位：`backend/cm_server.py:6435`。接口参数和返回条件均来自该路由分支。


## GET /cm/admin/ai/history

近期 AI 对话消息，支持按 userId、scope 筛选并以 before 翻页

**权限**：管理员。

配置与响应字段见[CurrentMusicAI 管理接口](guide-currentmusic-ai.md#管理接口)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `before` | 未在 get 中指定 |
| query | `limit` | &#x27;20&#x27; |
| query | `scope` | &#x27;&#x27; |
| query | `userId` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;对话场景或分页条数无效&#x27; |
| 400 | &#x27;用户 ID 或分页游标无效&#x27; |
| 400 | &#x27;用户 ID、分页游标和条数必须是整数&#x27; |
| 404 | &#x27;用户不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/admin/ai/history?userId=<userId>&before=<before>&scope=<scope>&limit=<limit>' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

实现定位：`backend/cm_server.py:6455`。接口参数和返回条件均来自该路由分支。


## POST /cm/admin/ai/test

单独测试指定模型的连通性 {provider: zai|deepseek}

**权限**：管理员。

配置与响应字段见[CurrentMusicAI 管理接口](guide-currentmusic-ai.md#管理接口)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| JSON body | `provider` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;模型提供方无效&#x27; |
| 400 | &#x27;需要 JSON 对象&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/admin/ai/test' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{"provider": "<provider>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>cm_ai.probe_provider(provider)</code> |

实现定位：`backend/cm_server.py:6446`。接口参数和返回条件均来自该路由分支。


## GET /cm/admin/announcements

公告管理列表（含已移除；带 canEdit 权限标记）

**权限**：管理员。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/admin/announcements' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `items` | <code>out</code> |
| `isSuper` | <code>is_super</code> |
| `isOwner` | <code>is_owner</code> |

实现定位：`backend/cm_server.py:2935`。接口参数和返回条件均来自该路由分支。


## POST /cm/admin/cache/clear

管理接口 · /admin/cache/clear

**权限**：管理员 Bearer；角色、目标用户等级等限制另见校验说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| JSON body | `scope` | &#x27;aux&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/admin/cache/clear' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{"scope": "<scope>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | <code>True</code> |
| `cleared` | <code>cur.rowcount</code> |

实现定位：`backend/cm_server.py:6556`。接口参数和返回条件均来自该路由分支。


## GET /cm/admin/clients

客户端版本：CurrentMusic 与 CurrentMusicX 的版本/大小/发布时间/更新说明/历史/下载数

**权限**：管理员。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/admin/clients' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `generatedAt` | <code>int(time.time())</code> |
| `current` | <code>cur</code> |
| `cmx` | <code>cmx</code> |

实现定位：`backend/cm_server.py:6493`。接口参数和返回条件均来自该路由分支。


## GET /cm/admin/donations

捐赠记录列表（含收款对象与支付方式）及对象目录：搜索、分页、金额与次数聚合；sort=recent/recent_asc/amount/user_total/user_count/name

**权限**：管理员。

收款对象、支付方式和客户端兼容规则见[官方捐赠与第三方接入](guide-donations-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `limit` | 20（空值时回退） |
| query | `offset` | 0（空值时回退） |
| query | `query` | &#x27;&#x27;（空值时回退） |
| query | `sort` | &#x27;recent&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;分页参数错误&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/admin/donations?query=<query>&sort=<sort>&limit=<limit>&offset=<offset>' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `recipients` | <code>donation_recipients()</code> |

实现定位：`backend/cm_server.py:5226`。接口参数和返回条件均来自该路由分支。


## POST /cm/admin/donations

代录捐赠 {userId 或 username, amount 元, txnId?, note?, recipientId?, paymentMethod?}；单号留空自动生成 ADMIN- 单号

**权限**：超管/站长。

收款对象、支付方式和客户端兼容规则见[官方捐赠与第三方接入](guide-donations-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| JSON body | `amount` | 未在 get 中指定 |
| JSON body | `note` | &#x27;&#x27;（空值时回退） |
| JSON body | `paymentMethod` | 未在 get 中指定 |
| JSON body | `recipientId` | 未在 get 中指定 |
| JSON body | `txnId` | &#x27;&#x27;（空值时回退） |
| JSON body | `userId` | 未在 get 中指定 |
| JSON body | `username` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;捐赠金额需在 0.01 至 100000 元之间&#x27; |
| 400 | &#x27;请提供捐赠信息&#x27; |
| 400 | f&#x27;交易单号需为 6~{cm_db.DONATION_TXN_MAX} 位数字/字母（留空自动生成）&#x27; |
| 403 | &#x27;仅超级管理员/站长可代录捐赠&#x27; |
| 404 | &#x27;目标用户不存在&#x27; |
| 409 | &#x27;该交易单号已存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/admin/donations' \
  --header 'Content-Type: application/json' \
  --data '{"amount": "<amount>", "recipientId": "<recipientId>", "paymentMethod": "<paymentMethod>", "userId": "<userId>", "username": "<username>", "txnId": "<txnId>", "note": "<note>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | <code>True</code> |
| `txnId` | <code>txn</code> |

实现定位：`backend/cm_server.py:5191`。接口参数和返回条件均来自该路由分支。


## DELETE /cm/admin/donations/{id}

删除捐赠记录（清理误报）

**权限**：管理员。

收款对象、支付方式和客户端兼容规则见[官方捐赠与第三方接入](guide-donations-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;记录不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request DELETE 'https://music.20110208.xyz/cm/admin/donations/{id}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | <code>True</code> |

实现定位：`backend/cm_server.py:5237`。接口参数和返回条件均来自该路由分支。


## GET /cm/admin/feedback/attachments/{id}

列出同一反馈的媒体和诊断 ZIP

**权限**：管理员 Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 503 | &#x27;媒体附件暂不可用&#x27; |
| e.status | str(e) |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/admin/feedback/attachments/{id}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>cm_feedback_media.attachments(media_admin[2])</code> |

实现定位：`backend/cm_server.py:5884`。接口参数和返回条件均来自该路由分支。


## GET /cm/admin/feedback/diagnostics/{id}

下载经过脱敏的诊断 ZIP，七天后过期

**权限**：管理员 Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 503 | &#x27;诊断附件存储暂不可用&#x27; |
| e.code | str(e) |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/admin/feedback/diagnostics/{id}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:5918`。接口参数和返回条件均来自该路由分支。


## GET /cm/admin/feedback/media/{id}

下载反馈的截图或录屏，七天后过期

**权限**：管理员 Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 503 | &#x27;媒体附件暂不可用&#x27; |
| e.status | str(e) |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/admin/feedback/media/{id}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>cm_feedback_media.attachments(media_admin[2])</code> |

实现定位：`backend/cm_server.py:5884`。接口参数和返回条件均来自该路由分支。


## GET /cm/admin/overview

管理台概览：总量、注册与播放趋势、角色计数、用户来源 sourceCounts {web,x,other}（按最近一次成功登录或注册归类）

**权限**：管理员。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/admin/overview' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>out</code> |

实现定位：`backend/cm_server.py:6475`。接口参数和返回条件均来自该路由分支。


## GET /cm/admin/sessions

全部在线设备（最多 100 台）

**权限**：管理员。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/admin/sessions' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `sessions` | <code>cm_db.admin_all_sessions(100)</code> |

实现定位：`backend/cm_server.py:6552`。接口参数和返回条件均来自该路由分支。


## GET /cm/admin/status/events

按发布状态查询服务事件

**权限**：管理员 Bearer。

状态变更、权限覆盖与请求示例见[管理台服务事件与账号权限](guide-admin-status-access-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `before` | 2 ** 63 - 1（空值时回退） |
| query | `visibility` | &#x27;all&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;无效的分页游标&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/admin/status/events?before=<before>&visibility=<visibility>' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>_policy_call(cm_status_events.list_events, q.get(&#x27;visibility&#x27;) or &#x27;all&#x27;, before)</code> |

实现定位：`backend/cm_server.py:6403`。接口参数和返回条件均来自该路由分支。


## POST /cm/admin/status/events

创建服务事件草稿

**权限**：管理员 Bearer。

状态变更、权限覆盖与请求示例见[管理台服务事件与账号权限](guide-admin-status-access-api.md)。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/admin/status/events' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 201

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>_policy_call(cm_status_events.create_draft, actor[&#x27;id&#x27;], body)</code> |

实现定位：`backend/cm_server.py:6410`。接口参数和返回条件均来自该路由分支。


## DELETE /cm/admin/status/events/{id}

移除服务事件

**权限**：管理员 Bearer。

状态变更、权限覆盖与请求示例见[管理台服务事件与账号权限](guide-admin-status-access-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request DELETE 'https://music.20110208.xyz/cm/admin/status/events/{id}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>_policy_call(cm_status_events.change_event, actor[&#x27;id&#x27;], _community_id(status_event[1]), action, body)</code> |

实现定位：`backend/cm_server.py:6418`。接口参数和返回条件均来自该路由分支。


## GET /cm/admin/status/events/{id}

查看服务事件和维护记录

**权限**：管理员 Bearer。

状态变更、权限覆盖与请求示例见[管理台服务事件与账号权限](guide-admin-status-access-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/admin/status/events/{id}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>_policy_call(cm_status_events.get_event, _community_id(status_event[1]))</code> |

实现定位：`backend/cm_server.py:6415`。接口参数和返回条件均来自该路由分支。


## PUT /cm/admin/status/events/{id}

编辑服务事件

**权限**：管理员 Bearer。

状态变更、权限覆盖与请求示例见[管理台服务事件与账号权限](guide-admin-status-access-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request PUT 'https://music.20110208.xyz/cm/admin/status/events/{id}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>_policy_call(cm_status_events.change_event, actor[&#x27;id&#x27;], _community_id(status_event[1]), action, body)</code> |

实现定位：`backend/cm_server.py:6418`。接口参数和返回条件均来自该路由分支。


## POST /cm/admin/status/events/{id}/publish

发布服务事件

**权限**：管理员 Bearer。

状态变更、权限覆盖与请求示例见[管理台服务事件与账号权限](guide-admin-status-access-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/admin/status/events/{id}/publish' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>_policy_call(cm_status_events.change_event, actor[&#x27;id&#x27;], _community_id(status_action[1]), action, body)</code> |

实现定位：`backend/cm_server.py:6425`。接口参数和返回条件均来自该路由分支。


## POST /cm/admin/status/events/{id}/restore

恢复已移除事件

**权限**：管理员 Bearer。

状态变更、权限覆盖与请求示例见[管理台服务事件与账号权限](guide-admin-status-access-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/admin/status/events/{id}/restore' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>_policy_call(cm_status_events.change_event, actor[&#x27;id&#x27;], _community_id(status_action[1]), action, body)</code> |

实现定位：`backend/cm_server.py:6425`。接口参数和返回条件均来自该路由分支。


## POST /cm/admin/status/events/{id}/updates

发布进展或变更状态

**权限**：管理员 Bearer。

状态变更、权限覆盖与请求示例见[管理台服务事件与账号权限](guide-admin-status-access-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/admin/status/events/{id}/updates' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>_policy_call(cm_status_events.change_event, actor[&#x27;id&#x27;], _community_id(status_action[1]), action, body)</code> |

实现定位：`backend/cm_server.py:6425`。接口参数和返回条件均来自该路由分支。


## GET /cm/admin/traffic

站点出站流量（需 CM_TRAFFIC_LOG；服务端 20s 缓存）

**权限**：管理员。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/admin/traffic' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>cm_traffic.snapshot(os.environ.get(&#x27;CM_TRAFFIC_LOG&#x27;, &#x27;&#x27;))</code> |

实现定位：`backend/cm_server.py:6529`。接口参数和返回条件均来自该路由分支。


## GET /cm/admin/users

用户搜索/分页/排序（含 points、level）；sort=reg/reg_asc/name/active/sessions/likes/plays/role

**权限**：管理员。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `limit` | 20（空值时回退） |
| query | `offset` | 0（空值时回退） |
| query | `query` | &#x27;&#x27;（空值时回退） |
| query | `sort` | &#x27;reg&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;分页参数错误&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/admin/users?query=<query>&sort=<sort>&limit=<limit>&offset=<offset>' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>cm_db.admin_list_users(q.get(&#x27;query&#x27;) or &#x27;&#x27;, limit, offset, q.get(&#x27;sort&#x27;) or &#x27;reg&#x27;)</code> |

实现定位：`backend/cm_server.py:6534`。接口参数和返回条件均来自该路由分支。


## POST /cm/admin/users/{id}/admin

管理接口 · /admin/users/{id}/admin

**权限**：管理员 Bearer；角色、目标用户等级等限制另见校验说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/admin/users/{id}/admin' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

实现定位：`backend/cm_server.py:6545`。接口参数和返回条件均来自该路由分支。


## POST /cm/admin/users/{id}/disable

管理接口 · /admin/users/{id}/disable

**权限**：管理员 Bearer；角色、目标用户等级等限制另见校验说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/admin/users/{id}/disable' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

实现定位：`backend/cm_server.py:6545`。接口参数和返回条件均来自该路由分支。


## POST /cm/admin/users/{id}/kick

管理接口 · /admin/users/{id}/kick

**权限**：管理员 Bearer；角色、目标用户等级等限制另见校验说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/admin/users/{id}/kick' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

实现定位：`backend/cm_server.py:6545`。接口参数和返回条件均来自该路由分支。


## POST /cm/admin/users/{id}/owner

设置 / 取消站长（最高角色，仅站长，至少保留一位）

**权限**：站长。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/admin/users/{id}/owner'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

实现定位：`backend/cm_server.py:6545`。接口参数和返回条件均来自该路由分支。


## POST /cm/admin/users/{id}/password

管理接口 · /admin/users/{id}/password

**权限**：管理员 Bearer；角色、目标用户等级等限制另见校验说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/admin/users/{id}/password' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

实现定位：`backend/cm_server.py:6545`。接口参数和返回条件均来自该路由分支。


## POST /cm/admin/users/{id}/progression

为指定账号设置积分和等级 {points,level}，7 表示 Lv.6 Plus

**权限**：管理员。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/admin/users/{id}/progression' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

实现定位：`backend/cm_server.py:6545`。接口参数和返回条件均来自该路由分支。


## POST /cm/admin/users/{id}/super

设置 / 取消超级管理员（仅超管/站长，至少保留一位）

**权限**：超管。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/admin/users/{id}/super'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

实现定位：`backend/cm_server.py:6545`。接口参数和返回条件均来自该路由分支。


## POST /cm/admin/users/{id}/title

设置 / 清空用户头衔（''=清空；普通管理员不能改超管）

**权限**：管理员。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/admin/users/{id}/title' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

实现定位：`backend/cm_server.py:6545`。接口参数和返回条件均来自该路由分支。
