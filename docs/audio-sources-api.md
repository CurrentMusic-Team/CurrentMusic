# 自研音源导入与取链

支持自研音源导入的流声音乐 X 与 Web 客户端中，登录 CurrentMusic，打开「设置 → 音源与网络 → 从服务器导入」，选择「流声引擎」后点「导入并使用」。配置来自当前账号所在的 HTTPS 服务器。该音源已覆盖**网易云音乐**、**QQ 音乐**（服务端注入 Cookie，支持 SVIP 高阶音质）、**酷狗概念版**与 **YouTube Music**（含跨平台匹配兜底），歌词来源在客户端中另选。

> 如需第三方播放器完整接入曲库浏览与通行证授权，请参阅[外接音乐服务协议](music-service-api.md)。

## 音源目录

`GET /cm/audio-sources` 使用 CurrentMusic 登录会话的 `Authorization: Bearer` 请求头。

```json
{
  "version": 1,
  "sources": [
    {
      "id": "currentmusic-engine",
      "name": "流声引擎",
      "platforms": ["netease", "qqmusic", "kugou", "ytmusic"]
    }
  ]
}
```

`version` 保持为 `1`，与旧版客户端向后兼容。v1 的音源 ID 使用小写 ASCII 字母、数字和连字符，以字母开头，最长 64 字符。`platforms` 按服务端当前实际启用的播放能力动态返回：

- `netease`：始终包含，提供网易云曲库取链；
- `qqmusic`：服务端启用 `CM_QQ_PLAYBACK=1` 且配置本机 `CM_QQ_PLAYBACK_BASE`（由上游服务独立注入 QQ Cookie）时包含，详见[QQ 音乐接入](qq-music-api.md)；
- `kugou`：服务端启用 `CM_KUGOU_PLAYBACK=1` 且配置酷狗会话时包含，详见[酷狗概念版 API](kugou-concept-api.md)；
- `ytmusic`：服务端启用 `CM_YTMUSIC_PLAYBACK=1` 且配置本地适配服务时包含，详见[YouTube Music API](ytmusic-api.md)。

客户端校验版本与支持的平台，用户确认后按账号与服务器保存配置。旧服务器返回 `404` 时提示暂不支持音源导入。

## 音源取链

从目录取得音源 ID 后，客户端使用同一服务器和登录会话请求 `GET /cm/audio-sources/{sourceId}/resolve`。请求禁止重定向。媒体 URL 用于播放，客户端只向 CurrentMusic API 发送登录会话。

### 通用参数

| 查询参数 | 说明 |
| --- | --- |
| `platform` | 可选，目标音源平台：`netease`（默认）、`qqmusic`、`kugou`、`ytmusic` |

### 网易云音乐（`platform=netease` 或省略）

| 查询参数 | 说明 |
| --- | --- |
| `id` | 必填，网易云歌曲 ID |
| `level` | 默认 `auto`，接受现有网易云取链音质值 |
| `refresh` | 传 `1` 时请求换线或刷新播放地址 |
| `supportsDolby` | 支持杜比的设备在自动音质下传 `1` |
| `supportsVivid` | 默认启用臻音全景声，传 `0` 跳过该档 |

```sh
curl -H "Authorization: Bearer ${CURRENTMUSIC_TOKEN}" \
  'https://music.20110208.xyz/cm/audio-sources/currentmusic-engine/resolve?id=12345&level=auto&supportsDolby=1'
```

自动音质优先尝试客户端支持的杜比全景声，随后默认尝试臻音全景声。成功响应沿用[网易云播放取链](playback-sources.md)的 `url`、实际 `level`、`type` 和音频信息。

### QQ 音乐（`platform=qqmusic`）

Cookie **完全由服务端注入**（客户端只需携带 CurrentMusic Bearer，不传递也不接收任何 QQ Cookie、`vkey` 或 `uin`），支持**song MID 直连**与**跨平台元数据匹配兜底**两种模式：

| 查询参数 | 说明 |
| --- | --- |
| `id` | 直连模式：QQ 音乐 song MID（1–64 位字母或数字）；省略时进入跨平台元数据匹配模式 |
| `title` | 匹配模式必填：歌曲名称（1–200 字符） |
| `artist` | 匹配模式可选：歌手名称（最多 200 字符） |
| `durationMs` | 匹配模式可选：期望时长（毫秒整数），用于剔除试听与时长偏差过大的版本 |
| `level` / `quality` | 默认 `auto`；完整对齐 QQ 音乐 11 大类音质（14 个细分档位）：`dolby`、`360ra`、`dtsx`、`master`、`atmos`、`atmos2`、`hires`、`lossless`、`ogg320`、`exhigh`、`ogg192`、`nac`、`standard`、`m4a` |
| `supportsDolby` / `supports360ra` / `supportsDtsX` | 仅 `level=auto`（及空间音质向下顺位回退）生效，默认 `0`；分别声明设备支持杜比全景声（E-AC-3/AC-4）、360 Reality Audio（MPEG-H `mhm1`）、DTS:X 解码 |
| `strict` | 默认 `0`（缺失时按官方顺序自动顺位降级，保证可播放）；传 `1` 时仅探测指定档位，缺失返回 `403 playback_unavailable` |
| `refresh` / `proxy` | 可选，传 `1` 时跳过直连、强制返回同源 `/cm/qqmusic/media/<ticket>` 代理地址（用于直连失败或卡顿回退） |

