# YouTube Music API

YouTube Music 通过本机独立适配服务接入流声引擎，平台标识为 `ytmusic`。支持曲库搜索（歌曲、视频、专辑、歌手、歌单）、详情浏览、搜索联想、歌词获取与音频流代理播放。

## 入口与授权

| 用途 | 接口 | 请求体 |
| --- | --- | --- |
| 查看本实例能力 | `GET /cm/ytmusic/capabilities` | 无 |
| 站内客户端调用 | `POST /cm/ytmusic/v1/{operation}` | 直接传入操作参数 |
| 外接客户端调用 | `POST /cm/music-service/v1/{operation}` | `{"provider":"ytmusic","input":{...}}` |
| 获取媒体 | `GET` / `HEAD /cm/ytmusic/media/{ticket}` | 仅使用播放接口返回的媒体地址 |

搜索、详情、联想与歌词允许匿名读取。站内播放解析（`playback.*`）需要 CurrentMusic 会话 Bearer 及账号播放权限；外接客户端需要用户通行证 Bearer 及 `music.play` 范围，沿用[外接音乐服务协议](guide-music-service-api.md)的授权与错误约定。所有 `/cm/ytmusic/` JSON 与媒体响应均为 `Cache-Control: no-store`。

`GET /cm/music-service/descriptor` 在启用此平台时包含 `platforms.ytmusic`，其中 `catalog.search` 声明 `kinds: ["song", "video", "album", "artist", "playlist"]`。

## 操作说明

| 操作 | 输入 | 返回 |
| --- | --- | --- |
| `catalog.search` | `query`；可选 `kind`（`song`/`video`/`album`/`artist`/`playlist`，默认 `song`）、`offset`（0–1000）、`limit`（1–50） | `items`、`nextOffset`；传 YouTube/YT Music 歌曲链接时直接提取 11 位 `videoId` 查询详情 |
| `catalog.track` / `catalog.video` | `id`（11 位 YouTube 视频 ID） | `resource`、`playabilityStatus` |
| `catalog.album` | `id`（专辑 `browseId`）、可选 `offset`、`limit` | `resource`、`tracks`、`albums: []`、`nextOffset` |
| `catalog.artist` | `id`（歌手频道 `browseId`）、可选 `offset`、`limit` | `resource`、`tracks`、`albums`、`nextOffset` |
| `catalog.playlist` | `id`（公开歌单 ID）、可选 `offset`、`limit` | `resource`、`tracks`、`albums: []`、`nextOffset` |
| `discover.suggest` | `query`（1–100 字符） | `items`（最多 20 条联想关键词） |
| `track.lyrics` | `id`（11 位视频 ID） | 归一化歌词：`source`（`ytmusic:timed` / `ytmusic:plain` / `none`）、`hasTimestamps`、`lines`、`attribution` |
| `playback.qualities` | `id`（11 位视频 ID） | `levels: ["high", "standard"]`、`formats: ["auto", "opus", "m4a"]` |
| `playback.resolve` | `id`；可选 `quality`（`auto`/`high`/`standard`）、`format`（`auto`/`opus`/`m4a`） | 短期代理播放 `url`、`provider`、`id`、`quality`、`format`、`codec`、`bitrate`、`durationMs`、`expiresIn`、`usedLoginCookies` |

### 搜索与详情

```bash
curl 'https://music.20110208.xyz/cm/ytmusic/v1/catalog.search' \
  -H 'Content-Type: application/json' \
  -d '{"query":"Oasis Wonderwall","kind":"song","offset":0,"limit":10}'

curl 'https://music.20110208.xyz/cm/ytmusic/v1/catalog.album' \
  -H 'Content-Type: application/json' \
  -d '{"id":"MPREb_IInSY5QXXrW","offset":0,"limit":30}'
```

