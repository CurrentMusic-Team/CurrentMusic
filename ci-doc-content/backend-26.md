# 音乐与媒体

## GET /cm/ncm/album

音乐与媒体 · /ncm/album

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
curl --request GET 'https://music.20110208.xyz/cm/ncm/album?id=<id>' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>d</code> |

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>json.loads(cached)</code> |

实现定位：`backend/cm_server.py:5379`。接口参数和返回条件均来自该路由分支。


## GET /cm/ncm/artist

音乐与媒体 · /ncm/artist

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `id` | 0（空值时回退） |
| query | `limit` | 100（空值时回退） |
| query | `offset` | 0（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;分页参数错误&#x27; |
| 400 | &#x27;缺少 id&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/ncm/artist?id=<id>&limit=<limit>&offset=<offset>' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>d</code> |

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>json.loads(cached)</code> |

实现定位：`backend/cm_server.py:5391`。接口参数和返回条件均来自该路由分支。


## GET /cm/ncm/artist/albums

音乐与媒体 · /ncm/artist/albums

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `id` | 0（空值时回退） |
| query | `limit` | 30（空值时回退） |
| query | `offset` | 0（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;分页参数错误&#x27; |
| 400 | &#x27;缺少 id&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/ncm/artist/albums?id=<id>&limit=<limit>&offset=<offset>' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>d</code> |

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>json.loads(cached)</code> |

实现定位：`backend/cm_server.py:5408`。接口参数和返回条件均来自该路由分支。


## GET /cm/ncm/comment-count

音乐与媒体 · /ncm/comment-count

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `id` | 0（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/ncm/comment-count?id=<id>' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>out</code> |

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>json.loads(cached)</code> |

实现定位：`backend/cm_server.py:5659`。接口参数和返回条件均来自该路由分支。


## GET /cm/ncm/comment/floor

音乐与媒体 · /ncm/comment/floor

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `cid` | 0（空值时回退） |
| query | `id` | 0（空值时回退） |
| query | `offset` | &#x27;0&#x27; |
| query | `type` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;参数错误&#x27; |
| 400 | &#x27;缺少 id/cid&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/ncm/comment/floor?type=<type>&offset=<offset>&id=<id>&cid=<cid>' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>out</code> |

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>json.loads(cached)</code> |

实现定位：`backend/cm_server.py:4689`。接口参数和返回条件均来自该路由分支。


## GET /cm/ncm/comments

音乐与媒体 · /ncm/comments

**权限**：CurrentMusic Bearer 登录态；房间/绑定等条件另见校验。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `id` | 0（空值时回退） |
| query | `limit` | 20（空值时回退） |
| query | `offset` | 0（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;id 参数错误&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/ncm/comments?id=<id>&offset=<offset>&limit=<limit>' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>out</code> |

实现定位：`backend/cm_server.py:6748`。接口参数和返回条件均来自该路由分支。


## GET /cm/ncm/comments/page

网易云推荐、最热与最新评论；type/id/sort/page/limit/cursor，绑定账号时返回本人点赞状态

**权限**：公开 / 可选 Bearer。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/ncm/comments/page' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:6744`。接口参数和返回条件均来自该路由分支。


## GET /cm/ncm/comments/replies

按 commentId 懒加载回复，nextCursor 向后翻页；不重复返回父评论

**权限**：公开 / 可选 Bearer。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/ncm/comments/replies' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:6746`。接口参数和返回条件均来自该路由分支。


## GET /cm/ncm/hot

音乐与媒体 · /ncm/hot

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/ncm/hot' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `list` | <code>lst</code> |

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `list` | <code>json.loads(cached)</code> |

实现定位：`backend/cm_server.py:4711`。接口参数和返回条件均来自该路由分支。


## GET /cm/ncm/lyric

归一化歌词，t/w 单位为毫秒。strategy=auto 优先匹配 QQ 真实逐字，逐行兜底；省略参数时官方 YRC 优先，可返回估算轴（wSynth）。候选须通过元数据及已有官方正文复核。详见 /api-docs/reference/guide-lyrics-api/

**权限**：公开。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `id` | 0（空值时回退） |
| query | `strategy` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/ncm/lyric?strategy=<strategy>&id=<id>'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>out</code> |

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>json.loads(cached)</code> |

实现定位：`backend/cm_server.py:5607`。接口参数和返回条件均来自该路由分支。


## GET /cm/ncm/playlist

