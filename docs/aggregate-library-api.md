# 流声聚合歌单与多端同步

同一 CurrentMusic 账号可在 Web 和接入此 API 的客户端访问同一份流声曲库。请求使用 CurrentMusic 会话 Bearer，个人接口均返回 `Cache-Control: no-store`。

## 系统内置流声聚合歌单（全平台「我喜欢」）

每个 CurrentMusic 账号自动拥有一张系统内置的 **流声聚合歌单**（`isFavorites: true`、`liked: true`、`deletable: false`），作为跨平台统一「我喜欢」入口：

- 纳入 5 大平台：`netease`（网易云音乐）、`kugou`（酷狗概念版）、`qqmusic`（QQ 音乐）、`qishui`（汽水音乐）、`bilibili`（哔哩哔哩）；排除本地音乐、Navidrome、Emby 私有库。
- 无论用户在哪个平台收藏或取消收藏歌曲（站内 `/likes/{ncmId}`、`/ncmbind/like/{ncmId}`、`/kugou/v1/library.favorite.set`、`/qqmusic/v1/library.favorite.set`、`/qqmusic/native/user/song/like`、`/library/v2/favorites`），均会自动加入或移出该用户的流声聚合歌单。
- 服务端一次性迁移 `aggregate-favorites-v2` 会为全部现有用户创建该歌单，并回填站内已有 `likes`、`favs`、`kugou_favorites` 与 `qq_favorites` 收藏。新用户注册时自动创建。
- 系统内置歌单允许编辑名称、简介、排序和分享，但不可删除（调用 `DELETE /playlists/{id}` 返回 `403 not_deletable`）。

## 曲目引用与「平台直连」标记

曲目对象支持 5 大平台：

| `provider` | 显示名 | `id` 格式 |
| --- | --- | --- |
| `netease` | 网易云音乐 | 正整数字符串（如 `"123456"`） |
| `kugou` | 酷狗概念版 | `歌曲哈希-专辑音频ID` 或纯 32 位小写哈希（直连） |
| `qqmusic` | QQ 音乐 | 歌曲 MID（`[A-Za-z0-9]{1,64}`） |
| `qishui` | 汽水音乐 | 数字媒体 ID（`[0-9]{1,30}`） |
| `bilibili` | 哔哩哔哩 | `BV号:cid` 或 `BV号` |

客户端上报的曲目可附带 `name`、`artists`、`album`、`artwork`、`durationMs` 以及可选 `meta`（如 `albumId`、`artistIds`、`bvid`、`cid`、`qq_id`、`albumMid`、`mediaMid`、`mvVid`、`hash`、`albumAudioId`）。

当曲目来源为直连（`origin: "direct"`）且当前服务端**流声引擎**（`GET /cm/audio-sources`）不支持该平台（如 `qishui`、`bilibili` 或未启用服务端音源的平台）时，返回字段会标记：

- `origin`: `"server"` 或 `"direct"`
- `directOnly`: `true`（界面展示「平台直连」标签）
- `playbackMode`: `"direct"`（CurrentMusicX 播放时强制走平台直连，忽略流声引擎与落雪音源）

## 歌单与收藏来源

`GET /cm/library/v2/preferences` 返回 `providers.netease` 和 `providers.kugou`。每项包含 `mode`、当前生效的 `source`、`binding` 和 `writable`。`PUT` 接收 `{"providers":{"kugou":"aggregate"}}`，只更新请求列出的平台。

| `mode` | 行为 |
| --- | --- |
| `auto` | 已绑定时使用当前平台的 App 歌单，未绑定时使用流声聚合歌单 |
| `native` | 使用已绑定的 App 歌单。绑定失效后可重新绑定或改选聚合歌单 |
| `aggregate` | 使用按 CurrentMusic 账号同步的聚合曲库 |

酷狗 App 歌单读取使用每个用户自己的服务端会话。部署端只有在验证实际写入后才通过 `CM_KUGOU_NATIVE_LIBRARY_WRITE=1` 开放写入。`writable` 为 `false` 时可浏览已绑定的酷狗 App 歌单，也可在设置中切换为流声聚合歌单进行编辑。

## 歌单与曲目接口