资源字段统一包含 `id`、`provider: "ytmusic"`、`kind`、`name`、`artists`、`album`、`artwork`、`durationMs`、`videoId` 与 `originalUrl`。搜索结果缓存 5 分钟，歌曲/专辑/歌手详情缓存 15 分钟，公开歌单缓存 10 分钟，歌词缓存 30 分钟；失败结果与音频地址不缓存。

### 歌词格式

`track.lyrics` 优先向 YouTube Music 请求毫秒级逐行时间戳歌词：

- 有时间戳时返回 `source: "ytmusic:timed"`、`hasTimestamps: true`，每行 `lines[].t` 为毫秒整数且严格递增、`txt` 为歌词正文。
- 上游仅提供纯文本歌词时返回 `source: "ytmusic:plain"`、`hasTimestamps: false`，每行 `t: 0`。
- 没有可用歌词时返回 `source: "none"`、`lines: []`。

### 播放取址与媒体票据

```bash
curl 'https://music.20110208.xyz/cm/ytmusic/v1/playback.resolve' \
  -H "Authorization: Bearer $CM_TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"id":"hpSrLjc5SMs","quality":"auto","format":"auto"}'
```

`playback.resolve` 支持指定 `quality`（`high` 选择最高码率音轨，`standard` 优先 ≤ 135 kbps 标准流）与 `format`（`m4a` 适合 Safari / iOS / DLNA，`opus` 选择 WebM Opus，`auto` 自动择优）。

返回的 `url` 形如 `https://music.20110208.xyz/cm/ytmusic/media/<32位票据>`，不包含上游 `googlevideo.com` 签名地址、Cookie 或服务器凭据。媒体端口支持 `GET`、`HEAD` 与单段 `Range`（最大 128 MiB），到期后需重新调用 `playback.resolve`。

## 错误码

| HTTP / code | 说明 |
| --- | --- |
| `400 invalid_input` | 视频/专辑/歌手/歌单 ID、分页、音质或格式参数无效，或传入非白名单 URL |
| `401 authorization_required` / `invalid_token` | 播放接口缺少或使用了无效的 CurrentMusic / 通行证令牌 |
| `403 account_access_restricted` | 当前账号的播放权限已被限制 |
| `404 unsupported_operation` / `not_found` | YouTube Music 或播放开关未启用，或资源不存在 |
| `410 ytmusic_media_expired` | 媒体票据已过期或服务已重启，需重新取址 |
| `416 invalid_range` | 多段或格式错误的 `Range` 请求头 |
| `422 playback_format_unavailable` | 当前曲目没有所选封装格式（如指定 `m4a` 或 `opus` 但上游缺失） |
| `502 ytmusic_upstream_error` | 上游搜索、详情或媒体流读取失败，或上游地址校验未通过 |
| `503 ytmusic_unavailable` / `ytmusic_busy` | 独立服务或凭据未就绪，或达到上游并发上限 |
| `503 ytmusic_login_required` / `ytmusic_login_expired` | 上游触发机器人验证或 Cookie 失效，需在服务端重新导入 YouTube Cookie |
| `504 ytmusic_upstream_timeout` | 上游执行超时（45 秒） |

## 接口清单

| 操作 | 用途 | 通行证权限 | 写入确认 |
| --- | --- | --- | --- |
| `catalog.search` | 搜索 | 公开 | — |
| `catalog.track` | 歌曲详情 | 公开 | — |
| `catalog.video` | 视频详情 | 公开 | — |
| `catalog.album` | 专辑 | 公开 | — |
| `catalog.artist` | 歌手 | 公开 | — |
| `catalog.playlist` | 公开歌单 | 公开 | — |
| `discover.suggest` | 搜索联想 | 公开 | — |
| `track.lyrics` | 歌词 | 公开 | — |
| `playback.qualities` | 音质档位 | `music.play` | — |
| `playback.resolve` | 播放取址 | `music.play` | — |

## 服务方配置

### 1. 独立适配服务（`127.0.0.1:3203`）

使用 `ytmusicapi` 获取音乐资料，使用 `yt-dlp` 解析音频地址。独立服务默认监听 `127.0.0.1:3203`，由 `ytmusic-api.service` 管理，仅提供本机受保护的 Bearer 调用，没有公开互联网入口。

