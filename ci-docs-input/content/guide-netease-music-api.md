# 网易云音乐 API

外接客户端通过 `POST /cm/music-service/v1/{operation}` 调用本文的操作，传 `provider: "netease"`。可通过描述的 `platforms.netease` 查看服务实例已开放的能力。

[外接音乐服务协议](guide-music-service-api.md) · [服务描述](pathname:///cm/music-service/descriptor)

## 快速调用

```bash
curl 'https://music.20110208.xyz/cm/music-service/v1/catalog.search' \
  -H 'Content-Type: application/json' \
  --data '{"provider":"netease","input":{"query":"测试曲库","kind":"song","limit":20}}'
```

使用搜索返回的网易云资源 ID 请求后续详情、歌词和播放。外接接口中的 ID 使用十进制字符串。

## 操作用法

| 能力 | 入参和结果 |
| --- | --- |
| `catalog.search` | `query` 和 `kind`，支持 song、album、artist、playlist |
| `catalog.track/album/artist/playlist` | 对应资源的 `id` |
| `discover.hot/suggest/charts/recommendations` | 联想传 `query`。热搜与联想返回字符串列表。榜单和推荐歌曲返回资源 |
| `track.lyrics` | 歌曲 `id`。返回 `lines`，复用[歌词时间轴](guide-lyrics-api.md) |
| `track.comments` / `track.comment.add` | 歌曲 `id`。读评论可传 `sort`、`page`、`limit`、`cursor`。写评论传 `text` |
| `playback.qualities/resolve/mv/download` | 歌曲或 MV 的 `id`，可选 `quality`。音质接口返回 `levels`。媒体响应给出 HTTPS `url`、`quality`、`format`、`bitrate` 和有效期 `expiresIn`（秒） |
| `library.favorites/favorite.set` | 收藏列表及修改。修改传歌曲 `id` 与 `selected` |
| `library.playlists/playlist` | 个人歌单列表及详情，详情传歌单 `id` |
| `library.playlist.create/edit/delete/tracks` | 创建和重命名传 `name`，可选 `description`。编辑、删除和曲目修改传歌单 `id`。曲目修改传 `trackIds`、`selected` |
| `history.recent/record` | 最近播放与记录。首次传歌曲 `id`，更新时附 `playId` 和累计 `elapsedMs` |
| `roaming.songs`、`library.cloud` | 私人漫游曲目及云盘查看 |

## Web 代理与账号

站内客户端可通过 `/cm/ncm/*` 调用网易云代理，通过 `/cm/ncmbind/*` 管理用户自己的绑定。代理以 CurrentMusic 会话 Bearer 鉴权。T0 通常是公开读取，媒体取址以专用路由规则为准。T1 需要有效的网易云绑定。T2 在绑定之外还要求写入确认。T3 通过项目专用接口处理。

[代理 T0 公开读取](netease-t0.md) · [代理 T1 个人读取](netease-t1.md) · [代理 T2 写入](netease-t2.md) · [代理 T3 权限边界](netease-t3.md)

外接客户端使用通行证用户令牌并申请下表所列的音乐权限。云盘、发表评论、私人漫游和受授权的媒体操作使用相应用户的有效网易云绑定。

[第三方网易云绑定与同步](guide-third-party-ncm-sync.md) · [网易云评论接入](guide-ncm-comments-api.md)

## 歌单来源与同步

Web 与 X 通过 CurrentMusic 账号同步流声聚合歌单。已绑定用户默认读取当前平台 App 歌单，可在设置中更改来源。原外接协议的 `library.*` 继续使用各自的旧曲库契约。[聚合歌单接口](guide-aggregate-library-api.md)

## 接口清单

| 操作 | 用途 | 通行证权限 | 写入确认 |
| --- | --- | --- | --- |
| `catalog.search` | 搜索 | 公开 | — |
| `catalog.track` | 歌曲详情 | 公开 | — |
| `catalog.album` | 专辑 | 公开 | — |
| `catalog.artist` | 歌手 | 公开 | — |
| `catalog.playlist` | 公开歌单 | 公开 | — |
| `discover.hot` | 热搜 | 公开 | — |
| `discover.suggest` | 搜索联想 | 公开 | — |
| `discover.charts` | 榜单 | 公开 | — |
| `discover.recommendations` | 每日推荐 | `music.library.read` | — |
| `track.lyrics` | 歌词 | 公开 | — |
| `track.comments` | 歌曲评论 | 公开 | — |
| `track.comment.add` | 发表评论 | `music.comment.write` | `confirm: true` |
| `playback.qualities` | 音质档位 | `music.play` | — |
| `playback.resolve` | 播放取址 | `music.play` | — |
| `playback.mv` | MV 取址 | `music.play` | — |
| `playback.download` | 下载取址 | `music.download` | — |
| `library.favorites` | 收藏 | `music.library.read` | — |
| `library.favorite.set` | 修改收藏 | `music.library.write` | `confirm: true` |
| `library.playlists` | 个人歌单 | `music.library.read` | — |
| `library.playlist` | 个人歌单详情 | `music.library.read` | — |
| `library.playlist.create` | 新建歌单 | `music.library.write` | `confirm: true` |
| `library.playlist.edit` | 编辑歌单 | `music.library.write` | `confirm: true` |
| `library.playlist.delete` | 删除歌单 | `music.library.write` | `confirm: true` |
| `library.playlist.tracks` | 修改歌单曲目 | `music.library.write` | `confirm: true` |
| `library.cloud` | 云盘曲库 | `music.cloud.read` | — |
| `history.recent` | 最近播放 | `music.history.read` | — |
| `history.record` | 记录播放进度 | `music.history.write` | `confirm: true` |
| `roaming.songs` | 私人漫游 | `music.library.read` | — |

## 服务方配置

网易云媒体能力通过 `CM_MUSIC_SERVICE_MEDIA` 按需启用 `lyrics,playback,mv,download,cloud`。下载使用独立的 `music.download` 权限。Web 代理使用当前服务实例的网易云网关权限配置。

## 个人账号收藏与关注

网页的单曲红心、歌手关注、专辑、歌单及 MV 收藏均写入当前用户自己绑定的网易云账号。
公共内容接口中的收藏数、评论数可以缓存；`isSub`、`subed`、`subscribed`、`followed` 等
个人状态从公共响应剥离，不能据此判断当前用户是否收藏。

使用 `Authorization: Bearer <CurrentMusic 会话>` 调用以下接口；需要有效的个人网易云绑定：

| 方法与路径 | 参数 | 返回 |
| --- | --- | --- |
| `GET /cm/ncmbind/collection` | 查询 `type`、`id` | `{type,id,collected,pending}` |
| `POST /cm/ncmbind/collection` | JSON `{type,id,collected,confirm:1,name?,pic?}` | `{type,id,collected}` |

`type` 支持 `album`、`artist`、`playlist`、`mv`、`dj`；`id` 为正整数资源 ID；
`collected` 必须是 JSON 布尔值，分别表示收藏/关注和取消。读取状态失败时返回错误，
不能把失败解释成「未收藏」。写操作必须经网易云确认成功才记录本地状态；网易云返回
301/401 时引导重新绑定，400/403/429 等明确拒绝保留相应状态码，其余异常返回 502。
账号响应使用 `private, no-store`。

收藏操作及个人状态读取绕过上游 URL 缓存，认证 cookie 由服务端放入请求体。
写后最多保留 120 秒的待同步状态，按 CurrentMusic 用户、绑定网易云账号、资源类型及 ID
隔离；上游确认后清除，过期后采用上游实际状态。它不替代网易云的真实收藏记录。

单曲红心继续使用 `/cm/ncmbind/like/{id}`、`/cm/ncmbind/likelist`，以及
`/cm/library/v2/favorites` 的网易云 `native` 来源；这些入口共用待同步状态，避免播放器与旧页面
看到不同的红心结果。旧 `/cm/artists/{id}/follow` 和登记表内的收藏写入口继续兼容，
必须携带个人会话及对应确认参数。新网页的已确认泛化写操作使用 JSON POST；旧 GET
收藏入口也会绕过缓存并校验业务结果，不能通过缓存重放旧的成功响应。
