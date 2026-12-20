# 多平台正在听歌状态与上报

本文路径以 `/cm` 开头。写接口需携带 `Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN`，有 JSON 请求体时使用 `Content-Type: application/json`。

多平台「正在听歌」用于实时反映用户在任意音源平台（网易云、QQ 音乐、酷狗音乐、汽水音乐、哔哩哔哩、YouTube Music、Apple Music、Spotify、Navidrome、Emby、本地音乐等）的当前收听状态，并在发现页用户广场与公开主页展示在听平台及筛选统计。

> 多平台实时在听状态独立保存在 `user_listening` 表，有效期为 **300 秒**，**不**会把非网易云客户端心跳计入 `plays.ms` 累计听歌时长、头像挂件解锁门槛或活跃等级积分。

## 客户端上报与清除

| 方法 | 路径 | 权限 | 行为 |
| --- | --- | --- | --- |
| GET | `/cm/plays/listening` | Bearer | 查询本人当前有效在听状态、`windowSeconds`（300）及服务端支持的 `platforms` 目录 |
| PUT | `/cm/plays/listening` | Bearer | 上报或心跳刷新当前在听状态；传 `{"playing": false}` 时立即清除 |
| DELETE | `/cm/plays/listening` | Bearer | 立即清除本人当前在听状态 |

### `PUT /cm/plays/listening` 请求体

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `platform` | string | `playing` 不为 `false` 时必填 | 音乐平台 ID 或别名，见下表（大小写不敏感） |
| `playing` | boolean | 否 | 默认 `true`；传入 `false` 时立即清除在听状态并返回 `listening: null` |
| `trackId` | string | 否 | 曲目在对应平台上的 ID（最多 128 字符） |
| `name` | string | 否 | 曲目名称（最多 160 字符）；隐私曲库或仅展示平台时可省略 |
| `artists` | string | 否 | 歌手名（最多 160 字符） |
| `album` | string | 否 | 专辑名（最多 160 字符） |
| `pic` | string | 否 | 封面图公开 URL（仅允许无凭据的 `http`/`https` 地址，最多 512 字符；`local`/`navidrome`/`emby` 会自动剥离） |
| `duration` | integer | 否 | 曲目时长（毫秒，非负整数，上限 24 小时） |
| `client` | string | 否 | 客户端类型（`web` / `x` / `app`），缺省时按 User-Agent 自动识别（OkHttp 归为 `x`） |

请求示例（如 CurrentMusicX 上报汽水音乐或 QQ 音乐）：

```bash
curl --request PUT 'https://music.20110208.xyz/cm/plays/listening' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN' \
  --header 'Content-Type: application/json' \
  --data '{
    "platform": "qishui",
    "trackId": "732109845123",
    "name": "示例歌曲",
    "artists": "示例歌手",
    "album": "示例专辑",
    "duration": 215000,
    "client": "x"
  }'
```

响应示例（HTTP `200`）：

```json
{
  "ok": true,
  "listening": {
    "platform": "qishui",
    "platformLabel": "汽水音乐",
    "trackId": "732109845123",
    "name": "示例歌曲",
    "artists": "示例歌手",
    "album": "示例专辑",
    "pic": "",
    "duration": 215000,
    "client": "x",
    "updatedAt": 1797518690
  },
  "expiresIn": 300
}
```

### 清除在听状态（暂停 / 停止 / 切后台退出）

```bash
curl --request DELETE 'https://music.20110208.xyz/cm/plays/listening' \
  --header 'Authorization: Bearer YOUR_CURRENTMUSIC_TOKEN'
```

即使此前 5 分钟内曾通过 `POST /cm/plays/{ncmId}` 记录过网易云播放，调用 `DELETE /cm/plays/listening` 或 `PUT /cm/plays/listening`（`{"playing": false}`）后，也会立即从发现页「正在听歌」与个人主页「当前在听」中移除。

## 支持的音乐平台与别名

未知 `platform` 参数（含 `GET /cm/users/square?platform=...`）统一返回 HTTP `400`。

