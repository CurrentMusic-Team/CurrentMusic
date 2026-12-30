# API 调用与歌曲流量

管理员面板概览与文档站的「服务用量」使用同一份公开聚合数据。统计从服务首次启用采集时开始，开始前没有历史样本。时间按北京时间（UTC+08:00）划分，周从星期一开始。

- **API 调用次数**统计进入 CurrentMusic API 后端的 GET、HEAD、POST、PUT 和 DELETE，包括返回错误的请求。排除健康探测、用量统计和上报、Nginx 静态资源、站点入口、头像与挂件。由 CDN 缓存直接响应的请求未到达后端。API 调用保持全站汇总，不按平台拆分。
- **服务端兜底中转流量（实测）**统计 CurrentMusic 各平台服务端媒体代理实际写出的响应体字节，涵盖网易云音乐投屏（`/cm/cast/{id}`，含 Range 响应）以及 QQ 音乐、酷狗概念版、哔哩哔哩、YouTube Music、CurrentTV 影视等服务端媒体代理流。相同数据重新发送会再次累计。
- **服务端Cookie注入直连流量（估算）**由支持上报的 CurrentMusic 播放器依据已缓冲的不重叠音频时长估算。优先使用文件大小与时长，其次使用音源码率，缺少时按 320 kbps 估算。同一音源会话复用预取数据。新版 Web 播放器会排除上述服务端中转路径避免重复计数。缓存命中、重复下载、浏览器清除缓冲等情况会带来误差。独立下载器以及未实现上报的客户端不在覆盖范围内。

公开统计只提供聚合数值。直连上报只提交随机会话标识、累计字节数与可选平台标识，上报处理不会将账号 ID、曲目 ID 或音源地址写入统计表。

## 平台枚举

媒体流量按以下 7 个平台键拆分：

| `platform` | 显示名称 | 说明 |
| --- | --- | --- |
| `netease` | 网易云音乐 | 网易云投屏中转与直连估算 |
| `qqmusic` | QQ 音乐 | QQ 音乐媒体代理与直连估算 |
| `kugou` | 酷狗概念版 | 酷狗媒体代理与直连估算 |
| `bilibili` | 哔哩哔哩 | 哔哩哔哩清单/分片代理与直连估算 |
| `ytmusic` | YouTube Music | YouTube Music 音频代理与直连估算 |
| `currenttv` | CurrentTV 影视 | CurrentTV HLS 清单/分片代理 |
| `other` | 历史 / 未归类 | 分平台采集启用前的历史流量、未传 `platform` 的旧客户端上报或无法识别的外链音源 |

## GET /cm/usage

无需认证。响应包含 Unix 秒级时间戳 `generatedAt`、采集起点 `since`、时区 `timezone`、平台字典 `platforms`（`[{id, label}, ...]`）和 `periods`。其中 `periods` 对象有四个键。

| 键 | 当前统计周期 | 明细粒度 |
| --- | --- | --- |
| `year` | 今年 | 按月 |
| `month` | 本月 | 按日 |
| `week` | 本周 | 按日 |
| `day` | 今日 | 按小时 |

每个周期包含：

- `start`：起始 Unix 秒级时间戳。
- `total`：全站累计对象，含整数 `apiCalls`、`servedBytes`、`directEstimatedBytes`。歌曲流量合计为后两项之和。
- `platforms`：以全部平台键为索引的累计对象，每个平台含 `{servedBytes, directEstimatedBytes}`。分平台之和与 `total` 保持一致（历史差额自动补入 `other`）。
- `series`：按时间升序的明细数组。每项带时间戳 `t`、整数 `apiCalls`、`servedBytes`、`directEstimatedBytes`，以及稀疏对象 `platforms`（仅包含该时段有流量的平台键及其 `{servedBytes, directEstimatedBytes}`）。统计周期开始之前的数据不纳入该周期。

## POST /cm/usage/audio

需要登录 Bearer。请求体为 JSON，最大 256 字节。

```json
{"session":"0123456789abcdef0123456789abcdef","bytes":1048576,"platform":"netease"}
```

- `session`：为每段独立音频加载生成新的 32 位小写十六进制随机标识。
- `bytes`：累计估算字节整数，单会话上限 1 GiB。
- `platform`（可选）：取值为上表平台枚举之一。未传时默认归入 `other`，保持对旧客户端完全兼容；非法值返回 400。

服务端按照收到上报的时间计入增量，同一会话的重复或低值上报不会重复累计，且会话首次确定非 `other` 平台后后续递增上报保持该平台归属。去重记录在最后一次增量上报后保留约两天。成功返回 `{"ok":true}`。
