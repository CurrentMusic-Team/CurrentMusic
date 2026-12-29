# QQ 音乐 API

外接客户端通过 `POST /cm/music-service/v1/{operation}` 调用本文的操作，传 `provider: "qqmusic"`。公共搜索、详情、发现、歌词与评论读取无需用户令牌；每日推荐、播放、MV、个人曲库、听歌足迹与漫游操作按下方清单授权。服务实例的开放状态可在描述的 `platforms.qqmusic` 中查看。

[外接音乐服务协议](music-service-api.md) · [服务描述](/cm/music-service/descriptor) · [QQ 音乐原生与兼容接口清单](qqmusic.md)

## 快速调用

```bash
curl 'https://music.20110208.xyz/cm/music-service/v1/catalog.search' \
  -H 'Content-Type: application/json' \
  --data '{"provider":"qqmusic","input":{"query":"周杰伦 晴天","kind":"song","limit":5}}'

curl 'https://music.20110208.xyz/cm/music-service/v1/playback.resolve' \
  -H "Authorization: Bearer ${PASSPORT_TOKEN}" \
  -H 'Content-Type: application/json' \
  --data '{"provider":"qqmusic","input":{"id":"YOUR_QQ_SONG_MID","quality":"auto"}}'
```

使用搜索或发现返回的原始 `id`（歌曲为 QQ `songmid`，榜单为 `toplist_<id>`，个人歌单为 `qqp_<id>`，MV 为 `vid`）调用详情、歌词、评论与播放接口。

## 操作用法

| 能力 | 用法 |
| --- | --- |
| `catalog.search` | `query`（1–60 字符）和 `kind`，支持 `song`、`artist`、`album`、`playlist`。支持 `offset`（0–1000）、`limit`（1–50） |
| `catalog.track/album/artist/playlist` | 原样传搜索或发现返回的 `id`。`catalog.playlist` 同时接受公开歌单 ID 和榜单 ID（`toplist_<id>`）。容器详情返回 `resource`、`tracks`、`albums` 和 `nextOffset` |
| `catalog.video` | 传 QQ MV `vid` 作为 `id`，返回名称、歌手、封面、时长、简介与原始 `videoId` |
| `discover.hot/suggest/charts` | 公开热搜、联想（传 `query`）与排行榜目录。榜单返回 `toplist_<id>`，可直接传给 `catalog.playlist` |
| `discover.playlists`、`discover.playlist.categories`、`discover.playlist.directory` | 推荐歌单、歌单分类字典与分类歌单广场。传数字 `category` 筛选分类，缺省返回推荐歌单 |
| `discover.new.songs`、`discover.artists` | 推荐新歌（可选数字 `area`）和歌手分类目录（可选 `group` 如 `内地`/`港台`/`欧美`/`日本`/`韩国` 或地区 ID，支持分页） |
| `discover.recommendations` | 读取推荐雷达歌曲并自动过滤当前账号的漫游跳过记录，外接客户端需 `music.library.read` |
| `track.insights` | 歌曲 `id`（`songmid`）。返回归一化 `resource`、上游 `file` 探测到的音质档位与大小、专辑 ID、语种、发行日期与版本信息 |
| `track.lyrics` | 歌曲 `id`（`songmid`）。配置 LDDC 时优先返回经歌曲元数据与官方正文复核的真实逐字（如 `lddc:qm`），保留官方译文；未命中或未配置时回退 `qqmusic:lrc`（估算逐字标记 `wSynth`）或 `none` |
| `track.comments` | 歌曲 `id`（`songmid` 或数字 `qq_id`）。支持 `sort: "hot"`（默认）或 `"new"` / `"latest"` / `"recommended"`，按 `page`（1–500）和 `limit`（1–50）分页 |
| `playback.qualities/resolve` | 歌曲 `id`（`songmid`）。外接客户端需 `music.play`，并检查站内播放权限。`resolve` 支持 `auto` 及 10 档 SVIP/常规音质 |
| `playback.mv` | 传 QQ MV `vid` 作为 `id`。优先通过服务端 Cookie 播放上游取址，无结果时回退公开 `/mv/url`，签发短期 MP4 代理地址，需播放权限 |
| `library.favorites/favorite.status/favorite.set` | 按 CurrentMusic 账号存储的 QQ 曲库收藏。列表含 `items`、`total` 和 `nextOffset`；状态查询传 `ids` 数组（最多 100 首），返回 `selectedIds`；修改传 `id` 与布尔值 `selected` |
| `library.playlists/playlist` | 按 CurrentMusic 账号存储的个人 QQ 歌单。个人歌单 ID 形如 `qqp_123`，曲目使用 QQ `songmid` |
| `library.playlist.create/edit/delete/tracks` | 新建可带 `description` 及 `trackIds`（最多 50 首）。改名可同时修改描述。修改曲目传歌单 `id`、`trackIds`、`selected` |
| `history.summary` | 返回 CurrentMusic 内的 QQ 累计听歌时长、近七天时长、今日曲目数和近七天播放榜 |
| `history.recent/record` | 最近播放按每首歌最后一次播放倒序。记录首次传歌曲 `id`，后续传同一 `id`、返回的 `playId` 和累计 `elapsedMs`，同时同步多平台在听状态（`qqmusic`） |
| `roaming.songs` | 漫游歌曲。默认读取推荐雷达；传数字 `station`（来自 `roaming.stations`）时通过服务端电台取曲。支持 `limit`（最多 30 首）、`excludeIds`（最多 100 首）、`offset`，自动过滤跳过曲目 |
| `roaming.stations/skip` | 电台清单返回 `items`（`id`、`name`、`category`）。隐藏曲目传歌曲 `id`（`songmid`），作用于该 CurrentMusic 账号的 QQ 推荐与漫游 |