| 规范 `platform` | 接受别名（大小写不敏感） | `platformLabel` | 隐私曲库 | CurrentMusicX `MusicSource` 参考 |
| --- | --- | --- | --- | --- |
| `netease` | `ncm` | 网易云音乐 | 否 | `NETEASE` |
| `qqmusic` | `qq`, `qq_music`, `qq-music` | QQ 音乐 | 否 | `QQ_MUSIC` |
| `kugou` | `kg` | 酷狗音乐 | 否 | `KUGOU` |
| `qishui` | `soda`, `luna` | 汽水音乐 | 否 | `QISHUI` |
| `bilibili` | `bili` | 哔哩哔哩 | 否 | — |
| `ytmusic` | `youtube`, `youtube_music`, `youtube-music`, `yt` | YouTube Music | 否 | — |
| `apple_music` | `apple`, `applemusic`, `apple-music` | Apple Music | 否 | `APPLE_MUSIC` |
| `spotify` | — | Spotify | 否 | `SPOTIFY` |
| `navidrome` | — | Navidrome | 是 | `NAVIDROME` |
| `emby` | — | Emby | 是 | `EMBY` |
| `local` | — | 本地音乐 | 是 | `LOCAL` |
| `kuwo` | `kw` | 酷我音乐 | 否 | — |
| `migu` | `mg` | 咪咕音乐 | 否 | — |
| `other` | — | 其他平台 | 否 | `SERVICE` |

## 推荐客户端上报策略

1. **开始播放 / 切歌**：立即调用 `PUT /cm/plays/listening` 上报当前 `platform` 与曲目信息。
2. **播放中心跳续期**：在听状态窗口为 **300 秒**，建议播放中每 **120–180 秒**再次调用 `PUT /cm/plays/listening` 续期，避免长曲播放超过 5 分钟后状态过期。
3. **暂停 / 停止 / 队列播完**：立即调用 `DELETE /cm/plays/listening`（或传 `{"playing": false}`）。
4. **隐私曲库建议**：对于 `local`、`navidrome`、`emby`，客户端可仅上报 `{"platform": "local"}`（省略 `name`、`artists`、`album`、`trackId`），服务端也会自动剥离 `pic` 字段，避免泄露内网服务地址或本机路径。
5. **既有接口自动桥接**：
   - 网易云 `POST /cm/plays/{ncmId}` 开始播放及进度上报（`finished` 不为 `true` 时）会自动同步/续期 `platform = "netease"` 的在听状态；
   - 酷狗概念版 `POST /cm/music-service/v1/history.record`（`provider=kugou`）也会自动同步 `platform = "kugou"` 的在听状态。

## 发现广场与公开主页展示

### `GET /cm/users/square`

- 新增可选查询参数 `platform`：传入规范平台 ID 或别名后，仅返回当前正在该平台听歌的公开用户（隐式开启 `listening=1`）。传入未知平台返回 `400`。
- `stats` 新增 `platforms` 字典（按人数降序），例如 `{"netease": 14, "qqmusic": 6, "kugou": 4, "qishui": 2}`。头部统计 `stats.listening` 与列表人数始终保持同一套 `public_square=1` 和非禁用过滤。
- `users[]` 每项新增 `listening` 字段：未在听歌或已暂停/过期时为 `null`；正在听歌时返回上述 `listening` 对象（含 `platform`、`platformLabel`、`trackId`、`name`、`artists`、`album`、`pic`、`duration`、`client`、`updatedAt`）。

### `GET /cm/users/{id}/profile`（含旧版客户端兼容）

- 顶层新增 `listening` 字段（结构同上；未在听时为 `null`）。
- 顶层原有 `current` 字段**仅在用户正在收听网易云音乐曲目且具备有效数字 `ncm_id` 与曲目名时**返回 `SongDto`；当用户正在收听 QQ 音乐、汽水音乐、酷狗、本地曲库等非网易云平台或已暂停时，`current` 返回 `null`，以保证旧版客户端在反序列化 `SongDto` 时不发生字段缺失错误。
