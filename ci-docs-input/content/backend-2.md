# 一起听房间

## GET /cm/rooms

房间广场或本人拥有的活跃与归档房间

**权限**：Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `limit` | 20（空值时回退） |
| query | `offset` | 0（空值时回退） |
| query | `query` | &#x27;&#x27;（空值时回退） |
| query | `scope` | &#x27;public&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;scope 只能为 public 或 mine&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/rooms?scope=<scope>&limit=<limit>&offset=<offset>&query=<query>' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | `data` |

实现定位：`backend/cm_server.py:6220`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms

创建房间并加入为房主

**权限**：Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;缺少房间名&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `room` | `dict(_room_out(room), timeline=cm_rooms.timeline(room))` |

实现定位：`backend/cm_server.py:6211`。接口参数和返回条件均来自该路由分支。


## GET /cm/rooms/search

以六位房间号查找活跃房间

**权限**：Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `code` | &#x27;&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;房间号必须为 6 位数字&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/rooms/search?code=`' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
ˋˋˋ

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

\| 字段 \| 取值/生成逻辑 \|
\| --- \| --- \|
\| ˋroomˋ \| <code>_room_out(room)` |
| `role` | `member['role'] if member else None` |

实现定位：`backend/cm_server.py:6231`。接口参数和返回条件均来自该路由分支。


## DELETE /cm/rooms/{id}

永久删除房间及相关记录

**权限**：房主 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request DELETE 'https://music.20110208.xyz/cm/rooms/{id}' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | `True` |

实现定位：`backend/cm_server.py:6260`。接口参数和返回条件均来自该路由分支。


## GET /cm/rooms/{id}

房间详情，成员可见实时状态与队列

**权限**：Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/rooms/{id}' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `room` | `dict(_room_out(room), timeline=tl)` |
| `role` | `member['role'] if in_room else None` |
| `members` | `[_member_out(mm, decors.get(mm['user_id'], '')) for mm in members]` |
| `timeline` | `tl` |
| `queue` | `[_queue_out(item, uid) for item in queue]` |
| `latestSeq` | `seq` |
| `serverTime` | `cm_rooms.now_ms()` |

实现定位：`backend/cm_server.py:6241`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms/{id}/admins

设置或取消管理员

**权限**：房主 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |
| JSON body | `ban` | 未在 get 中指定 |
| JSON body | `on` | True |
| JSON body | `reason` | &#x27;&#x27;（空值时回退） |
| JSON body | `userId` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms/{id}/admins' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}' \
  --header 'Content-Type: application/json' \
  --data '{"userId": "<userId>", "on": "<on>", "ban": "<ban>", "reason": "<reason>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | `True` |

实现定位：`backend/cm_server.py:6311`。接口参数和返回条件均来自该路由分支。


## GET /cm/rooms/{id}/bans

查看封禁名单

**权限**：房主 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/rooms/{id}/bans' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `bans` | `bans` |

实现定位：`backend/cm_server.py:6323`。接口参数和返回条件均来自该路由分支。


## DELETE /cm/rooms/{id}/bans/{id2}

解除封禁

**权限**：房主 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |
| path | `id2` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request DELETE 'https://music.20110208.xyz/cm/rooms/{id}/bans/{id2}' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | `True` |

实现定位：`backend/cm_server.py:6331`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms/{id}/close

手动归档房间

**权限**：房主 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms/{id}/close' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | `True` |
| `room` | `_room_out(room)` |

实现定位：`backend/cm_server.py:6298`。接口参数和返回条件均来自该路由分支。


## GET /cm/rooms/{id}/events

SSE 或长轮询房间事件

**权限**：成员 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |
| query | `since` | 0（空值时回退） |
| query | `sse` | 未在 get 中指定 |
| query | `wait` | 0（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/rooms/{id}/events?sse=<sse>&since=<since>&wait=<wait>' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:6423`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms/{id}/heartbeat

刷新在线状态

**权限**：成员 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms/{id}/heartbeat' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | `True` |
| `latestSeq` | `seq` |

实现定位：`backend/cm_server.py:6441`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms/{id}/join

加入或重连房间

**权限**：Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |
| JSON body | `password` | &#x27;&#x27; |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;房间密码最多 128 个字符&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms/{id}/join' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}' \
  --header 'Content-Type: application/json' \
  --data '{"password": "<password>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `role` | `role` |
| `room` | `dict(_room_out(room), timeline=tl)` |
| `timeline` | `tl` |
| `latestSeq` | `seq` |
| `serverTime` | `cm_rooms.now_ms()` |

实现定位：`backend/cm_server.py:6268`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms/{id}/kick

移出成员或封禁

**权限**：房主或房间管理员 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |
| JSON body | `ban` | 未在 get 中指定 |
| JSON body | `on` | True |
| JSON body | `reason` | &#x27;&#x27;（空值时回退） |
| JSON body | `userId` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms/{id}/kick' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}' \
  --header 'Content-Type: application/json' \
  --data '{"userId": "<userId>", "on": "<on>", "ban": "<ban>", "reason": "<reason>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | `True` |

