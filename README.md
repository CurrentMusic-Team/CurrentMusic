<div align="center">

<img src="assets/brand/currentmusic-icon.png" width="96" height="96" alt="CurrentMusic 标志">

# CurrentMusic（流声音乐）

**简体中文** · [English](README-en.md)

**多平台云端音乐与媒体体验，也是可自托管的开源流声引擎（CurrentMusic Engine）。**

多平台曲库与聚合歌单 · 逐字歌词与空间音频 · 一起听与社区 AI · 外接协议与远程 MCP

<p>
  <a href="CHANGELOG.md"><img src="https://img.shields.io/github/v/release/CurrentMusic-Team/CurrentMusic?style=flat-square&amp;color=216359&amp;label=%E7%89%88%E6%9C%AC" alt="最新发布版本"></a>
  <a href="https://github.com/CurrentMusic-Team/CurrentMusic/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/CurrentMusic-Team/CurrentMusic/ci.yml?branch=main&amp;style=flat-square&amp;label=CI" alt="主分支构建状态"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-216359?style=flat-square" alt="MIT 许可"></a>
  <a href="https://music.20110208.xyz/home/engine/"><img src="https://music.20110208.xyz/cm/badges/powered-by.svg?v=4" alt="由 流声引擎 强力驱动" width="144" height="28"></a>
</p>

