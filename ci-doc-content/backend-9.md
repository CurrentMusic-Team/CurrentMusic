# 客户端与资源

## GET /cm/audio-sources

自研音源 v1 导入目录，返回音源名称和适用平台。详见 /api-docs/reference/guide-audio-sources-api/

**权限**：Bearer。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/audio-sources' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>AUDIO_SOURCE_CATALOG</code> |

实现定位：`backend/cm_server.py:2730`。接口参数和返回条件均来自该路由分支。


## GET /cm/audio-sources/currentmusic-engine/resolve

已导入的流声引擎音源取链，接受 id、level、refresh、supportsDolby、supportsVivid；网易云曲库。详见 /api-docs/reference/guide-audio-sources-api/

**权限**：Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `id` | 未在 get 中指定 |
| query | `level` | 未在 get 中指定 |
| query | `refresh` | 未在 get 中指定 |
| query | `supportsDolby` | 未在 get 中指定 |
| query | `supportsVivid` | &#x27;1&#x27; |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/audio-sources/currentmusic-engine/resolve?id=<id>&level=<level>&refresh=<refresh>&supportsDolby=<supportsDolby>&supportsVivid=<supportsVivid>' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:2734`。接口参数和返回条件均来自该路由分支。


## GET /cm/badges/powered-by.svg

流声引擎署名徽章，返回 SVG；lang 可选 zh-CN（默认）或 en。嵌入示例 /api-docs/reference/guide-engine-badge-api/

**权限**：公开。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `lang` | &#x27;zh-CN&#x27; |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;lang 须为 zh-CN 或 en&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/badges/powered-by.svg?lang=<lang>'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:2744`。接口参数和返回条件均来自该路由分支。


## GET /cm/cast/{id}

客户端与资源 · /cast/{id}