### 上游能力边界

受限于 `qq-music-api v3.3.6` 上游接口，以下能力不纳入统一协议表：

- **发表评论（`track.comment.add`）**：上游不提供评论写入接口。
- **独立楼层分页（`track.comment.replies`）**：上游 `/comment/list` 仅在主评论中内嵌部分子回复（`middlecommentcontent`）；需要原始游标和子回复请调用 `GET /cm/qqmusic/native/comment/list`。
- **个人云盘（`library.cloud`）**：QQ 云盘依赖个人扫码会话，请使用 `GET /cm/qqmusic/native/user/cloud`（携带 `X-QQ-Session`）读取。
- **下载取址 / 有声节目**：`playback.download` 与 `discover.podcasts` / `catalog.podcast` 分别为网易云与酷狗概念版专有能力。

## 站内客户端接口与媒体地址

站内客户端（Web 等）可直接通过以下入口调用与统一协议相同的 36 项 QQ 音乐能力，JSON 请求体为 `input` 对象本身：

| 入口 | 鉴权 | 用途 |
| --- | --- | --- |
| `GET /cm/qqmusic/capabilities` | 公开 | 探测 `catalog`、`playback`、`direct`、`serverCookie` 及支持的 `qualities` 列表 |
| `POST /cm/qqmusic/v1/{operation}` | 按能力 | 公开曲库/发现/歌词/资料/评论可匿名调用；推荐、播放、MV、个人曲库、听歌足迹与漫游需 CurrentMusic Bearer；写入操作在请求体传 `confirm: true`。启用直连后，站内 `playback.resolve` 优先返回 QQ HTTPS CDN 直链与备用 `proxyUrl`（`delivery: "direct"`），传 `refresh: true` 或 `proxy: true` 强制走代理；外接 Passport 接口 `/cm/music-service/v1/playback.resolve` 与 MV 始终保持代理 |
| `GET` / `HEAD /cm/qqmusic/media/{ticket}` | 短期票据 | 绑定 `uid` 的 480 秒不透明音频或 MP4 MV 代理地址，支持单段 `Range` 与 `HEAD`（若 QQ CDN 拒绝 `HEAD` 自动通过 `Range: bytes=0-0` 探测总长），用于直连失败回退、外接代理与 MV 播放，绝不暴露原始 CDN 链接、`vkey`、`uin` 或 Cookie |

