# 曲库与聚合歌单

## GET /cm/library/v2/aliases/{id}

曲库与聚合歌单 · /library/v2/aliases/{id}

**权限**：CurrentMusic Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;歌单接口不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/library/v2/aliases/{id}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

HTTP 403

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;account_access_restricted&#x27;</code> |
| `error` | <code>&#x27;当前账号无法访问曲库&#x27;</code> |

HTTP exc.status

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>exc.code</code> |
| `error` | <code>str(exc)</code> |

HTTP 502

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;upstream_error&#x27;</code> |
| `error` | <code>&#x27;音乐平台暂不可用&#x27;</code> |

HTTP exc.code

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>exc.msg</code> |

实现定位：`backend/cm_server.py:2488`。接口参数和返回条件均来自该路由分支。


## GET /cm/library/v2/favorites

曲库与聚合歌单 · /library/v2/favorites

**权限**：CurrentMusic Bearer。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;歌单接口不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/library/v2/favorites' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

HTTP 403

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;account_access_restricted&#x27;</code> |
| `error` | <code>&#x27;当前账号无法访问曲库&#x27;</code> |

HTTP exc.status

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>exc.code</code> |
| `error` | <code>str(exc)</code> |

HTTP 502

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;upstream_error&#x27;</code> |
| `error` | <code>&#x27;音乐平台暂不可用&#x27;</code> |

HTTP exc.code

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>exc.msg</code> |

实现定位：`backend/cm_server.py:2488`。接口参数和返回条件均来自该路由分支。


## PUT /cm/library/v2/favorites

曲库与聚合歌单 · /library/v2/favorites

**权限**：CurrentMusic Bearer。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;歌单接口不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request PUT 'https://music.20110208.xyz/cm/library/v2/favorites' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

HTTP 403

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;account_access_restricted&#x27;</code> |
| `error` | <code>&#x27;当前账号无法访问曲库&#x27;</code> |

HTTP exc.status

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>exc.code</code> |
| `error` | <code>str(exc)</code> |

HTTP 502

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;upstream_error&#x27;</code> |
| `error` | <code>&#x27;音乐平台暂不可用&#x27;</code> |

HTTP exc.code

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>exc.msg</code> |

实现定位：`backend/cm_server.py:2488`。接口参数和返回条件均来自该路由分支。


## POST /cm/library/v2/favorites/status

曲库与聚合歌单 · /library/v2/favorites/status

**权限**：CurrentMusic Bearer。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;歌单接口不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/library/v2/favorites/status' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

HTTP 403

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;account_access_restricted&#x27;</code> |
| `error` | <code>&#x27;当前账号无法访问曲库&#x27;</code> |

HTTP exc.status

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>exc.code</code> |
| `error` | <code>str(exc)</code> |

HTTP 502

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;upstream_error&#x27;</code> |
| `error` | <code>&#x27;音乐平台暂不可用&#x27;</code> |

HTTP exc.code

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>exc.msg</code> |

实现定位：`backend/cm_server.py:2488`。接口参数和返回条件均来自该路由分支。


## GET /cm/library/v2/playlists

曲库与聚合歌单 · /library/v2/playlists

**权限**：CurrentMusic Bearer。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;歌单接口不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/library/v2/playlists' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

HTTP 403

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;account_access_restricted&#x27;</code> |
| `error` | <code>&#x27;当前账号无法访问曲库&#x27;</code> |

HTTP exc.status

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>exc.code</code> |
| `error` | <code>str(exc)</code> |

HTTP 502

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;upstream_error&#x27;</code> |
| `error` | <code>&#x27;音乐平台暂不可用&#x27;</code> |

HTTP exc.code

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>exc.msg</code> |

实现定位：`backend/cm_server.py:2488`。接口参数和返回条件均来自该路由分支。


## POST /cm/library/v2/playlists

曲库与聚合歌单 · /library/v2/playlists

**权限**：CurrentMusic Bearer。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;歌单接口不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/library/v2/playlists' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

HTTP 403

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;account_access_restricted&#x27;</code> |
| `error` | <code>&#x27;当前账号无法访问曲库&#x27;</code> |

HTTP exc.status

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>exc.code</code> |
| `error` | <code>str(exc)</code> |

HTTP 502

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;upstream_error&#x27;</code> |
| `error` | <code>&#x27;音乐平台暂不可用&#x27;</code> |

HTTP exc.code

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>exc.msg</code> |

