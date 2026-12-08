# QQ 音乐接口清单

上游版本为 `v3.3.6`。认证、入参、示例及能力对照见 [QQ 音乐接入指南](guide-qq-music-api.md)。

## 网易云形状兼容接口

| 方法 | 路径 | 认证 | 分类 / 上游查询参数 |
| --- | --- | --- | --- |
| GET | `/cm/qqmusic/search` | 公开 / 可选 Bearer + QQ 会话 | 按歌曲、歌手、专辑和歌单搜索 |
| GET | `/cm/qqmusic/song/detail` | 公开 | 按 QQ song MID 批量读取歌曲详情 |
| GET | `/cm/qqmusic/lyric` | 公开 | 读取归一化歌词、翻译和估算逐字轴 |
| GET | `/cm/qqmusic/album` | 公开 | 读取专辑资料和曲目 |
| GET | `/cm/qqmusic/artist` | 公开 | 读取歌手资料、作品及首屏专辑 |
| GET | `/cm/qqmusic/artist/albums` | 公开 | 分页读取歌手专辑 |
| GET | `/cm/qqmusic/playlist` | 公开 / 可选 Bearer + QQ 会话 | 读取歌单资料和曲目 |
| GET | `/cm/qqmusic/song/url` | Bearer + QQ 会话 | 按用户 QQ 会话获取完整播放地址 |

## 扫码与会话

| 方法 | 路径 | 认证 | 分类 / 上游查询参数 |
| --- | --- | --- | --- |
| GET | `/cm/qqmusic/login/channels` | 公开 | 发现扫码登录通道 |
| POST | `/cm/qqmusic/login/qr/key` | Bearer | 建立扫码登录 |
| POST | `/cm/qqmusic/login/qr/create` | Bearer | 创建二维码 |
| POST | `/cm/qqmusic/login/qr/check` | Bearer | 轮询扫码结果 |
| POST | `/cm/qqmusic/login/qr/cancel` | Bearer | 取消扫码 |
| GET | `/cm/qqmusic/login/status` | Bearer + QQ 会话 | 查询 QQ 会话状态 |
| POST | `/cm/qqmusic/login/refresh` | Bearer + QQ 会话 | 续期 QQ 会话 |
| POST | `/cm/qqmusic/logout` | Bearer + QQ 会话 + confirm=1 | 撤销 QQ 会话 |

## QQ Music API 原生业务接口

