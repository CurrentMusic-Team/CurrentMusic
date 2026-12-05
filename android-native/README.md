# OpenCM

Kotlin、Jetpack Compose 和 Media3 原生客户端。使用流声账号和现有服务 API。
生产应用 ID 为 `com.rcst20.currentmusic.engine`，CI 预览包为
`com.rcst20.currentmusic.engine.debug`。支持 Android 8.0 及以上。

生产 APK 位于仓库 Actions 的「OpenCM · 生产构建」工作流产物
`currentmusic-engine-pocket-production`。正式包从 `0.2.0` 开始使用独立签名，
可以与旧调试预览并装。生产工作流只执行签名构建，并附 SHA-256 校验文件。

[五阶段计划](../docs/android-native-five-phase-plan.md) ·
[Web 对齐验收矩阵](../docs/android-native-feature-matrix.csv)

## 真机验收记录

在受控 GitHub Actions runner 上运行同一份构建产物，并记录工作流链接、提交、设备型号、
Android 版本、选中的编码、系统输出路由和设备端的输出证据。Atmos 使用有授权的
E-AC-3 JOC 样本，分别测试网易云原音源与 B 站直链或 DASH，再切换到普通输出验证自动降档。
臻音使用独立授权样本。每一档记录实际取流、解码、拖动和播放结果。

首期历史模拟器证据使用隔离的 HTTPS 接口和合成音频。
真机设备、Atmos 输出和真实上游全音质矩阵仍待验收。

## 在线更新

「设置 → 应用 → 检查更新」读取独立的
`https://music.20110208.xyz/app/engine-android.json`，下载对应版本 APK，
校验 SHA-256、包名、版本号和签名后交由 Android 安装器确认。
发布时从签名工作流取得产物，通过 `ci/publish_update.py` 先写入现有 APK
下载目录，再切换独立更新元数据。首次使用该功能需手动安装 v0.2.2。

## 界面设计

0.2.5 播放页参考 [shadcn/ui](https://github.com/shadcn-ui/ui) 的中性色与细边框，
通过 Compose 实现独立布局。播放页整合封面、曲目信息、进度、歌词、音质和队列，
窄屏可滚动，宽屏使用两栏。图标继续使用 Lucide，许可随包保留。

## API 文档与功能帮助

v0.2.6 开始，「设置 → 开发者 → 流声引擎完整 API 文档」在应用内打开完整在线文档，
保留文档站的目录、搜索、接口参数和示例。支持浏览历史返回、完整索引、重载和浏览器打开。
功能入口、按钮、分类、曲目与歌单卡片支持长按菜单「如何调用它？」，按功能跳到对应章节。
无障碍自定义操作也提供同一入口。主题、队列和客户端更新先展示对应的本机调用说明，
再链接相关服务端 API，不为本机操作编造服务端接口。

章节映射集中在 `ApiHelp.kt`。文档地址仅限固定 HTTPS 文档站；外链交给系统浏览器，
阅读器不接收流声登录凭据。WebView 仅用于在线开发文档，音乐与账号界面仍为原生 Compose。
完整文档需要联网；网络或服务错误显示重试与浏览器打开选项。

## A1：播放闭环（0.2.7）

支持队列增删、排序、下一首播放、列表/单曲/顺序/随机模式及后台定时。
队列按流声账号 ID 保存，重开保持暂停，点击播放重新取流；设置中可关闭恢复。
系统媒体会话与应用共享完整逻辑队列。详见 [A1 交付记录](../docs/android-native-a1-delivery.md)。
本批仍只由 GitHub Actions 生产构建，不运行测试；运行验收单独记录。

## A2：账号与安全（0.2.8）

「我的 / 设置 → 账号与安全」提供资料与头像、邮箱、密码、验证器、密保、通行密钥、设备及
应用授权管理。账号内可重看原生引导。通行密钥需 Android 9+ 和可用凭据服务，服务端必须明确
关联该生产包名与签名；主 RP 已在保留 X 的基础上加入掌上客户端。
详情与未验收项见 [A2 交付记录](../docs/android-native-a2-delivery.md)。

## 排版与玻璃效果（0.2.9）

首页突出推荐歌单，搜索框移到筛选项上方，宽屏歌单采用双列。导航、迷你播放器、
设置、账号入口及文档工具栏使用统一的半透明面板。播放页和封面头图借用当前封面的颜色，
在 Android 12 及以上通过 Compose 模糊独立背景图层，旧版使用主题渐变。
可在「设置 → 外观」关闭毛玻璃与封面雾化。

设计参考 CurrentMusic Web 的玻璃主题及 [OuterTune](https://github.com/OuterTune/OuterTune)、
[Finamp](https://github.com/finamp-app/finamp) 的音乐界面。效果由原生 Compose 与现有封面加载实现。

## 流声音乐（0.2.10）

主屏显示名称改为「流声音乐」，启动图标采用蓝底声波，并提供系统主题图标。
歌单页按服务端账号默认来源加载，分页保留已有条目，收藏操作与当前来源一致。
歌单卡片展示封面、来源和曲目数，筛选状态在返回列表时保留。新建后打开歌单详情，
导入后可查看歌单及跳过的曲目数量。歌单详情分页发现聚合歌单版本变化时提示刷新。

## OpenCM 界面改版（0.2.11）

应用名称改为 **OpenCM**，包名、生产签名与更新通道延续旧版，可覆盖安装。
主页提供日期、搜索、曲库/发现快捷入口、精选歌单、每日推荐与最近播放；推荐分区可播放全部，
曲目保留收藏和加入歌单操作。播放页强调封面、歌词、曲目信息与主控，支持窄屏滚动、宽屏双栏。
用户页展示真实头像、昵称、简介与本机队列信息，按音乐账号、资料、安全及设备分组。
迷你播放器补上上一首/下一首、队列、拖动进度与时间；加载、重试和 QQ 登录提示与完整播放器共用逻辑。
队列内可切换模式或打开定时关闭。全部新增操作保留长按 API 帮助与无障碍描述。

参考 Web 的 `pages/home-sections.js`、`profile-card.js` 与 `player-ui.js`，以及
[OuterTune](https://github.com/OuterTune/OuterTune) 和
[Retro Music Player](https://github.com/RetroMusicPlayer/RetroMusicPlayer) 的公开页面与截图；
本次 Compose 代码独立实现，不引入其源码、图片、图标或新依赖。
详见 [设计与交付边界](../docs/android-native-opencm-design.md)。
生产构建仅使用 GitHub Actions；本批不运行测试，真实设备交互仍待使用反馈。
