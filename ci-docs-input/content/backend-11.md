# 平台与其他接口

## GET /cm/artists/followed

平台接口 · /artists/followed

**权限**：CurrentMusic Bearer 登录态；房间/绑定等条件另见校验。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `refresh` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;请先绑定网易云账号&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/artists/followed?refresh=<refresh>' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | `out` |

实现定位：`backend/cm_server.py:5406`。接口参数和返回条件均来自该路由分支。


## POST /cm/artists/{id}/follow

关注/取关网易云歌手 {on}；写操作透传可信 RealIP

**权限**：Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |
| JSON body | `on` | True |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;on 必须是布尔值&#x27; |
| 400 | &#x27;关注操作需要 JSON 对象&#x27; |
| 400 | &#x27;请先绑定网易云账号&#x27; |
| 400 | str(exc) |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/artists/{id}/follow' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}' \
  --header 'Content-Type: application/json' \
  --data '{"on": "<on>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | `True` |
| `following` | `on` |

实现定位：`backend/cm_server.py:5419`。接口参数和返回条件均来自该路由分支。


## GET /cm/avatar/{filename}

平台接口 · /avatar/{filename}

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `filename` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;头像不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/avatar/{filename}' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:4498`。接口参数和返回条件均来自该路由分支。


## GET /cm/bootstrap

控制台/客户端首屏聚合数据

**权限**：可选登录。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/bootstrap' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | `out` |

实现定位：`backend/cm_server.py:3075`。接口参数和返回条件均来自该路由分支。


## GET /cm/console

平台接口 · /console

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;CurrentStation 控制台页面缺失&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/console' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:3523`。接口参数和返回条件均来自该路由分支。


## GET /cm/daily

每日推荐

**权限**：可选登录。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/daily' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | `_payload_daily(u)` |

实现定位：`backend/cm_server.py:6882`。接口参数和返回条件均来自该路由分支。


## GET /cm/decor/{id}

平台接口 · /decor/{id}

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |
| query | `size` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;挂件图片不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/decor/{id}?size=<size>' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:4578`。接口参数和返回条件均来自该路由分支。


## GET /cm/decor/{id}.apng

平台接口 · /decor/{id}.apng

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |
| query | `size` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;挂件图片不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/decor/{id}.apng?size=<size>' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:4578`。接口参数和返回条件均来自该路由分支。


## GET /cm/decor/{id}.gif

平台接口 · /decor/{id}.gif

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |
| query | `size` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;挂件图片不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/decor/{id}.gif?size=<size>' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:4578`。接口参数和返回条件均来自该路由分支。


## GET /cm/decor/{id}.png

平台接口 · /decor/{id}.png

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |
| query | `size` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;挂件图片不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/decor/{id}.png?size=<size>' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:4578`。接口参数和返回条件均来自该路由分支。


## GET /cm/developer

平台接口 · /developer

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;开发者平台页面缺失&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/developer' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:3827`。接口参数和返回条件均来自该路由分支。


## POST /cm/donation

提交捐赠记录 {amount 元, txnId, note?, recipientId?, paymentMethod?}；新版成对提交收款对象和支付方式；自报金额，单号全站唯一

**权限**：Bearer。

