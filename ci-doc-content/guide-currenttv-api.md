# CurrentTV 影视 API

CurrentTV 将本机独立部署的 LibreTV 接入流声引擎，平台标识为 `currenttv`。资源类型为 `video`，与音乐曲库的歌曲和 MV 分开处理。当前支持片源目录、影视搜索、视频详情、分集和播放。直播、订阅导入、个人收藏及观看历史不在本适配器的能力范围内。

## 入口与授权

| 用途 | 接口 | 请求体 |
| --- | --- | --- |
| 查看本实例能力 | `GET /cm/currenttv/capabilities` | 无 |
| 站内客户端调用 | `POST /cm/currenttv/v1/{operation}` | 直接传入操作参数 |
| 外接客户端调用 | `POST /cm/music-service/v1/{operation}` | `{"provider":"currenttv","input":{...}}` |
| 获取媒体 | `GET` / `HEAD /cm/currenttv/media/{ticket}/{index}` | 仅使用播放接口返回的媒体地址 |

片源、搜索和详情允许匿名读取。站内播放解析需要 CurrentMusic 会话 Bearer；外接调用需要用户通行证 Bearer 及 `music.play` 范围。解析和媒体读取均遵守现有账号播放权限限制。外接客户端沿用[外接服务协议](guide-music-service-api.md)的授权和错误约定。`music.play` 在此表示该协议的播放授权，不会把影视资源转换成歌曲。

`GET /cm/music-service/descriptor` 在启用此平台时包含 `platforms.currenttv`。其中 `catalog.search` 声明 `kinds: ["video"]`。平台显示名为 **CurrentTV**，由 `/cm/currenttv/capabilities` 的 `name` 提供。播放开关关闭时，服务描述和能力目录均不开放播放操作。

## 操作

| 操作 | 输入 | 返回 |
| --- | --- | --- |
| `catalog.sources` | `{}` | `items`：本站可用片源的 `id`、`name`、`kind: "source"`、`provider`；`nextOffset: null` |
| `catalog.search` | `query`；可选 `kind: "video"`、`sources`、`offset`、`limit` | `items`、`total`、`nextOffset`、`failures`、`partial` |
| `catalog.video` | `id` | `resource` 和 `episodes` |
| `playback.video` | `id`；可选 `episode` | `url`、`format`、`resourceId`、`episode`、`expiresIn` |
| `playback.resolve` | 同 `playback.video` | 与 `playback.video` 相同，供使用统一播放操作的客户端调用 |

### 片源与资源 ID

先调用 `catalog.sources`，使用返回的片源 ID 进行筛选。片源 ID 由管理员配置的采集接口地址派生，调整列表顺序不会改变同一片源的 ID。影视资源 ID 是不透明字符串，客户端原样保存、传回即可；不要自行拼接或将不同片源下的同名视频合并为同一 ID。

只接受本站配置的非成人片源。调用方不能传采集地址、代理地址或任意播放 URL，也不能关闭过滤。片源移除后，原资源 ID 返回 `source_unavailable`；目录和详情缓存最长保留 60 秒。

```bash
curl https://music.20110208.xyz/cm/currenttv/v1/catalog.sources \
  -H 'Content-Type: application/json' -d '{}'

curl https://music.20110208.xyz/cm/currenttv/v1/catalog.search \
  -H 'Content-Type: application/json' \
  -d '{"query":"三体","kind":"video","offset":0,"limit":20}'
```

搜索关键词为 1–100 字符，`offset` 为 0–1000，`limit` 为 1–50。可选 `sources` 是 `catalog.sources` 返回的片源 ID 数组，默认搜索全部本站片源。`total` 表示本轮上游聚合后获取的条目数，并非全网结果总量；分页在该结果集中进行。没有更多结果时 `nextOffset` 为 `null`。

每条影视资源包含 `id`、`provider: "currenttv"`、`kind: "video"`、`name`、`artwork`、`sourceId`、`sourceName`，以及可用的 `category`、`year`、`area`、`remarks`。详情可附 `description`、`director`、`actors`。返回字段不包含采集 API 地址或原始分集播放地址。

部分片源失败时，仍返回成功片源的结果，并设置 `partial: true`；`failures` 中包含 `sourceId` 和 `source_timeout` / `source_error`。全部选中片源均失败时返回 `502`，不将网络故障伪装成正常的空搜索结果。

### 详情与分集

```bash
curl https://music.20110208.xyz/cm/currenttv/v1/catalog.video \
  -H 'Content-Type: application/json' \
  -d '{"id":"从搜索结果复制的资源 ID"}'
```

详情返回的 `episodes` 按 LibreTV 的顺序排列。每项有字符串 `id`、从 **1** 开始的 `index`、显示名 `name` 和 `available`。例如：

```json
{"id":"1","index":1,"name":"第 1 集","available":true}
```

