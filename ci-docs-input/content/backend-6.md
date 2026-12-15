# 动态

## GET /cm/posts

发现动态列表，可按 author 筛选，支持 offset 与 limit

**权限**：可选登录。

请求与响应细节见[个人主页、横幅与帖子](guide-community-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `author` | 未在 get 中指定 |
| query | `limit` | 20 / 1 / 50（默认 / 下限 / 上限） |
| query | `offset` | 0 / 0 / 100000（默认 / 下限 / 上限） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/posts?author=<author>&offset=<offset>&limit=<limit>' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `posts` | `cm_db.posts_list(viewer['id'] if viewer else None, offset=_int('offset', 0, 0, 100000), limit=_int('limit', 20, 1, 50), author_id=aid)` |
| `total` | `cm_db.posts_count(aid)` |

实现定位：`backend/cm_server.py:5086`。接口参数和返回条件均来自该路由分支。


## POST /cm/posts

发布动态 {title?, content, attachments?}，返回 {id}

**权限**：Bearer。

请求与响应细节见[个人主页、横幅与帖子](guide-community-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| JSON body | `attachments` | 未在 get 中指定 |
| JSON body | `content` | 未在 get 中指定 |
| JSON body | `title` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;帖子格式无效&#x27; |
| 400 | str(e) |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/posts' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}' \
  --header 'Content-Type: application/json' \
  --data '{"content": "<content>", "attachments": "<attachments>", "title": "<title>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `id` | `pid` |

实现定位：`backend/cm_server.py:5105`。接口参数和返回条件均来自该路由分支。


## DELETE /cm/posts/comments/{id}

动态 · /posts/comments/{id}

**权限**：CurrentMusic Bearer 登录态；房间/绑定等条件另见校验。

请求与响应细节见[个人主页、横幅与帖子](guide-community-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 403 | &#x27;只能删除自己的评论&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request DELETE 'https://music.20110208.xyz/cm/posts/comments/{id}' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | `True` |

实现定位：`backend/cm_server.py:5185`。接口参数和返回条件均来自该路由分支。


## DELETE /cm/posts/{id}

删除帖子（作者或管理员）

**权限**：Bearer。

请求与响应细节见[个人主页、横幅与帖子](guide-community-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 403 | &#x27;只能删除自己的帖子&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request DELETE 'https://music.20110208.xyz/cm/posts/{id}' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | `True` |

实现定位：`backend/cm_server.py:5123`。接口参数和返回条件均来自该路由分支。


## GET /cm/posts/{id}

单条帖子详情，返回与列表一致的帖子结构

**权限**：可选登录。

请求与响应细节见[个人主页、横幅与帖子](guide-community-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;帖子不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/posts/{id}' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `post` | `post` |

实现定位：`backend/cm_server.py:5116`。接口参数和返回条件均来自该路由分支。


## GET /cm/posts/{id}/comments

升序读取帖子评论，after 与 limit 启用游标分页，评论含 author 和 replyTo

**权限**：公开。

请求与响应细节见[个人主页、横幅与帖子](guide-community-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |
| query | `after` | 未在 get 中指定 |
| query | `limit` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;评论分页参数无效&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/posts/{id}/comments?after=<after>&limit=<limit>'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `comments` | `comments[:size]` |
| `nextAfter` | `comments[size - 1]['id'] if len(comments) > size else None` |

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `comments` | `cm_db.post_comments_list(pid, viewer_id=viewer_id)` |

实现定位：`backend/cm_server.py:5153`。接口参数和返回条件均来自该路由分支。


## POST /cm/posts/{id}/comments

发评论 {content≤500字, replyTo?: 被回复评论id（须属同一帖子）}；DELETE /posts/comments/{id} 删除（本人或管理员）

**权限**：Bearer。

请求与响应细节见[个人主页、横幅与帖子](guide-community-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | str(e) |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/posts/{id}/comments' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `id` | `cid` |

实现定位：`backend/cm_server.py:5175`。接口参数和返回条件均来自该路由分支。


## POST /cm/posts/{id}/like

点赞动态

**权限**：Bearer。

请求与响应细节见[个人主页、横幅与帖子](guide-community-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;帖子不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/posts/{id}/like' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `likeCount` | `n` |

实现定位：`backend/cm_server.py:5130`。接口参数和返回条件均来自该路由分支。