需要 Python 3.11+、`python3-venv` 和 Node.js 22+。第三方包安装在工作树外：

```bash
install -d /opt/ytmusic-api
python3 -m venv /opt/ytmusic-api/.venv
/opt/ytmusic-api/.venv/bin/pip install -r deploy/requirements-ytmusic.txt
install -m 644 tools/ytmusic-api/server.py /opt/ytmusic-api/server.py
install -m 644 tools/ytmusic-api/cookie_store.py /opt/ytmusic-api/cookie_store.py
install -m 644 deploy/ytmusic-api.service /etc/systemd/system/ytmusic-api.service
```

创建凭据文件（随机 32 字节以上十六进制密钥，不打印到终端；重复执行不覆盖已有凭据）：

```python
from pathlib import Path
import os
import secrets

directory = Path('/etc/currentmusic/ytmusic')
directory.mkdir(mode=0o700, parents=True, exist_ok=True)
for name, value in [('api-token', secrets.token_hex(32)), ('youtube-cookies', '')]:
    path = directory / name
    if not path.exists():
        fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        with os.fdopen(fd, 'w') as file:
            file.write(value)
```

```bash
systemctl daemon-reload
systemctl enable --now ytmusic-api.service
curl --fail http://127.0.0.1:3203/health
```

### 2. 流声引擎环境变量与 Nginx 代理

在 CurrentMusic 服务的受保护环境文件或 systemd drop-in 中配置：

```ini
CM_YTMUSIC_BASE=http://127.0.0.1:3203
CM_YTMUSIC_TOKEN_FILE=/etc/currentmusic/ytmusic/api-token
CM_YTMUSIC_PLAYBACK=1
CM_YTMUSIC_REQUIRE_LOGIN=0
```

`CM_YTMUSIC_BASE` 仅接受 `http://127.0.0.1:端口`；`CM_YTMUSIC_TOKEN_FILE` 必须保持 `0600` 权限，仅由服务账号可读。Nginx 通过 `/cm/ytmusic/media/` 转发至后端 `/ytmusic/media/`，关闭缓存、响应缓冲和访问日志（参考 `deploy/nginx.conf.example`）。

### 3. 配置 YouTube Cookie

当前支持一个由服务器管理员配置的 YouTube 账号。未配置 Cookie 时可正常搜索、查详情与歌词，匿名取流可能触发 YouTube 人机校验并返回 `503 ytmusic_login_required`。

在浏览器正常登录 YouTube 后，按 [yt-dlp Cookie 导出说明](https://github.com/yt-dlp/yt-dlp/wiki/Extractors#exporting-youtube-cookies)导出 Netscape 格式文件至仓库外路径并导入：

```bash
chmod 600 /安全路径/youtube-cookies.txt
python3 tools/ytmusic-api/configure-cookie.py /安全路径/youtube-cookies.txt --restart
```

导入器只保留未过期的 `youtube.com` / `music.youtube.com` Cookie，原子替换受保护的服务凭据并重启服务。配置后可请求 `GET /v1/session` 与 `GET /v1/stream?videoId=hpSrLjc5SMs&requireLogin=1`（带本地 `api-token`）确认登录取流通过。部分客户端另需 [PO Token](https://github.com/yt-dlp/yt-dlp/wiki/PO-Token-Guide)。

### 4. 依赖与许可

固定版本见 `deploy/requirements-ytmusic.txt`：[ytmusicapi](https://github.com/sigma67/ytmusicapi)（MIT）、[yt-dlp](https://github.com/yt-dlp/yt-dlp)（Unlicense）和 [yt-dlp-ejs](https://github.com/yt-dlp/ejs)（Unlicense AND MIT AND ISC）。它们在服务器独立虚拟环境安装，未将上游源码并入本仓库；第三方音乐、封面及账号内容不属于 CurrentMusic 的 MIT 许可。