实现定位：`backend/cm_server.py:2488`。接口参数和返回条件均来自该路由分支。


## POST /cm/library/v2/playlists/import

从绑定账号或公开链接导入独立的流声歌单副本。QQ 账号来源需 X-QQ-Session。

**权限**：CurrentMusic Bearer。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;歌单接口不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/library/v2/playlists/import' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

HTTP 403

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;account_access_restricted&#x27;</code> |
| `error` | <code>&#x27;当前账号无法访问曲库&#x27;</code> |

HTTP exc.status

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>exc.code</code> |
| `error` | <code>str(exc)</code> |

HTTP 502

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;upstream_error&#x27;</code> |
| `error` | <code>&#x27;音乐平台暂不可用&#x27;</code> |

HTTP exc.code

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>exc.msg</code> |

实现定位：`backend/cm_server.py:2488`。接口参数和返回条件均来自该路由分支。


## GET /cm/library/v2/playlists/import/sources

列出当前账号绑定的网易云、酷狗概念版或 QQ 音乐的歌单，供导入流声歌单。

**权限**：CurrentMusic Bearer。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;歌单接口不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/library/v2/playlists/import/sources' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

HTTP 403

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;account_access_restricted&#x27;</code> |
| `error` | <code>&#x27;当前账号无法访问曲库&#x27;</code> |

HTTP exc.status

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>exc.code</code> |
| `error` | <code>str(exc)</code> |

HTTP 502

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;upstream_error&#x27;</code> |
| `error` | <code>&#x27;音乐平台暂不可用&#x27;</code> |

HTTP exc.code

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>exc.msg</code> |

实现定位：`backend/cm_server.py:2488`。接口参数和返回条件均来自该路由分支。


## DELETE /cm/library/v2/playlists/{id}

曲库与聚合歌单 · /library/v2/playlists/{id}

**权限**：CurrentMusic Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;歌单接口不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request DELETE 'https://music.20110208.xyz/cm/library/v2/playlists/{id}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

HTTP 403

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;account_access_restricted&#x27;</code> |
| `error` | <code>&#x27;当前账号无法访问曲库&#x27;</code> |

HTTP exc.status

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>exc.code</code> |
| `error` | <code>str(exc)</code> |

HTTP 502

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;upstream_error&#x27;</code> |
| `error` | <code>&#x27;音乐平台暂不可用&#x27;</code> |

HTTP exc.code

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>exc.msg</code> |

实现定位：`backend/cm_server.py:2488`。接口参数和返回条件均来自该路由分支。


## GET /cm/library/v2/playlists/{id}

曲库与聚合歌单 · /library/v2/playlists/{id}

**权限**：CurrentMusic Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;歌单接口不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/library/v2/playlists/{id}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

HTTP 403

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;account_access_restricted&#x27;</code> |
| `error` | <code>&#x27;当前账号无法访问曲库&#x27;</code> |

HTTP exc.status

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>exc.code</code> |
| `error` | <code>str(exc)</code> |

HTTP 502

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;upstream_error&#x27;</code> |
| `error` | <code>&#x27;音乐平台暂不可用&#x27;</code> |

HTTP exc.code

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>exc.msg</code> |

实现定位：`backend/cm_server.py:2488`。接口参数和返回条件均来自该路由分支。


## PUT /cm/library/v2/playlists/{id}

曲库与聚合歌单 · /library/v2/playlists/{id}

**权限**：CurrentMusic Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;歌单接口不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request PUT 'https://music.20110208.xyz/cm/library/v2/playlists/{id}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

HTTP 403

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;account_access_restricted&#x27;</code> |
| `error` | <code>&#x27;当前账号无法访问曲库&#x27;</code> |

HTTP exc.status

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>exc.code</code> |
| `error` | <code>str(exc)</code> |

HTTP 502

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;upstream_error&#x27;</code> |
| `error` | <code>&#x27;音乐平台暂不可用&#x27;</code> |

HTTP exc.code

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>exc.msg</code> |

实现定位：`backend/cm_server.py:2488`。接口参数和返回条件均来自该路由分支。


## PUT /cm/library/v2/playlists/{id}/order

曲库与聚合歌单 · /library/v2/playlists/{id}/order

**权限**：CurrentMusic Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;歌单接口不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request PUT 'https://music.20110208.xyz/cm/library/v2/playlists/{id}/order' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

