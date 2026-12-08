# CurrentTV 影视

## GET /cm/currenttv/capabilities

CurrentTV 影视平台目录与播放能力开关。

**权限**：公开。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/currenttv/capabilities'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>cm_currenttv.capabilities()</code> |

实现定位：`backend/cm_server.py:2641`。接口参数和返回条件均来自该路由分支。


## GET /cm/currenttv/media/{ticket}/{index}

CurrentTV HLS 清单、分片和密钥转发；支持 HEAD 与单段 Range。

**权限**：短期媒体票据。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `ticket` | 路径占位符；按业务替换 |
| path | `index` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/currenttv/media/{ticket}/{index}'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:2651`。接口参数和返回条件均来自该路由分支。


## HEAD /cm/currenttv/media/{ticket}/{index}

CurrentTV 影视 · /currenttv/media/{ticket}/{index}

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `ticket` | 路径占位符；按业务替换 |
| path | `index` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --head 'https://music.20110208.xyz/cm/currenttv/media/{ticket}/{index}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:2651`。接口参数和返回条件均来自该路由分支。


## POST /cm/currenttv/v1/{operation}

CurrentTV 片源、影视搜索、视频详情、分集与播放解析；播放需要 Bearer。

**权限**：按能力。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `operation` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/currenttv/v1/{operation}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>cm_currenttv.operation(name, body, uid, base_url(handler))</code> |

实现定位：`backend/cm_server.py:2645`。接口参数和返回条件均来自该路由分支。