`episode` 使用此处的序号，默认 `1`。不可用分集仍保留原序号，防止客户端切错集。

### 播放与 HLS

下例的 `$CM_TOKEN` 是用户自己的站内会话令牌，`$RESOURCE_ID` 来自搜索结果。

```bash
curl https://music.20110208.xyz/cm/currenttv/v1/playback.video \
  -H "Authorization: Bearer $CM_TOKEN" \
  -H 'Content-Type: application/json' \
  -d "{\"id\":\"$RESOURCE_ID\",\"episode\":1}"
```

响应示意：

```json
{
  "url":"https://music.20110208.xyz/cm/currenttv/media/短期媒体票据/0",
  "format":"hls",
  "resourceId":"原资源 ID",
  "episode":1,
  "expiresIn":7200
}
```

媒体地址使用两小时有效的随机票据，不包含用户登录令牌和原始上游地址。它是限时访问凭证，请勿公开分享。服务重启或票据到期后需重新调用播放解析；已有媒体票据不与通行证授权即时撤销联动。播放解析确认分集存在，不保证第三方媒体 CDN 始终可达；媒体拉取故障仍会返回错误。

HLS 主清单、子清单、音轨、分片、密钥与初始化段地址均改写为本站媒体路径。播放器使用接口返回的 URL，不自行构造媒体索引。流媒体请求无需再次附加用户 Bearer，也不会把调用方的 Authorization 或 Cookie 转发给 LibreTV。

媒体支持 `GET`、`HEAD` 和单段 `Range`，不支持多段 Range。媒体上游由 LibreTV 校验及转发；HLS 清单最大 1 MiB，每个播放票据最多登记 4096 个媒体目标，全实例最多 128 个票据、16384 个媒体目标与 24 个并发媒体连接。目录缓存按条目和总大小双重限制，最多 32 条、16 MiB 序列化数据；媒体目标地址总量另限 8 MiB。所有 CurrentTV JSON 和媒体响应均为 `Cache-Control: no-store`。

## 错误

| HTTP / code | 含义 |
| --- | --- |
| `400 invalid_input` | 非法关键词、分页、片源、资源 ID 或分集序号；传入了任意 URL |
| `401 authorization_required` | 未登录或没有有效用户；外接授权另沿用通行证错误 |
| `403 playback_denied` | 用户播放权限受限、媒体票据对应用户已不存在，或播放已关闭 |
| `404 unsupported_operation` | 平台或对应播放操作未启用 |
| `404 source_unavailable` / `not_found` | 片源已移除或资源不存在 |
| `404 playback_unavailable` | 当前分集无有效媒体地址 |
| `410 media_expired` | 媒体票据到期、服务已重启或媒体索引无效 |
| `416 invalid_range` | 多段或格式错误的 Range |
| `502 currenttv_upstream_error` / `media_unavailable` | 搜索、详情或媒体上游失败 |
| `503 currenttv_unavailable` / `currenttv_busy` | LibreTV 配置或访问验证未就绪，或达到服务容量 |

## 接口清单

| 操作 | 用途 | 通行证权限 | 写入确认 |
| --- | --- | --- | --- |
| `catalog.search` | 搜索 | 公开 | — |
| `catalog.sources` | 影视片源 | 公开 | — |
| `catalog.video` | 视频详情 | 公开 | — |
| `playback.resolve` | 播放取址 | `music.play` | — |
| `playback.video` | 影视分集播放 | `music.play` | — |

## 服务方配置

在 CurrentMusic 服务的受保护环境文件或 systemd drop-in 中配置：

```ini
CM_CURRENTTV_BASE=http://127.0.0.1:3020
CM_CURRENTTV_PLAYBACK=1
```

仅接受 `http://127.0.0.1:端口` 形式的 LibreTV 地址。片源读取自该实例 `/api/status` 的 `defaultSources`，不把服务器配置文件、站点密码或其他用户会话公开给客户端。适配层要求此回环实例的状态接口返回 `verified: true`；使用密码验证的实例需要管理员先为内部调用配置合适的独立入口，不要将用户登录令牌作为上游凭据。

Nginx 的 `/cm/currenttv/media/` 转发至后端 `/currenttv/media/`，关闭缓存、响应缓冲和访问日志。后端以有限大小逐块转发媒体，不把整部视频读入内存。相关模板见 `deploy/nginx.conf.example`。重启 CurrentMusic 后检查 `/cm/currenttv/capabilities` 与服务描述。

当前验证实例为独立部署的 LibreTV-Next 2.16.10，采用 AGPL-3.0-or-later。适配器只通过 HTTP 调用已有服务，不将 LibreTV 源码并入 CurrentMusic。[第三方许可说明](https://github.com/CurrentMusic-Team/CurrentMusic/blob/main/THIRD_PARTY_NOTICES.md)。
