# OpenCT For Android UI/UX 设计系统规范（v0.9.0）

本文档定义 OpenCT 影视模式与 OpenCM 音乐模式共用的唯一原生设计语言，对应源码核心：`EngineTokens.kt`、`EngineTheme.kt`、`EngineGlass.kt`、`EngineMotion.kt`、`OpenCtDesign.kt`、`OpenCtFilters.kt`、`CtMediaDetailScaffold.kt`、`UnifiedSettingsPage.kt`。

## 1. 色彩与语义令牌

- **单一品牌主色**：浅色 `#1A56A6` / 深色 `#5DA9FF`（`EngineTheme.kt` 与 `ctCinemaColors` 完全统一，消除模式切换色偏）。
- **中性阶梯**：深色采用纯黑曜石分层（`#0A0B0E` 背景 → `#13151B` 卡片 → `#1B1E26` 容器 → `#242833` 高亮容器），浅色采用纯净冷灰白阶梯（`#F6F7FA` → `#FFFFFF` → `#ECEFF5` → `#E3E7F0`）。
- **语义色 (`LocalSemanticColors`)**：业务组件禁止直接书写 `Color(0x...)`，统一读取：
  - `ratingGold`：评分徽标（深 `#F2C46D` / 浅 `#9A610C`）
  - `rankGold/Silver/Bronze(Bg/Fg)`：排行榜前三徽标
  - `statusOk` / `statusWarn`：节点延迟、连接状态与健康度
  - `chorusAccent`：音乐进度条副歌区间高亮与跳转图标
  - `cardBorder`：0.5dp 纵深细边线（深色白 7%、浅色黑 6%）
  - `glassBase`：Haze 2.2.0 液态玻璃底色基值
- **图标纪律**：全应用禁止使用 Emoji 或 Unicode 字符（`★`、`↗`）替代图标，统一使用 `res/drawable/ic_*.xml` 24dp Lucide 矢量图标（`strokeWidth = 1.85`、`strokeLineCap = round`）。

## 2. 间距、排版与宽度分级

- **4/8dp 基准刻度 (`EngineSpacing`)**：`Xs = 4dp`、`Sm = 8dp`、`Md = 12dp`、`Lg = 16dp`、`PageCompact = 20dp`、`PageExpanded = 28dp`、`Section = 24dp`。
- **最小触控热区**：全站可交互控件命中区 `>= 48dp`（视觉胶囊或圆钮可保持 `28–38dp`，外层透明容器扩展点击区）。
- **字体 (`EngineTypography`)**：补全 `displaySmall`、`headlineMedium/Small`、`titleLarge/Medium/Small`、`bodyLarge/Medium/Small`、`labelLarge/Medium/Small`；计时器、评分与排名数字启用等宽数字（`fontFeatureSettings = "tnum"`）。
- **窗口宽度分级 (`WindowWidthClass`)**：
  - `COMPACT` (`< 600dp`)：底部悬浮液态玻璃 `FloatingNavDock`，单栏布局，页面水平边距 `20dp`。
  - `MEDIUM` (`600–839dp`)：底部 `FloatingNavDock`，海报自适应 4 列，播放器/详情按高度条件进入左右分栏。
  - `EXPANDED` (`>= 840dp`)：左侧悬浮液态玻璃 `AdaptiveNavRail`（宽 `84dp`），内容区域 `start` 自动避让；最大宽度按内容类型收敛（表单 `560dp` / 列表与设置 `860dp` / 网格 `1240dp`）。

## 3. 壳层、导航与设置统一

- **顶栏 (`ProgressiveBlurHeader`)**：根页签与未登录态保留 `ModePicker`（`OpenCT` / `OpenCM`）；子页统一展示返回按钮与真实子页标题，避免页面内重复大标题。
- **统一设置中心 (`UnifiedSettingsPage`)**：顶部账号卡片（共享 `UnifiedAvatar` 挂件）→ 当前模式专属分组（OpenCT 同步/直连/弹幕 / OpenCM 曲库/队列/桌面歌词/背景律动）→ 通用外观（主题、液态玻璃、封面雾化）→ 账户与安全（账号中心、设备管理、退出登录）→ 数据与备份 → 更新、关于与开发者 API 文档。
- **共享详情骨架 (`CtMediaDetailScaffold`)**：影片详情与目录详情复用同一套视差头图、悬浮返回/标题胶囊、实时测量高度的 `stickyHeader` 避让偏移、底部悬浮快捷播放胶囊与 `>=680dp` 宽屏左右粘性分栏。

## 4. 交互手势与动效规范

- **统一曲线 (`EngineMotion`)**：延续 `0.8x` 舒缓节奏与 `cubic-bezier(0.16, 1, 0.3, 1)`，严格响应系统「减弱动态效果」（`LocalReducedMotion`）。
- **定向转场**：同级 Tab 按索引差决定左右滑入方向；详情页子筛选切换使用平滑淡入淡出，避免无关横向甩动。
- **OpenCT 视频播放器手势层**：保留 `Media3 Material3 Player` 与 `TextureView`，叠加非抢占手势：
  - 单击显隐控制栏；双击左侧/右侧 `±10s`（连续累计 HUD）；
  - 左侧/右侧竖滑调节亮度与音量（居中玻璃 HUD）；
  - 横滑拖动预览时间（松手提交 `seekTo`）；
  - 长按临时 `2×`（超过滑动阈值自动取消）；
  - 全屏防误触锁屏键、画面比例循环（适应/填充/拉伸）、片尾 5 秒自动连播倒计时浮卡。
- **OpenCM 音乐播放器微交互**：
  - 迷你播放器水平切歌带实时阻尼 `translationX` 跟手位移与窄屏队列入口；
  - 全屏播放页封面区与顶栏支持垂直下滑阻尼收起，不与歌词垂直滚动冲突；
  - 更多操作弹层顶部 4 宫格高频快捷卡片 + 下方分组行。

## 5. 无障碍与交付前核验清单

- 正文与次级文本对比度在深浅两套主题及沉浸舞台下均按 WCAG AA（`>=4.5:1`）控制。
- 装饰性图标设置 `contentDescription = null`，独立图标按钮均提供清晰中文描述与 `engineFocusRing` 双层焦点环。
- 全部交互条目保留长按「如何调用它？」(`apiHelp`) 入口。
- Hero 自动轮播支持指示点点击切页，并在系统减弱动态效果或用户拖动时暂停。
