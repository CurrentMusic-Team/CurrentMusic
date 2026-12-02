# 流声引擎掌上客户端

Kotlin、Jetpack Compose 和 Media3 原生客户端。使用流声账号和现有服务 API。
生产应用 ID 为 `com.rcst20.currentmusic.engine`，CI 预览包为
`com.rcst20.currentmusic.engine.debug`。支持 Android 8.0 及以上。

预览 APK 位于仓库 Actions 的「流声引擎掌上客户端」工作流产物
`engine-android-debug`。构建、测试与签名由 GitHub Actions 执行。
真机按指定提交安装同一 CI 产物，并记录音质、音轨与输出链路证据。

[五阶段计划](../docs/android-native-five-phase-plan.md) ·
[Web 对齐验收矩阵](../docs/android-native-feature-matrix.csv)

## 真机验收记录

在受控 GitHub Actions runner 上运行同一份构建产物，并记录工作流链接、提交、设备型号、
Android 版本、选中的编码、系统输出路由和设备端的输出证据。Atmos 使用有授权的
E-AC-3 JOC 样本，分别测试网易云原音源与 B 站直链或 DASH，再切换到普通输出验证自动降档。
臻音使用独立授权样本。每一档记录实际取流、解码、拖动和播放结果。

托管模拟器采用隔离的 HTTPS 接口和合成音频，验证账号、媒体请求和原生播放服务。
真机设备、Atmos 输出和真实上游全音质矩阵仍待验收。