实现定位：`backend/cm_server.py:6311`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms/{id}/leave

退出房间成员身份

**权限**：Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms/{id}/leave' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | `True` |

实现定位：`backend/cm_server.py:6289`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms/{id}/next

播放下一首

**权限**：房主或房间管理员 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms/{id}/next' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | `_room_playback(handler, m.group(1), u['id'], action, body)` |

实现定位：`backend/cm_server.py:6353`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms/{id}/pause

暂停播放

**权限**：房主或房间管理员 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms/{id}/pause' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | `_room_playback(handler, m.group(1), u['id'], action, body)` |

实现定位：`backend/cm_server.py:6353`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms/{id}/play

播放或继续播放

**权限**：房主或房间管理员 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms/{id}/play' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | `_room_playback(handler, m.group(1), u['id'], action, body)` |

实现定位：`backend/cm_server.py:6353`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms/{id}/prev

播放上一首

**权限**：房主或房间管理员 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms/{id}/prev' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | `_room_playback(handler, m.group(1), u['id'], action, body)` |

实现定位：`backend/cm_server.py:6353`。接口参数和返回条件均来自该路由分支。


## GET /cm/rooms/{id}/queue

读取可见队列

**权限**：成员 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/rooms/{id}/queue' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `queue` | `[_queue_out(i, u['id']) for i in items]` |

实现定位：`backend/cm_server.py:6368`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms/{id}/queue

点歌或提交审批

**权限**：成员 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |
| JSON body | `meta` | body |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms/{id}/queue' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}' \
  --header 'Content-Type: application/json' \
  --data '{"meta": "<meta>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `item` | `_queue_out(item, u['id'])` |
| `auto` | `auto` |

实现定位：`backend/cm_server.py:6375`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms/{id}/queue/reorder

移动待播条目

**权限**：房主或房间管理员 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |
| JSON body | `index` | 未在 get 中指定 |
| JSON body | `qid` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms/{id}/queue/reorder' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}' \
  --header 'Content-Type: application/json' \
  --data '{"qid": "<qid>", "index": "<index>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | `True` |

实现定位：`backend/cm_server.py:6395`。接口参数和返回条件均来自该路由分支。


## DELETE /cm/rooms/{id}/queue/{id2}

移除队列条目

**权限**：提交者或控播角色 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |
| path | `id2` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request DELETE 'https://music.20110208.xyz/cm/rooms/{id}/queue/{id2}' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | `True` |

实现定位：`backend/cm_server.py:6414`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms/{id}/queue/{id2}/approve

采纳待审条目

**权限**：房主或房间管理员 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |
| path | `id2` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms/{id}/queue/{id2}/approve' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | `True` |

实现定位：`backend/cm_server.py:6405`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms/{id}/queue/{id2}/reject

驳回待审条目

**权限**：房主或房间管理员 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |
| path | `id2` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms/{id}/queue/{id2}/reject' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | `True` |

实现定位：`backend/cm_server.py:6405`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms/{id}/reopen

恢复房间并重新加入

**权限**：房主 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms/{id}/reopen' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | `True` |
| `room` | `_room_out(room)` |

实现定位：`backend/cm_server.py:6298`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms/{id}/seek

调整播放位置

**权限**：房主或房间管理员 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms/{id}/seek' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | `_room_playback(handler, m.group(1), u['id'], action, body)` |

实现定位：`backend/cm_server.py:6353`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms/{id}/settings

局部更新房间设置

**权限**：房主 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms/{id}/settings' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | `True` |
| `room` | `_room_out(room)` |

实现定位：`backend/cm_server.py:6340`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms/{id}/stream/member

获取本人可用的酷狗房间音源票据

**权限**：成员 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms/{id}/stream/member' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | `_room_member_stream(handler, m[1], u['id'], body)` |

实现定位：`backend/cm_server.py:6358`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms/{id}/stream/renew

续签当前音源

**权限**：成员 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms/{id}/stream/renew' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | `_room_renew(handler, m.group(1), u['id'])` |

实现定位：`backend/cm_server.py:6363`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms/{id}/sync

读取服务器时钟与时间轴

**权限**：成员 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms/{id}/sync' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `serverNow` | `tl['serverNow']` |
| `timeline` | `tl` |

实现定位：`backend/cm_server.py:6433`。接口参数和返回条件均来自该路由分支。


## POST /cm/rooms/{id}/transfer

转让房主

**权限**：房主 Bearer。

请求与响应细节见[一起听房间 API 与同步协议](guide-rooms-design.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |
| JSON body | `ban` | 未在 get 中指定 |
| JSON body | `on` | True |
| JSON body | `reason` | &#x27;&#x27;（空值时回退） |
| JSON body | `userId` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/rooms/{id}/transfer' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}' \
  --header 'Content-Type: application/json' \
  --data '{"userId": "<userId>", "on": "<on>", "ban": "<ban>", "reason": "<reason>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | `True` |

实现定位：`backend/cm_server.py:6311`。接口参数和返回条件均来自该路由分支。
