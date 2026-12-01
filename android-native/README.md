# 流声引擎掌上客户端

Kotlin、Jetpack Compose 和 Media3 原生客户端。使用流声账号和现有服务 API。
生产应用 ID 为 `com.rcst20.currentmusic.engine`，CI 预览包为
`com.rcst20.currentmusic.engine.debug`。支持 Android 8.0 及以上。

生产 APK 位于仓库 Actions 的「流声引擎掌上客户端 · 生产构建」工作流产物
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