所有 `/cm/qqmusic/` 响应均为 `Cache-Control: no-store`。

### 音质档位与自研音源回退

服务端注入 Cookie 的取流模式已完整对齐 QQ 音乐全部 11 大类音质（14 个细分档位）及 `auto` 自动降级：`dolby`（杜比全景声）、`360ra`（360 Reality Audio）、`dtsx`（DTS:X）、`master`（臻品母带 4.0）、`atmos`（臻品全景声 4.0：`Q001` 5.1 / `Q003` 7.1.4 / `Q005` 9.1.6）、`atmos2`（臻品音质 2.0：`Q000`）、`hires`（Hi-Res 无损）、`lossless`（SQ 无损 FLAC）、`ogg320`（HQ OGG 320k）、`exhigh`（HQ MP3 320k）、`ogg192`（OGG 192k）、`nac`（NAC 品质 / AICodec）、`standard`（标准 128k）、`m4a`（标准 M4A 96k）。`auto` 默认按 `master → atmos → atmos2 → hires → lossless → ogg320 → exhigh → ogg192 → standard → m4a` 降级（不含 `nac`）；客户端声明 `supportsDolby=1`、`supports360ra=1`、`supportsDtsX=1` 时按 `dolby → 360ra → dtsx` 依次前置。默认 `strict=0` 在指定档位缺失时按官方顺序自动顺位降级；传 `strict=1` 时严格探测单档，不可用返回 `403 playback_unavailable`。未启用服务端取流时返回 `503 qq_unavailable`。

