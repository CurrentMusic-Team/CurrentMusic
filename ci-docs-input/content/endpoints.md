# 接口完整索引

从实际路由自动构建；路径占位符按各接口业务解释。

| 方法 | 路径 | 分类 |
| --- | --- | --- |
| GET | [`/cm/currenttv/capabilities`](backend-0.md) | CurrentTV 影视 |
| GET | [`/cm/currenttv/media/{ticket}/{index}`](backend-0.md) | CurrentTV 影视 |
| HEAD | [`/cm/currenttv/media/{ticket}/{index}`](backend-0.md) | CurrentTV 影视 |
| POST | [`/cm/currenttv/v1/{operation}`](backend-0.md) | CurrentTV 影视 |
| GET | [`/cm/ytmusic/capabilities`](backend-1.md) | YouTube Music |
| GET | [`/cm/ytmusic/media/{ticket}`](backend-1.md) | YouTube Music |
| HEAD | [`/cm/ytmusic/media/{ticket}`](backend-1.md) | YouTube Music |
| POST | [`/cm/ytmusic/v1/{operation}`](backend-1.md) | YouTube Music |
| GET | [`/cm/rooms`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms`](backend-2.md) | 一起听房间 |
| GET | [`/cm/rooms/search`](backend-2.md) | 一起听房间 |
| DELETE | [`/cm/rooms/{id}`](backend-2.md) | 一起听房间 |
| GET | [`/cm/rooms/{id}`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms/{id}/admins`](backend-2.md) | 一起听房间 |
| GET | [`/cm/rooms/{id}/bans`](backend-2.md) | 一起听房间 |
| DELETE | [`/cm/rooms/{id}/bans/{id2}`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms/{id}/close`](backend-2.md) | 一起听房间 |
| GET | [`/cm/rooms/{id}/events`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms/{id}/heartbeat`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms/{id}/join`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms/{id}/kick`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms/{id}/leave`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms/{id}/next`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms/{id}/pause`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms/{id}/play`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms/{id}/prev`](backend-2.md) | 一起听房间 |
| GET | [`/cm/rooms/{id}/queue`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms/{id}/queue`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms/{id}/queue/reorder`](backend-2.md) | 一起听房间 |
| DELETE | [`/cm/rooms/{id}/queue/{id2}`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms/{id}/queue/{id2}/approve`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms/{id}/queue/{id2}/reject`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms/{id}/reopen`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms/{id}/seek`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms/{id}/settings`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms/{id}/stream/member`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms/{id}/stream/renew`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms/{id}/sync`](backend-2.md) | 一起听房间 |
| POST | [`/cm/rooms/{id}/transfer`](backend-2.md) | 一起听房间 |
| GET | [`/cm/profile`](backend-3.md) | 个人资料 |
| PUT | [`/cm/profile`](backend-3.md) | 个人资料 |
| PUT | [`/cm/profile/avatar`](backend-3.md) | 个人资料 |
| DELETE | [`/cm/profile/banner`](backend-3.md) | 个人资料 |
| PUT | [`/cm/profile/banner`](backend-3.md) | 个人资料 |
| GET | [`/cm/profile/comment-blocks`](backend-3.md) | 个人资料 |
| DELETE | [`/cm/profile/comment-blocks/{id}`](backend-3.md) | 个人资料 |
| PUT | [`/cm/profile/comment-blocks/{id}`](backend-3.md) | 个人资料 |
| PUT | [`/cm/profile/email`](backend-3.md) | 个人资料 |
| POST | [`/cm/profile/email/code`](backend-3.md) | 个人资料 |
| PUT | [`/cm/profile/password`](backend-3.md) | 个人资料 |
| POST | [`/cm/profile/password/code`](backend-3.md) | 个人资料 |
| GET | [`/cm/profile/{id}`](backend-3.md) | 个人资料 |
| GET | [`/cm/announcements`](backend-4.md) | 公告 |
| POST | [`/cm/announcements`](backend-4.md) | 公告 |
| DELETE | [`/cm/announcements/{id}`](backend-4.md) | 公告 |
| PATCH | [`/cm/announcements/{id}`](backend-4.md) | 公告 |
| PUT | [`/cm/announcements/{id}`](backend-4.md) | 公告 |
| POST | [`/cm/announcements/{id}/pin`](backend-4.md) | 公告 |
| POST | [`/cm/announcements/{id}/restore`](backend-4.md) | 公告 |
| GET | [`/cm/share/aggregate/playlist/{id}`](backend-5.md) | 分享 |
| GET | [`/cm/share/aggregate/playlist/{id}/image`](backend-5.md) | 分享 |
| GET | [`/cm/share/album/{id}`](backend-5.md) | 分享 |
| GET | [`/cm/share/album/{id}/image`](backend-5.md) | 分享 |
| GET | [`/cm/share/artist/{id}`](backend-5.md) | 分享 |
| GET | [`/cm/share/artist/{id}/image`](backend-5.md) | 分享 |
| GET | [`/cm/share/kugou/album/{id}`](backend-5.md) | 分享 |
| GET | [`/cm/share/kugou/album/{id}/image`](backend-5.md) | 分享 |
| GET | [`/cm/share/kugou/artist/{id}`](backend-5.md) | 分享 |
| GET | [`/cm/share/kugou/artist/{id}/image`](backend-5.md) | 分享 |
| GET | [`/cm/share/kugou/playlist/{id}`](backend-5.md) | 分享 |
| GET | [`/cm/share/kugou/playlist/{id}/image`](backend-5.md) | 分享 |
| GET | [`/cm/share/kugou/song/{id}`](backend-5.md) | 分享 |
| GET | [`/cm/share/kugou/song/{id}/image`](backend-5.md) | 分享 |
| GET | [`/cm/share/local-playlist/{id}`](backend-5.md) | 分享 |
| GET | [`/cm/share/local-playlist/{id}/image`](backend-5.md) | 分享 |
| GET | [`/cm/share/playlist/{id}`](backend-5.md) | 分享 |
| GET | [`/cm/share/playlist/{id}/image`](backend-5.md) | 分享 |
| GET | [`/cm/share/song/{id}`](backend-5.md) | 分享 |
| GET | [`/cm/share/song/{id}/image`](backend-5.md) | 分享 |
| GET | [`/cm/posts`](backend-6.md) | 动态 |
| POST | [`/cm/posts`](backend-6.md) | 动态 |
| DELETE | [`/cm/posts/comments/{id}`](backend-6.md) | 动态 |
| DELETE | [`/cm/posts/{id}`](backend-6.md) | 动态 |
| GET | [`/cm/posts/{id}`](backend-6.md) | 动态 |
| GET | [`/cm/posts/{id}/comments`](backend-6.md) | 动态 |
| POST | [`/cm/posts/{id}/comments`](backend-6.md) | 动态 |
| POST | [`/cm/posts/{id}/like`](backend-6.md) | 动态 |
| GET | [`/cm/bilibili/capabilities`](backend-7.md) | 哔哩哔哩 |
| GET | [`/cm/bilibili/lyrics`](backend-7.md) | 哔哩哔哩 |
| GET | [`/cm/bilibili/media/{id}`](backend-7.md) | 哔哩哔哩 |
| POST | [`/cm/bilibili/v1/{id}`](backend-7.md) | 哔哩哔哩 |
| GET | [`/cm/music-service/connect`](backend-8.md) | 外接音乐服务 |
| GET | [`/cm/music-service/descriptor`](backend-8.md) | 外接音乐服务 |
| POST | [`/cm/music-service/v1/{operation}`](backend-8.md) | 外接音乐服务 |
| GET | [`/cm/decorations`](backend-9.md) | 头像挂件 |
| PUT | [`/cm/decorations/mine`](backend-9.md) | 头像挂件 |
| GET | [`/cm/decorations/scales`](backend-9.md) | 头像挂件 |
| GET | [`/cm/audio-sources`](backend-10.md) | 客户端与资源 |
| GET | [`/cm/audio-sources/currentmusic-engine/resolve`](backend-10.md) | 客户端与资源 |
| GET | [`/cm/badges/powered-by.svg`](backend-10.md) | 客户端与资源 |
| GET | [`/cm/cast/{id}`](backend-10.md) | 客户端与资源 |
| GET | [`/cm/cast/{id}.lrc`](backend-10.md) | 客户端与资源 |
| GET | [`/cm/download/latest`](backend-10.md) | 客户端与资源 |
| GET | [`/cm/download/{filename}`](backend-10.md) | 客户端与资源 |
| GET | [`/cm/lx/kugou/url`](backend-10.md) | 客户端与资源 |
| GET | [`/cm/lx/shared`](backend-10.md) | 客户端与资源 |
| POST | [`/cm/lx/shared`](backend-10.md) | 客户端与资源 |
| POST | [`/cm/lx/shared/{id}/delete`](backend-10.md) | 客户端与资源 |
| POST | [`/cm/lx/shared/{id}/revoke`](backend-10.md) | 客户端与资源 |
| GET | [`/cm/lx/source.js`](backend-10.md) | 客户端与资源 |
| HEAD | [`/cm/lx/source.js`](backend-10.md) | 客户端与资源 |
| DELETE | [`/cm/lx/token`](backend-10.md) | 客户端与资源 |
| GET | [`/cm/lx/token`](backend-10.md) | 客户端与资源 |
| POST | [`/cm/lx/token`](backend-10.md) | 客户端与资源 |
| POST | [`/cm/lx/token/rotate`](backend-10.md) | 客户端与资源 |
| GET | [`/cm/x/download/latest`](backend-10.md) | 客户端与资源 |
| GET | [`/cm/x/download/{filename}`](backend-10.md) | 客户端与资源 |
| GET | [`/cm/x/releases`](backend-10.md) | 客户端与资源 |
| GET | [`/cm/x/version/latest`](backend-10.md) | 客户端与资源 |
| GET | [`/cm/artists/followed`](backend-11.md) | 平台与其他接口 |
| POST | [`/cm/artists/{id}/follow`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/avatar/{filename}`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/bootstrap`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/console`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/daily`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/decor/{id}`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/decor/{id}.apng`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/decor/{id}.gif`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/decor/{id}.png`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/developer`](backend-11.md) | 平台与其他接口 |
| POST | [`/cm/donation`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/donation/info`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/donation/qr`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/donation/qr/{recipientId}/{paymentMethod}`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/health`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/img`](backend-11.md) | 平台与其他接口 |
| POST | [`/cm/meta`](backend-11.md) | 平台与其他接口 |
| POST | [`/cm/qqmusic/login/qr/key`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/song/chorus`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/song/qualities`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/song/versions`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/song/wiki`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/spatial/av3a/assets/{id}`](backend-11.md) | 平台与其他接口 |
| HEAD | [`/cm/spatial/av3a/assets/{id}`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/spatial/av3a/capabilities`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/station`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/station/api-catalog`](backend-11.md) | 平台与其他接口 |
| GET | [`/cm/version/latest`](backend-11.md) | 平台与其他接口 |
| DELETE | [`/cm/search/history`](backend-12.md) | 搜索历史 |
| GET | [`/cm/search/history`](backend-12.md) | 搜索历史 |
| POST | [`/cm/search/history`](backend-12.md) | 搜索历史 |
| POST | [`/cm/search/history/import`](backend-12.md) | 搜索历史 |
| GET | [`/cm/plays/recent`](backend-13.md) | 播放历史 |
| POST | [`/cm/plays/{id}`](backend-13.md) | 播放历史 |
| GET | [`/cm/favs/mine`](backend-14.md) | 收藏与红心 |
| GET | [`/cm/likes/count`](backend-14.md) | 收藏与红心 |
| GET | [`/cm/likes/mine`](backend-14.md) | 收藏与红心 |
| POST | [`/cm/likes/{id}`](backend-14.md) | 收藏与红心 |
| GET | [`/cm/status/email/unsubscribe`](backend-15.md) | 服务状态邮件 |
| POST | [`/cm/status/email/unsubscribe`](backend-15.md) | 服务状态邮件 |
| GET | [`/cm/usage`](backend-16.md) | 服务用量 |
| POST | [`/cm/usage/audio`](backend-16.md) | 服务用量 |
| GET | [`/cm/playlists`](backend-17.md) | 歌单 |
| POST | [`/cm/playlists`](backend-17.md) | 歌单 |
| DELETE | [`/cm/playlists/{id}`](backend-17.md) | 歌单 |
| GET | [`/cm/playlists/{id}`](backend-17.md) | 歌单 |
| PUT | [`/cm/playlists/{id}`](backend-17.md) | 歌单 |
| DELETE | [`/cm/playlists/{id}/tracks`](backend-17.md) | 歌单 |
| POST | [`/cm/playlists/{id}/tracks`](backend-17.md) | 歌单 |
| GET | [`/cm/levels/progress`](backend-18.md) | 用户与社交 |
| GET | [`/cm/levels/rules`](backend-18.md) | 用户与社交 |
| GET | [`/cm/levels/trial`](backend-18.md) | 用户与社交 |
| POST | [`/cm/levels/trial`](backend-18.md) | 用户与社交 |
| GET | [`/cm/social/conversations`](backend-18.md) | 用户与社交 |
| GET | [`/cm/social/conversations/1`](backend-18.md) | 用户与社交 |
| GET | [`/cm/users/square`](backend-18.md) | 用户与社交 |
| GET | [`/cm/users/{id}/banner`](backend-18.md) | 用户与社交 |
| HEAD | [`/cm/users/{id}/banner`](backend-18.md) | 用户与社交 |
| GET | [`/cm/users/{id}/profile`](backend-18.md) | 用户与社交 |
| GET | [`/cm/roaming/catalog`](backend-19.md) | 私人漫游 |
| POST | [`/cm/roaming/songs`](backend-19.md) | 私人漫游 |
| POST | [`/cm/roaming/trash`](backend-19.md) | 私人漫游 |
| GET | [`/cm/admin/access/me`](backend-20.md) | 管理接口 |
| GET | [`/cm/admin/access/users/{uid}`](backend-20.md) | 管理接口 |
| PUT | [`/cm/admin/access/users/{uid}`](backend-20.md) | 管理接口 |
| GET | [`/cm/admin/ai`](backend-20.md) | 管理接口 |
| POST | [`/cm/admin/ai`](backend-20.md) | 管理接口 |
| GET | [`/cm/admin/ai/history`](backend-20.md) | 管理接口 |
| POST | [`/cm/admin/ai/test`](backend-20.md) | 管理接口 |
| GET | [`/cm/admin/announcements`](backend-20.md) | 管理接口 |
| POST | [`/cm/admin/cache/clear`](backend-20.md) | 管理接口 |
| GET | [`/cm/admin/clients`](backend-20.md) | 管理接口 |
| GET | [`/cm/admin/donations`](backend-20.md) | 管理接口 |
| POST | [`/cm/admin/donations`](backend-20.md) | 管理接口 |
| DELETE | [`/cm/admin/donations/{id}`](backend-20.md) | 管理接口 |
| GET | [`/cm/admin/feedback/attachments/{id}`](backend-20.md) | 管理接口 |
| GET | [`/cm/admin/feedback/diagnostics/{id}`](backend-20.md) | 管理接口 |
| GET | [`/cm/admin/feedback/media/{id}`](backend-20.md) | 管理接口 |
| GET | [`/cm/admin/overview`](backend-20.md) | 管理接口 |
| GET | [`/cm/admin/sessions`](backend-20.md) | 管理接口 |
| GET | [`/cm/admin/status/events`](backend-20.md) | 管理接口 |
| POST | [`/cm/admin/status/events`](backend-20.md) | 管理接口 |
| DELETE | [`/cm/admin/status/events/{id}`](backend-20.md) | 管理接口 |
| GET | [`/cm/admin/status/events/{id}`](backend-20.md) | 管理接口 |
| PUT | [`/cm/admin/status/events/{id}`](backend-20.md) | 管理接口 |
| POST | [`/cm/admin/status/events/{id}/publish`](backend-20.md) | 管理接口 |
| POST | [`/cm/admin/status/events/{id}/restore`](backend-20.md) | 管理接口 |
| POST | [`/cm/admin/status/events/{id}/updates`](backend-20.md) | 管理接口 |
| GET | [`/cm/admin/traffic`](backend-20.md) | 管理接口 |
| GET | [`/cm/admin/users`](backend-20.md) | 管理接口 |
| POST | [`/cm/admin/users/{id}/admin`](backend-20.md) | 管理接口 |
| POST | [`/cm/admin/users/{id}/disable`](backend-20.md) | 管理接口 |
| POST | [`/cm/admin/users/{id}/kick`](backend-20.md) | 管理接口 |
| POST | [`/cm/admin/users/{id}/owner`](backend-20.md) | 管理接口 |
| POST | [`/cm/admin/users/{id}/password`](backend-20.md) | 管理接口 |
| POST | [`/cm/admin/users/{id}/progression`](backend-20.md) | 管理接口 |
| POST | [`/cm/admin/users/{id}/super`](backend-20.md) | 管理接口 |
| POST | [`/cm/admin/users/{id}/title`](backend-20.md) | 管理接口 |
| GET | [`/cm/network/docs`](backend-21.md) | 线路测速 |
| GET | [`/cm/network/lines`](backend-21.md) | 线路测速 |
| GET | [`/cm/network/probe`](backend-21.md) | 线路测速 |
| DELETE | [`/cm/ncmbind`](backend-22.md) | 网易云绑定与同步 |
| GET | [`/cm/ncmbind`](backend-22.md) | 网易云绑定与同步 |
| GET | [`/cm/ncmbind/collection`](backend-22.md) | 网易云绑定与同步 |
| POST | [`/cm/ncmbind/collection`](backend-22.md) | 网易云绑定与同步 |
| POST | [`/cm/ncmbind/comment-like/{id}`](backend-22.md) | 网易云绑定与同步 |
| DELETE | [`/cm/ncmbind/comment/{id}`](backend-22.md) | 网易云绑定与同步 |
| POST | [`/cm/ncmbind/comment/{id}`](backend-22.md) | 网易云绑定与同步 |
| POST | [`/cm/ncmbind/import`](backend-22.md) | 网易云绑定与同步 |
| POST | [`/cm/ncmbind/like/{id}`](backend-22.md) | 网易云绑定与同步 |
| GET | [`/cm/ncmbind/likelist`](backend-22.md) | 网易云绑定与同步 |
| GET | [`/cm/ncmbind/live`](backend-22.md) | 网易云绑定与同步 |
| POST | [`/cm/ncmbind/phone/code`](backend-22.md) | 网易云绑定与同步 |
| POST | [`/cm/ncmbind/phone/login`](backend-22.md) | 网易云绑定与同步 |
| GET | [`/cm/ncmbind/qr/check`](backend-22.md) | 网易云绑定与同步 |
| GET | [`/cm/ncmbind/qr/img`](backend-22.md) | 网易云绑定与同步 |
| POST | [`/cm/ncmbind/qr/key`](backend-22.md) | 网易云绑定与同步 |
| POST | [`/cm/ncmbind/refresh`](backend-22.md) | 网易云绑定与同步 |
| GET | [`/cm/ncmbind/session`](backend-22.md) | 网易云绑定与同步 |
| POST | [`/cm/ncmbind/sync`](backend-22.md) | 网易云绑定与同步 |
| POST | [`/cm/ai/live`](backend-23.md) | 聊天与 AI |
| POST | [`/cm/chat/image`](backend-23.md) | 聊天与 AI |
| GET | [`/cm/chat/image/{filename}`](backend-23.md) | 聊天与 AI |
| GET | [`/cm/chat/live`](backend-23.md) | 聊天与 AI |
| GET | [`/cm/chat/members`](backend-23.md) | 聊天与 AI |
| GET | [`/cm/chat/messages`](backend-23.md) | 聊天与 AI |
| POST | [`/cm/chat/messages`](backend-23.md) | 聊天与 AI |
| DELETE | [`/cm/chat/messages/{id}`](backend-23.md) | 聊天与 AI |
| GET | [`/cm/feedback`](backend-23.md) | 聊天与 AI |
| GET | [`/cm/feedback/capabilities`](backend-23.md) | 聊天与 AI |
| DELETE | [`/cm/feedback/{requestId}/media/{slot}`](backend-23.md) | 聊天与 AI |
| PUT | [`/cm/feedback/{requestId}/media/{slot}`](backend-23.md) | 聊天与 AI |
| POST | [`/cm/auth/2fa/disable`](backend-24.md) | 账号与认证 |
| POST | [`/cm/auth/2fa/enable`](backend-24.md) | 账号与认证 |
| POST | [`/cm/auth/2fa/login`](backend-24.md) | 账号与认证 |
| POST | [`/cm/auth/2fa/setup`](backend-24.md) | 账号与认证 |
| GET | [`/cm/auth/2fa/status`](backend-24.md) | 账号与认证 |
| POST | [`/cm/auth/email/code`](backend-24.md) | 账号与认证 |
| POST | [`/cm/auth/internal`](backend-24.md) | 账号与认证 |
| POST | [`/cm/auth/login`](backend-24.md) | 账号与认证 |
| POST | [`/cm/auth/login/email`](backend-24.md) | 账号与认证 |
| POST | [`/cm/auth/login/email/code`](backend-24.md) | 账号与认证 |
| POST | [`/cm/auth/logout`](backend-24.md) | 账号与认证 |
| GET | [`/cm/auth/me`](backend-24.md) | 账号与认证 |
| GET | [`/cm/auth/passkeys`](backend-24.md) | 账号与认证 |
| POST | [`/cm/auth/passkeys/delete`](backend-24.md) | 账号与认证 |
| POST | [`/cm/auth/passkeys/login/options`](backend-24.md) | 账号与认证 |
| POST | [`/cm/auth/passkeys/login/verify`](backend-24.md) | 账号与认证 |
| POST | [`/cm/auth/passkeys/register/options`](backend-24.md) | 账号与认证 |
| POST | [`/cm/auth/passkeys/register/verify`](backend-24.md) | 账号与认证 |
| POST | [`/cm/auth/password/code`](backend-24.md) | 账号与认证 |
| POST | [`/cm/auth/password/reset`](backend-24.md) | 账号与认证 |
| POST | [`/cm/auth/phone/code`](backend-24.md) | 账号与认证 |
| POST | [`/cm/auth/register`](backend-24.md) | 账号与认证 |
| DELETE | [`/cm/auth/security-question`](backend-24.md) | 账号与认证 |
| GET | [`/cm/auth/security-question`](backend-24.md) | 账号与认证 |
| POST | [`/cm/auth/security-question`](backend-24.md) | 账号与认证 |
| POST | [`/cm/auth/security-question/login`](backend-24.md) | 账号与认证 |
| GET | [`/cm/auth/sessions`](backend-24.md) | 账号与认证 |
| DELETE | [`/cm/auth/sessions/others`](backend-24.md) | 账号与认证 |
| DELETE | [`/cm/auth/sessions/{id}`](backend-24.md) | 账号与认证 |
| GET | [`/cm/auth/sms`](backend-24.md) | 账号与认证 |
| GET | [`/cm/passport/.well-known/openid-configuration`](backend-25.md) | 通行证与应用授权 |
| GET | [`/cm/passport/.well-known/userinfo`](backend-25.md) | 通行证与应用授权 |
| POST | [`/cm/passport/.well-known/userinfo`](backend-25.md) | 通行证与应用授权 |
| GET | [`/cm/passport/apps`](backend-25.md) | 通行证与应用授权 |
| POST | [`/cm/passport/apps`](backend-25.md) | 通行证与应用授权 |
| DELETE | [`/cm/passport/apps/{client_id}`](backend-25.md) | 通行证与应用授权 |
| PATCH | [`/cm/passport/apps/{client_id}`](backend-25.md) | 通行证与应用授权 |
| PUT | [`/cm/passport/apps/{client_id}`](backend-25.md) | 通行证与应用授权 |
| POST | [`/cm/passport/apps/{client_id}/secret`](backend-25.md) | 通行证与应用授权 |
| GET | [`/cm/passport/authorize`](backend-25.md) | 通行证与应用授权 |
| POST | [`/cm/passport/authorize`](backend-25.md) | 通行证与应用授权 |
| GET | [`/cm/passport/docs`](backend-25.md) | 通行证与应用授权 |
| GET | [`/cm/passport/events`](backend-25.md) | 通行证与应用授权 |
| GET | [`/cm/passport/grants`](backend-25.md) | 通行证与应用授权 |
| DELETE | [`/cm/passport/grants/{grant_id}`](backend-25.md) | 通行证与应用授权 |
| POST | [`/cm/passport/introspect`](backend-25.md) | 通行证与应用授权 |
| GET | [`/cm/passport/meta`](backend-25.md) | 通行证与应用授权 |
| POST | [`/cm/passport/revoke`](backend-25.md) | 通行证与应用授权 |
| POST | [`/cm/passport/token`](backend-25.md) | 通行证与应用授权 |
| GET | [`/cm/passport/userinfo`](backend-25.md) | 通行证与应用授权 |
| POST | [`/cm/passport/userinfo`](backend-25.md) | 通行证与应用授权 |
| DELETE | [`/cm/kugou/account`](backend-26.md) | 酷狗概念版 |
| GET | [`/cm/kugou/account`](backend-26.md) | 酷狗概念版 |
| POST | [`/cm/kugou/account/code`](backend-26.md) | 酷狗概念版 |
| POST | [`/cm/kugou/account/verify`](backend-26.md) | 酷狗概念版 |
| GET | [`/cm/kugou/capabilities`](backend-26.md) | 酷狗概念版 |
| GET | [`/cm/kugou/media/{id}`](backend-26.md) | 酷狗概念版 |
| POST | [`/cm/kugou/v1/{id}`](backend-26.md) | 酷狗概念版 |
| GET | [`/cm/ncm/album`](backend-27.md) | 音乐与媒体 |
| GET | [`/cm/ncm/artist`](backend-27.md) | 音乐与媒体 |
| GET | [`/cm/ncm/artist/albums`](backend-27.md) | 音乐与媒体 |
| GET | [`/cm/ncm/comment-count`](backend-27.md) | 音乐与媒体 |
| GET | [`/cm/ncm/comment/floor`](backend-27.md) | 音乐与媒体 |
| GET | [`/cm/ncm/comments`](backend-27.md) | 音乐与媒体 |
| GET | [`/cm/ncm/comments/page`](backend-27.md) | 音乐与媒体 |
| GET | [`/cm/ncm/comments/replies`](backend-27.md) | 音乐与媒体 |
| GET | [`/cm/ncm/hot`](backend-27.md) | 音乐与媒体 |
| GET | [`/cm/ncm/lyric`](backend-27.md) | 音乐与媒体 |
| GET | [`/cm/ncm/playlist`](backend-27.md) | 音乐与媒体 |
| GET | [`/cm/ncm/search`](backend-27.md) | 音乐与媒体 |
| GET | [`/cm/ncm/song/detail`](backend-27.md) | 音乐与媒体 |
| GET | [`/cm/ncm/song/url`](backend-27.md) | 音乐与媒体 |
| POST | [`/cm/ncm/song/url/feedback`](backend-27.md) | 音乐与媒体 |
| GET | [`/cm/ncm/song/url/health`](backend-27.md) | 音乐与媒体 |
| GET | [`/cm/songs/status`](backend-27.md) | 音乐与媒体 |
| GET | [`/cm/library/v2/aliases/{id}`](backend-28.md) | 曲库与聚合歌单 |
| GET | [`/cm/library/v2/favorites`](backend-28.md) | 曲库与聚合歌单 |
| PUT | [`/cm/library/v2/favorites`](backend-28.md) | 曲库与聚合歌单 |
| POST | [`/cm/library/v2/favorites/status`](backend-28.md) | 曲库与聚合歌单 |
| GET | [`/cm/library/v2/playlists`](backend-28.md) | 曲库与聚合歌单 |
| POST | [`/cm/library/v2/playlists`](backend-28.md) | 曲库与聚合歌单 |
| POST | [`/cm/library/v2/playlists/import`](backend-28.md) | 曲库与聚合歌单 |
| GET | [`/cm/library/v2/playlists/import/sources`](backend-28.md) | 曲库与聚合歌单 |
| DELETE | [`/cm/library/v2/playlists/{id}`](backend-28.md) | 曲库与聚合歌单 |
| GET | [`/cm/library/v2/playlists/{id}`](backend-28.md) | 曲库与聚合歌单 |
| PUT | [`/cm/library/v2/playlists/{id}`](backend-28.md) | 曲库与聚合歌单 |
| PUT | [`/cm/library/v2/playlists/{id}/order`](backend-28.md) | 曲库与聚合歌单 |
| DELETE | [`/cm/library/v2/playlists/{id}/tracks`](backend-28.md) | 曲库与聚合歌单 |
| POST | [`/cm/library/v2/playlists/{id}/tracks`](backend-28.md) | 曲库与聚合歌单 |
| GET | [`/cm/library/v2/preferences`](backend-28.md) | 曲库与聚合歌单 |
| PUT | [`/cm/library/v2/preferences`](backend-28.md) | 曲库与聚合歌单 |
| GET | [`/cm/library/v2/shared/{id}`](backend-28.md) | 曲库与聚合歌单 |
| POST | [`/cm/ncm/activate/init/profile`](netease-t2.md) | T2 · 初始化昵称 |
| GET/POST | [`/cm/ncm/ad/get`](netease-t0.md) | T0 · 获取广告 |
| GET/POST | [`/cm/ncm/ad/listening/rights`](netease-t1.md) | T1 · 获取免费听时长状态 |
| POST | [`/cm/ncm/ad/listening/rights/gain`](netease-t2.md) | T2 · 看广告领取权益（免费听歌时长 / 云贝等） |
| GET/POST | [`/cm/ncm/aidj/content/rcmd`](netease-t1.md) | T1 · 私人 DJ |
| GET/POST | [`/cm/ncm/album`](netease-t0.md) | T0 · 获取专辑内容 |
| GET/POST | [`/cm/ncm/album/detail`](netease-t0.md) | T0 · 数字专辑详情 |
| GET/POST | [`/cm/ncm/album/detail/dynamic`](netease-t0.md) | T0 · 专辑动态信息 |
| GET/POST | [`/cm/ncm/album/list`](netease-t0.md) | T0 · 数字专辑-新碟上架 |
| GET/POST | [`/cm/ncm/album/list/style`](netease-t0.md) | T0 · 数字专辑-语种风格馆 |
| GET/POST | [`/cm/ncm/album/new`](netease-t0.md) | T0 · 全部新碟 |
| GET/POST | [`/cm/ncm/album/newest`](netease-t0.md) | T0 · 最新专辑 |
| GET/POST | [`/cm/ncm/album/privilege`](netease-t0.md) | T0 · 获取专辑歌曲的音质 |
| GET/POST | [`/cm/ncm/album/songsaleboard`](netease-t0.md) | T0 · （文档未收录） |
| POST | [`/cm/ncm/album/sub`](netease-t2.md) | T2 · 收藏/取消收藏专辑 |
| GET/POST | [`/cm/ncm/album/sublist`](netease-t1.md) | T1 · 获取已收藏专辑列表 |
| GET/POST | [`/cm/ncm/artist/album`](netease-t0.md) | T0 · 获取歌手专辑 |
| GET/POST | [`/cm/ncm/artist/desc`](netease-t0.md) | T0 · 获取歌手描述 |
| GET/POST | [`/cm/ncm/artist/detail`](netease-t0.md) | T0 · 获取歌手详情 |
| GET/POST | [`/cm/ncm/artist/detail/dynamic`](netease-t0.md) | T0 · 歌手详情动态 |
| GET/POST | [`/cm/ncm/artist/fans`](netease-t0.md) | T0 · 歌手粉丝 |
| GET/POST | [`/cm/ncm/artist/follow/count`](netease-t0.md) | T0 · 歌手粉丝数量 |
| GET/POST | [`/cm/ncm/artist/list`](netease-t0.md) | T0 · 歌手分类列表 |
| GET/POST | [`/cm/ncm/artist/mv`](netease-t0.md) | T0 · 获取歌手 mv |
| GET/POST | [`/cm/ncm/artist/new/mv`](netease-t1.md) | T1 · 关注歌手新 MV |
| GET/POST | [`/cm/ncm/artist/new/song`](netease-t1.md) | T1 · 关注歌手新歌 |
| GET/POST | [`/cm/ncm/artist/new/song/mv/list/v2`](netease-t1.md) | T1 · 关注歌手新作品（歌曲/MV） |
| GET/POST | [`/cm/ncm/artist/new/song/playall`](netease-t1.md) | T1 · 关注歌手最近新歌 - 播放全部 |
| GET/POST | [`/cm/ncm/artist/songs`](netease-t0.md) | T0 · 歌手全部歌曲 |
| POST | [`/cm/ncm/artist/sub`](netease-t2.md) | T2 · 收藏/取消收藏歌手 |
| GET/POST | [`/cm/ncm/artist/sublist`](netease-t1.md) | T1 · 收藏的歌手列表 |
| GET/POST | [`/cm/ncm/artist/top/song`](netease-t0.md) | T0 · 歌手热门 50 首歌曲 |
| GET/POST | [`/cm/ncm/artist/video`](netease-t0.md) | T0 · 获取歌手视频 |
| GET/POST | [`/cm/ncm/artists`](netease-t0.md) | T0 · 获取歌手单曲 |
| GET/POST | [`/cm/ncm/audio/match`](netease-t0.md) | T0 · 听歌识曲 |
| POST | [`/cm/ncm/avatar/upload`](netease-t2.md) | T2 · 更新头像 |
| GET/POST | [`/cm/ncm/banner`](netease-t0.md) | T0 · banner |
| GET/POST | [`/cm/ncm/batch`](netease-t0.md) | T0 · batch 批量请求接口 |
| GET/POST | [`/cm/ncm/broadcast/category/region/get`](netease-t0.md) | T0 · 广播电台 - 分类/地区信息 |
| GET/POST | [`/cm/ncm/broadcast/channel/collect/list`](netease-t1.md) | T1 · 广播电台 - 我的收藏 |
| GET/POST | [`/cm/ncm/broadcast/channel/currentinfo`](netease-t0.md) | T0 · 广播电台 - 电台信息 |
| GET/POST | [`/cm/ncm/broadcast/channel/list`](netease-t0.md) | T0 · 广播电台 - 全部电台 |
| POST | [`/cm/ncm/broadcast/sub`](netease-t2.md) | T2 · 广播电台 - 收藏/取消收藏电台 |
| GET/POST | [`/cm/ncm/calendar`](netease-t0.md) | T0 · 音乐日历 |
| 禁用泛化 | [`/cm/ncm/captcha/safe/sent`](netease-t3.md) | T3 · 发送安全验证码 |
| 禁用泛化 | [`/cm/ncm/captcha/sent`](netease-t3.md) | T3 · 发送验证码 |
| 禁用泛化 | [`/cm/ncm/captcha/sent/v1`](netease-t3.md) | T3 · 新版发送验证码 |
| 禁用泛化 | [`/cm/ncm/captcha/verify`](netease-t3.md) | T3 · 验证验证码 |
| GET/POST | [`/cm/ncm/cellphone/existence/check`](netease-t1.md) | T1 · 检测手机号码是否已注册 |
| GET/POST | [`/cm/ncm/check/music`](netease-t0.md) | T0 · 音乐是否可用 |
| POST | [`/cm/ncm/cloud`](netease-t2.md) | T2 · 云盘上传 |
| POST | [`/cm/ncm/cloud/import`](netease-t2.md) | T2 · 云盘导入歌曲 |
| GET/POST | [`/cm/ncm/cloud/lyric/get`](netease-t1.md) | T1 · 获取云盘歌词 |
| POST | [`/cm/ncm/cloud/match`](netease-t2.md) | T2 · 云盘歌曲信息匹配纠正 |
| POST | [`/cm/ncm/cloud/upload/complete`](netease-t2.md) | T2 · 云盘上传 |
| POST | [`/cm/ncm/cloud/upload/token`](netease-t2.md) | T2 · 云盘上传 |
| GET/POST | [`/cm/ncm/cloudsearch`](netease-t0.md) | T0 · 搜索 |
| POST | [`/cm/ncm/comment`](netease-t2.md) | T2 · 发送/删除评论 |
| POST | [`/cm/ncm/comment/add`](netease-t2.md) | T2 · （文档未收录） |
| GET/POST | [`/cm/ncm/comment/album`](netease-t0.md) | T0 · 专辑评论 |
| POST | [`/cm/ncm/comment/delete`](netease-t2.md) | T2 · （文档未收录） |
| GET/POST | [`/cm/ncm/comment/dj`](netease-t0.md) | T0 · 电台节目评论 |
| GET/POST | [`/cm/ncm/comment/event`](netease-t0.md) | T0 · 获取动态评论 |
| GET/POST | [`/cm/ncm/comment/floor`](netease-t0.md) | T0 · 楼层评论 |
| GET/POST | [`/cm/ncm/comment/hot`](netease-t0.md) | T0 · 热门评论 |
| GET/POST | [`/cm/ncm/comment/hug/list`](netease-t0.md) | T0 · 评论抱一抱列表 |
| GET/POST | [`/cm/ncm/comment/info/list`](netease-t0.md) | T0 · 评论统计数据 |
| POST | [`/cm/ncm/comment/like`](netease-t2.md) | T2 · 给评论点赞 |
| GET/POST | [`/cm/ncm/comment/music`](netease-t0.md) | T0 · 歌曲评论 |
| GET/POST | [`/cm/ncm/comment/mv`](netease-t0.md) | T0 · mv 评论 |
| GET/POST | [`/cm/ncm/comment/new`](netease-t0.md) | T0 · 新版评论接口 |
| GET/POST | [`/cm/ncm/comment/playlist`](netease-t0.md) | T0 · 歌单评论 |
| POST | [`/cm/ncm/comment/reply`](netease-t2.md) | T2 · （文档未收录） |
| POST | [`/cm/ncm/comment/report`](netease-t2.md) | T2 · 举报评论 |
| GET/POST | [`/cm/ncm/comment/video`](netease-t0.md) | T0 · 视频评论 |
| GET/POST | [`/cm/ncm/countries/code/list`](netease-t0.md) | T0 · 国家编码列表 |
| GET/POST | [`/cm/ncm/creator/authinfo/get`](netease-t0.md) | T0 · （文档未收录） |
| POST | [`/cm/ncm/daily_signin`](netease-t2.md) | T2 · 签到 |
| POST | [`/cm/ncm/device/kickoff`](netease-t2.md) | T2 · 强制下线设备 |
| GET/POST | [`/cm/ncm/device/list`](netease-t1.md) | T1 · 获取在线设备列表 |
| POST | [`/cm/ncm/deviceinfo/center/upload`](netease-t2.md) | T2 · 上报设备中心设备名称 |
| GET/POST | [`/cm/ncm/digitalAlbum/detail`](netease-t1.md) | T1 · 数字专辑详情 |
| POST | [`/cm/ncm/digitalAlbum/ordering`](netease-t2.md) | T2 · 购买数字专辑 |
| GET/POST | [`/cm/ncm/digitalAlbum/purchased`](netease-t1.md) | T1 · 我的数字专辑 |
| GET/POST | [`/cm/ncm/digitalAlbum/sales`](netease-t1.md) | T1 · 数字专辑销量 |
| GET/POST | [`/cm/ncm/dj/banner`](netease-t0.md) | T0 · 电台 banner |
| GET/POST | [`/cm/ncm/dj/category/excludehot`](netease-t0.md) | T0 · 电台 - 非热门类型 |
| GET/POST | [`/cm/ncm/dj/category/recommend`](netease-t0.md) | T0 · 电台 - 推荐类型 |
| GET/POST | [`/cm/ncm/dj/catelist`](netease-t0.md) | T0 · 电台 - 分类 |
| GET/POST | [`/cm/ncm/dj/detail`](netease-t0.md) | T0 · 电台 - 详情 |
| GET/POST | [`/cm/ncm/dj/difm/all/style/channel`](netease-t0.md) | T0 · DIFM电台 - 分类 |
| POST | [`/cm/ncm/dj/difm/channel/subscribe`](netease-t2.md) | T2 · DIFM电台 - 收藏频道 |
| POST | [`/cm/ncm/dj/difm/channel/unsubscribe`](netease-t2.md) | T2 · DIFM电台 - 取消收藏频道 |
| GET/POST | [`/cm/ncm/dj/difm/playing/tracks/list`](netease-t0.md) | T0 · DIFM电台 - 播放列表 |
| GET/POST | [`/cm/ncm/dj/difm/subscribe/channels/get`](netease-t1.md) | T1 · DIFM电台 - 收藏列表 |
| GET/POST | [`/cm/ncm/dj/hot`](netease-t0.md) | T0 · 热门电台 |
| GET/POST | [`/cm/ncm/dj/paygift`](netease-t0.md) | T0 · 电台 - 付费精选 |
| GET/POST | [`/cm/ncm/dj/personalize/recommend`](netease-t0.md) | T0 · 电台个性推荐 |
| GET/POST | [`/cm/ncm/dj/program`](netease-t0.md) | T0 · 电台 - 节目 |
| GET/POST | [`/cm/ncm/dj/program/detail`](netease-t0.md) | T0 · 电台 - 节目详情 |
| GET/POST | [`/cm/ncm/dj/program/toplist`](netease-t0.md) | T0 · 电台 - 节目榜 |
| GET/POST | [`/cm/ncm/dj/program/toplist/hours`](netease-t0.md) | T0 · 电台 - 24 小时节目榜 |
| GET/POST | [`/cm/ncm/dj/radio/hot`](netease-t0.md) | T0 · 电台 - 类别热门电台 |
| GET/POST | [`/cm/ncm/dj/recommend`](netease-t0.md) | T0 · 电台 - 推荐 |
| GET/POST | [`/cm/ncm/dj/recommend/type`](netease-t0.md) | T0 · 电台 - 分类推荐 |
| POST | [`/cm/ncm/dj/sub`](netease-t2.md) | T2 · 电台 - 订阅 |
| GET/POST | [`/cm/ncm/dj/sublist`](netease-t1.md) | T1 · 电台的订阅列表 |
| GET/POST | [`/cm/ncm/dj/subscriber`](netease-t1.md) | T1 · 电台订阅者列表 |
| GET/POST | [`/cm/ncm/dj/today/perfered`](netease-t0.md) | T0 · 电台 - 今日优选 |
| GET/POST | [`/cm/ncm/dj/toplist`](netease-t0.md) | T0 · 电台 - 新晋电台榜/热门电台榜 |
| GET/POST | [`/cm/ncm/dj/toplist/hours`](netease-t0.md) | T0 · 电台 - 24 小时主播榜 |
| GET/POST | [`/cm/ncm/dj/toplist/newcomer`](netease-t0.md) | T0 · 电台 - 主播新人榜 |
| GET/POST | [`/cm/ncm/dj/toplist/pay`](netease-t0.md) | T0 · 电台 - 付费精品 |
| GET/POST | [`/cm/ncm/dj/toplist/popular`](netease-t0.md) | T0 · 电台 - 最热主播榜 |
| GET/POST | [`/cm/ncm/djRadio/top`](netease-t0.md) | T0 · 电台排行榜获取 |
| GET/POST | [`/cm/ncm/event`](netease-t1.md) | T1 · 获取动态列表 |
| POST | [`/cm/ncm/event/del`](netease-t2.md) | T2 · 删除用户动态 |
| POST | [`/cm/ncm/event/forward`](netease-t2.md) | T2 · 转发用户动态 |
| POST | [`/cm/ncm/event/privacy`](netease-t2.md) | T2 · 修改动态可见权限 |
| GET/POST | [`/cm/ncm/fanscenter/basicinfo/age/get`](netease-t1.md) | T1 · （文档未收录） |
| GET/POST | [`/cm/ncm/fanscenter/basicinfo/gender/get`](netease-t1.md) | T1 · （文档未收录） |
| GET/POST | [`/cm/ncm/fanscenter/basicinfo/province/get`](netease-t1.md) | T1 · （文档未收录） |
| GET/POST | [`/cm/ncm/fanscenter/overview/get`](netease-t1.md) | T1 · （文档未收录） |
| GET/POST | [`/cm/ncm/fanscenter/trend/list`](netease-t1.md) | T1 · （文档未收录） |
| POST | [`/cm/ncm/fm_trash`](netease-t2.md) | T2 · 垃圾桶 |
| POST | [`/cm/ncm/follow`](netease-t2.md) | T2 · 关注/取消关注用户 |
| GET/POST | [`/cm/ncm/get/userids`](netease-t1.md) | T1 · 根据 nickname 获取 userid |
| GET/POST | [`/cm/ncm/history/recommend/songs`](netease-t1.md) | T1 · 获取历史日推可用日期列表 |
| GET/POST | [`/cm/ncm/history/recommend/songs/detail`](netease-t1.md) | T1 · 获取历史日推详情数据 |
| GET/POST | [`/cm/ncm/homepage/block/page`](netease-t0.md) | T0 · 首页-发现 |
| GET/POST | [`/cm/ncm/homepage/dragon/ball`](netease-t0.md) | T0 · 首页-发现-圆形图标入口列表 |
| GET/POST | [`/cm/ncm/hot/topic`](netease-t0.md) | T0 · 获取热门话题 |
| POST | [`/cm/ncm/hug/comment`](netease-t2.md) | T2 · 抱一抱评论 |
| GET/POST | [`/cm/ncm/inner/version`](netease-t0.md) | T0 · 内部版本接口 |
| GET/POST | [`/cm/ncm/lbs/city/code`](netease-t0.md) | T0 · 多级行政区划数据 |
| POST | [`/cm/ncm/like`](netease-t2.md) | T2 · 喜欢音乐 |
| POST | [`/cm/ncm/like/v1`](netease-t2.md) | T2 · 喜欢音乐 - 新版 |
| GET/POST | [`/cm/ncm/likelist`](netease-t1.md) | T1 · 喜欢音乐列表 |
| GET/POST | [`/cm/ncm/listen/data/realtime/report`](netease-t1.md) | T1 · 听歌足迹 - 本周/本月收听时长 |
| GET/POST | [`/cm/ncm/listen/data/report`](netease-t1.md) | T1 · 听歌足迹 - 周/月/年收听报告 |
| GET/POST | [`/cm/ncm/listen/data/song/play/rank`](netease-t1.md) | T1 · 听歌足迹 - 歌曲播放排行 |
| GET/POST | [`/cm/ncm/listen/data/today/song`](netease-t1.md) | T1 · 听歌足迹 - 今日收听 |
| GET/POST | [`/cm/ncm/listen/data/total`](netease-t1.md) | T1 · 听歌足迹 - 总收听时长 |
| GET/POST | [`/cm/ncm/listen/data/year/report`](netease-t1.md) | T1 · 听歌足迹 - 年度听歌足迹 |
| 禁用泛化 | [`/cm/ncm/login`](netease-t3.md) | T3 · 登录 |
| 禁用泛化 | [`/cm/ncm/login/cellphone`](netease-t3.md) | T3 · 登录 |
| 禁用泛化 | [`/cm/ncm/login/qr/check`](netease-t3.md) | T3 · 登录 |
| 禁用泛化 | [`/cm/ncm/login/qr/create`](netease-t3.md) | T3 · 登录 |
| 禁用泛化 | [`/cm/ncm/login/qr/key`](netease-t3.md) | T3 · 登录 |
| 禁用泛化 | [`/cm/ncm/login/refresh`](netease-t3.md) | T3 · （文档未收录） |
| 禁用泛化 | [`/cm/ncm/login/status`](netease-t3.md) | T3 · 登录状态 |
| 禁用泛化 | [`/cm/ncm/logout`](netease-t3.md) | T3 · （文档未收录） |
| GET/POST | [`/cm/ncm/lyric`](netease-t0.md) | T0 · 获取歌词 |
| GET/POST | [`/cm/ncm/lyric/new`](netease-t0.md) | T0 · 获取逐字歌词 |
| POST | [`/cm/ncm/middle/play/do/lottery`](netease-t2.md) | T2 · 云小编 - 每日抽奖 |
| GET/POST | [`/cm/ncm/middle/play/lottery/remain/chance`](netease-t1.md) | T1 · 云小编 - 剩余抽奖次数 |
| GET/POST | [`/cm/ncm/mlog/music/rcmd`](netease-t0.md) | T0 · 歌曲相关视频 |
| GET/POST | [`/cm/ncm/mlog/to/video`](netease-t0.md) | T0 · 将 mlog id 转为视频 id |
| GET/POST | [`/cm/ncm/mlog/url`](netease-t0.md) | T0 · 获取 mlog 播放地址 |
| GET/POST | [`/cm/ncm/msg/comments`](netease-t1.md) | T1 · 通知 - 评论 |
| POST | [`/cm/ncm/msg/forwards`](netease-t2.md) | T2 · 通知 - @我 |
| GET/POST | [`/cm/ncm/msg/notices`](netease-t1.md) | T1 · 通知 - 通知 |
| GET/POST | [`/cm/ncm/msg/private`](netease-t1.md) | T1 · 通知 - 私信 |
| GET/POST | [`/cm/ncm/msg/private/history`](netease-t1.md) | T1 · （文档未收录） |
| GET/POST | [`/cm/ncm/msg/recentcontact`](netease-t1.md) | T1 · 最近联系人 |
| GET/POST | [`/cm/ncm/music/first/listen/info`](netease-t1.md) | T1 · 回忆坐标 |
| GET/POST | [`/cm/ncm/musician/cloudbean`](netease-t1.md) | T1 · 账号云豆数 |
| POST | [`/cm/ncm/musician/cloudbean/obtain`](netease-t2.md) | T2 · 领取云豆 |
| GET/POST | [`/cm/ncm/musician/data/overview`](netease-t1.md) | T1 · 音乐人数据概况 |
| GET/POST | [`/cm/ncm/musician/play/trend`](netease-t1.md) | T1 · 音乐人播放趋势 |
| POST | [`/cm/ncm/musician/sign`](netease-t2.md) | T2 · 音乐人签到 |
| GET/POST | [`/cm/ncm/musician/tasks`](netease-t1.md) | T1 · 音乐人任务 |
| GET/POST | [`/cm/ncm/musician/tasks/new`](netease-t1.md) | T1 · 音乐人任务(新) |
| GET/POST | [`/cm/ncm/musician/vip/tasks`](netease-t1.md) | T1 · 音乐人黑胶会员任务 |
| GET/POST | [`/cm/ncm/mv/all`](netease-t0.md) | T0 · 全部 mv |
| GET/POST | [`/cm/ncm/mv/detail`](netease-t0.md) | T0 · 获取 mv 数据 |
| GET/POST | [`/cm/ncm/mv/detail/info`](netease-t0.md) | T0 · 获取 mv 点赞转发评论数数据 |
| GET/POST | [`/cm/ncm/mv/exclusive/rcmd`](netease-t0.md) | T0 · 网易出品 mv |
| GET/POST | [`/cm/ncm/mv/first`](netease-t0.md) | T0 · 最新 mv |
| POST | [`/cm/ncm/mv/sub`](netease-t2.md) | T2 · 收藏/取消收藏 MV |
| GET/POST | [`/cm/ncm/mv/sublist`](netease-t1.md) | T1 · 收藏的 MV 列表 |
| GET/POST | [`/cm/ncm/mv/url`](netease-t0.md) | T0 · mv 地址 |
| GET/POST | [`/cm/ncm/nickname/check`](netease-t1.md) | T1 · 重复昵称检测 |
| GET/POST | [`/cm/ncm/personal/fm/mode`](netease-t1.md) | T1 · 私人 FM 模式选择 |
| GET/POST | [`/cm/ncm/personal_fm`](netease-t1.md) | T1 · 私人 FM |
| GET/POST | [`/cm/ncm/personalized`](netease-t0.md) | T0 · 推荐歌单 |
| GET/POST | [`/cm/ncm/personalized/djprogram`](netease-t0.md) | T0 · 推荐电台 |
| GET/POST | [`/cm/ncm/personalized/mv`](netease-t0.md) | T0 · 推荐 mv |
| GET/POST | [`/cm/ncm/personalized/newsong`](netease-t0.md) | T0 · 推荐新音乐 |
| GET/POST | [`/cm/ncm/personalized/privatecontent`](netease-t0.md) | T0 · 独家放送(入口列表) |
| GET/POST | [`/cm/ncm/personalized/privatecontent/list`](netease-t0.md) | T0 · 独家放送列表 |
| GET/POST | [`/cm/ncm/pl/count`](netease-t1.md) | T1 · 私信和通知接口 |
| GET/POST | [`/cm/ncm/playlist/category/list`](netease-t0.md) | T0 · （文档未收录） |
| GET/POST | [`/cm/ncm/playlist/catlist`](netease-t0.md) | T0 · 歌单分类 |
| POST | [`/cm/ncm/playlist/cover/update`](netease-t2.md) | T2 · 歌单封面上传 |
| POST | [`/cm/ncm/playlist/create`](netease-t2.md) | T2 · 新建歌单 |
| POST | [`/cm/ncm/playlist/delete`](netease-t2.md) | T2 · 删除歌单 |
| POST | [`/cm/ncm/playlist/desc/update`](netease-t2.md) | T2 · 更新歌单描述 |
| GET/POST | [`/cm/ncm/playlist/detail`](netease-t0.md) | T0 · 获取歌单详情 |
| GET/POST | [`/cm/ncm/playlist/detail/dynamic`](netease-t0.md) | T0 · 歌单详情动态 |
| GET/POST | [`/cm/ncm/playlist/detail/rcmd/get`](netease-t0.md) | T0 · 相关歌单推荐 |
| GET/POST | [`/cm/ncm/playlist/highquality/tags`](netease-t0.md) | T0 · 精品歌单标签列表 |
| GET/POST | [`/cm/ncm/playlist/hot`](netease-t0.md) | T0 · 热门歌单分类 |
| POST | [`/cm/ncm/playlist/import/name/task/create`](netease-t2.md) | T2 · 歌单导入 - 元数据/文字/链接导入 |
| GET/POST | [`/cm/ncm/playlist/import/task/status`](netease-t1.md) | T1 · 歌单导入 - 任务状态 |
| GET/POST | [`/cm/ncm/playlist/mylike`](netease-t1.md) | T1 · 获取点赞过的视频 |
| POST | [`/cm/ncm/playlist/name/update`](netease-t2.md) | T2 · 更新歌单名 |
| POST | [`/cm/ncm/playlist/order/update`](netease-t2.md) | T2 · 调整歌单顺序 |
| POST | [`/cm/ncm/playlist/privacy`](netease-t2.md) | T2 · 公开隐私歌单 |
| POST | [`/cm/ncm/playlist/subscribe`](netease-t2.md) | T2 · 收藏/取消收藏歌单 |
| GET/POST | [`/cm/ncm/playlist/subscribers`](netease-t0.md) | T0 · 歌单收藏者 |
| POST | [`/cm/ncm/playlist/tags/update`](netease-t2.md) | T2 · 更新歌单标签 |
| POST | [`/cm/ncm/playlist/track/add`](netease-t2.md) | T2 · 收藏视频到视频歌单 |
| GET/POST | [`/cm/ncm/playlist/track/all`](netease-t0.md) | T0 · 获取歌单所有歌曲 |
| POST | [`/cm/ncm/playlist/track/delete`](netease-t2.md) | T2 · 删除视频歌单里的视频 |
| POST | [`/cm/ncm/playlist/tracks`](netease-t2.md) | T2 · 对歌单添加或删除歌曲 |
| POST | [`/cm/ncm/playlist/update`](netease-t2.md) | T2 · 更新歌单 |
| POST | [`/cm/ncm/playlist/update/playcount`](netease-t2.md) | T2 · 歌单更新播放量 |
| GET/POST | [`/cm/ncm/playlist/video/recent`](netease-t1.md) | T1 · 最近播放的视频 |
| GET/POST | [`/cm/ncm/playmode/intelligence/list`](netease-t1.md) | T1 · 心动模式/智能播放 |
| GET/POST | [`/cm/ncm/playmode/song/vector`](netease-t1.md) | T1 · （文档未收录） |
| GET/POST | [`/cm/ncm/program/recommend`](netease-t0.md) | T0 · 推荐节目 |
| GET/POST | [`/cm/ncm/radio/sport/get`](netease-t1.md) | T1 · 跑步漫游 |
| 禁用泛化 | [`/cm/ncm/rebind`](netease-t3.md) | T3 · 更换绑定手机 |
| GET/POST | [`/cm/ncm/recent/listen/list`](netease-t1.md) | T1 · 最近听歌列表 |
| GET/POST | [`/cm/ncm/recommend/resource`](netease-t1.md) | T1 · 获取每日推荐歌单 |
| GET/POST | [`/cm/ncm/recommend/songs`](netease-t1.md) | T1 · 获取每日推荐歌曲 |
| POST | [`/cm/ncm/recommend/songs/dislike`](netease-t2.md) | T2 · 每日推荐歌曲-不感兴趣 |
| GET/POST | [`/cm/ncm/record/recent/album`](netease-t1.md) | T1 · 最近播放-专辑 |
| GET/POST | [`/cm/ncm/record/recent/dj`](netease-t1.md) | T1 · 最近播放-播客 |
| GET/POST | [`/cm/ncm/record/recent/playlist`](netease-t1.md) | T1 · 最近播放-歌单 |
| GET/POST | [`/cm/ncm/record/recent/song`](netease-t1.md) | T1 · 最近播放-歌曲 |
| GET/POST | [`/cm/ncm/record/recent/video`](netease-t1.md) | T1 · 最近播放-视频 |
| GET/POST | [`/cm/ncm/record/recent/voice`](netease-t1.md) | T1 · 最近播放-声音 |
| 禁用泛化 | [`/cm/ncm/register/anonimous`](netease-t3.md) | T3 · 登录 |
| 禁用泛化 | [`/cm/ncm/register/cellphone`](netease-t3.md) | T3 · 注册(修改密码) |
| GET/POST | [`/cm/ncm/related/allvideo`](netease-t0.md) | T0 · 相关视频 |
| GET/POST | [`/cm/ncm/related/playlist`](netease-t0.md) | T0 · （文档未收录） |
| POST | [`/cm/ncm/relay/play/state/submit`](netease-t2.md) | T2 · 提交歌曲播放状态 |
| POST | [`/cm/ncm/rep/ugc/activity/collect`](netease-t2.md) | T2 · 云小编 - 领取任务积分 |
| GET/POST | [`/cm/ncm/rep/ugc/activity/get`](netease-t1.md) | T1 · 云小编 - 活动信息 |
| GET/POST | [`/cm/ncm/rep/ugc/exam/info/get`](netease-t1.md) | T1 · （文档未收录） |
| GET/POST | [`/cm/ncm/rep/ugc/exam/question/single/get`](netease-t1.md) | T1 · （文档未收录） |
| GET/POST | [`/cm/ncm/rep/ugc/exam/result/get`](netease-t1.md) | T1 · （文档未收录） |
| POST | [`/cm/ncm/rep/ugc/exam/start`](netease-t2.md) | T2 · （文档未收录） |
| POST | [`/cm/ncm/rep/ugc/exam/submit`](netease-t2.md) | T2 · （文档未收录） |
| POST | [`/cm/ncm/rep/ugc/user/collect-vip`](netease-t2.md) | T2 · 云小编 - 领取一日会员 |
| GET/POST | [`/cm/ncm/rep/ugc/user/get`](netease-t1.md) | T1 · 云小编 - 获取用户详情 |
| POST | [`/cm/ncm/rep/ugc/user/sign`](netease-t2.md) | T2 · 云小编 - 每日签到 |
| GET/POST | [`/cm/ncm/rep/ugc/user/vip`](netease-t1.md) | T1 · 云小编 - 查询会员任务状态 |
| POST | [`/cm/ncm/resource/like`](netease-t2.md) | T2 · 资源点赞( MV,电台,视频) |
| GET/POST | [`/cm/ncm/sati/resource/list`](netease-t0.md) | T0 · 助眠解压 - 获取标签下资源列表 |
| GET/POST | [`/cm/ncm/sati/resource/list/more`](netease-t0.md) | T0 · 助眠解压 - 查看同类推荐 |
| POST | [`/cm/ncm/sati/resource/sub`](netease-t2.md) | T2 · 助眠解压 - 收藏 |
| POST | [`/cm/ncm/sati/resource/sub/list`](netease-t2.md) | T2 · 助眠解压 - 收藏列表 |
| GET/POST | [`/cm/ncm/sati/tag/list`](netease-t0.md) | T0 · 助眠解压 - 标签列表 |
| GET/POST | [`/cm/ncm/sati/timescene/resources/get`](netease-t0.md) | T0 · 助眠解压 - 特定时间场景下的推荐资源 |
| POST | [`/cm/ncm/scrobble`](netease-t2.md) | T2 · 听歌打卡 |
| POST | [`/cm/ncm/scrobble/v1`](netease-t2.md) | T2 · 听歌打卡 |
| GET/POST | [`/cm/ncm/search`](netease-t0.md) | T0 · 搜索 |
| GET/POST | [`/cm/ncm/search/default`](netease-t0.md) | T0 · 默认搜索关键词 |
| GET/POST | [`/cm/ncm/search/hot`](netease-t0.md) | T0 · 热搜列表(简略) |
| GET/POST | [`/cm/ncm/search/hot/detail`](netease-t0.md) | T0 · 热搜列表(详细) |
| GET/POST | [`/cm/ncm/search/match`](netease-t0.md) | T0 · 本地歌曲文件匹配网易云歌曲信息 |
| GET/POST | [`/cm/ncm/search/multimatch`](netease-t0.md) | T0 · 搜索多重匹配 |
| GET/POST | [`/cm/ncm/search/suggest`](netease-t0.md) | T0 · 搜索建议 |
| GET/POST | [`/cm/ncm/search/suggest/pc`](netease-t0.md) | T0 · 搜索建议 - PC端 |
| POST | [`/cm/ncm/send/album`](netease-t2.md) | T2 · 发送私信(带专辑) |
| POST | [`/cm/ncm/send/playlist`](netease-t2.md) | T2 · 发送私信(带歌单) |
| POST | [`/cm/ncm/send/song`](netease-t2.md) | T2 · 发送私信(带歌曲) |
| POST | [`/cm/ncm/send/text`](netease-t2.md) | T2 · 发送私信 |
| 禁用泛化 | [`/cm/ncm/setting`](netease-t3.md) | T3 · 设置 |
| POST | [`/cm/ncm/share/resource`](netease-t2.md) | T2 · 分享文本、歌曲、歌单、mv、电台、电台节目到动态 |
| GET/POST | [`/cm/ncm/sheet/list`](netease-t0.md) | T0 · 乐谱列表 |
| GET/POST | [`/cm/ncm/sheet/preview`](netease-t0.md) | T0 · 乐谱内容 |
| POST | [`/cm/ncm/sign/happy/info`](netease-t2.md) | T2 · 乐签信息 |
| POST | [`/cm/ncm/signin/progress`](netease-t2.md) | T2 · 签到进度 |
| GET/POST | [`/cm/ncm/simi/artist`](netease-t0.md) | T0 · 获取相似歌手 |
| GET/POST | [`/cm/ncm/simi/mv`](netease-t0.md) | T0 · 相似 mv |
| GET/POST | [`/cm/ncm/simi/playlist`](netease-t0.md) | T0 · 获取相似歌单 |
| GET/POST | [`/cm/ncm/simi/song`](netease-t0.md) | T0 · 获取相似音乐 |
| GET/POST | [`/cm/ncm/simi/user`](netease-t0.md) | T0 · 获取最近 5 个听了这首歌的用户 |
| GET/POST | [`/cm/ncm/song/chorus`](netease-t0.md) | T0 · 副歌时间 |
| GET/POST | [`/cm/ncm/song/cloud/download`](netease-t1.md) | T1 · 直接获取云盘歌曲下载链接 |
| GET/POST | [`/cm/ncm/song/copyright/rcmd`](netease-t0.md) | T0 · 灰色歌曲的其他版本推荐 |
| GET/POST | [`/cm/ncm/song/creators`](netease-t0.md) | T0 · 歌曲创作者信息 |
| GET/POST | [`/cm/ncm/song/detail`](netease-t0.md) | T0 · 获取歌曲详情 |
| GET/POST | [`/cm/ncm/song/downlist`](netease-t1.md) | T1 · 会员下载歌曲记录 |
| GET/POST | [`/cm/ncm/song/download/url`](netease-t0.md) | T0 · 获取客户端歌曲下载 url |
| GET/POST | [`/cm/ncm/song/download/url/v1`](netease-t0.md) | T0 · 获取客户端歌曲下载链接 - 新版 |
| GET/POST | [`/cm/ncm/song/dynamic/cover`](netease-t0.md) | T0 · 歌曲动态封面 |
| POST | [`/cm/ncm/song/like`](netease-t2.md) | T2 · 喜欢歌曲 - 新版 |
| GET/POST | [`/cm/ncm/song/like/check`](netease-t1.md) | T1 · 歌曲是否喜爱 |
| GET/POST | [`/cm/ncm/song/lyrics/mark`](netease-t1.md) | T1 · 歌词摘录 - 歌词摘录信息 |
| POST | [`/cm/ncm/song/lyrics/mark/add`](netease-t2.md) | T2 · 歌词摘录 - 添加/修改摘录歌词 |
| POST | [`/cm/ncm/song/lyrics/mark/del`](netease-t2.md) | T2 · 歌词摘录 - 删除摘录歌词 |
| GET/POST | [`/cm/ncm/song/lyrics/mark/user/page`](netease-t1.md) | T1 · 歌词摘录 - 我的歌词本 |
| GET/POST | [`/cm/ncm/song/monthdownlist`](netease-t1.md) | T1 · 会员本月下载歌曲记录 |
| GET/POST | [`/cm/ncm/song/music/detail`](netease-t0.md) | T0 · 歌曲音质详情 |
| POST | [`/cm/ncm/song/order/update`](netease-t2.md) | T2 · 调整歌曲顺序 |
| GET/POST | [`/cm/ncm/song/purchased`](netease-t1.md) | T1 · 已购单曲 |
| GET/POST | [`/cm/ncm/song/red/count`](netease-t0.md) | T0 · 歌曲红心数量 |
| GET/POST | [`/cm/ncm/song/simi/get`](netease-t0.md) | T0 · 插播相似歌曲 |
| GET/POST | [`/cm/ncm/song/singledownlist`](netease-t1.md) | T1 · 已购买单曲 |
| GET/POST | [`/cm/ncm/song/url`](netease-t0.md) | T0 · 获取音乐 url |
| GET/POST | [`/cm/ncm/song/url/match`](netease-t0.md) | T0 · 直接获取灰色歌曲链接 |
| GET/POST | [`/cm/ncm/song/url/v1`](netease-t0.md) | T0 · 获取音乐 url - 新版 |
| GET/POST | [`/cm/ncm/song/url/v1/302`](netease-t0.md) | T0 · 302到音乐 url - 新版 |
| GET/POST | [`/cm/ncm/song/wiki/info`](netease-t0.md) | T0 · 音乐百科 |
| GET/POST | [`/cm/ncm/song/wiki/summary`](netease-t0.md) | T0 · 音乐百科 - 简要信息 |
| GET/POST | [`/cm/ncm/starpick/comments/summary`](netease-t0.md) | T0 · 云村星评馆 - 简要评论 |
| GET/POST | [`/cm/ncm/style/album`](netease-t0.md) | T0 · 曲风-专辑 |
| GET/POST | [`/cm/ncm/style/artist`](netease-t0.md) | T0 · 曲风-歌手 |
| GET/POST | [`/cm/ncm/style/detail`](netease-t0.md) | T0 · 曲风详情 |
| GET/POST | [`/cm/ncm/style/list`](netease-t0.md) | T0 · 曲风列表 |
| GET/POST | [`/cm/ncm/style/playlist`](netease-t0.md) | T0 · 曲风-歌单 |
| GET/POST | [`/cm/ncm/style/preference`](netease-t1.md) | T1 · 曲风偏好 |
| GET/POST | [`/cm/ncm/style/song`](netease-t0.md) | T0 · 曲风-歌曲 |
| GET/POST | [`/cm/ncm/summary/annual`](netease-t1.md) | T1 · 年度听歌报告 |
| GET/POST | [`/cm/ncm/thinktank/audit/resource/detail`](netease-t1.md) | T1 · 云小编 - 获取任务 |
| POST | [`/cm/ncm/thinktank/audit/resource/update`](netease-t2.md) | T2 · 云小编 - 提交任务 |
| GET/POST | [`/cm/ncm/threshold/detail/get`](netease-t0.md) | T0 · （文档未收录） |
| GET/POST | [`/cm/ncm/top/album`](netease-t0.md) | T0 · 新碟上架 |
| GET/POST | [`/cm/ncm/top/artists`](netease-t0.md) | T0 · 热门歌手 |
| GET/POST | [`/cm/ncm/top/list`](netease-t0.md) | T0 · （文档未收录） |
| GET/POST | [`/cm/ncm/top/mv`](netease-t0.md) | T0 · mv 排行 |
| GET/POST | [`/cm/ncm/top/playlist`](netease-t0.md) | T0 · 歌单 ( 网友精选碟 ) |
| GET/POST | [`/cm/ncm/top/playlist/highquality`](netease-t0.md) | T0 · 获取精品歌单 |
| GET/POST | [`/cm/ncm/top/song`](netease-t0.md) | T0 · 新歌速递 |
| GET/POST | [`/cm/ncm/topic/detail`](netease-t0.md) | T0 · 获取话题详情 |
| GET/POST | [`/cm/ncm/topic/detail/event/hot`](netease-t0.md) | T0 · 获取话题详情热门动态 |
| POST | [`/cm/ncm/topic/sublist`](netease-t2.md) | T2 · 收藏的专栏 |
| GET/POST | [`/cm/ncm/toplist`](netease-t0.md) | T0 · 所有榜单 |
| GET/POST | [`/cm/ncm/toplist/artist`](netease-t0.md) | T0 · 歌手榜 |
| GET/POST | [`/cm/ncm/toplist/detail`](netease-t0.md) | T0 · 所有榜单内容摘要 |
| GET/POST | [`/cm/ncm/toplist/detail/v2`](netease-t0.md) | T0 · （文档未收录） |
| GET/POST | [`/cm/ncm/ugc/album/get`](netease-t1.md) | T1 · 专辑简要百科信息 |
| GET/POST | [`/cm/ncm/ugc/artist/get`](netease-t1.md) | T1 · 歌手简要百科信息 |
| GET/POST | [`/cm/ncm/ugc/artist/search`](netease-t1.md) | T1 · 搜索歌手 |
| GET/POST | [`/cm/ncm/ugc/detail`](netease-t1.md) | T1 · 用户贡献内容 |
| GET/POST | [`/cm/ncm/ugc/mv/get`](netease-t1.md) | T1 · mv 简要百科信息 |
| GET/POST | [`/cm/ncm/ugc/song/get`](netease-t1.md) | T1 · 歌曲简要百科信息 |
| GET/POST | [`/cm/ncm/ugc/user/devote`](netease-t1.md) | T1 · 用户贡献条目、积分、云贝数量 |
| GET/POST | [`/cm/ncm/user/account`](netease-t1.md) | T1 · 获取账号信息 |
| GET/POST | [`/cm/ncm/user/audio`](netease-t1.md) | T1 · 用户电台 |
| POST | [`/cm/ncm/user/binding`](netease-t2.md) | T2 · 获取用户绑定信息 |
| 禁用泛化 | [`/cm/ncm/user/bindingcellphone`](netease-t3.md) | T3 · （文档未收录） |
| GET/POST | [`/cm/ncm/user/cloud`](netease-t1.md) | T1 · 云盘 |
| POST | [`/cm/ncm/user/cloud/del`](netease-t2.md) | T2 · 云盘歌曲删除 |
| GET/POST | [`/cm/ncm/user/cloud/detail`](netease-t1.md) | T1 · 云盘数据详情 |
| GET/POST | [`/cm/ncm/user/comment/history`](netease-t1.md) | T1 · 获取用户历史评论 |
| GET/POST | [`/cm/ncm/user/detail`](netease-t1.md) | T1 · 获取用户详情 |
| GET/POST | [`/cm/ncm/user/detail/new`](netease-t1.md) | T1 · （文档未收录） |
| GET/POST | [`/cm/ncm/user/dj`](netease-t1.md) | T1 · 获取用户电台 |
| GET/POST | [`/cm/ncm/user/event`](netease-t1.md) | T1 · 获取用户动态 |
| GET/POST | [`/cm/ncm/user/event/all`](netease-t1.md) | T1 · 获取当前登录用户的全部可枚举动态 |
| GET/POST | [`/cm/ncm/user/follow/mixed`](netease-t1.md) | T1 · 当前账号关注的用户/歌手 |
| GET/POST | [`/cm/ncm/user/followeds`](netease-t1.md) | T1 · 获取用户粉丝列表 |
| GET/POST | [`/cm/ncm/user/follows`](netease-t1.md) | T1 · 获取用户关注列表 |
| GET/POST | [`/cm/ncm/user/level`](netease-t1.md) | T1 · 获取用户等级信息 |
| GET/POST | [`/cm/ncm/user/medal`](netease-t1.md) | T1 · 用户徽章 |
| GET/POST | [`/cm/ncm/user/mutualfollow/get`](netease-t1.md) | T1 · 用户是否互相关注 |
| GET/POST | [`/cm/ncm/user/playlist`](netease-t1.md) | T1 · 获取用户歌单 |
| GET/POST | [`/cm/ncm/user/playlist/collect`](netease-t1.md) | T1 · 用户的收藏歌单列表 |
| GET/POST | [`/cm/ncm/user/playlist/create`](netease-t1.md) | T1 · 用户的创建歌单列表 |
| GET/POST | [`/cm/ncm/user/record`](netease-t1.md) | T1 · 获取用户播放记录 |
| 禁用泛化 | [`/cm/ncm/user/replacephone`](netease-t3.md) | T3 · 用户绑定手机 |
| GET/POST | [`/cm/ncm/user/social/status`](netease-t1.md) | T1 · 用户状态 |
| POST | [`/cm/ncm/user/social/status/edit`](netease-t2.md) | T2 · 用户状态 - 编辑 |
| GET/POST | [`/cm/ncm/user/social/status/rcmd`](netease-t1.md) | T1 · 用户状态 - 相同状态的用户 |
| GET/POST | [`/cm/ncm/user/social/status/support`](netease-t1.md) | T1 · 用户状态 - 支持设置的状态 |
| POST | [`/cm/ncm/user/subcount`](netease-t2.md) | T2 · 获取用户信息 , 歌单，收藏，mv, dj 数量 |
| POST | [`/cm/ncm/user/update`](netease-t2.md) | T2 · 更新用户信息 |
| GET/POST | [`/cm/ncm/verify/getQr`](netease-t0.md) | T0 · 验证接口-二维码生成 |
| GET/POST | [`/cm/ncm/verify/qrcodestatus`](netease-t0.md) | T0 · 验证接口-二维码检测 |
| GET/POST | [`/cm/ncm/video/category/list`](netease-t0.md) | T0 · 获取视频分类列表 |
| GET/POST | [`/cm/ncm/video/detail`](netease-t0.md) | T0 · 视频详情 |
| GET/POST | [`/cm/ncm/video/detail/info`](netease-t0.md) | T0 · 获取视频点赞转发评论数数据 |
| GET/POST | [`/cm/ncm/video/group`](netease-t0.md) | T0 · 获取视频标签/分类下的视频 |
| GET/POST | [`/cm/ncm/video/group/list`](netease-t0.md) | T0 · 获取视频标签列表 |
| POST | [`/cm/ncm/video/sub`](netease-t2.md) | T2 · 收藏视频 |
| GET/POST | [`/cm/ncm/video/timeline/all`](netease-t0.md) | T0 · 获取全部视频列表 |
| GET/POST | [`/cm/ncm/video/timeline/recommend`](netease-t0.md) | T0 · 获取推荐视频 |
| GET/POST | [`/cm/ncm/video/url`](netease-t0.md) | T0 · 获取视频播放地址 |
| GET/POST | [`/cm/ncm/vip/growthpoint`](netease-t1.md) | T1 · vip 成长值 |
| GET/POST | [`/cm/ncm/vip/growthpoint/details`](netease-t1.md) | T1 · vip 成长值获取记录 |
| POST | [`/cm/ncm/vip/growthpoint/get`](netease-t2.md) | T2 · 领取 vip 成长值 |
| POST | [`/cm/ncm/vip/growthpoint/getall`](netease-t2.md) | T2 · 一键领取所有 vip 成长值 |
| GET/POST | [`/cm/ncm/vip/info`](netease-t1.md) | T1 · 获取 VIP 信息 |
| GET/POST | [`/cm/ncm/vip/info/v2`](netease-t1.md) | T1 · 获取 VIP 信息(app 端) |
| POST | [`/cm/ncm/vip/sign`](netease-t2.md) | T2 · 黑胶乐签打卡 |
| GET/POST | [`/cm/ncm/vip/sign/detail`](netease-t1.md) | T1 · 黑胶乐签详情 |
| GET/POST | [`/cm/ncm/vip/sign/history`](netease-t1.md) | T1 · 黑胶乐签历史 |
| GET/POST | [`/cm/ncm/vip/sign/info`](netease-t1.md) | T1 · 黑胶乐签未来打卡信息 |
| GET/POST | [`/cm/ncm/vip/tasks`](netease-t1.md) | T1 · vip 任务 |
| GET/POST | [`/cm/ncm/vip/tasks/v1`](netease-t1.md) | T1 · （文档未收录） |
| GET/POST | [`/cm/ncm/vip/timemachine`](netease-t1.md) | T1 · 黑胶时光机 |
| POST | [`/cm/ncm/voice/delete`](netease-t2.md) | T2 · 播客删除 |
| GET/POST | [`/cm/ncm/voice/detail`](netease-t0.md) | T0 · 播客声音详情 |
| GET/POST | [`/cm/ncm/voice/lyric`](netease-t0.md) | T0 · 获取声音歌词 |
| POST | [`/cm/ncm/voice/upload`](netease-t2.md) | T2 · 播客上传声音 |
| GET/POST | [`/cm/ncm/voicelist/detail`](netease-t0.md) | T0 · 播客列表详情 |
| GET/POST | [`/cm/ncm/voicelist/list`](netease-t0.md) | T0 · 播客声音列表 |
| GET/POST | [`/cm/ncm/voicelist/list/search`](netease-t0.md) | T0 · 播客声音搜索 |
| GET/POST | [`/cm/ncm/voicelist/my/created`](netease-t1.md) | T1 · 我创建的播客声音 |
| GET/POST | [`/cm/ncm/voicelist/search`](netease-t0.md) | T0 · 播客列表 |
| POST | [`/cm/ncm/voicelist/trans`](netease-t2.md) | T2 · 播客声音排序 |
| GET/POST | [`/cm/ncm/yunbei`](netease-t1.md) | T1 · 云贝 |
| GET/POST | [`/cm/ncm/yunbei/expense`](netease-t1.md) | T1 · （文档未收录） |
| GET/POST | [`/cm/ncm/yunbei/info`](netease-t1.md) | T1 · 云贝账户信息 |
| POST | [`/cm/ncm/yunbei/rcmd/song`](netease-t2.md) | T2 · 云贝推歌 |
| GET/POST | [`/cm/ncm/yunbei/rcmd/song/history`](netease-t1.md) | T1 · 云贝推歌历史记录 |
| GET/POST | [`/cm/ncm/yunbei/receipt`](netease-t1.md) | T1 · （文档未收录） |
| POST | [`/cm/ncm/yunbei/sign`](netease-t2.md) | T2 · 云贝签到 |
| POST | [`/cm/ncm/yunbei/task/finish`](netease-t2.md) | T2 · 云贝完成任务 |
| POST | [`/cm/ncm/yunbei/task/finish/v1`](netease-t2.md) | T2 · 云贝广告任务 - 完成任务领取云贝 |
| GET/POST | [`/cm/ncm/yunbei/task/list/v1`](netease-t1.md) | T1 · 云贝广告任务 - 今日任务状态 |
| GET/POST | [`/cm/ncm/yunbei/task/recommend/song`](netease-t1.md) | T1 · 云贝广告任务 - 获取推荐歌曲 |
| GET/POST | [`/cm/ncm/yunbei/tasks`](netease-t1.md) | T1 · 云贝所有任务 |
| GET/POST | [`/cm/ncm/yunbei/tasks/todo`](netease-t1.md) | T1 · 云贝 todo 任务 |
| GET/POST | [`/cm/ncm/yunbei/today`](netease-t1.md) | T1 · 云贝今日签到信息 |
| GET | [`/cm/qqmusic/search`](qqmusic.md) | QQ 音乐 · 网易云形状兼容接口 |
| GET | [`/cm/qqmusic/song/detail`](qqmusic.md) | QQ 音乐 · 网易云形状兼容接口 |
| GET | [`/cm/qqmusic/lyric`](qqmusic.md) | QQ 音乐 · 网易云形状兼容接口 |
| GET | [`/cm/qqmusic/album`](qqmusic.md) | QQ 音乐 · 网易云形状兼容接口 |
| GET | [`/cm/qqmusic/artist`](qqmusic.md) | QQ 音乐 · 网易云形状兼容接口 |
| GET | [`/cm/qqmusic/artist/albums`](qqmusic.md) | QQ 音乐 · 网易云形状兼容接口 |
| GET | [`/cm/qqmusic/playlist`](qqmusic.md) | QQ 音乐 · 网易云形状兼容接口 |
| GET | [`/cm/qqmusic/song/url`](qqmusic.md) | QQ 音乐 · 网易云形状兼容接口 |
| GET | [`/cm/qqmusic/login/channels`](qqmusic.md) | QQ 音乐 · 扫码与会话 |
| POST | [`/cm/qqmusic/login/qr/key`](qqmusic.md) | QQ 音乐 · 扫码与会话 |
| POST | [`/cm/qqmusic/login/qr/create`](qqmusic.md) | QQ 音乐 · 扫码与会话 |
| POST | [`/cm/qqmusic/login/qr/check`](qqmusic.md) | QQ 音乐 · 扫码与会话 |
| POST | [`/cm/qqmusic/login/qr/cancel`](qqmusic.md) | QQ 音乐 · 扫码与会话 |
| GET | [`/cm/qqmusic/login/status`](qqmusic.md) | QQ 音乐 · 扫码与会话 |
| POST | [`/cm/qqmusic/login/refresh`](qqmusic.md) | QQ 音乐 · 扫码与会话 |
| POST | [`/cm/qqmusic/logout`](qqmusic.md) | QQ 音乐 · 扫码与会话 |
| GET | [`/cm/qqmusic/native/comment/count`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/comment/hot`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/comment/list`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/comment/new`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/getAlbumInfo/{albummid?}`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/getLyric/{songmid?}/{isFormat?}`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/getMusicPlay/{songmid?}`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/getSingerAlbum/{singermid?}/{limit?}/{page?}`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/getSingerHotsong/{singermid?}/{limit?}/{page?}`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/getSongInfo/{songmid?}/{songid?}`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/getSongListDetail/{disstid?}`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/mv/detail`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/mv/list`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/mv/url`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/radio/categories`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/radio/list`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/radio/recommendation-modes`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/radio/recommendation-tracks`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/radio/tracks`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/recommend/categories`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/recommend/categories/all`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/recommend/category-playlists`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/recommend/category-playlists/sorted`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/recommend/feed`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/recommend/new-albums`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/recommend/new-songs`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/recommend/playlists`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/recommend/radar`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/recommend/toplist`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/recommend/toplists`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/search`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/search/hot`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/search/match`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/search/suggest`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/search/users`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/singer/detail`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/singer/homepage`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/singer/list`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/singer/mvs`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/singer/similar`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/singer/songs`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| POST | [`/cm/qqmusic/native/song/batch`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/song/fav-count`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/song/labels`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/song/mvs`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/song/related-playlists`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/song/replacement`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/song/similar`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/song/versions`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| POST | [`/cm/qqmusic/native/user/album/subscribe`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/user/albums`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/user/blacklist`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| POST | [`/cm/qqmusic/native/user/blacklist/add`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| POST | [`/cm/qqmusic/native/user/blacklist/remove`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/user/blacklist/style-options`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/user/cloud`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/user/daily-songs`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/user/daily-songs/history`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/user/daily-songs/history/dates`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/user/detail`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/user/guess-you-like`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/user/guess-you-like/modes`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/user/guess-you-like/tracks`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/user/liked-songs`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/user/listening-rank`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/user/music-gene`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/user/personal-fm`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/user/playlist`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/user/playlist-detail`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| POST | [`/cm/qqmusic/native/user/playlist/create`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| POST | [`/cm/qqmusic/native/user/playlist/delete`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| POST | [`/cm/qqmusic/native/user/playlist/rename`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| POST | [`/cm/qqmusic/native/user/playlist/subscribe`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| POST | [`/cm/qqmusic/native/user/playlist/tracks`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/user/recommendation-preferences`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| POST | [`/cm/qqmusic/native/user/recommendation-preferences/update`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| POST | [`/cm/qqmusic/native/user/song/like`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/user/subscription-status`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
| GET | [`/cm/qqmusic/native/user/vip`](qqmusic.md) | QQ 音乐 · QQ Music API 原生业务接口 |
