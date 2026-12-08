# 服务用量

## GET /cm/usage

API 调用与歌曲流量的年、月、周、日聚合

**权限**：公开。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/usage'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>cm_usage.snapshot()</code> |

实现定位：`backend/cm_server.py:2628`。接口参数和返回条件均来自该路由分支。


## POST /cm/usage/audio

幂等上报直连歌曲的累计估算字节

**权限**：Bearer。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | str(exc) |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/usage/audio' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | <code>True</code> |

实现定位：`backend/cm_server.py:2630`。接口参数和返回条件均来自该路由分支。
