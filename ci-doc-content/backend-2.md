# 个人资料

## GET /cm/profile

当前账户资料与统计（bannerUrl 为 API 基址相对路径，空串表示未设置，视频横幅另含 bannerType）

**权限**：Bearer。

请求与响应细节见[个人主页、横幅与帖子](guide-community-api.md)。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/profile' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>out</code> |

实现定位：`backend/cm_server.py:4247`。接口参数和返回条件均来自该路由分支。


## PUT /cm/profile

个人资料 · /profile

**权限**：CurrentMusic Bearer 登录态；房间/绑定等条件另见校验。

请求与响应细节见[个人主页、横幅与帖子](guide-community-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| JSON body | `publicSquare` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request PUT 'https://music.20110208.xyz/cm/profile' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{"publicSquare": "<publicSquare>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>public_user(cm_db.get_user(u[&#x27;id&#x27;]))</code> |

实现定位：`backend/cm_server.py:4254`。接口参数和返回条件均来自该路由分支。


## PUT /cm/profile/avatar

个人资料 · /profile/avatar

**权限**：CurrentMusic Bearer 登录态；房间/绑定等条件另见校验。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| JSON body | `data` | &#x27;&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;仅支持 PNG/JPG/WebP&#x27; |
| 400 | &#x27;图片需 ≤1MB&#x27; |
| 400 | &#x27;头像数据无效&#x27; |
| 400 | str(e) |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request PUT 'https://music.20110208.xyz/cm/profile/avatar' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{"data": "<data>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `avatar` | <code>fname</code> |

实现定位：`backend/cm_server.py:4407`。接口参数和返回条件均来自该路由分支。


## DELETE /cm/profile/banner

移除自己的公开主页横幅，返回空 bannerUrl

**权限**：Bearer。

请求与响应细节见[个人主页、横幅与帖子](guide-community-api.md)。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request DELETE 'https://music.20110208.xyz/cm/profile/banner' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `bannerUrl` | <code>&#x27;&#x27;</code> |

实现定位：`backend/cm_server.py:4291`。接口参数和返回条件均来自该路由分支。


## PUT /cm/profile/banner

上传或替换 3∶2 主页横幅。普通图片使用 Base64 JSON，视频限无音轨且最长 5 秒。站长、超管、管理员或 Lv.3 及以上用户可用原图和 crop 参数无损裁切，也可上传最长 10 秒的视频并保留首条音轨。MP4/MOV 最大 16 MiB，视频返回 bannerUrl 和 bannerType

**权限**：Bearer。

请求与响应细节见[个人主页、横幅与帖子](guide-community-api.md)。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| JSON body | `data` | 未在 get 中指定 |
| query | `crop` | 未在 get 中指定 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;横幅数据无效&#x27; |
| 403 | f&#x27;无损横幅仅限{cm_profile_banner.PRIVILEGED_USERS}&#x27; |
| 415 | &#x27;横幅上传仅支持 JPEG、PNG、WebP、MP4 或 MOV&#x27; |
| exc.status | str(exc) |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request PUT 'https://music.20110208.xyz/cm/profile/banner?crop=<crop>' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{"data": "<data>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>_profile_banner_fields(u[&#x27;id&#x27;], version, content_type)</code> |

实现定位：`backend/cm_server.py:4261`。接口参数和返回条件均来自该路由分支。


## GET /cm/profile/comment-blocks

读取当前账号的帖子评论黑名单。

**权限**：Bearer。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/profile/comment-blocks' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `users` | <code>cm_db.comment_blocks_list(u[&#x27;id&#x27;])</code> |

实现定位：`backend/cm_server.py:5079`。接口参数和返回条件均来自该路由分支。


## DELETE /cm/profile/comment-blocks/{id}

幂等移出评论黑名单。

**权限**：Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | str(error) |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request DELETE 'https://music.20110208.xyz/cm/profile/comment-blocks/{id}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | <code>True</code> |

实现定位：`backend/cm_server.py:5084`。接口参数和返回条件均来自该路由分支。


## PUT /cm/profile/comment-blocks/{id}

幂等拉黑评论作者，不通知对方。

**权限**：Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | str(error) |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request PUT 'https://music.20110208.xyz/cm/profile/comment-blocks/{id}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | <code>True</code> |

实现定位：`backend/cm_server.py:5084`。接口参数和返回条件均来自该路由分支。


## PUT /cm/profile/email

绑定/换绑邮箱 {email, code}（验证码证明所有权；bind: 命名空间隔离）

**权限**：Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| JSON body | `code` | &#x27;&#x27;（空值时回退） |
| JSON body | `email` | &#x27;&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;请填写邮箱与验证码&#x27; |
| 409 | &#x27;该邮箱已被其他账号使用&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request PUT 'https://music.20110208.xyz/cm/profile/email' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{"code": "<code>", "email": "<email>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>public_user(cm_db.get_user(u[&#x27;id&#x27;]))</code> |

实现定位：`backend/cm_server.py:4393`。接口参数和返回条件均来自该路由分支。


## POST /cm/profile/email/code

发送**绑定/换绑邮箱**验证码（新邮箱不得属于其他账号；60s 冷却 + IP 限流）

**权限**：Bearer。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| JSON body | `email` | &#x27;&#x27;（空值时回退） |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;该邮箱已是当前账号的邮箱&#x27; |
| 400 | &#x27;邮箱格式不正确&#x27; |
| 409 | &#x27;该邮箱已被其他账号使用&#x27; |
| 429 | &#x27;当前网络请求验证码过于频繁，请稍后再试&#x27; |
| 429 | f&quot;发送太频繁，请 {60 - (now - row[&#x27;sent_at&#x27;])} 秒后再试&quot; |
| 500 | &#x27;邮件服务未配置，请联系管理员&#x27; |
| 502 | &#x27;邮件发送失败，请稍后重试&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/profile/email/code' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{"email": "<email>"}'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | <code>True</code> |
| `ttl` | <code>300</code> |

实现定位：`backend/cm_server.py:4362`。接口参数和返回条件均来自该路由分支。


## PUT /cm/profile/password

修改密码：{oldPassword,newPassword} 或 {emailCode,newPassword}；邮箱验证码方式保留下线其他设备

**权限**：Bearer。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;原密码错误&#x27; |
| 400 | &#x27;当前账号未绑定邮箱，无法使用邮箱验证码修改密码&#x27; |
| 400 | &#x27;新密码长度需 6~64 位&#x27; |
| 400 | &#x27;请填写原密码或邮箱验证码&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request PUT 'https://music.20110208.xyz/cm/profile/password' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | <code>True</code> |

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | <code>True</code> |
| `revoked` | <code>removed</code> |

实现定位：`backend/cm_server.py:4333`。接口参数和返回条件均来自该路由分支。


## POST /cm/profile/password/code

向当前账号绑定邮箱发送**修改密码**验证码（未绑定邮箱返回 400；与找回密码共用 reset: 命名空间）

**权限**：Bearer。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 400 | &#x27;当前账号未绑定邮箱，请先在设置中绑定邮箱&#x27; |
| 429 | f&quot;发送太频繁，请 {60 - (now - row[&#x27;sent_at&#x27;])} 秒后再试&quot; |
| 500 | &#x27;邮件服务未配置，请联系管理员&#x27; |
| 502 | &#x27;邮件发送失败，请稍后重试&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request POST 'https://music.20110208.xyz/cm/profile/password/code' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `ok` | <code>True</code> |
| `ttl` | <code>300</code> |
| `email` | <code>cm_passport.mask_email(email)</code> |

实现定位：`backend/cm_server.py:4308`。接口参数和返回条件均来自该路由分支。


## GET /cm/profile/{id}

个人资料 · /profile/{id}

**权限**：路由未直接调用登录检查；委托处理器可能另行校验，见说明。

### 请求参数

| 位置 | 字段 | 默认/读取方式 |
| --- | --- | --- |
| path | `id` | 路径占位符；按业务替换 |

> 表格列出实际代码读取的字段；get 的默认值不等于业务可省略。必填、长度和取值约束见下方校验及关联专题。

### 参数校验与业务错误

| HTTP | 服务端校验说明 |
| --- | --- |
| 404 | &#x27;用户不存在&#x27; |

说明中的变量表达式表示运行时值；另有统一的认证、频控和上游错误。

### 请求模板

将 `{id}` 等占位符和字段值替换为实际数据，令牌只使用你自己的 CurrentMusic 会话。

```bash
curl --request GET 'https://music.20110208.xyz/cm/profile/{id}' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

### 返回结构

以下是实现中直接返回的字段与取值表达式，**不是一次真实请求的响应示例**。条件分支可能返回不同结构。

HTTP 200

| 字段 | 取值/生成逻辑 |
| --- | --- |
| `响应体` | <code>out</code> |

实现定位：`backend/cm_server.py:4455`。接口参数和返回条件均来自该路由分支。