音质档位说明：

| `level` / `quality` | 上游 `jsososo` `type` | 封装与编码 | 说明 |
| --- | --- | --- | --- |
| `auto` | 按序降级 | 自适应 | 默认依次尝试 `master → atmos → atmos2 → hires → lossless → ogg320 → exhigh → ogg192 → standard → m4a`（不含 `nac`）；按设备能力依次前置 `dolby`、`360ra`、`dtsx` |
| `dolby` | `dolby` | MP4 (`D003`→`D002`→`D001` E-AC-3；`D008`→`D004` AC-4) | 杜比全景声（SVIP，需设备或软解支持） |
| `360ra` | `360ra` | MP4 (`RA04`→`RA03`→`RA02`→`RA01` / `mhm1`) | 360 Reality Audio（SVIP，MPEG-H 3D Audio） |
| `dtsx` | `dtsx` | MP4 (`DT03` / `dtsx`) | DTS:X 5.1（SVIP，需设备支持 DTS:X 解码） |
| `master` | `master` | FLAC (`AI00`) | 臻品母带 4.0（SVIP，最高 24-bit/192 kHz） |
| `atmos` | `atmos` | FLAC/OGG (`Q001` 5.1 / `Q003` 7.1.4 / `Q005` 9.1.6) | 臻品全景声 4.0（SVIP） |
| `atmos2` | `atmos2` | FLAC (`Q000`) | 臻品音质 2.0（SVIP） |
| `hires` | `hires` | FLAC (`RS01`) | Hi-Res 无损（SVIP，最高 24-bit/192 kHz） |
| `lossless` | `flac` | FLAC (`F000`) | SQ 无损 FLAC |
| `ogg320` | `ogg320` | OGG (`O800`) | HQ 高品质 OGG 320k |
| `exhigh` | `320` | MP3 (`M800`) | HQ 高品质 MP3 320k |
| `ogg192` | `ogg192` | OGG (`O600`) | OGG 192k |
| `nac` | `nac` | NAC (`TL01` / `NAC_`) | NAC 品质（腾讯自研 AICodec，仅显式请求时返回） |
| `standard` | `128` | MP3 (`M500`) | 标准 128k MP3（缺失时回退 `m4a`） |
| `m4a` | `m4a` | M4A (`C400`) | 标准 96k AAC |

```sh
# 1) 直传 QQ song MID（请求臻品母带）
curl -H "Authorization: Bearer ${CURRENTMUSIC_TOKEN}" \
  'https://music.20110208.xyz/cm/audio-sources/currentmusic-engine/resolve?platform=qqmusic&id=004UgE7o1Gvsui&level=master'

# 2) 按歌曲元数据跨平台匹配
curl -G -H "Authorization: Bearer ${CURRENTMUSIC_TOKEN}" \
  --data-urlencode 'platform=qqmusic' \
  --data-urlencode 'title=Reply' \
  --data-urlencode 'artist=livetune' \
  'https://music.20110208.xyz/cm/audio-sources/currentmusic-engine/resolve'
```

启用服务端直连开关（`CM_QQ_PLAYBACK_DIRECT=1`）时，站内接口会先对白名单 QQ HTTPS CDN 域执行 `Range` 探活：成功则返回 `delivery: "direct"`、`host`、主直连 `url` 及备用短期代理地址 `proxyUrl`（`/cm/qqmusic/media/<ticket>`），客户端播放出错可零往返切回 `proxyUrl` 或携带 `refresh=1` 强制走代理；探活失败、超出单用户直连频控、音质不在 `CM_QQ_PLAYBACK_DIRECT_TIERS` 白名单或关闭直连开关时，自动返回 `delivery: "proxy"` 与同源代理地址。外接 Passport 接口 `/cm/music-service/v1/playback.resolve` 与 MV 始终保持纯代理，所有响应均为 `Cache-Control: no-store`。响应包含 `url`、`delivery`、`host`、`proxyUrl`（仅直连命中时）、`level`（直连为实际档位，匹配模式为 `matched`）、`quality`、`requestedLevel`、`type`/`format`、`br`/`bitrate`、`size`、`durationMs`、`expi`/`expiresIn`、`provider: "qqmusic"`、`source: "currentmusic-engine:qqmusic"`、`sourceId`；匹配模式额外附带 `matchSource: "qqmusic"`、`sourceTitle` 与 `expectedDurationMs`。

### 酷狗概念版（`platform=kugou`）

支持**曲目 ID/哈希直连**与**跨平台元数据匹配兜底**两种模式：