**权限**：CurrentMusic Bearer 登录态；房间/绑定等条件另见校验。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |
| query | `exp` | 未在 get 中指定 |
| query | `level` | &#x27;auto&#x27;（空值时回退） |
| query | `sig` | 未在 get 中指定 |
| query | `uid` | 直接读取；须提供 |
| query | `warm` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 401 | &#x27;投屏地址无效或已过期，请重新在 App 内发起投屏&#x27; |
| 403 | &#x27;签发投屏地址的账号已失去播放权限&#x27; |
| 502 | &#x27;音频缓存不可用&#x27; |
| 502 | f&#x27;音源获取失败: {e}&#x27; |
| 503 | &#x27;投屏并发数已达上限，请稍后再试&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/cast/{id}?warm=<warm>&level=<level>&uid=<uid>&exp=<exp>&sig=<sig>' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | <code>True</code> |
| `level` | <code>lv_</code> |
| `ext` | <code>ext_</code> |
| `url` | <code>f&quot;{base}/cm/cast/{ncm_id}?level={quote(str(level))}&amp;exp={exp}&amp;sig={sig}&amp;uid={viewer[&#x27;id&#x27;]}&quot;</code> |
| `expiresAt` | <code>exp</code> |

实现定位：`backend/cm_server.py:6613`。接口参数和返回条件均来自该路由分支。


## GET /cm/cast/{id}.lrc

客户端与资源 · /cast/{id}.lrc

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/cast/{id}.lrc' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:6576`。接口参数和返回条件均来自该路由分支。


## GET /cm/download/latest

客户端与资源 · /download/latest

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;安装包不存在&#x27; |
| 404 | &#x27;暂无发布记录&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/download/latest' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:5714`。接口参数和返回条件均来自该路由分支。


## GET /cm/download/{filename}

客户端与资源 · /download/{filename}

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `filename` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;安装包不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/download/{filename}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:5731`。接口参数和返回条件均来自该路由分支。


## GET /cm/lx/kugou/url

酷狗概念版录音取址。id 为录音哈希，可附加专辑音频 ID，quality 为 standard、exhigh、lossless 或 auto。返回短期 HTTPS 播放票据。详见 /api-docs/reference/guide-lx-music-source/

**权限**：音源或登录会话 Bearer。

请求与响应细节见[落雪音乐自定义音源](guide-lx-music-source.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `id` | &#x27;&#x27; |
| query | `quality` | &#x27;auto&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 403 | &#x27;当前账号没有酷狗播放权限&#x27; |
| 404 | &#x27;当前流声引擎未启用酷狗播放&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/lx/kugou/url?quality=<quality>&id=<id>' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>result</code> |

HTTP exc.status

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `code` | <code>exc.code</code> |
| `error` | <code>str(exc)</code> |

实现定位：`backend/cm_server.py:2820`。接口参数和返回条件均来自该路由分支。


## GET /cm/lx/shared

列出公用（内部测试）音源令牌状态（不含明文）

**权限**：管理员 Bearer。

请求与响应细节见[落雪音乐自定义音源](guide-lx-music-source.md)。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/lx/shared' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `items` | <code>cm_db.lx_shared_token_list()</code> |

实现定位：`backend/cm_server.py:2882`。接口参数和返回条件均来自该路由分支。


## POST /cm/lx/shared

签发公用令牌 `{label, expiresAt|days}`（0/省略=不过期），一次性返回 `{token, sourceUrl}`

**权限**：管理员 Bearer。

请求与响应细节见[落雪音乐自定义音源](guide-lx-music-source.md)。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;expiresAt/days 必须是数字&#x27; |
| 400 | &#x27;到期时间必须晚于当前时间&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/lx/shared' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `token` | <code>token</code> |
| `sourceUrl` | <code>f&#x27;{cm_lx.api_base_for(handler)}/lx/source.js?token={token}&#x27;</code> |
| `expiresAt` | <code>expires_at</code> |

实现定位：`backend/cm_server.py:2886`。接口参数和返回条件均来自该路由分支。


## POST /cm/lx/shared/{id}/delete

删除指定公用令牌记录（撤销后的清理）

**权限**：管理员 Bearer。

请求与响应细节见[落雪音乐自定义音源](guide-lx-music-source.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;令牌不存在或已撤销&#x27; |
| 404 | &#x27;未知操作&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/lx/shared/{id}/delete' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | <code>True</code> |

实现定位：`backend/cm_server.py:2908`。接口参数和返回条件均来自该路由分支。


## POST /cm/lx/shared/{id}/revoke

撤销指定公用令牌，使用它的直链立即失效

**权限**：管理员 Bearer。

请求与响应细节见[落雪音乐自定义音源](guide-lx-music-source.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;令牌不存在或已撤销&#x27; |
| 404 | &#x27;未知操作&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/lx/shared/{id}/revoke' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | <code>True</code> |

实现定位：`backend/cm_server.py:2908`。接口参数和返回条件均来自该路由分支。


## GET /cm/lx/source.js

落雪音乐（LX Music）自定义音源脚本。接受个人音源令牌、公用音源令牌或登录会话。网易云（wy）和已启用的酷狗概念版（kg）支持 musicUrl。兼容宿主可使用网易云搜索与歌词扩展。脚本含令牌，禁止缓存。失效令牌返回提示脚本。详见 /api-docs/reference/guide-lx-music-source/

**权限**：token 查询参数。

请求与响应细节见[落雪音乐自定义音源](guide-lx-music-source.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `token` | &#x27;&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 401 | &#x27;缺少 token：请在 CurrentMusic 设置页「落雪音乐音源」获取直链&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/lx/source.js?token=<token>'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:2794`。接口参数和返回条件均来自该路由分支。


## HEAD /cm/lx/source.js

客户端与资源 · /lx/source.js

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

请求与响应细节见[落雪音乐自定义音源](guide-lx-music-source.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `token` | &#x27;&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 401 | &#x27;缺少 token：请在 CurrentMusic 设置页「落雪音乐音源」获取直链&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --head 'https://music.20110208.xyz/cm/lx/source.js?token=<token>' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:2794`。接口参数和返回条件均来自该路由分支。


## DELETE /cm/lx/token

撤销专用令牌（`{confirm:1}`）：全部落雪客户端的直链立即失效

**权限**：Bearer。

请求与响应细节见[落雪音乐自定义音源](guide-lx-music-source.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| JSON body | `confirm` | &#x27;&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;撤销会使全部落雪客户端的直链失效，需要二次确认（confirm=1）&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request DELETE 'https://music.20110208.xyz/cm/lx/token' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{"confirm": "<confirm>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `enabled` | <code>False</code> |

实现定位：`backend/cm_server.py:2871`。接口参数和返回条件均来自该路由分支。


## GET /cm/lx/token

查看本人落雪音源专用令牌状态 `{enabled, createdAt, lastSeen}`（不返回明文；明文只在生成/轮换时返回一次）

**权限**：Bearer。

请求与响应细节见[落雪音乐自定义音源](guide-lx-music-source.md)。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/lx/token' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `enabled` | <code>bool(t)</code> |
| `createdAt` | <code>t[&#x27;created_at&#x27;] if t else 0</code> |
| `lastSeen` | <code>t[&#x27;last_seen&#x27;] if t else 0</code> |

实现定位：`backend/cm_server.py:2835`。接口参数和返回条件均来自该路由分支。


## POST /cm/lx/token

生成本人专用令牌，一次性返回 `{token, sourceUrl}` 直链；已有令牌时幂等返回现状（`created:false`），找回直链须轮换

**权限**：Bearer。

请求与响应细节见[落雪音乐自定义音源](guide-lx-music-source.md)。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/lx/token' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `enabled` | <code>True</code> |
| `created` | <code>True</code> |
| `token` | <code>token</code> |
| `sourceUrl` | <code>f&#x27;{cm_lx.api_base_for(handler)}/lx/source.js?token={token}&#x27;</code> |

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `enabled` | <code>True</code> |
| `created` | <code>False</code> |
| `createdAt` | <code>t[&#x27;created_at&#x27;]</code> |
| `lastSeen` | <code>t[&#x27;last_seen&#x27;]</code> |

实现定位：`backend/cm_server.py:2844`。接口参数和返回条件均来自该路由分支。


## POST /cm/lx/token/rotate

轮换专用令牌（`{confirm:1}` 二次确认）：旧直链立即失效，一次性返回新 `{token, sourceUrl}`

**权限**：Bearer。

请求与响应细节见[落雪音乐自定义音源](guide-lx-music-source.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| JSON body | `confirm` | &#x27;&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;轮换会使旧直链立即失效，需要二次确认（confirm=1）&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/lx/token/rotate' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{"confirm": "<confirm>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `enabled` | <code>True</code> |
| `rotated` | <code>True</code> |
| `token` | <code>token</code> |
| `sourceUrl` | <code>f&#x27;{cm_lx.api_base_for(handler)}/lx/source.js?token={token}&#x27;</code> |

实现定位：`backend/cm_server.py:2860`。接口参数和返回条件均来自该路由分支。


## GET /cm/x/download/latest

客户端与资源 · /x/download/latest

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;镜像尚未同步，请稍后再试&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/x/download/latest' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:5757`。接口参数和返回条件均来自该路由分支。


## GET /cm/x/download/{filename}

客户端与资源 · /x/download/{filename}

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `filename` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;安装包不存在（可能已被更新的版本替换）&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/x/download/{filename}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:5822`。接口参数和返回条件均来自该路由分支。


## GET /cm/x/releases

CurrentMusicX CI 更新元数据，传 channel=ci；结果共享缓存 60 秒

**权限**：公开。

响应格式、缓存和回退规则见[CurrentMusicX CI 更新元数据](guide-x-releases-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `channel` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/x/releases?channel=<channel>'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>releases</code> |

HTTP 400

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>&#x27;channel 必须为 ci&#x27;</code> |

HTTP 503

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>&#x27;CurrentMusicX CI 更新元数据暂不可用&#x27;</code> |

实现定位：`backend/cm_server.py:5741`。接口参数和返回条件均来自该路由分支。


## GET /cm/x/version/latest

客户端与资源 · /x/version/latest

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;镜像尚未同步，请稍后再试&#x27; |
| 500 | &#x27;镜像元数据损坏，等待下次同步&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/x/version/latest' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>out</code> |

实现定位：`backend/cm_server.py:5792`。接口参数和返回条件均来自该路由分支。
