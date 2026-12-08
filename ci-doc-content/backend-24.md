# 通行证与应用授权

## GET /cm/passport/.well-known/openid-configuration

通行证与应用授权 · /passport/.well-known/openid-configuration

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/passport/.well-known/openid-configuration' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `platform` | <code>&#x27;CurrentStation 通行证&#x27;</code> |
| `protocol` | <code>&#x27;OAuth 2.0 (authorization_code + PKCE)&#x27;</code> |
| `version` | <code>&#x27;1.0&#x27;</code> |
| `issuer` | <code>f&#x27;{base}/cm&#x27;</code> |
| `endpoints` | <code>{&#x27;authorize&#x27;: f&#x27;{pbase}/authorize&#x27;, &#x27;token&#x27;: f&#x27;{pbase}/token&#x27;, &#x27;userinfo&#x27;: f&#x27;{pbase}/userinfo&#x27;, &#x27;introspect&#x27;: </code> |
| `scopes` | <code>[{&#x27;scope&#x27;: k, &#x27;label&#x27;: v[&#x27;label&#x27;], &#x27;desc&#x27;: v[&#x27;desc&#x27;], &#x27;required&#x27;: v[&#x27;required&#x27;]} for k, v in cm_passport.SCOPE</code> |
| `scope_default` | <code>cm_passport.DEFAULT_SCOPE</code> |
| `grant_types` | <code>list(cm_passport.GRANT_TYPES)</code> |
| `code_challenge_methods` | <code>[&#x27;S256&#x27;]</code> |
| `token_ttl` | <code>{&#x27;code&#x27;: cm_passport.CODE_TTL, &#x27;access&#x27;: cm_passport.ACCESS_TTL, &#x27;refresh&#x27;: cm_passport.REFRESH_TTL}</code> |
| `first_party_apps` | <code>[{&#x27;client_id&#x27;: a[&#x27;key&#x27;], &#x27;name&#x27;: a[&#x27;name&#x27;]} for a in apps if a[&#x27;first_party&#x27;]]</code> |
| `accounts_endpoint` | <code>f&#x27;{base}/cm/auth/login&#x27;</code> |

实现定位：`backend/cm_server.py:3438`。接口参数和返回条件均来自该路由分支。


## GET /cm/passport/.well-known/userinfo

通行证与应用授权 · /passport/.well-known/userinfo

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 403 | &#x27;账号不可用&#x27; |
| 403 | &#x27;这是应用令牌（client_credentials），没有用户信息&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/passport/.well-known/userinfo' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>out</code> |

实现定位：`backend/cm_server.py:4120`。接口参数和返回条件均来自该路由分支。


## POST /cm/passport/.well-known/userinfo

通行证与应用授权 · /passport/.well-known/userinfo

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 403 | &#x27;账号不可用&#x27; |
| 403 | &#x27;这是应用令牌（client_credentials），没有用户信息&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/passport/.well-known/userinfo' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>out</code> |

实现定位：`backend/cm_server.py:4120`。接口参数和返回条件均来自该路由分支。


## GET /cm/passport/apps

创建或列出应用

**权限**：Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `all` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/passport/apps?all=<all>' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `apps` | <code>out</code> |
| `quota` | <code>{&#x27;max&#x27;: MAX_APPS_PER_USER, &#x27;used&#x27;: len([a for a in cm_db.passport_app_list() if a[&#x27;owner_uid&#x27;] == u[&#x27;id&#x27;]]), &#x27;admin&#x27;: is_admin}</code> |

实现定位：`backend/cm_server.py:3823`。接口参数和返回条件均来自该路由分支。


## POST /cm/passport/apps

创建或列出应用

**权限**：Bearer。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;应用名称过长（最多 60 字）&#x27; |
| 400 | &#x27;请填写应用名称&#x27; |
| 400 | &#x27;请至少填写一个回调地址（redirect_uri）&#x27; |
| 403 | &#x27;音乐权限由服务管理员登记&#x27; |
| 429 | f&#x27;每个账号最多登记 {MAX_APPS_PER_USER} 个应用，如需更多请联系管理员&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/passport/apps' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 201

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `clientId` | <code>key</code> |
| `clientSecret` | <code>secret</code> |
| `name` | <code>name</code> |
| `redirects` | <code>redirects</code> |
| `scopes` | <code>scopes</code> |
| `public` | <code>is_public</code> |
| `note` | <code>&#x27;clientSecret 只在创建时返回一次，请立即保存到服务端环境变量&#x27; if secret else &#x27;公开客户端：不需要密钥，必须使用 PKCE&#x27;</code> |

实现定位：`backend/cm_server.py:3786`。接口参数和返回条件均来自该路由分支。


## DELETE /cm/passport/apps/{client_id}

编辑、停用应用

**权限**：Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `client_id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request DELETE 'https://music.20110208.xyz/cm/passport/apps/{client_id}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | <code>True</code> |

实现定位：`backend/cm_server.py:3892`。接口参数和返回条件均来自该路由分支。


## PATCH /cm/passport/apps/{client_id}

通行证与应用授权 · /passport/apps/{client_id}

**权限**：CurrentMusic Bearer 登录态；房间/绑定等条件另见校验。

> 路由分支含 PATCH 别名，但当前 HTTP Handler 没有实现 do_PATCH；公网请使用同路径的 PUT，PATCH 不作为可用入口承诺。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `client_id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;至少保留一个回调地址&#x27; |
| 403 | &#x27;音乐权限由服务管理员管理&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request PATCH 'https://music.20110208.xyz/cm/passport/apps/{client_id}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | <code>True</code> |
| `app` | <code>_app_json(cm_db.passport_app_get(app[&#x27;key&#x27;]))</code> |

实现定位：`backend/cm_server.py:3845`。接口参数和返回条件均来自该路由分支。


## PUT /cm/passport/apps/{client_id}

编辑、停用应用

**权限**：Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `client_id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;至少保留一个回调地址&#x27; |
| 403 | &#x27;音乐权限由服务管理员管理&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request PUT 'https://music.20110208.xyz/cm/passport/apps/{client_id}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | <code>True</code> |
| `app` | <code>_app_json(cm_db.passport_app_get(app[&#x27;key&#x27;]))</code> |

实现定位：`backend/cm_server.py:3845`。接口参数和返回条件均来自该路由分支。


## POST /cm/passport/apps/{client_id}/secret

轮换应用密钥

**权限**：Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `client_id` | 路径占位符；按业务替换 |
| JSON body | `revokeGrants` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/passport/apps/{client_id}/secret' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{"revokeGrants": "<revokeGrants>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `clientId` | <code>app[&#x27;key&#x27;]</code> |
| `clientSecret` | <code>secret</code> |
| `revokedGrants` | <code>revoked</code> |
| `note` | <code>&#x27;clientSecret 只返回这一次；旧密钥立即失效&#x27;</code> |

实现定位：`backend/cm_server.py:3902`。接口参数和返回条件均来自该路由分支。


## GET /cm/passport/authorize

授权同意页与批准

**权限**：用户会话。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/passport/authorize'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `app` | <code>{&#x27;clientId&#x27;: app[&#x27;key&#x27;], &#x27;name&#x27;: app[&#x27;name&#x27;], &#x27;homepage&#x27;: app[&#x27;homepage&#x27;], &#x27;logo&#x27;: app[&#x27;logo&#x27;], &#x2</code> |
| `redirectUri` | <code>redirect_uri</code> |
| `scope` | <code>scope</code> |
| `scopes` | <code>[{&#x27;scope&#x27;: k, &#x27;label&#x27;: v[&#x27;label&#x27;], &#x27;desc&#x27;: v[&#x27;desc&#x27;], &#x27;required&#x27;: v[&#x27;required&#x27;], &#x27;requested&#x27;: True, </code> |
| `user` | <code>{&#x27;sub&#x27;: sub, &#x27;nickname&#x27;: u.get(&#x27;nickname&#x27;) or &#x27;&#x27;, &#x27;avatar&#x27;: u.get(&#x27;avatar&#x27;) or &#x27;&#x27;, &#x27;title&#x27;: u.get(&#</code> |
| `state` | <code>state</code> |
| `ttl` | <code>{&#x27;code&#x27;: cm_passport.CODE_TTL, &#x27;access&#x27;: cm_passport.ACCESS_TTL, &#x27;refresh&#x27;: cm_passport.REFRESH_TTL}</code> |

实现定位：`backend/cm_server.py:3938`。接口参数和返回条件均来自该路由分支。


## POST /cm/passport/authorize

授权同意页与批准

**权限**：用户会话。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/passport/authorize'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `redirect` | <code>f&#x27;{redirect_uri}{sep}code={quote(code)}{response_params}&#x27;</code> |
| `expiresIn` | <code>cm_passport.CODE_TTL</code> |

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `redirect` | <code>f&#x27;{redirect_uri}{sep}error=access_denied{response_params}&#x27;</code> |

实现定位：`backend/cm_server.py:3962`。接口参数和返回条件均来自该路由分支。


## GET /cm/passport/docs

兼容入口，302 跳转至 /api-docs/reference/guide-passport-api/

**权限**：公开。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/passport/docs'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:3782`。接口参数和返回条件均来自该路由分支。


## GET /cm/passport/events

通行证与应用授权 · /passport/events

**权限**：CurrentMusic Bearer 登录态；房间/绑定等条件另见校验。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `app_key` | &#x27;&#x27;（空值时回退） |
| query | `limit` | 100（空值时回退） |
| query | `uid` | 0（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/passport/events?limit=<limit>&app_key=<app_key>&uid=<uid>' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `events` | <code>rows</code> |

实现定位：`backend/cm_server.py:4240`。接口参数和返回条件均来自该路由分支。


## GET /cm/passport/grants

已授权应用列表

**权限**：Bearer。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/passport/grants' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `grants` | <code>out</code> |

实现定位：`backend/cm_server.py:4214`。接口参数和返回条件均来自该路由分支。


## DELETE /cm/passport/grants/{grant_id}

通行证与应用授权 · /passport/grants/{grant_id}

**权限**：CurrentMusic Bearer 登录态；房间/绑定等条件另见校验。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `grant_id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;授权不存在或已撤销&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request DELETE 'https://music.20110208.xyz/cm/passport/grants/{grant_id}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | <code>True</code> |
| `revoked` | <code>n</code> |

实现定位：`backend/cm_server.py:4230`。接口参数和返回条件均来自该路由分支。


## POST /cm/passport/introspect

校验令牌

**权限**：客户端。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 401 | &#x27;Basic 认证头解析失败&#x27; |
| 401 | &#x27;客户端认证失败&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/passport/introspect'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `active` | <code>True</code> |
| `scope` | <code>g[&#x27;scope&#x27;]</code> |
| `client_id` | <code>g[&#x27;app_key&#x27;]</code> |
| `token_type` | <code>kind</code> |
| `exp` | <code>exp</code> |
| `iat` | <code>g[&#x27;created_at&#x27;]</code> |
| `sub` | <code>cm_db.passport_uid(g[&#x27;uid&#x27;]) if g[&#x27;uid&#x27;] else &#x27;&#x27;</code> |
| `username` | <code>&#x27;&#x27;</code> |

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `active` | <code>False</code> |

实现定位：`backend/cm_server.py:4144`。接口参数和返回条件均来自该路由分支。


## GET /cm/passport/meta

通行证元信息与发现文档

**权限**：公开。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/passport/meta'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `platform` | <code>&#x27;CurrentStation 通行证&#x27;</code> |
| `protocol` | <code>&#x27;OAuth 2.0 (authorization_code + PKCE)&#x27;</code> |
| `version` | <code>&#x27;1.0&#x27;</code> |
| `issuer` | <code>f&#x27;{base}/cm&#x27;</code> |
| `endpoints` | <code>{&#x27;authorize&#x27;: f&#x27;{pbase}/authorize&#x27;, &#x27;token&#x27;: f&#x27;{pbase}/token&#x27;, &#x27;userinfo&#x27;: f&#x27;{pbase}/userinfo&#x27;, &#x27;introspect&#x27;: </code> |
| `scopes` | <code>[{&#x27;scope&#x27;: k, &#x27;label&#x27;: v[&#x27;label&#x27;], &#x27;desc&#x27;: v[&#x27;desc&#x27;], &#x27;required&#x27;: v[&#x27;required&#x27;]} for k, v in cm_passport.SCOPE</code> |
| `scope_default` | <code>cm_passport.DEFAULT_SCOPE</code> |
| `grant_types` | <code>list(cm_passport.GRANT_TYPES)</code> |
| `code_challenge_methods` | <code>[&#x27;S256&#x27;]</code> |
| `token_ttl` | <code>{&#x27;code&#x27;: cm_passport.CODE_TTL, &#x27;access&#x27;: cm_passport.ACCESS_TTL, &#x27;refresh&#x27;: cm_passport.REFRESH_TTL}</code> |
| `first_party_apps` | <code>[{&#x27;client_id&#x27;: a[&#x27;key&#x27;], &#x27;name&#x27;: a[&#x27;name&#x27;]} for a in apps if a[&#x27;first_party&#x27;]]</code> |
| `accounts_endpoint` | <code>f&#x27;{base}/cm/auth/login&#x27;</code> |

实现定位：`backend/cm_server.py:3438`。接口参数和返回条件均来自该路由分支。


## POST /cm/passport/revoke

撤销令牌

**权限**：客户端/Bearer。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;缺少 token&#x27; |
| 403 | &#x27;无权撤销该令牌&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/passport/revoke' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | <code>True</code> |

实现定位：`backend/cm_server.py:4179`。接口参数和返回条件均来自该路由分支。


## POST /cm/passport/token

授权码、刷新、客户端凭据换令牌

**权限**：客户端。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 401 | &#x27;Basic 认证头解析失败&#x27; |
| 401 | &#x27;client_id 无效或应用已停用&#x27; |
| 401 | &#x27;client_secret 不正确&#x27; |
| 429 | &#x27;令牌请求过于频繁，请稍后再试&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/passport/token'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `access_token` | <code>access</code> |
| `token_type` | <code>&#x27;Bearer&#x27;</code> |
| `expires_in` | <code>cm_passport.ACCESS_TTL</code> |
| `scope` | <code>scope</code> |
| `sub` | <code>cm_db.passport_uid(uid)</code> |

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `access_token` | <code>access</code> |
| `token_type` | <code>&#x27;Bearer&#x27;</code> |
| `expires_in` | <code>cm_passport.ACCESS_TTL</code> |
| `refresh_token` | <code>refresh</code> |
| `refresh_expires_in` | <code>cm_passport.REFRESH_TTL</code> |
| `scope` | <code>g[&#x27;scope&#x27;]</code> |
| `sub` | <code>cm_db.passport_uid(g[&#x27;uid&#x27;])</code> |

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `access_token` | <code>access</code> |
| `token_type` | <code>&#x27;Bearer&#x27;</code> |
| `expires_in` | <code>cm_passport.ACCESS_TTL</code> |
| `scope` | <code>scope</code> |

HTTP e.status

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>str(e)</code> |

实现定位：`backend/cm_server.py:3986`。接口参数和返回条件均来自该路由分支。


## GET /cm/passport/userinfo

读取被授权账户信息

**权限**：Bearer。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 403 | &#x27;账号不可用&#x27; |
| 403 | &#x27;这是应用令牌（client_credentials），没有用户信息&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/passport/userinfo' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>out</code> |

实现定位：`backend/cm_server.py:4120`。接口参数和返回条件均来自该路由分支。


## POST /cm/passport/userinfo

通行证与应用授权 · /passport/userinfo

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 403 | &#x27;账号不可用&#x27; |
| 403 | &#x27;这是应用令牌（client_credentials），没有用户信息&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/passport/userinfo' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>out</code> |

实现定位：`backend/cm_server.py:4120`。接口参数和返回条件均来自该路由分支。