流声引擎的跨平台直连与匹配取链同样可通过 `GET /cm/audio-sources/currentmusic-engine/resolve?platform=qqmusic&...` 调用，支持 `id`（QQ `songmid`）直连和 `title`/`artist`/`durationMs` 跨平台匹配。详见[自研音源导入与取链](audio-sources-api.md#qq-音乐platformqqmusic)。

## 歌单来源与同步

QQ 音乐的账号歌单和公开歌单可通过[流声聚合歌单接口](aggregate-library-api.md#导入歌单)导入，曲目使用 `songmid`。统一协议下的 `library.*` 管理按 CurrentMusic 账号隔离的本地 QQ 曲库，而用户本人的 QQ 音乐 App 原生歌单/红心读写继续通过下方个人扫码会话与 `/cm/qqmusic/native/user/*` 完成。[聚合歌单接口](aggregate-library-api.md)

## 扫码会话、兼容接口与原生接口

除了统一协议与服务端取流模式外，既有基于独立部署的 [QQ Music API v3.3.6](https://github.com/yakult-green-tea/qq-music-api/releases/tag/v3.3.6) 的个人扫码会话、兼容接口与原生代理完全保留。公开搜索、曲库、歌词和评论允许匿名读取；个人数据和原生写入需要 CurrentMusic Bearer 和用户自己的 QQ 会话。

### 扫码与会话

1. 通过 `GET /cm/qqmusic/login/channels` 查询部署支持的登录通道。
2. 使用 CurrentMusic Bearer 请求 `POST /cm/qqmusic/login/qr/key`，JSON 为 `{"channel":"qqmusic"}`。通道也可选 `qq` 或 `wechat`，默认 `qq`。保存响应的 `data.unikey`。
3. 请求 `POST /cm/qqmusic/login/qr/create`，JSON 为 `{"key":"YOUR_QR_KEY"}`，按 `data.qrimg` 的 data URL 类型显示二维码。
4. 以相同请求体调用 `POST /cm/qqmusic/login/qr/check`。`801` 等待扫码，`802` 等待确认，`803` 成功，`800` 已过期或失败。扫码成功时保存 `data.session`，同源浏览器也可使用响应设置的 HttpOnly Cookie `qqmusic_session`。关闭扫码页面时可用 `POST /cm/qqmusic/login/qr/cancel` 释放当前二维码。
5. 后续用 `GET /cm/qqmusic/login/status` 查询，`POST /cm/qqmusic/login/refresh` 续期，`POST /cm/qqmusic/logout` 撤销。退出时发送 `{"confirm":1}`。

扫码标识只能由发起它的站内账号使用，且只能通过 JSON 请求体提交。每个上游实例一次处理一个扫码流程，忙时返回 `409`。QQ 会话应通过 `X-QQ-Session` 或同源 Cookie 传递，同时携带发起扫码的 CurrentMusic 账号 Bearer。流声引擎只保存会话摘要用于校验账号归属。

```bash
curl 'https://music.20110208.xyz/cm/qqmusic/search?keywords=%E5%91%A8%E6%9D%B0%E4%BC%A6&type=song&limit=5'
curl 'https://music.20110208.xyz/cm/qqmusic/song/url?id=YOUR_QQ_SONG_MID&level=auto' \
  -H "Authorization: Bearer ${CURRENTMUSIC_TOKEN}" \
  -H "X-QQ-Session: ${QQ_SESSION}"
```

### 网易云形状兼容入口

QQ ID 为字符串。歌曲包含 `id`、`qq_mid` 和 `provider: "qqmusic"`，以及网易云接口常用的 `name`、`artists`、`artist_ids`、`album`、`pic`、`duration` 等字段。`duration` 单位为毫秒。

| 网易云路径 | QQ 路径（省略 `/cm/qqmusic`） | 参数与响应 |
| --- | --- | --- |
| `/ncm/search` | `/search` | `keywords` 1–60 字符，`type` 支持 `song,artist,album,playlist`，可逗号分隔。默认全部类型。支持 `offset` 0–1000 和 `limit` 1–50。返回分类数组、`totals` 和 `hasMore`。 |
| `/ncm/song/detail` | `/song/detail` | `ids` 逗号分隔，最多 100 个 QQ song MID。返回 `{songs}`，保留输入顺序，略过明确不存在的条目。 |
| `/ncm/lyric` | `/lyric` | `id` 为 song MID。返回 `lines[].t/txt/trans/roma` 和可选 `w/words/wSynth`。配置 LDDC 时优先补全真实逐字并保留官方译文。 |
| `/ncm/album` | `/album` | `id` 为 album MID，返回专辑资料、`size` 和 `songs`。 |
| `/ncm/artist`、`/ncm/artist/albums` | `/artist`、`/artist/albums` | `id` 为 singer MID，支持 `offset`、`limit`。歌手页返回资料、分页曲目和首屏专辑。 |
| `/ncm/playlist` | `/playlist` | `id` 为 QQ 歌单 ID，返回 `id/name/cover/creator/description/trackCount/songs`，最多附带 100 首。 |
| `/ncm/song/url` | `/song/url` | `id` 为 song MID。默认 `level=auto`；支持 `standard`（128K）、`exhigh`（320K）、`lossless`（FLAC）。返回 `url/level/requestedLevel/quality/source`。 |

兼容取址的自动档位使用上游 `best`。指定正数 `maxBr` 时，只在上限允许的 MP3 档位内取址，单位为 bit/s。完整取址缺失或只返回试听时为 `422` 与 `qq_playback_unavailable`。不支持的档位返回 `422` 与 `qq_quality_unsupported`。

### QQ 原生能力对照

`/cm/qqmusic/native` 下沿用 QQ Music API 路径、参数和业务响应。`{参数?}` 表示可选路径段，可省略。详情见 [完整接口清单](qqmusic.md) 和 [上游参数与响应](https://github.com/yakult-green-tea/qq-music-api/blob/v3.3.6/docs/README.md#api-接口一览)。任何原生账号写入都用 POST，并在 JSON 里带 `confirm: 1`。原生读接口 `POST /song/batch` 无需确认。原生媒体取址也要求个人会话，可通过 `preview=1` 明确请求试听。

| 网易云能力 | QQ 对应原生路径（省略 `/cm/qqmusic/native`） |
| --- | --- |
| 搜索、热搜、联想、直达 | `/search`、`/search/hot`、`/search/suggest`、`/search/match`，及登录后的 `/search/users` |
| 歌曲详情、其他版本、相似曲目、收藏量 | `/getSongInfo`、`/song/batch`、`/song/versions`、`/song/similar`、`/song/related-playlists`、`/song/fav-count`、`/song/labels` |
| 歌词与取址 | `/getLyric`、`/getMusicPlay`、`/song/replacement` |
| 专辑、歌手、歌单浏览 | `/getAlbumInfo`、`/singer/*`、`/getSingerAlbum`、`/getSingerHotsong`、`/getSongListDetail` |
| 榜单、新歌、新专辑、分类歌单 | `/recommend/toplists`、`/recommend/toplist`、`/recommend/new-songs`、`/recommend/new-albums`、`/recommend/categories*`、`/recommend/category-playlists*` |
| 推荐、私人漫游、电台、每日推荐 | `/recommend/*`、`/radio/*`、`/user/guess-you-like*`、`/user/personal-fm`、`/user/daily-songs*` |
| 视频资源 | `/mv/list`、`/mv/detail`、`/mv/url`、`/song/mvs` |
| 热门评论、最新评论、总数、回复 | `/comment/hot`、`/comment/new`、`/comment/count`、`/comment/list` |
| 个人资料、权益、排行榜和偏好 | `/user/detail`、`/user/vip`、`/user/music-gene`、`/user/listening-rank`、`/user/recommendation-preferences*`、`/user/blacklist*` |
| 自建与收藏歌单、歌曲红心、收藏专辑 | `/user/playlist*`、`/user/liked-songs`、`/user/song/like`、`/user/albums`、`/user/album/subscribe`、`/user/subscription-status` |
| 云盘 | `/user/cloud` 读取 |

## 接口清单

<!-- music-service-operations -->

## 服务方配置

QQ 音乐采用双上游职责划分，仅监听本机回环地址，公开入口统一由 CurrentMusic 后端提供：

- **`CM_QQ_MUSIC_BASE`**（例如 `http://127.0.0.1:3200`）：指向独立部署的 `qq-music-api v3.3.6`，负责公开曲库搜索、详情、发现榜单、歌词、评论、MV 详情以及个人扫码会话与原生歌单写入。
- **`CM_QQ_PLAYBACK_BASE` + `CM_QQ_PLAYBACK=1`**（例如 `http://127.0.0.1:3300`）：指向独立部署的 `jsososo/QQMusicApi`，由服务端从本机受保护的 Cookie 文件自动注入凭据，负责流声引擎统一协议 `playback.*`（10 档 SVIP/常规音频与 MV 代理票据）、电台曲目取址以及跨平台播放回退。

可选通过 `CM_QQ_PLAYBACK_CDN_HOSTS` 与 `CM_QQ_PLAYBACK_MV_CDN_HOSTS` 覆盖默认的 QQ 音频/视频 CDN 域名后缀白名单。

## 状态码

| HTTP | 说明 |
| --- | --- |
| `400` | 参数错误、凭据提交方式错误或缺少写操作确认（`confirm: true` / `confirm=1`） |
| `401` | 缺少 CurrentMusic / 通行证令牌或 QQ 会话无效 |
| `403` | 账号权限受限、跨源 Cookie 写入限制，或未取得可验证的完整音频/MV |
| `404`、`405` | 路径/操作未登记、资源不存在或方法不符 |
| `409`、`429` | 扫码繁忙、上游或引擎限流 |
| `410`、`416` | 媒体票据已过期或 `Range` 字节范围无效 |
| `422` | 兼容入口不支持的档位、未取得完整链接或上游业务拒绝 |
| `502`、`503`、`504` | 上游异常、服务未启用或超时 |

原生旧路由可能用 HTTP `200` 携带上游业务错误码，调用方应同时检查 JSON。匿名搜索也可能被 QQ 上游拒绝并返回 `502`，与搜索成功但没有结果的空数组分别处理。
