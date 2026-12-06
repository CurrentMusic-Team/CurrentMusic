# OpenCM 0.3.2：点击播放闪退修正

## 源码定位

应用启动时 EngineViewModel 会连接音乐 PlaybackService，创建音乐 MediaSession。
点击 OpenCT 点播或直播后，OpenCtPlayerActivity 连接 OpenCtPlaybackService，再创建视频 MediaSession。
两处此前均未调用 setId，使用默认空字符串。Media3 要求同一包内的会话 ID 唯一，
第二次创建同 ID 会话会在服务 onCreate 中抛出 IllegalStateException，使进程退出；
播放器页面的连接错误提示无法拦截另一个服务中的此类异常。

此处是源码与库契约可确定的崩溃路径，尚未取得用户设备的崩溃堆栈。
参考 [Android 官方会话唯一性说明](https://developer.android.com/media/media3/session/control-playback#unique_session_id)
及 [Media3 1.11.1 源码](https://github.com/androidx/media/blob/1.11.1/libraries/session/src/main/java/androidx/media3/session/MediaSession.java)。

## 修复

- 音乐会话显式使用 `opencm.music`；视频会话显式使用 `openct.video`。
- 视频使用独立的通知 ID（默认音乐通知 ID + 1）和 `openct_playback` 通知频道，避免通知互相替换或取消。
- 版本 `0.3.2` / versionCode `21`，延续包名、签名与在线更新源；无需清空账号、队列或观影记录。

按本机 AGENTS.md 的用户约定，不运行测试，不启动模拟器，直接进行 GitHub Actions 签名生产构建。
发布仍核对 CI 提交、包名、版本、签名、文件大小和 SHA-256；构建通过不能表述为真机播放已验证。