音乐与媒体 · /ncm/playlist

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `id` | 0（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;id 参数错误&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/ncm/playlist?id=<id>' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `id` | <code>pl.get(&#x27;id&#x27;)</code> |
| `name` | <code>pl.get(&#x27;name&#x27;)</code> |
| `cover` | <code>pl.get(&#x27;coverImgUrl&#x27;) or &#x27;&#x27;</code> |
| `creator` | <code>(pl.get(&#x27;creator&#x27;) or {}).get(&#x27;nickname&#x27;) or &#x27;&#x27;</code> |
| `description` | <code>pl.get(&#x27;description&#x27;) or &#x27;&#x27;</code> |
| `trackCount` | <code>pl.get(&#x27;trackCount&#x27;) or 0</code> |
| `songs` | <code>cm_ncm.song_detail(ids[:100]) if ids else []</code> |

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>json.loads(cached)</code> |

实现定位：`backend/cm_server.py:5669`。接口参数和返回条件均来自该路由分支。


## GET /cm/ncm/search

网易云搜索代理，透传 NGINX 提供的用户 RealIP 并按用户 IP 隔离缓存；单曲首屏可含 catalogSongs（公开专辑精确匹配，不计入上游分页）。type=lyric 按歌词搜索（1006），songs 含命中行及前后文 lyric/lyricContext，分页使用 totals.song/hasMore.song；失败通过 lyricContextStatus 明示。详见 /api-docs/reference/guide-search-catalog/ 与 /api-docs/reference/guide-search-lyrics-api/

**权限**：公开。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `keywords` | &#x27;&#x27;（空值时回退） |
| query | `limit` | 30 / 1 / 50（默认 / 下限 / 上限） |
| query | `offset` | 0 / 0 / 1000（默认 / 下限 / 上限） |
| query | `type` | &#x27;&#x27;（空值时回退） |
| query | `types` | &#x27;&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;歌词搜索请单独指定 type=lyric&#x27; |
| 400 | &#x27;缺少 keywords&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/ncm/search?limit=<limit>&offset=<offset>&keywords=<keywords>&type=<type>&types=<types>'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>d</code> |

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>json.loads(cached)</code> |

实现定位：`backend/cm_server.py:5297`。接口参数和返回条件均来自该路由分支。


## GET /cm/ncm/song/detail

歌曲详情（ids=逗号分隔，最多 100；分享落地页与客户端使用）

**权限**：公开。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `ids` | &#x27;&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;ids 参数错误&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/ncm/song/detail?ids=<ids>'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `songs` | <code>cm_ncm.song_detail(id_list)</code> |

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>json.loads(cached)</code> |

实现定位：`backend/cm_server.py:5593`。接口参数和返回条件均来自该路由分支。


## GET /cm/ncm/song/url

播放地址解析（**仅限注册用户**；自动音质先尝试设备支持的杜比，随后默认尝试臻音，支持通过 supportsVivid=0 跳过臻音；level / maxBr 码率上限 / refresh 卡顿换线 / alts 候选边缘；透传用户 RealIP；官方取址失败或仅有试听时自动匹配，成功结果 level=matched 并附完整音频校验信息；落雪取链在匹配失败后还会尝试旧版官方取址（level=legacy）；无可用地址返回 502 与 code=playback_match_failed。详见 /api-docs/reference/guide-playback-sources/）

**权限**：Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `allowBilibili` | 未在 get 中指定 |
| query | `cn` | 未在 get 中指定 |
| query | `id` | 未在 get 中指定 |
| query | `level` | &#x27;auto&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/ncm/song/url?cn=<cn>&id=<id>&level=<level>&allowBilibili=<allowBilibili>' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:5425`。接口参数和返回条件均来自该路由分支。


## POST /cm/ncm/song/url/feedback

播放卡顿上报（event=stall|ok，服务端据此在换线时避开问题 CDN 边缘）

**权限**：公开。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;event 必须是 stall 或 ok&#x27; |
| 400 | &#x27;host 不是可识别的网易云边缘&#x27; |
| 400 | &#x27;上报未被接受&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/ncm/song/url/feedback'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | <code>True</code> |
| `host` | <code>host</code> |
| `event` | <code>event</code> |

HTTP 429

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>&#x27;操作过于频繁&#x27;</code> |

实现定位：`backend/cm_server.py:5450`。接口参数和返回条件均来自该路由分支。


## GET /cm/ncm/song/url/health

CDN 边缘健康度与音质档位策略（诊断用）

**权限**：公开。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/ncm/song/url/health'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `edgeHosts` | <code>{h: v for h, v in sorted(hosts.items(), key=lambda kv: (-kv[1][&#x27;stalls&#x27;], kv[0]))}</code> |
| `edgesVerified` | <code>cm_stream.edges().size()</code> |
| `inflight` | <code>_resolve_flight.inflight()</code> |
| `policy` | <code>{&#x27;tiers&#x27;: list(cm_stream.TIERS), &#x27;probeTiers&#x27;: list(cm_stream.probe_tiers()), &#x27;qualityPriority&#x27;: list(cm_stream.QUALITY_PRIORITY), &#x27;dolbyProbeTie</code> |

HTTP 429

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `error` | <code>&#x27;操作过于频繁&#x27;</code> |

实现定位：`backend/cm_server.py:5473`。接口参数和返回条件均来自该路由分支。


## GET /cm/songs/status

歌曲列表状态：liked/faved 为本地状态，counts 为本地计数，ncmCounts 为网易云红心数

**权限**：可选登录。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `ids` | &#x27;&#x27; |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;ids 参数错误&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/songs/status?ids=<ids>' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `counts` | <code>cm_db.like_counts(id_list) if id_list else {}</code> |
| `ncmCounts` | <code>_ncm_like_counts(id_list) if id_list else {}</code> |
| `liked` | <code>[]</code> |
| `faved` | <code>[]</code> |

实现定位：`backend/cm_server.py:4598`。接口参数和返回条件均来自该路由分支。
