# 外接音乐服务

## GET /cm/music-service/connect

由流声引擎侧发起外接音乐服务连接

**权限**：公开。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/music-service/connect'
```

### 返回类型

此分支使用专用处理器、文件或事件流响应，或在共享分支中组装 JSON。具体结构见对应专题；文件流不能按 JSON 解析。

实现定位：`backend/cm_server.py:2657`。接口参数和返回条件均来自该路由分支。


## GET /cm/music-service/descriptor

外接音乐服务协议 v1 描述与已启用能力

**权限**：公开。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/music-service/descriptor'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>cm_music_service.descriptor(base_url(handler))</code> |

实现定位：`backend/cm_server.py:2654`。接口参数和返回条件均来自该路由分支。


## POST /cm/music-service/v1/{operation}

调用白名单中的音乐能力。详见 /api-docs/reference/guide-music-service-api/

**权限**：按能力。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `operation` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/music-service/v1/{operation}'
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

实现定位：`backend/cm_server.py:2721`。接口参数和返回条件均来自该路由分支。