| 方法 | 路径 | 认证 | 分类 / 上游查询参数 |
| --- | --- | --- | --- |
| GET | `/cm/qqmusic/native/comment/count` | 公开 | Common · `id` |
| GET | `/cm/qqmusic/native/comment/hot` | 公开 | Common · `id`, `offset`, `limit` |
| GET | `/cm/qqmusic/native/comment/list` | 公开 | Common · `id`, `page`, `limit`, `cursor`, `biztype`, `cid`, `cmd`, `reqtype` |
| GET | `/cm/qqmusic/native/comment/new` | 公开 | Common · `id`, `offset`, `limit` |
| GET | `/cm/qqmusic/native/getAlbumInfo/{albummid?}` | 公开 | Album · `albummid` |
| GET | `/cm/qqmusic/native/getLyric/{songmid?}/{isFormat?}` | 公开 | Song · `songmid`, `isFormat`, `trans` |
| GET | `/cm/qqmusic/native/getMusicPlay/{songmid?}` | Bearer + QQ 会话 | Song · `songmid` |
| GET | `/cm/qqmusic/native/getSingerAlbum/{singermid?}/{limit?}/{page?}` | 公开 | Singer · `singermid`, `limit`, `page` |
| GET | `/cm/qqmusic/native/getSingerHotsong/{singermid?}/{limit?}/{page?}` | 公开 | Singer · `singermid`, `limit`, `page` |
| GET | `/cm/qqmusic/native/getSongInfo/{songmid?}/{songid?}` | 公开 | Song · `songmid`, `songid` |
| GET | `/cm/qqmusic/native/getSongListDetail/{disstid?}` | 公开 / 可选 Bearer + QQ 会话 | Song Lists · `disstid` |
| GET | `/cm/qqmusic/native/mv/detail` | 公开 | MV · `vid` |
| GET | `/cm/qqmusic/native/mv/list` | 公开 | MV · `area`, `version`, `offset`, `limit` |
| GET | `/cm/qqmusic/native/mv/url` | Bearer + QQ 会话 | MV · `vid` |
| GET | `/cm/qqmusic/native/radio/categories` | 公开 | Radio |
| GET | `/cm/qqmusic/native/radio/list` | Bearer + QQ 会话 | Recommend |
| GET | `/cm/qqmusic/native/radio/recommendation-modes` | Bearer + QQ 会话 | Recommend |
| GET | `/cm/qqmusic/native/radio/recommendation-tracks` | Bearer + QQ 会话 | Recommend · `id` |
| GET | `/cm/qqmusic/native/radio/tracks` | Bearer + QQ 会话 | Recommend · `id` |
| GET | `/cm/qqmusic/native/recommend/categories` | 公开 | Recommend |
| GET | `/cm/qqmusic/native/recommend/categories/all` | 公开 | Recommend |
| GET | `/cm/qqmusic/native/recommend/category-playlists` | 公开 | Recommend · `id`, `page`, `limit` |
| GET | `/cm/qqmusic/native/recommend/category-playlists/sorted` | 公开 | Recommend · `id`, `offset`, `limit`, `sortId` |
| GET | `/cm/qqmusic/native/recommend/feed` | Bearer + QQ 会话 | Recommend |
| GET | `/cm/qqmusic/native/recommend/new-albums` | 公开 | Recommend · `area`, `offset`, `limit` |
| GET | `/cm/qqmusic/native/recommend/new-songs` | 公开 | Recommend · `area` |
| GET | `/cm/qqmusic/native/recommend/playlists` | 公开 / 可选 Bearer + QQ 会话 | Recommend · `limit` |
| GET | `/cm/qqmusic/native/recommend/radar` | 公开 / 可选 Bearer + QQ 会话 | Recommend · `page` |
| GET | `/cm/qqmusic/native/recommend/toplist` | 公开 | Recommend · `id`, `period`, `offset`, `limit` |
| GET | `/cm/qqmusic/native/recommend/toplists` | 公开 | Recommend |
| GET | `/cm/qqmusic/native/search` | 公开 / 可选 Bearer + QQ 会话 | Search · `keyword`, `type`, `page`, `limit` |
| GET | `/cm/qqmusic/native/search/hot` | 公开 | Search |
| GET | `/cm/qqmusic/native/search/match` | 公开 | Search · `keyword` |
| GET | `/cm/qqmusic/native/search/suggest` | 公开 | Search · `keyword` |
| GET | `/cm/qqmusic/native/search/users` | Bearer + QQ 会话 | Search · `keyword`, `page`, `limit` |
| GET | `/cm/qqmusic/native/singer/detail` | 公开 | Singer · `mid` |
| GET | `/cm/qqmusic/native/singer/homepage` | 公开 | Singer · `mid` |
| GET | `/cm/qqmusic/native/singer/list` | 公开 | Singer · `area`, `sex`, `genre`, `index`, `offset`, `limit` |
| GET | `/cm/qqmusic/native/singer/mvs` | 公开 | Singer · `mid`, `offset`, `limit` |
| GET | `/cm/qqmusic/native/singer/similar` | 公开 | Singer · `mid` |
| GET | `/cm/qqmusic/native/singer/songs` | 公开 | Singer · `mid`, `offset`, `limit` |
| POST | `/cm/qqmusic/native/song/batch` | 公开 | Song |
| GET | `/cm/qqmusic/native/song/fav-count` | 公开 | Song · `ids` |
| GET | `/cm/qqmusic/native/song/labels` | 公开 | Song · `id` |
| GET | `/cm/qqmusic/native/song/mvs` | 公开 | MV · `id` |
| GET | `/cm/qqmusic/native/song/related-playlists` | Bearer + QQ 会话 | Song · `id` |
| GET | `/cm/qqmusic/native/song/replacement` | Bearer + QQ 会话 | Song · `mid` |
| GET | `/cm/qqmusic/native/song/similar` | Bearer + QQ 会话 | Song · `id` |
| GET | `/cm/qqmusic/native/song/versions` | 公开 | Song · `id`, `mid` |
| POST | `/cm/qqmusic/native/user/album/subscribe` | Bearer + QQ 会话 + confirm=1 | User |
| GET | `/cm/qqmusic/native/user/albums` | Bearer + QQ 会话 | User · `offset`, `limit` |
| GET | `/cm/qqmusic/native/user/blacklist` | Bearer + QQ 会话 | User · `type` |
| POST | `/cm/qqmusic/native/user/blacklist/add` | Bearer + QQ 会话 + confirm=1 | User |
| POST | `/cm/qqmusic/native/user/blacklist/remove` | Bearer + QQ 会话 + confirm=1 | User |
| GET | `/cm/qqmusic/native/user/blacklist/style-options` | Bearer + QQ 会话 | User · `songId` |
| GET | `/cm/qqmusic/native/user/cloud` | Bearer + QQ 会话 | User · `limit`, `offset` |
| GET | `/cm/qqmusic/native/user/daily-songs` | Bearer + QQ 会话 | User |
| GET | `/cm/qqmusic/native/user/daily-songs/history` | Bearer + QQ 会话 | User · `date` |
| GET | `/cm/qqmusic/native/user/daily-songs/history/dates` | Bearer + QQ 会话 | User |
| GET | `/cm/qqmusic/native/user/detail` | Bearer + QQ 会话 | User |
| GET | `/cm/qqmusic/native/user/guess-you-like` | Bearer + QQ 会话 | User |
| GET | `/cm/qqmusic/native/user/guess-you-like/modes` | Bearer + QQ 会话 | User |
| GET | `/cm/qqmusic/native/user/guess-you-like/tracks` | Bearer + QQ 会话 | User · `pool` |
| GET | `/cm/qqmusic/native/user/liked-songs` | Bearer + QQ 会话 | User · `offset`, `limit` |
| GET | `/cm/qqmusic/native/user/listening-rank` | Bearer + QQ 会话 | User · `range`, `date` |
| GET | `/cm/qqmusic/native/user/music-gene` | Bearer + QQ 会话 | User |
| GET | `/cm/qqmusic/native/user/personal-fm` | Bearer + QQ 会话 | User · `page` |
| GET | `/cm/qqmusic/native/user/playlist` | Bearer + QQ 会话 | User · `uid`, `favoriteOffset`, `playCount` |
| GET | `/cm/qqmusic/native/user/playlist-detail` | Bearer + QQ 会话 | User · `tid`, `dirid`, `offset`, `limit`, `playCount` |
| POST | `/cm/qqmusic/native/user/playlist/create` | Bearer + QQ 会话 + confirm=1 | User |
| POST | `/cm/qqmusic/native/user/playlist/delete` | Bearer + QQ 会话 + confirm=1 | User |
| POST | `/cm/qqmusic/native/user/playlist/rename` | Bearer + QQ 会话 + confirm=1 | User |
| POST | `/cm/qqmusic/native/user/playlist/subscribe` | Bearer + QQ 会话 + confirm=1 | User |
| POST | `/cm/qqmusic/native/user/playlist/tracks` | Bearer + QQ 会话 + confirm=1 | User |
| GET | `/cm/qqmusic/native/user/recommendation-preferences` | Bearer + QQ 会话 | User |
| POST | `/cm/qqmusic/native/user/recommendation-preferences/update` | Bearer + QQ 会话 + confirm=1 | User |
| POST | `/cm/qqmusic/native/user/song/like` | Bearer + QQ 会话 + confirm=1 | User |
| GET | `/cm/qqmusic/native/user/subscription-status` | Bearer + QQ 会话 | User · `type`, `ids` |
| GET | `/cm/qqmusic/native/user/vip` | Bearer + QQ 会话 | User |
