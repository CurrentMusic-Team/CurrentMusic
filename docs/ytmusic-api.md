# YouTube Music 独立 API

使用 `ytmusicapi` 获取音乐资料，使用 `yt-dlp` 解析音频地址。独立服务默认监听 `127.0.0.1:3203`，由 `ytmusic-api.service` 管理。它尚未接入 CurrentMusic Web 音乐源、`/cm` 网关或通行证，也没有公开互联网入口。

所有业务接口需要独立的 `Authorization: Bearer` 密钥；`/health` 只检查进程、版本与是否配置 Cookie。当前支持一个由服务器管理员配置的 YouTube 账号，不提供多用户登录 UI。没有 Cookie 时可以搜索和尝试匿名取流，要求登录的操作明确返回 `409`。

## 安装

需要 Python 3.11+、`python3-venv` 和 Node.js 22+。以下命令由服务器管理员执行，第三方包安装在工作树外。

```bash
install -d /opt/ytmusic-api
python3 -m venv /opt/ytmusic-api/.venv
/opt/ytmusic-api/.venv/bin/pip install -r deploy/requirements-ytmusic.txt
install -m 644 tools/ytmusic-api/server.py /opt/ytmusic-api/server.py
install -m 644 tools/ytmusic-api/cookie_store.py /opt/ytmusic-api/cookie_store.py
install -m 644 deploy/ytmusic-api.service /etc/systemd/system/ytmusic-api.service
```

创建凭据文件。密钥随机生成，不打印到终端；重复执行不会覆盖已有凭据。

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

服务通过 systemd `LoadCredential` 读取密钥和 Cookie，不在进程参数或日志里显示凭据。上游任务最多同时执行两个，每个任务在独立进程中运行，45 秒超时后终止。服务只接受歌曲或歌单 ID，不接受任意取流 URL。

## 接口

| GET 路径 | 参数 | 返回 |
| --- | --- | --- |
| `/health` | 无 | `ok`、`loginConfigured`、依赖版本；不代表上游或登录验证通过 |
| `/v1/search` | `q`，可选 `filter`、`limit` | `items`；filter 为 songs/videos/albums/artists/playlists，默认 songs |
| `/v1/song` | `videoId` | 歌曲 `details` 与 `playabilityStatus` |
| `/v1/stream` | `videoId`，可选 `requireLogin=1` | 临时 `url`、`expiresAt`、编码、封装、码率、时长和 `usedLoginCookies` |
| `/v1/lyrics` | `videoId` | `lyrics` 对象，没有歌词时为 null |
| `/v1/playlist` | `playlistId`，可选 `limit` | 歌单资料与曲目 |
| `/v1/session` | 无 | 通过上游账号接口验证后返回 `authenticated: true` |
| `/v1/library/playlists` | 可选 `limit` | 已登录账号的歌单 `items` |

`limit` 默认 20，范围 1–100。`videoId` 为 11 位 YouTube ID。返回 `usedLoginCookies: true` 只表示解析时携带了 Cookie，账号是否有效需要单独请求 `/v1/session` 确认。接口不返回登录 Cookie、授权请求头或原始上游错误。

本机调用示例，密钥由文件读取，不进入命令行参数：

```python
import json
from pathlib import Path
from urllib.parse import urlencode
from urllib.request import Request, urlopen

token = Path('/etc/currentmusic/ytmusic/api-token').read_text().strip()
query = urlencode({'q': 'Oasis Wonderwall', 'limit': 5})
request = Request('http://127.0.0.1:3203/v1/search?' + query,
                  headers={'Authorization': 'Bearer ' + token})
with urlopen(request, timeout=50) as response:
    print(json.load(response))
```

## 配置登录

在自己的浏览器正常登录 YouTube 后，按 [yt-dlp Cookie 导出说明](https://github.com/yt-dlp/yt-dlp/wiki/Extractors#exporting-youtube-cookies)导出 Netscape 格式文件，安全传到服务器的仓库外位置，然后执行：

```bash
chmod 600 /安全路径/youtube-cookies.txt
python3 tools/ytmusic-api/configure-cookie.py /安全路径/youtube-cookies.txt --restart
```

导入器只保留未过期的 `youtube.com` / `music.youtube.com` Cookie，原子替换受保护的服务凭据，随后重启服务。不要把 Cookie 文件放入公开工作树。服务每次在私有临时目录中复制 Cookie，供解析器更新，原始凭据保持不变。Cookie 失效后重新导入。

配置后先请求 `/v1/session` 验证登录，再以 `requireLogin=1` 请求 `/v1/stream`。只有完成这两项实际请求才能记录为登录取流通过。

## 播放与错误

音频 URL 有有效期，可能与解析服务器的网络出口绑定，应按需重新获取。浏览器直接播放还取决于网络和 CORS；本服务仅解析地址，不转发音频。账号、地区、歌曲可用性和 YouTube 风控均会影响结果，不保证一定返回 Premium 音质。

- `400 invalid_input`：ID、参数或 limit 无效。
- `401 unauthorized`：本地 API 密钥缺失或不匹配。
- `401 youtube_cookie_invalid_or_expired`：配置的 Cookie 缺少有效登录字段。
- `409 youtube_login_not_configured`：尚未配置 Cookie，但操作明确需要登录。
- `502 youtube_upstream_error`：YouTube 请求或流解析失败；没有泄露原始错误内容。
- `503 youtube_busy`：已有两个上游任务执行中；稍后重试。
- `504 youtube_upstream_timeout`：上游请求超时。

部分客户端还需 [PO Token](https://github.com/yt-dlp/yt-dlp/wiki/PO-Token-Guide)。本服务不安装额外 PO Token 插件；如果某些歌曲返回 403，需要按实际客户端配置后再次验证。频繁自动请求可能触发 YouTube 限流。

## 依赖与许可

固定版本见 `deploy/requirements-ytmusic.txt`：[ytmusicapi](https://github.com/sigma67/ytmusicapi)（MIT）、[yt-dlp](https://github.com/yt-dlp/yt-dlp)（Unlicense）和 [yt-dlp-ejs](https://github.com/yt-dlp/ejs)（Unlicense AND MIT AND ISC）。它们在服务器的独立环境安装，未把上游源码复制进本仓库；传递依赖保留各自许可。第三方音乐、封面及账号内容不属于 CurrentMusic 的 MIT 许可。