以下路径都位于 `/cm/library/v2`。带 `{id}` 的路由接受响应中原样返回的歌单 ID，形如 `aggregate:27`、`netease:123`、`kugou:456`。响应中的曲目包含 `name`、`artists`、`artwork`、`durationMs`、`origin`、`directOnly` 和 `playbackMode` 等资料。

| 方法与路径 | 参数和结果 |
| --- | --- |
| `GET /playlists` | `platform` 和可选的 `source`，返回 `items` 和 `nextOffset`（系统内置流声聚合歌单排在首位） |
| `POST /playlists` | 同一查询条件，JSON `name`、可选 `description`。聚合模式接受最多 50 个初始 `tracks` |
| `GET /playlists/{id}` | 支持可选 `provider` 筛选；返回 `resource`、`tracks`、`providerCounts`、`enginePlatforms`、`nextOffset` |
| `PUT /playlists/{id}` | 修改 `name`、`description` 或聚合歌单的 `shared` |
| `DELETE /playlists/{id}` | 删除本人歌单（系统内置流声聚合歌单返回 `403 not_deletable`） |
| `POST /playlists/{id}/tracks` | 添加 1–50 项 `tracks`，已有曲目维持位置；可传 `origin`（`server`/`direct`） |
| `DELETE /playlists/{id}/tracks` | 移除 1–50 项 `tracks` |
| `PUT /playlists/{id}/order` | 提交歌单完整的 `tracks` 顺序，每项出现一次 |
| `GET /playlists/import/sources` | 查询已连接账号中可导入的歌单 |
| `POST /playlists/import` | 从账号歌单、公开链接或旧网易云快照创建副本 |
| `GET /aliases/{id}` | 将旧 `kgp_…` 歌单链接解析为迁移后的聚合歌单，仅本人可用 |
| `GET /shared/{id}` | 公开读取已启用分享的聚合歌单，支持可选 `provider` 筛选与 `providerCounts` |

列表和详情支持 `offset` 与 `limit`，最多 50 条。`nextOffset: null` 表示结束。`provider` 筛选参数可选 `all`、`netease`、`kugou`、`qqmusic`、`qishui`、`bilibili`；无论是否筛选，`providerCounts` 始终返回整个歌单各平台曲目总数（如 `{"netease": 20, "kugou": 8, "qqmusic": 10, "qishui": 3}`），`enginePlatforms` 返回当前服务端流声引擎支持的平台列表。

聚合歌单写入需提交最近读取的整数 `version`。冲突返回 `409 revision_conflict`，客户端刷新后重新提交。异平台曲目写入 App 歌单时返回 `400 wrong_platform`。未绑定或绑定失效时提示管理对应平台账号。读取和修改私有聚合歌单需要所有者权限。

## 红心、收藏与批量补全同步

| 方法与路径 | 参数与结果 |
| --- | --- |
| `GET /favorites` | 省略 `source` 或传 `source=aggregate` 时返回系统内置流声聚合歌单，支持 `?provider=` 筛选；返回 `resource`、`items`、`providerCounts`、`enginePlatforms`、`nextOffset` |
| `POST /favorites/status` | 接受最多 100 项 `tracks`，返回已收藏的 `selected` 引用（`source=aggregate` 支持全部 5 大平台） |
| `PUT /favorites` | 接受 `track`（含可选元数据与 `meta`）、布尔值 `selected`、可选 `origin`（`server`/`direct`）；App 模式写入后同步联动系统流声聚合歌单；返回 `selected`、`directOnly`、`playbackMode` |
| `POST /favorites/sync` | 按平台批量补全客户端直连或绑定的「我喜欢」曲目至系统流声聚合歌单，单批最多 500 首 |

### `POST /cm/library/v2/favorites/sync` 请求示例

```json
{
  "provider": "qishui",
  "origin": "direct",
  "mode": "merge",
  "tracks": [
    {
      "id": "7123456789012345678",
      "name": "示例歌曲",
      "artists": "歌手",
      "album": "专辑",
      "artwork": "https://example.com/cover.jpg",
      "durationMs": 210000,
      "meta": {
        "albumId": "7000001",
        "artistIds": ["7000002"]
      }
    }
  ]
}
```

响应示例：

