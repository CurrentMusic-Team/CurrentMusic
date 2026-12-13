# OpenCM 原生空间音频

生产 CI 将解码库编译为 ARM64、ARMv7、x86_64 和 x86 的 JNI 库（16 KB ELF 页对齐），交给 Media3 扩展音频 renderer 输出 PCM16。自动模式优先使用平台支持的杜比路径，软件路径根据设备选择双耳虚拟化或立体声缩混，亦可手动指定；软件渲染不代表 Dolby 认证或原生渲染器的等价效果。

- HRTF 数据经固定 SHA-256 校验后作为 APK 共享资源保存一份，由各 ABI 按需加载；不会在四种原生库中重复嵌入。
- OpenJOC：Apache-2.0，锁定 `eb8b5f5bd6f2701ba79cb5797ffd9f32c3c7f279`。
- avs3a-rust：MIT，锁定 `c3dee09e746ce35fef288ce185007f69f9aec14d`；经 `scripts/prepare-avs3a.py` 排除规范模型与表，改用校验后的运行时资源。不得将上游 `assets/` 编入仓库或 APK。
- `src/renderer.rs` 与资源准备脚本复用 CurrentMusic Web 解码器适配代码（MIT）。

AV3A 的 M4A 先下载到私有临时缓存（上限 96 MB），解析样本表生成可 seek 的压缩包索引，再由 Media3 逐包解码。不会整首解码为 PCM 缓存；首次等待时间高于普通音质。复杂非恒等 MP4 编辑时间轴暂不支持，准备失败恢复兼容音质并提示。

第三方依赖仅在 CI 拉取，`vendor-*`、原生库和缓存不提交。生产构建不运行测试。
