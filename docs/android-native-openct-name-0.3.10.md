# OpenCT 0.3.10：应用改名与默认影视模式

- Android 应用标签从 OpenCM 改为 OpenCT，系统桌面、应用列表及安装器读取同一 app_name。
- 新安装默认 OpenCT；升级旧版后也通过一次性本机标记切到 OpenCT，避免旧 app_mode=OpenCM 覆盖新默认。
  迁移完成后继续记住用户手动选择的模式，无效 / 缺失模式值回落 OpenCT。
- OpenCM 继续作为音乐模式名称；音乐与影视的账号、收藏、进度、队列和外观偏好不清除。
  音乐授权深链仍进入所需的授权界面，保留原有授权路由。
- 关于、退出提示、更新源说明、新登录设备名称和生产工作流名称改为 OpenCT；音乐模式内的 OpenCM 名称保留。
- 版本 `0.3.10` / versionCode `29`，包名 `com.rcst20.currentmusic.engine` 和生产签名不变。
  沿用 engine-android.json、下载文件命名规则和历史 `opencm-v<version>` 标签前缀，维持旧版在线升级兼容。
  新 Release 标题与 APK 附件使用 OpenCT 名称，不设为统一仓库 latest。

按本机 AGENTS.md，不运行测试、模拟器或本机 APK 构建；直接使用 GitHub Actions 签名生产构建。
发布核对 CI 提交、包名、应用标签、版本、签名、大小、SHA-256 及在线下载文件一致性。