| 查询参数 | 说明 |
| --- | --- |
| `id` | 直连模式：酷狗曲目 ID（`<32位十六进制哈希>-<albumAudioId>`）、32 位十六进制录音哈希或正整数 `albumAudioId`；省略时进入跨平台元数据匹配模式 |
| `title` | 匹配模式必填：歌曲名称（1–200 字符） |
| `artist` | 匹配模式可选：歌手名称（最多 200 字符） |
| `durationMs` | 匹配模式可选：期望时长（毫秒整数），用于剔除试听与时长偏差过大的版本 |
| `level` / `quality` | 默认 `auto`（依次尝试 `lossless` → `exhigh` → `standard`），或指定 `standard`、`exhigh`、`lossless` |

```sh
# 1) 直传酷狗曲目 ID / 哈希
curl -H "Authorization: Bearer ${CURRENTMUSIC_TOKEN}" \
  'https://music.20110208.xyz/cm/audio-sources/currentmusic-engine/resolve?platform=kugou&id=<32位哈希>-<albumAudioId>&level=auto'

# 2) 按歌曲元数据跨平台匹配
curl -G -H "Authorization: Bearer ${CURRENTMUSIC_TOKEN}" \
  --data-urlencode 'platform=kugou' \
  --data-urlencode 'title=Wonderwall' \
  --data-urlencode 'artist=Oasis' \
  --data-urlencode 'durationMs=258000' \
  'https://music.20110208.xyz/cm/audio-sources/currentmusic-engine/resolve'
```

成功返回短期 HTTPS 代理媒体地址（`/cm/kugou/media/<ticket>`），响应包含 `url`、`level`（直连为实际音质，匹配模式为 `matched`）、`quality`、`type`/`format`、`br`/`bitrate`、`expi`/`expiresIn`、`provider: "kugou"`、`source: "currentmusic-engine:kugou"`；匹配模式额外附带 `matchSource: "kugou"`、`sourceId`、`sourceTitle`、`durationMs` 与 `expectedDurationMs`。

### YouTube Music（`platform=ytmusic`）

支持**视频 ID 直连**与**跨平台元数据匹配兜底**两种模式：

| 查询参数 | 说明 |
| --- | --- |
| `id` | 直连模式：11 位 YouTube 视频 ID；省略时进入跨平台元数据匹配模式 |
| `title` | 匹配模式必填：歌曲名称（1–200 字符） |
| `artist` | 匹配模式可选：歌手名称（最多 200 字符） |
| `durationMs` | 匹配模式可选：期望时长（毫秒整数），用于剔除试听与时长偏差过大的版本 |
| `level` / `quality` | 默认 `auto`，可选 `high`（兼容别名 `exhigh`）、`standard` |
| `format` | 默认 `auto`，可选 `opus`、`m4a` |

```sh
# 1) 直传 11 位 videoId
curl -H "Authorization: Bearer ${CURRENTMUSIC_TOKEN}" \
  'https://music.20110208.xyz/cm/audio-sources/currentmusic-engine/resolve?platform=ytmusic&id=hpSrLjc5SMs&level=auto'

# 2) 按歌曲元数据跨平台匹配
curl -G -H "Authorization: Bearer ${CURRENTMUSIC_TOKEN}" \
  --data-urlencode 'platform=ytmusic' \
  --data-urlencode 'title=Wonderwall' \
  --data-urlencode 'artist=Oasis' \
  --data-urlencode 'durationMs=258000' \
  'https://music.20110208.xyz/cm/audio-sources/currentmusic-engine/resolve'
```

成功返回短期 HTTPS 代理媒体地址（`/cm/ytmusic/media/<ticket>`），响应包含 `url`、`level`（直连为 `high`/`standard`，匹配模式为 `matched`）、`quality`、`type`/`format`、`codec`、`br`/`bitrate`、`durationMs`、`expi`/`expiresIn`、`provider: "ytmusic"`、`source: "currentmusic-engine:ytmusic"`、`sourceId`；匹配模式额外附带 `matchSource: "ytmusic"`、`sourceTitle` 与 `expectedDurationMs`。

## 响应头与错误码

两个接口均返回 `Cache-Control: no-store`。常见错误如下：

| HTTP / `code` | 说明 |
| --- | --- |
| `400 invalid_input` | 歌曲 ID、平台名、音质、封装格式或匹配元数据无效 |
| `401` | 缺少或使用了无效的 CurrentMusic 登录会话 |
| `403 account_access_restricted` | 当前账号的播放权限已被限制 |
| `403 playback_unavailable` | 酷狗或 QQ 音乐该曲目或所选音质档位不可用（试听、无版权或校验未通过） |
| `404 unsupported_operation` / `not_found` | 未注册的音源、服务端未启用对应平台，或目标资源不存在 |
| `410 qq_media_expired` | QQ 音乐服务端代理媒体票据已过期，请重新取址 |
| `422 playback_format_unavailable` | YouTube Music 当前曲目没有所选封装格式 |
| `429` | 请求频率超限 |
| `502 playback_match_failed` / `*_upstream_error` | 解析或匹配不到经过校验的音频，或上游服务异常 |
| `503 qq_session_unavailable` / `qq_catalog_unavailable` / `kugou_session_unavailable` / `ytmusic_login_required` / `ytmusic_unavailable` | 服务端对应平台会话、曲库或适配服务未就绪 |