```json
{
  "resource": {
    "id": "aggregate:12",
    "kind": "playlist",
    "source": "aggregate",
    "name": "流声聚合歌单",
    "isFavorites": true,
    "deletable": false,
    "trackCount": 1,
    "version": 2
  },
  "added": 1,
  "total": 1,
  "providerCounts": { "qishui": 1 },
  "enginePlatforms": ["netease", "qqmusic", "kugou", "ytmusic"]
}
```

## 导入歌单

`GET /cm/library/v2/playlists/import/sources` 接受必填的 `provider`（`netease`、`kugou` 或 `qqmusic`）以及可选的 `offset`、`limit`，默认返回至多 50 条。结果为 `{items, nextOffset}`，每项包含 `sourceId`、`provider`、`name`、`description`、`artwork` 和 `trackCount`。上游未提供曲目数时，`trackCount` 为 `null`。将 `nextOffset` 原样传入下一页，`null` 表示结束。导入时使用原样返回的 `sourceId`。

`POST /cm/library/v2/playlists/import` 接受以下任意一种 JSON 请求，返回 `200 {"resource":{…},"skippedCount":0}`，旧快照请求沿用 `{"resource":{…}}`。

```json
{"sourceId":"qqmusic:123456789","requestId":"f4a2e1f7-9f6d-4c4d-8978-b292436efcad"}
```

```json
{"url":"https://music.163.com/playlist?id=3778678","requestId":"a4ffa73c-248a-481e-9238-cc947991ecd9"}
```

```json
{"snapshotId":27}
```

前两种请求需携带客户端生成的 UUID。超时或网络中断后，用同一 UUID 和同一来源重试会取得已提交的副本。UUID 已用于另一来源时返回 `409 import_request_conflict`。再次主动复制同一歌单时使用新 UUID。使用旧 `snapshotId` 的请求沿用之前的行为。

所有导入请求需携带 CurrentMusic Bearer，账号来源使用当前用户的音乐平台会话。QQ 音乐账号歌单的列表和导入都需在 `X-QQ-Session` 请求头传入[扫码会话](qq-music-api.md)，与 CurrentMusic 账号对应。读取公开链接时使用平台公开状态；QQ 音乐公开歌单曲目被上游截断时，提交有效 QQ 会话可继续读取。

| 平台 | 公开链接 |
| --- | --- |
| 网易云音乐 | `music.163.com/playlist?id=…`、`music.163.com/#/playlist?id=…`、`y.music.163.com/m/playlist?id=…` |
| 酷狗概念版 | `activity.kugou.com/share/v-…/index.html?global_specialid=collection_…` |
| QQ 音乐 | `y.qq.com/n/ryqq/playlist/…`、`y.qq.com/n/yqq/playlist/….html`、`i2.y.qq.com/a/playlist/…`、`i.y.qq.com/n2/m/share/details/taoge.html?id=…` |

粘贴短链接前，请先在浏览器打开并复制展开后的歌单地址。导入成功后，使用返回的 `resource.id` 获取歌单及后续页面。新副本默认为私有，保留来源的曲目顺序。每个 `(provider, id)` 保留首次出现的位置。酷狗明确标记为屏蔽且无法识别的占位项计入 `skippedCount`，其余曲目正常导入。后续编辑只影响流声副本。

| 响应 | 处理方式 |
| --- | --- |
| `400 unsupported_playlist_url` | 检查链接是否为上表列出的完整歌单链接 |
| `403 binding_required` | 连接对应平台账号，或重新扫码获取有效 QQ 会话 |
| `403 not_deletable` | 系统内置流声聚合歌单不可删除 |
| `404 not_found` | 检查歌单是否仍可访问 |
| `409 revision_conflict` | 来源歌单在读取期间变化，可重试 |
| `413 playlist_too_large` | 每次至多导入 1,000 首歌曲 |
| `502 upstream_incomplete` / `504 upstream_timeout` | 平台未返回完整歌单，可重试；此请求未创建部分副本 |

以前的站内歌单 ID 和酷狗个人歌单链接继续有效。旧版仅识别网易云数字 ID 的客户端读取兼容视图。原网易云同步快照留作历史副本，聚合曲库长期保留混排顺序。
