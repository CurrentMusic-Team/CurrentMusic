# 哔哩哔哩

## GET /cm/bilibili/capabilities

哔哩哔哩曲库与播放能力。

**权限**：公开。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/bilibili/capabilities'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `catalog` | <code>bool(cm_bilibili.base())</code> |
| `playback` | <code>cm_bilibili.playback_enabled()</code> |
| `bangumiPlayback` | <code>cm_bilibili.playback_enabled()</code> |

实现定位：`backend/cm_server.py:2668`。接口参数和返回条件均来自该路由分支。


## GET /cm/bilibili/lyrics

哔哩哔哩 · /bilibili/lyrics

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| query | `artist` | 未在 get 中指定 |
| query | `id` | 未在 get 中指定 |
| query | `title` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/bilibili/lyrics?id=<id>&title=<title>&artist=<artist>' \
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

实现定位：`backend/cm_server.py:2660`。接口参数和返回条件均来自该路由分支。


## GET /cm/bilibili/media/{id}

哔哩哔哩 · /bilibili/media/{id}

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/bilibili/media/{id}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:2678`。接口参数和返回条件均来自该路由分支。


## POST /cm/bilibili/v1/{id}

哔哩哔哩 · /bilibili/v1/{id}

**权限**：CurrentMusic Bearer 登录态；房间/绑定等条件另见校验。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/bilibili/v1/{id}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>cm_bilibili.operation(name, body, uid, base_url(handler))</code> |

实现定位：`backend/cm_server.py:2672`。接口参数和返回条件均来自该路由分支。