HTTP 403

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;account_access_restricted&#x27;</code> |
| `error` | <code>&#x27;当前账号无法访问曲库&#x27;</code> |

HTTP exc.status

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>exc.code</code> |
| `error` | <code>str(exc)</code> |

HTTP 502

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;upstream_error&#x27;</code> |
| `error` | <code>&#x27;音乐平台暂不可用&#x27;</code> |

HTTP exc.code

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>exc.msg</code> |

实现定位：`backend/cm_server.py:2488`。接口参数和返回条件均来自该路由分支。


## DELETE /cm/library/v2/playlists/{id}/tracks

曲库与聚合歌单 · /library/v2/playlists/{id}/tracks

**权限**：CurrentMusic Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;歌单接口不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request DELETE 'https://music.20110208.xyz/cm/library/v2/playlists/{id}/tracks' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

HTTP 403

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;account_access_restricted&#x27;</code> |
| `error` | <code>&#x27;当前账号无法访问曲库&#x27;</code> |

HTTP exc.status

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>exc.code</code> |
| `error` | <code>str(exc)</code> |

HTTP 502

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;upstream_error&#x27;</code> |
| `error` | <code>&#x27;音乐平台暂不可用&#x27;</code> |

HTTP exc.code

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>exc.msg</code> |

实现定位：`backend/cm_server.py:2488`。接口参数和返回条件均来自该路由分支。


## POST /cm/library/v2/playlists/{id}/tracks

曲库与聚合歌单 · /library/v2/playlists/{id}/tracks

**权限**：CurrentMusic Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;歌单接口不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/library/v2/playlists/{id}/tracks' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

HTTP 403

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;account_access_restricted&#x27;</code> |
| `error` | <code>&#x27;当前账号无法访问曲库&#x27;</code> |

HTTP exc.status

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>exc.code</code> |
| `error` | <code>str(exc)</code> |

HTTP 502

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;upstream_error&#x27;</code> |
| `error` | <code>&#x27;音乐平台暂不可用&#x27;</code> |

HTTP exc.code

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>exc.msg</code> |

实现定位：`backend/cm_server.py:2488`。接口参数和返回条件均来自该路由分支。


## GET /cm/library/v2/preferences

曲库与聚合歌单 · /library/v2/preferences

**权限**：CurrentMusic Bearer。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;歌单接口不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/library/v2/preferences' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

HTTP 403

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;account_access_restricted&#x27;</code> |
| `error` | <code>&#x27;当前账号无法访问曲库&#x27;</code> |

HTTP exc.status

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>exc.code</code> |
| `error` | <code>str(exc)</code> |

HTTP 502

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;upstream_error&#x27;</code> |
| `error` | <code>&#x27;音乐平台暂不可用&#x27;</code> |

HTTP exc.code

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>exc.msg</code> |

实现定位：`backend/cm_server.py:2488`。接口参数和返回条件均来自该路由分支。


## PUT /cm/library/v2/preferences

曲库与聚合歌单 · /library/v2/preferences

**权限**：CurrentMusic Bearer。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;歌单接口不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request PUT 'https://music.20110208.xyz/cm/library/v2/preferences' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

HTTP 403

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;account_access_restricted&#x27;</code> |
| `error` | <code>&#x27;当前账号无法访问曲库&#x27;</code> |

HTTP exc.status

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>exc.code</code> |
| `error` | <code>str(exc)</code> |

HTTP 502

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;upstream_error&#x27;</code> |
| `error` | <code>&#x27;音乐平台暂不可用&#x27;</code> |

HTTP exc.code

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>exc.msg</code> |

实现定位：`backend/cm_server.py:2488`。接口参数和返回条件均来自该路由分支。


## GET /cm/library/v2/shared/{id}

曲库与聚合歌单 · /library/v2/shared/{id}

**权限**：公开分享。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;歌单接口不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/library/v2/shared/{id}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

HTTP 403

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;account_access_restricted&#x27;</code> |
| `error` | <code>&#x27;当前账号无法访问曲库&#x27;</code> |

HTTP exc.status

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>exc.code</code> |
| `error` | <code>str(exc)</code> |

HTTP 502

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>&#x27;upstream_error&#x27;</code> |
| `error` | <code>&#x27;音乐平台暂不可用&#x27;</code> |

HTTP exc.code

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>exc.msg</code> |

实现定位：`backend/cm_server.py:2488`。接口参数和返回条件均来自该路由分支。