收款对象、支付方式和客户端兼容规则见[官方捐赠与第三方接入](guide-donations-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| JSON body | `amount` | 未在 get 中指定 |
| JSON body | `note` | &#x27;&#x27;（空值时回退） |
| JSON body | `paymentMethod` | 未在 get 中指定 |
| JSON body | `recipientId` | 未在 get 中指定 |
| JSON body | `txnId` | &#x27;&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;捐赠金额需在 0.01 至 100000 元之间&#x27; |
| 400 | &#x27;请提供捐赠信息&#x27; |
| 400 | f&#x27;交易单号需为 6~{cm_db.DONATION_TXN_MAX} 位数字/字母&#x27; |
| 409 | &#x27;该交易单号已提交过&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/donation' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}' \
  --header 'Content-Type: application/json' \
  --data '{"amount": "<amount>", "recipientId": "<recipientId>", "paymentMethod": "<paymentMethod>", "txnId": "<txnId>", "note": "<note>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | `True` |
| `mine` | `cm_db.user_donations(u['id'])` |

实现定位：`backend/cm_server.py:5221`。接口参数和返回条件均来自该路由分支。


## GET /cm/donation/info

捐赠引导信息：账号快照、收款对象和支付方式 recipients、兼容二维码 qrPath、本人捐赠历史与累计 mine

**权限**：Bearer。

收款对象、支付方式和客户端兼容规则见[官方捐赠与第三方接入](guide-donations-api.md)。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/donation/info' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `qrPath` | `'/donation/qr'` |
| `recipients` | `donation_recipients()` |
| `profile` | `{'username': u['username'], 'nickname': u['nickname'], 'email': u.get('email') or '', 'phone': u.get` |
| `noteMax` | `cm_db.DONATION_NOTE_MAX` |
| `txnMax` | `cm_db.DONATION_TXN_MAX` |
| `mine` | `mine` |

实现定位：`backend/cm_server.py:5203`。接口参数和返回条件均来自该路由分支。


## GET /cm/donation/qr

旧版客户端使用的 bileizhen 微信赞赏码（JPEG，可缓存 24 小时）

**权限**：公开。

收款对象、支付方式和客户端兼容规则见[官方捐赠与第三方接入](guide-donations-api.md)。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/donation/qr'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:5196`。接口参数和返回条件均来自该路由分支。


## GET /cm/donation/qr/{recipientId}/{paymentMethod}

按收款对象与支付方式读取二维码（PNG 或 JPEG，可缓存 24 小时；未知组合返回 404）

**权限**：公开。

收款对象、支付方式和客户端兼容规则见[官方捐赠与第三方接入](guide-donations-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `recipientId` | 路径占位符；按业务替换 |
| path | `paymentMethod` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/donation/qr/{recipientId}/{paymentMethod}'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:5200`。接口参数和返回条件均来自该路由分支。


## GET /cm/health

服务健康检查

**权限**：公开。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/health'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | `True` |
| `now` | `int(time.time())` |

实现定位：`backend/cm_server.py:2640`。接口参数和返回条件均来自该路由分支。


## GET /cm/img

平台接口 · /img

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `url` | &#x27;&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | str(e) |
| 502 | &#x27;目标不是图片&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/img?url=<url>' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:6783`。接口参数和返回条件均来自该路由分支。


## POST /cm/meta

平台接口 · /meta

**权限**：CurrentMusic Bearer 登录态；房间/绑定等条件另见校验。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| JSON body | `songs` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;songs 列表需 ≤100 条&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/meta' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}' \
  --header 'Content-Type: application/json' \
  --data '{"songs": "<songs>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | `True` |

实现定位：`backend/cm_server.py:4618`。接口参数和返回条件均来自该路由分支。


## POST /cm/qqmusic/login/qr/key

平台接口 · /qqmusic/login/qr/key

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 429 | &#x27;登录尝试过于频繁，请稍后再试&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/qqmusic/login/qr/key' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:2628`。接口参数和返回条件均来自该路由分支。


## GET /cm/song/chorus

播放器高潮（副歌）区间。按网易云歌曲 id 返回 segments，startMs/endMs 均为毫秒。没有区间时返回空数组。详见 /api-docs/reference/guide-song-insights-api/

**权限**：公开。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `id` | 0（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;id 必须为正整数&#x27; |
| 502 | str(e) |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/song/chorus?id=<id>'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | `out` |

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | `json.loads(cached)` |

实现定位：`backend/cm_server.py:5680`。接口参数和返回条件均来自该路由分支。


## GET /cm/song/qualities

歌曲音质文件资料（含沉浸声变体；不保证可播放）；详见 /api-docs/reference/guide-song-insights-api/

**权限**：公开。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `id` | 0（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;id 必须为正整数&#x27; |
| 502 | str(e) |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/song/qualities?id=<id>'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | `out` |

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | `json.loads(cached)` |

实现定位：`backend/cm_server.py:5680`。接口参数和返回条件均来自该路由分支。


## GET /cm/song/versions

其他版本推荐，排除原曲；由用户选择播放；详见 /api-docs/reference/guide-song-insights-api/

**权限**：公开。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `id` | 0（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;id 必须为正整数&#x27; |
| 502 | str(e) |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/song/versions?id=<id>'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | `out` |

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | `json.loads(cached)` |

实现定位：`backend/cm_server.py:5680`。接口参数和返回条件均来自该路由分支。


## GET /cm/song/wiki

平台接口 · /song/wiki

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `id` | 0（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;缺少 id&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/song/wiki?id=<id>' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | `out` |

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | `json.loads(cached)` |

实现定位：`backend/cm_server.py:5706`。接口参数和返回条件均来自该路由分支。


## GET /cm/spatial/av3a/assets/{id}

平台接口 · /spatial/av3a/assets/{id}

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/spatial/av3a/assets/{id}' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:2695`。接口参数和返回条件均来自该路由分支。


## HEAD /cm/spatial/av3a/assets/{id}

平台接口 · /spatial/av3a/assets/{id}

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --head 'https://music.20110208.xyz/cm/spatial/av3a/assets/{id}' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:2695`。接口参数和返回条件均来自该路由分支。


## GET /cm/spatial/av3a/capabilities

Web 端 AV3A 空间音频解码模型资产可用性及校验清单。

**权限**：公开。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/spatial/av3a/capabilities'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | `cm_spatial.capabilities()` |

实现定位：`backend/cm_server.py:2691`。接口参数和返回条件均来自该路由分支。


## GET /cm/station

平台接口 · /station

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;CurrentStation 控制台页面缺失&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/station' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:3523`。接口参数和返回条件均来自该路由分支。


## GET /cm/station/api-catalog

平台接口 · /station/api-catalog

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/station/api-catalog' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `version` | `'1.0'` |
| `generatedAt` | `int(time.time())` |
| `sources` | `{'netease': f'{base}/docs', 'qqmusic': f'{base}/api-docs/reference/guide-qq-music-api/', 'backend': f'{base}/cm'}` |
| `groups` | `[{'id': 'backend', 'title': 'CurrentMusic 自有后端', 'items': own_out}, {'id': 'netease', 'title': &#x27` |

实现定位：`backend/cm_server.py:3532`。接口参数和返回条件均来自该路由分支。


## GET /cm/version/latest

平台接口 · /version/latest

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;暂无发布记录&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/version/latest' \
  --header 'Authorization: Bearer {{CM_AUTH_EXAMPLE}}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | `out` |

实现定位：`backend/cm_server.py:5751`。接口参数和返回条件均来自该路由分支。
