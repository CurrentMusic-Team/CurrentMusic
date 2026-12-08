# 用户与社交

## GET /cm/levels/progress

当前积分、等级及今日各途径计分次数

**权限**：Bearer。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 401 | &#x27;登录已失效，请重新登录&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/levels/progress' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>progress</code> |

实现定位：`backend/cm_server.py:5244`。接口参数和返回条件均来自该路由分支。


## GET /cm/levels/rules

活跃积分、等级门槛与试炼规则

**权限**：公开。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/levels/rules'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>cm_levels.rules()</code> |

实现定位：`backend/cm_server.py:5132`。接口参数和返回条件均来自该路由分支。


## GET /cm/levels/trial

Lv.6 试炼题目（无答案）

**权限**：Bearer。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 403 | &#x27;达到 Lv.6 后可参加试炼&#x27; |
| 409 | &#x27;已达到 Lv.6 Plus&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/levels/trial' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `questions` | <code>cm_levels.trial_questions()</code> |

实现定位：`backend/cm_server.py:5251`。接口参数和返回条件均来自该路由分支。


## POST /cm/levels/trial

提交 50 道试炼答案 {answers}；每题 2 分，60 分及格后升至 Lv.6 Plus

**权限**：Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| JSON body | `answers` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | str(e) |
| 403 | &#x27;达到 Lv.6 后可参加试炼&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/levels/trial' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{"answers": "<answers>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `score` | <code>score</code> |
| `passed` | <code>passed</code> |
| `level` | <code>level</code> |

实现定位：`backend/cm_server.py:5259`。接口参数和返回条件均来自该路由分支。


## GET /cm/social/conversations

社交对话列表，访客只见世界聊天。

**权限**：公开 / Bearer。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/social/conversations' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:5999`。接口参数和返回条件均来自该路由分支。


## GET /cm/social/conversations/1

用户与社交 · /social/conversations/1

**权限**：CurrentMusic Bearer 登录态；房间/绑定等条件另见校验。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/social/conversations/1' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:5999`。接口参数和返回条件均来自该路由分支。


## GET /cm/users/square

用户发现广场（含公开昵称、level、ipRegion）；仅按公开昵称和个签查询。sort 默认 composite，支持 active、level

**权限**：公开。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `limit` | 30（空值时回退） |
| query | `listening` | 未在 get 中指定 |
| query | `offset` | 0（空值时回退） |
| query | `query` | &#x27;&#x27;（空值时回退） |
| query | `sort` | &#x27;composite&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;分页参数错误&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/users/square?sort=<sort>&limit=<limit>&offset=<offset>&listening=<listening>&query=<query>'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>cm_db.square_users((q.get(&#x27;query&#x27;) or &#x27;&#x27;).strip()[:50], q.get(&#x27;sort&#x27;) or &#x27;composite&#x27;, limit, offset, listening_only=q.get(&#x27;listening&#x</code> |

实现定位：`backend/cm_server.py:5273`。接口参数和返回条件均来自该路由分支。


## GET /cm/users/{id}/banner

读取当前主页横幅 JPEG、PNG 或 MP4，v 可指定版本，支持 ETag 验证，MP4 支持单段 Range

**权限**：公开。

请求与响应细节见[个人主页、横幅与帖子](guide-community-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |
| query | `v` | &#x27;&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;横幅不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/users/{id}/banner?v=<v>'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:4297`。接口参数和返回条件均来自该路由分支。


## HEAD /cm/users/{id}/banner

查询当前主页横幅的响应头，v 可指定版本

**权限**：公开。

请求与响应细节见[个人主页、横幅与帖子](guide-community-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |
| query | `v` | &#x27;&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;横幅不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --head 'https://music.20110208.xyz/cm/users/{id}/banner?v=<v>'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:4297`。接口参数和返回条件均来自该路由分支。


## GET /cm/users/{id}/profile

公开用户主页（含 user.bannerUrl 和 user.ipRegion，视频横幅另含 user.bannerType）

**权限**：公开。

请求与响应细节见[个人主页、横幅与帖子](guide-community-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;用户不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/users/{id}/profile'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>prof</code> |

实现定位：`backend/cm_server.py:5284`。接口参数和返回条件均来自该路由分支。