**[打开 Web 播放器](https://music.20110208.xyz/app/)** · **[项目官网](https://music.20110208.xyz/)** · **[流声引擎](https://music.20110208.xyz/home/engine/)** · **[在线 API 文档](https://music.20110208.xyz/api-docs/)** · **[服务状态](https://music.20110208.xyz/status/)** · **[社区客户端 CurrentMusicX](https://github.com/bileizhen/CurrentMusicX)**

[界面预览](#界面预览) · [客户端与开放生态](#客户端与开放生态) · [多平台与功能一览](#多平台与功能一览) · [系统架构与实现原理](#系统架构与实现原理) · [自托管与构建](#自托管与构建) · [文档导航](#文档导航)

</div>

## 界面预览

<p align="center">
  <a href="docs/screenshots/readme-web-home.png"><img src="docs/screenshots/readme-web-home.png" width="300" alt="CurrentMusic Web 手机首页，显示一键开听、每日推荐与排行榜"></a>
  <a href="docs/screenshots/readme-web-player.png"><img src="docs/screenshots/readme-web-player.png" width="300" alt="CurrentMusic Web 手机播放页，显示封面动态取色、逐字歌词入口与播放控制"></a>
</p>

<p align="center"><sub>当前 Web 界面 · 演示曲库 · 点击图片查看原图</sub></p>

<details>
<summary>查看桌面双栏播放页</summary>

<p align="center">
  <a href="docs/screenshots/readme-web-desktop.png"><img src="docs/screenshots/readme-web-desktop.png" width="840" alt="CurrentMusic Web 桌面双栏播放页，左侧为封面和播放控制，右侧为歌词"></a>
</p>

</details>

## 客户端与开放生态

| 端 / 接入方式 | 形态与定位 | 核心说明 |
| --- | --- | --- |
| **CurrentMusic Web** | `web/` · 浏览器即用 | MDUI 2 + Material You 封面动态取色、辉光逐字歌词、Material 3 / 简约玻璃 / Aimo 风格；响应式覆盖手机、平板、桌面与手表，支持 CDN 指纹原子部署。 |
| **CurrentMusic Android 壳** | `app/` · WebView + Media3 | 复用 Web 界面，内置 Media3 ExoPlayer 支持哔哩哔哩原始 E-AC-3 JOC 杜比音轨直通/解码；最低支持 Android 7.0（API 24）。 |
| **CurrentMusicX** | [社区原生 Android 客户端](https://github.com/bileizhen/CurrentMusicX) | 默认使用平台直连音源，可连接流声引擎使用站内账号、聚合歌单、听歌房、外接音乐服务协议、落雪 7 档音质与 CI 新功能投票。 |
| **CurrentMusic for Windows** | `windows/` · WinUI 3 / MyGo | C# / WinUI 3 原生客户端 v1.0.0（x64 / ARM64 自包含 MSI，见 [Windows 说明](windows/README.md)），以及 Go + MyGo 2.0 技术原型（见 [MyGo 原型](windows/mygo/README.md)）。 |
| **落雪音乐自定义音源** | `/cm/lx/source.js` | 生成专属直链导入落雪客户端，为网易云与酷狗提供最高 7 档音质（标准 / 极高 / 无损 / 24bit / Hi-Res / 高清臻音 / 超清母带）。[音源说明](docs/lx-music-source.md) |
| **外接音乐服务协议 v1** | `/cm/music-service/v1/*` | 基于 **CurrentStation 通行证**（OAuth 2.0 + PKCE），向第三方客户端开放统一的多平台检索、播放、歌词与曲库能力。[协议](docs/music-service-api.md) · [通行证](docs/passport-api.md) |
| **后台管理远程 MCP Server** | `/mcp` · Streamable HTTP | 基于 OAuth 2.1 + PKCE（S256）+ RFC 7591 动态注册，提供 **40 个**后台管理工具与 5 个只读 Resources；支持 Magpie、Claude、Cursor、VS Code、Codex 等 AI 客户端浏览器授权运维。[MCP 文档](docs/admin-mcp-api.md) |

## 多平台与功能一览

### 多平台支持矩阵

| 平台（标识） | 曲库 / 检索 / 发现 | 音质与空间音频 | 逐字歌词与字幕 | 个人账号 / 同步 | 上游依赖（独立部署） |
| --- | --- | --- | --- | --- | --- |
| **网易云音乐**（`netease`） | 搜索、歌词搜歌、日推、榜单、私人漫游、评论、MV、云盘 | 匿名服务端 SVIP 取址；自动最高音质（含杜比全景声 / 臻音全景声 / 超清母带） | 官方 YRC 优先 → LDDC 补全 → 估算轴 `wSynth` | 绑定网易云账号、歌单/红心、听歌时长实时同步 | `api-enhanced`（`CM_NCM_BASE`） |
| **QQ 音乐**（`qqmusic`） | 搜索、发现、榜单、评论、MV、漫游、电台 | 服务端 Cookie 注入覆盖全部 11 大类音质（14 细分档位：杜比 / 360RA / DTS:X / 臻品母带 4.0 / 臻品全景声 4.0 / 臻品音质 2.0 / Hi-Res / 无损 / HQ / NAC / 标准），支持直连回退代理 | LDDC 复核 QRC 逐字轴，保留官方译文 | 个人扫码会话、站内独立 QQ 曲库、歌单导入 | `QQ Music API v3.3.6`（`CM_QQ_MUSIC_BASE`）与取流适配器（`CM_QQ_PLAYBACK_BASE`） |
| **酷狗概念版**（`kugou`） | 搜索、歌词搜歌、榜单、歌单广场、歌手目录、MV、有声节目 | 概念版音质取流与流式媒体代理 | 保留酷狗逐字轴、译文与罗马音 | 个人账号会话与站内歌单同步 | `KuGouMusicApi`（`platform=lite`，`CM_KUGOU_BASE`） |
| **哔哩哔哩**（`bilibili`） | 关键词 / BV / 链接搜视频分 P 与 MV、番剧搜索与分集 | DASH 音轨与 E-AC-3 JOC 空间音频（Web OpenJOC 双耳软解 / Android Media3 原生播放） | LDDC 歌词匹配与规范化弹幕 | 纳入流声聚合歌单 | TZFC Bilibili 适配器（`CM_BILIBILI_BASE`） |
| **YouTube Music**（`ytmusic`） | 歌曲、视频、专辑、歌手、歌单搜索、联想与详情 | 音频流媒体代理播放；参与网易云不可用时的跨平台回退 | 歌词读取 | — | 独立适配器（`CM_YTMUSIC_BASE`） |
| **汽水音乐**（`qishui`） | 聚合歌单曲目引用与筛选 | 标记 `directOnly` / 平台直连，由支持直连的客户端播放 | — | 纳入全平台「我喜欢」与混排聚合歌单 | 无需服务端上游 |
| **CurrentTV**（`currenttv`） | 影视片源目录、搜索、详情与分集（与音乐曲库分离） | HLS 播放代理 | — | 暂不纳入音乐收藏与历史 | LibreTV（`CM_CURRENTTV_BASE`） |

### 核心功能

| 领域 | 支持能力 |
| --- | --- |
| **发现与检索** | 全局平台切换、分类搜索、按歌词搜歌（同次请求补全真实前后文）、公开专辑曲库补全、每日推荐、排行榜、私人漫游、心动模式、电台与有声节目。 |
| **播放、音质与空间音频** | 自动最高音质协商、五级跨平台自动回退链（网易云官方 → QQ 音乐 → 酷狗概念版 → YouTube Music → 灰色曲目匹配）、Web 空间音频软件解码（**OpenJOC WASM** 解码杜比 E-AC-3 JOC + **AV3A WASM** 解码臻音全景声 Audio Vivid）、Android Media3 原生 JOC 播放、Web Audio 真音频频谱、副歌跳转与版本推荐。 |
| **逐字歌词与翻译** | 网易云官方 YRC 优先，缺失时由独立 GPL-3.0 LDDC 桥接从 QQ / 酷狗 / 网易云等源补全并复核官方正文，最后回退到自研 `wSynth` 估算轴；支持双语翻译、罗马音与辉光逐字渲染（旧版 WebView 优雅降级）。 |
| **流声聚合歌单与曲库** | 每账号内置全平台「我喜欢」流声聚合歌单（自动汇聚网易云、QQ、酷狗、汽水、B 站 5 平台收藏）、跨平台混排自建歌单、原平台 App / 聚合双源模式切换、账号与公开链接歌单导入、直连曲目标记、最近播放与听歌统计。 |
| **一起听、社交与 AI** | SSE 同步听歌房与队列管理、公共聊天室、好友 / 群组 / 动态广场 / 图片与视频个人横幅、歌曲分享卡与服务端分享图、**CurrentMusicAI**（z.ai 主模型 + DeepSeek 回退、联网搜索、站内搜歌与卡片引用）、AI 整理意见反馈与诊断附件。 |
| **账号安全、外观与运维** | WebAuthn 通行密钥、TOTP 两步验证、邮箱/短信验证码、CurrentStation OAuth 2.0 通行证、深浅主题与 Material You 动态取色 / 简约玻璃 / Aimo 风格、**后台管理远程 MCP Server**、Gatus 服务状态页与邮件通知、多平台流量统计与镜像测速。 |

## 系统架构与实现原理

```mermaid
flowchart TB
  subgraph Clients["客户端与开放生态"]
    Web["CurrentMusic Web / Android 壳 (MDUI 2 · OpenJOC & AV3A WASM · Media3)"]
    CMX["CurrentMusicX (社区原生 Android · 平台直连 / 外接协议)"]
    Win["CurrentMusic for Windows (WinUI 3 / MyGo 2.0)"]
    Ext["第三方生态 (外接协议 v1 · 落雪音源 · AI MCP 客户端)"]
  end

  subgraph Edge["边缘与静态服务层"]
    Proxy["HTTPS 反向代理 (Nginx / Caddy / PHP 入口 · RealIP · SSE 无缓冲)"]
    Static["静态站点 (官网 /home · API 文档 /api-docs · Gatus /status)"]
  end

  subgraph Engine["流声引擎后端 (Python 3.11+ 标准库 · SQLite WAL · ThreadingHTTPServer)"]
    Auth["账号 / Passkey / 2FA / CurrentStation OAuth 2.0"]
    Core["流声聚合曲库 · 听歌房 / 聊天 SSE · 社区 · AI 助手"]
    Playback["多平台编排与播放取址 (五级自动回退 · ffprobe 校验)"]
    AdminMCP["后台管理远程 MCP Server (/mcp · Streamable HTTP · OAuth 2.1)"]
  end

  subgraph Upstreams["独立部署的上游与可选扩展服务 (Loopback)"]
    NCM["NCM API (api-enhanced)"]
    QQ["QQ Music API v3.3.6 与取流适配器"]
    KG["KuGouMusicApi (概念版模式)"]
    BiliYT["Bilibili / YouTube Music / CurrentTV (LibreTV)"]
    LDDC["LDDC 逐字歌词桥 (独立 GPL-3.0 进程)"]
    Aux["AI (z.ai / DeepSeek) · SMTP / SMS · AV3A 运行时资产"]
  end

  Web --> Proxy
  CMX --> Proxy
  Win --> Proxy
  Ext --> Proxy
  Proxy --> Static
  Proxy --> Auth
  Proxy --> Core
  Proxy --> Playback
  Proxy --> AdminMCP
  Playback --> NCM
  Playback --> QQ
  Playback --> KG
  Playback --> BiliYT
  Playback --> LDDC
  Core --> Aux
```

### 1. 客户端分流与外接协议

- **CurrentMusic Web** 默认将搜索、详情、歌词、取址、账号与社区等业务请求发往 `/cm/`。可选 LeiZ 音源会直连 LeiZ；云盘分步上传通过引擎申请令牌并登记文件，文件本体可直传对象存储。
- **CurrentMusicX** 默认使用平台直连音源。支持外接音乐服务的版本可从服务网页发起连接，能力范围由 `/cm/music-service/descriptor` 声明。站内账号、聚合歌单、听歌房、社区和云端绑定走引擎；无本机网易云会话时，部分个人操作可复用引擎保存的云端绑定。歌词来源可独立配置。
- 第三方客户端统一通过 **CurrentStation 通行证**（OAuth 2.0 + PKCE）调用 `/cm/music-service/v1/{operation}`。 [外接音乐服务协议](docs/music-service-api.md) · [通行证接入](docs/passport-api.md)

### 2. 请求链、RealIP 隔离与五级播放回退

1. HTTPS 反向代理覆盖写入可信 `X-Real-IP` 并转发 `/cm/` 到 Python 后端（拒绝客户端自带 `realIP` 参数）。搜索与播放取址缓存按用户 IP 隔离；聊天室与听歌房通过 SSE 推送实时状态（反向代理需关闭 buffering）。
2. 个人网易云、QQ 与酷狗操作走独立鉴权路径：引擎校验 CurrentMusic 会话后，仅在服务端读取对应用户绑定凭据或会话摘要，不会把个人 Cookie 下发给匹配器。
3. **匿名 SVIP 取址**：已登录 CurrentMusic 用户请求 `GET /cm/ncm/song/url` 时，引擎读取 `CM_NCM_COOKIE` 注入发往 NCM API `/song/url/v1` 的上游请求。这里的「匿名」指无需绑定个人网易云账号。
4. **五级跨平台自动回退**：官方取址失败或仅返回试听片段时，默认严格按 **网易云官方 → QQ 音乐（服务端注入 Cookie）→ 酷狗概念版 → YouTube Music → 灰色曲目匹配（UNM / 落月 QQ）** 顺序回退。候选音频均校验真实文件头并通过 `ffprobe` 核验完整时长；匹配请求仅使用公开歌曲元数据，绝不携带用户或服务端网易云 Cookie。 [播放取址与匹配](docs/playback-sources.md) · [RealIP 策略](docs/realip.md)

### 3. 空间音频与开源合规边界

- Web 端优先使用浏览器原生 EC-3 / Android Atmos 解码；非原生浏览器开启「Web 空间音频软解」后，分别由 **OpenJOC WASM** 解码 `dolby`（E-AC-3 JOC）与 **AV3A WASM** 解码 `vivid`（Audio Vivid，需 WASM SIMD128）。
- `wasm/av3a-wasm/` 基于 MIT 上游构建，编译阶段剥离全部 UWA 模型/查表文件并替换为长度与 FNV-1a 校验的运行时注入，**公开仓库与 WASM 产物均不含任何 UWA 资产字节**；运行时资产通过服务器 `CM_AV3A_ASSETS_DIR` 按需下发。 [AV3A 上游说明](wasm/av3a-wasm/UPSTREAM.md)
- **LDDC** 为独立 GPL-3.0-only 进程，仅通过本机回环 HTTP 调用，源码不进入本仓库。

### 4. 后台管理远程 MCP 安全模型

- MCP 入口位于 `/mcp`（别名 `/cm/mcp`），支持 Streamable HTTP、RFC 9728 / RFC 8414 发现元数据、RFC 7591 动态客户端注册与强制 PKCE S256。
- 仅管理员账号可授权 `mcp.admin.*` Scope；每次工具调用实时校验 **`OAuth Scope ∩ 管理员当前有效 cm_permissions`**，管理员降权或禁用后令牌即时失效。
- 角色权限变更、重置用户密码、捐赠记录增删、私有反馈诊断 ZIP 与媒体附件下载等高危操作默认不对 MCP 开放；全部注册与调用写入审计表，并可在「设置 → 通行证授权管理」一键撤回。 [后台管理 MCP](docs/admin-mcp-api.md)

<details>
<summary>查看核心客户端与网易云详细分流图（经典版）</summary>

[![CurrentMusic 实现原理图](docs/images/architecture.png)](docs/images/architecture.png)

部署记录中亦包含独立的 `ncm-inject` 入口：对命中白名单且调用方未带 Cookie 的请求补上服务端 SVIP Cookie，再转发至 NCM API。上图展示 Web 与 CurrentMusicX 默认通过 `/cm/` 接入网易云链路的细节。 [部署记录](docs/api-5-phase-plan.md#1-实测拓扑)

</details>

## 自托管与构建

### 环境要求

| 组件 | 最低 / 推荐环境 |
| --- | --- |
| 后端引擎 | Python 3.11+（标准库 + SQLite WAL，无需外部数据库服务） |
| Web / 官网 / API 文档站 | Node.js 20+（CI 使用 Node.js 22） |
| Android 壳 | JDK 17、Android SDK Platform 37、Build Tools 34.0.0（`minSdk 24` / Android 7.0+） |
| Windows 客户端 | WinUI 3 v1.0.0：.NET 10 SDK + Windows SDK 26100；MyGo 2.0 原型：Go 1.27.3 |
| 可选上游与工具 | `api-enhanced`、QQ Music API v3.3.6、KuGouMusicApi、TZFC Bilibili、YT Music、LibreTV、LDDC、FFmpeg / `ffprobe` |

### 启动后端

在仓库根目录执行以下命令：

```bash
python3 -m venv .venv
. .venv/bin/activate
python3 -m pip install -r deploy/requirements-auth.txt -r deploy/requirements-search.txt
mkdir -p data
cp deploy/backend.env.example data/backend.env
# 编辑 data/backend.env，将 CM_DATA_DIR、CM_DB 等路径设为当前实例的绝对路径。
set -a
. data/backend.env
set +a
python3 backend/manage.py init-db
python3 backend/manage.py create-owner admin --nickname 管理员
python3 backend/cm_server.py
```

后端默认监听 `127.0.0.1:3010`，可用 `GET /health` 检查健康状态、`GET /cm/station/api-catalog` 获取机器可读接口目录。省略站长密码时会自动生成随机密码并仅显示一次。

账号、歌单等核心功能可独立启动；音乐与扩展能力按需配置 `CM_NCM_BASE` 及对应可选上游。生产 systemd 模板、Nginx 反代与 SSE 无缓冲配置、LDDC 安装、定时备份、Gatus 状态页、PHP 入口与邮件发信说明见：[后端说明](backend/README.md) · [部署模板](deploy/README.md) · [PHP 入口](deploy/php/README.md) · [Exim 发信](deploy/mail/README.md)。

### 构建与部署 Web 前端

```bash
npm --prefix web ci
python3 tools/check-js-refs.py
npm --prefix web run build
python3 tools/deploy-web.py --target data/app
```

构建产物写入 `app/src/main/assets/www/`。部署脚本会先同步静态资源，再原子切换带内容指纹的 `index.html`。

播放哔哩哔哩带 JOC 音轨的歌曲时，可在网页音质菜单手动选择「空间音频（软件双耳）」（首次使用加载 OpenJOC 与耳机渲染数据，输出 48 kHz 双声道）。

<details>
<summary>进阶构建：Android APK、Windows 客户端、AV3A WASM、官网与 API 文档站</summary>

**Android 壳**（默认读取 `web/src/version.js`，可通过 `VER_NAME` / `VER_CODE` 覆盖；签名密码通过 `CM_KS_PASS` 配置，密钥与密码仅保留在本机）：

```bash
export ANDROID_HOME=/path/to/android-sdk
bash build.sh
```

APK 输出到 `dist/`。Android App 通过 Media3 播放哔哩哔哩原始 E-AC-3 JOC 音轨，按系统解码器与输出设备直通能力提供杜比档。

**Windows 客户端**：

- WinUI 3 v1.0.0（.NET 10 / WiX MSI，x64 与 ARM64）：见 [windows/README.md](windows/README.md) 与 `.github/workflows/windows.yml`。
- Windows 2.0 原生技术原型（Go 1.27.3 + MyGo）：见 [windows/mygo/README.md](windows/mygo/README.md)。

**AV3A WASM 解码模块**：构建流程见 [wasm/av3a-wasm/UPSTREAM.md](wasm/av3a-wasm/UPSTREAM.md) 与 `.github/workflows/wasm-av3a.yml`；运行时资产须单独放置于服务器 `CM_AV3A_ASSETS_DIR`。

**官网与 API 文档站**：

```bash
# 官网复用 web/ 依赖，构建输出到 data/www
node site/build.mjs

# API 文档站从后端路由与登记表生成；可通过 NCM_API_DIR 指定独立 api-enhanced 源码目录
npm --prefix api-docs ci
npm --prefix api-docs run build
npm --prefix api-docs run publish
```

详见 [官网说明](site/README.md) 与 [文档站构建说明](api-docs/README.md)。

</details>

## 仓库目录

| 目录 | 内容 |
| --- | --- |
| `backend/` | Python 流声引擎后端：账号、通行证、多平台代理与取址、聚合曲库、听歌房/聊天 SSE、AI、远程 MCP Server |
| `web/` | Web 与 Android 共用前端（MDUI 2、动态取色、逐字歌词、空间音频 Worker、esbuild 构建） |
| `app/` | Android Java WebView 壳、Media3 ExoPlayer 音频桥及打包后的前端静态资源 |
| `windows/` | Windows 客户端源码：WinUI 3 v1.0.0 与 `mygo/` 2.0 原生 Go 技术原型 |
| `wasm/` | `av3a-wasm/` 臻音全景声 WASM 构建脚本与零资产注入改造层 |
| `site/` | 项目单页官网与 `engine/` 流声引擎独立官网 |
| `api-docs/` | 基于 Docusaurus 的在线 API 文档站源码 |
| `deploy/` | systemd、Nginx、RealIP、环境变量、LDDC 安装、备份脚本，以及 `gatus/` 状态页、`mail/` 发信、`php/` 反代入口 |
| `assets/` | 品牌图标与视觉素材（见 [资产说明](assets/brand/README.md)） |
| `tools/` | 构建、原子发布、回归测试、文档生成、开源边界扫描与上游安装维护脚本 |
| `docs/` | 平台接入、协议规范、运维部署、外观设计与版本规划专题文档 |

## 文档导航

高频入口：[后端说明](backend/README.md) · [部署模板](deploy/README.md) · [外接音乐服务协议](docs/music-service-api.md) · [播放取址与匹配](docs/playback-sources.md) · [流声聚合歌单](docs/aggregate-library-api.md) · [歌词接口](docs/lyrics-api.md) · [通行证接入](docs/passport-api.md) · [后台管理 MCP](docs/admin-mcp-api.md)

<details>
<summary>展开全部专题文档与子项目 README（按领域分类）</summary>

#### 平台与播放音源

- [网易云音乐 API](docs/netease-music-api.md) · [QQ 音乐 API](docs/qq-music-api.md) · [酷狗概念版 API](docs/kugou-concept-api.md) · [哔哩哔哩 API](docs/bilibili-api.md) · [YouTube Music API](docs/ytmusic-api.md) · [CurrentTV 影视 API](docs/currenttv-api.md)
- [播放音源与灰色曲目匹配](docs/playback-sources.md) · [自研音源导入与取链](docs/audio-sources-api.md) · [落雪音乐自定义音源](docs/lx-music-source.md) · [外接音乐服务协议 v1](docs/music-service-api.md)

#### 曲库、歌词与检索

- [流声聚合歌单与多端同步](docs/aggregate-library-api.md) · [歌词 API](docs/lyrics-api.md) · [哔哩哔哩 LDDC 歌词匹配](docs/bilibili-lyrics-api.md) · [按歌词搜索与命中前后文](docs/search-lyrics-api.md) · [搜索地区与公开曲库补充](docs/search-catalog.md)
- [搜索历史与多端同步](docs/search-history-api.md) · [听歌历史与时长同步（网易云）](docs/play-history-sync.md) · [多平台正在听歌状态与上报](docs/listening-status-api.md) · [私人漫游 API](docs/private-roaming-api.md) · [歌曲音质、副歌与其他版本](docs/song-insights-api.md)

#### 账号、认证与安全

- [CurrentStation 通行证接入文档](docs/passport-api.md) · [通行密钥（WebAuthn）](docs/passkeys-api.md) · [登录两步验证（TOTP / 2FA）](docs/two-factor-api.md) · [密码找回与修改](docs/password-api.md) · [第三方客户端网易云登录态同步](docs/third-party-ncm-sync.md)
- [RealIP 透传策略](docs/realip.md) · [安全加固记录](docs/security-hardening.md)

#### 社交、互动与 AI

- [一起听房间 API 与同步协议](docs/rooms-design.md) · [聊天室消息、SSE 与互动](docs/chat-api.md) · [个人主页、横幅与帖子](docs/community-api.md) · [社交对话、好友与群组](docs/social-api.md) · [网易云评论](docs/ncm-comments-api.md) · [帖子评论黑名单](docs/comment-blocks-api.md)
- [分享 API](docs/share-api.md) · [CurrentMusicAI](docs/currentmusic-ai.md) · [用户等级、试炼与发现排序](docs/user-levels-api.md) · [意见反馈与 CurrentMusicX Issues](docs/feedback-api.md) · [官方捐赠与第三方接入](docs/donations-api.md)

#### 运维、管理台、外观与生态规划

- [后台管理 MCP](docs/admin-mcp-api.md) · [管理台用户来源统计](docs/admin-overview-api.md) · [管理台服务事件与账号权限](docs/admin-status-access-api.md) · [服务状态邮件退订](docs/status-mail-api.md) · [API 调用与歌曲流量](docs/usage-api.md)
- [主站与 CDN 镜像线路测速](docs/network-lines-api.md) · [Web 与 API 传输优化](docs/network-performance.md) · [播放页外观与频谱](docs/player-appearance.md) · [Web 加载、骨架屏与页面过渡](docs/web-loading-motion.md) · [流声引擎署名徽章](docs/engine-badge-api.md)
- [CurrentMusicX CI 新功能投票](docs/x-feature-polls-api.md) · [CurrentMusicX CI 更新元数据](docs/x-releases-api.md) · [Windows 1.0.0 交付记录](docs/windows-delivery.md) · [Windows 五阶段开发计划](docs/windows-five-phase-plan.md)
- [Web 对齐 X 的五阶段迭代](docs/web-x-five-phase-plan.md) · [API Enhanced 五阶段计划与部署拓扑](docs/api-5-phase-plan.md) · [协作与合并规则](docs/ci-and-branch-rules.md) · [完整仓库开源清单](docs/open-source-checklist.md)

#### 子项目与运维说明

- [后端说明](backend/README.md) · [部署模板](deploy/README.md) · [PHP 入口](deploy/php/README.md) · [Exim 发信服务](deploy/mail/README.md) · [官方网站](site/README.md) · [API 文档站](api-docs/README.md)
- [Windows 1.0.0（WinUI 3）](windows/README.md) · [Windows 2.0 原型（MyGo）](windows/mygo/README.md) · [AV3A WASM 上游说明](wasm/av3a-wasm/UPSTREAM.md) · [品牌素材说明](assets/brand/README.md)

</details>

## 测试验证与参与贡献

欢迎通过 Issue 反馈问题或提交 PR。提交前请按改动范围运行构建与回归检查；后端测试强制使用临时数据库与数据目录。

[反馈问题](https://github.com/CurrentMusic-Team/CurrentMusic/issues) · [贡献指南](CONTRIBUTING.md) · [协作与合并规则](docs/ci-and-branch-rules.md) · [更新日志](CHANGELOG.md) · [公开边界与迁移记录](docs/open-source-checklist.md) · [安全问题报告](SECURITY.md)

<details>
<summary>常用本地验证命令</summary>

```bash
tools/run-tests.sh
python3 tools/test-lyric-merge.py
python3 tools/check-js-refs.py
python3 tools/test-api-docs.py
python3 tools/test-api-docs-links.py
python3 tools/test-open-source.py
python3 tools/check-open-source.py
```

</details>

主仓库保留了原公开前端仓库的提交、标签与 Releases，后端及其他组件以审查后的源码快照加入；运行数据和服务凭据仅保留在部署环境。

## 开源与致谢

项目自有代码采用 MIT 许可。第三方依赖、上游文档、字体与独立服务保留各自许可：

- **LDDC** 为独立 GPL-3.0-only 程序，仅以本机 HTTP 方式调用，源码不进入本仓库。
- **AV3A WASM** 基于 MIT 上游构建，不包含 UWA 模型或规范查表资产。
- 音乐、封面、用户头像及第三方影视内容遵循各自版权与授权。

[MIT 许可](LICENSE) · [第三方声明](THIRD_PARTY_NOTICES.md)
