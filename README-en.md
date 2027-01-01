<div align="center">

<img src="assets/brand/currentmusic-icon.png" width="96" height="96" alt="CurrentMusic logo">

# CurrentMusic

[简体中文](README.md) · **English**

**Multi-platform cloud music and media, powered by a self-hostable open-source engine (CurrentMusic Engine).**

Multi-platform library & aggregate playlists · Word-by-word lyrics & spatial audio · Listening rooms & AI · External protocol & remote MCP

<p>
  <a href="CHANGELOG.md"><img src="https://img.shields.io/github/v/release/CurrentMusic-Team/CurrentMusic?style=flat-square&amp;color=216359" alt="Latest release"></a>
  <a href="https://github.com/CurrentMusic-Team/CurrentMusic/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/CurrentMusic-Team/CurrentMusic/ci.yml?branch=main&amp;style=flat-square&amp;label=CI" alt="Main branch build status"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-216359?style=flat-square" alt="MIT license"></a>
  <a href="https://music.20110208.xyz/home/engine/"><img src="https://music.20110208.xyz/cm/badges/powered-by.svg?lang=en&amp;v=4" alt="Powered by CurrentMusic Engine" width="242" height="28"></a>
</p>

**[Open Web Player](https://music.20110208.xyz/app/)** · **[Website](https://music.20110208.xyz/)** · **[CurrentMusic Engine](https://music.20110208.xyz/home/engine/)** · **[API Docs](https://music.20110208.xyz/api-docs/)** · **[Service Status](https://music.20110208.xyz/status/)** · **[CurrentMusicX](https://github.com/bileizhen/CurrentMusicX)**

[Screenshots](#screenshots) · [Clients & Ecosystem](#clients--ecosystem) · [Platforms & Features](#platforms--features) · [Architecture](#architecture) · [Self-hosting & Builds](#self-hosting--builds) · [Documentation](#documentation)

</div>

## Screenshots

<p align="center">
  <a href="docs/screenshots/readme-web-home.png"><img src="docs/screenshots/readme-web-home.png" width="300" alt="CurrentMusic Web mobile home with daily recommendations, charts, and bottom navigation"></a>
  <a href="docs/screenshots/readme-web-player.png"><img src="docs/screenshots/readme-web-player.png" width="300" alt="CurrentMusic Web mobile player with Material You dynamic colors and playback controls"></a>
</p>

<p align="center"><sub>Current Web interface · Demo catalog · Click an image to view full size</sub></p>

<details>
<summary>Desktop dual-pane player</summary>

<p align="center">
  <a href="docs/screenshots/readme-web-desktop.png"><img src="docs/screenshots/readme-web-desktop.png" width="840" alt="CurrentMusic Web desktop dual-pane player with artwork and controls on the left and lyrics on the right"></a>
</p>

</details>

## Clients & Ecosystem

| Client / Integration | Form | Highlights |
| --- | --- | --- |
| **CurrentMusic Web** | `web/` · Browser | MDUI 2 + Material You dynamic colors, glowing word-by-word lyrics, Material 3 / Frost Glass / Aimo styles; responsive across phone, tablet, desktop, and watch, with fingerprinted atomic CDN deployment. |
| **CurrentMusic Android Shell** | `app/` · WebView + Media3 | Shares the Web UI and adds Media3 ExoPlayer for native E-AC-3 JOC Dolby playback on Bilibili tracks; Android 7.0+ (API 24). |
| **CurrentMusicX** | [Community native Android](https://github.com/bileizhen/CurrentMusicX) | Uses direct platform playback by default, and connects to CurrentMusic Engine for accounts, aggregate playlists, listening rooms, the external music service protocol, 7-tier LX audio sources, and CI feature polls. |
| **CurrentMusic for Windows** | `windows/` · WinUI 3 / MyGo | Native C# / WinUI 3 client v1.0.0 (self-contained x64 / ARM64 MSI, see [windows/README.md](windows/README.md)) and the Go + MyGo 2.0 prototype ([windows/mygo/README.md](windows/mygo/README.md)). |
| **LX Music Custom Source** | `/cm/lx/source.js` | Tokenized import URL providing up to 7 quality tiers for NetEase and KuGou (Standard / ExHigh / Lossless / 24bit / Hi-Res / Atmos / Master). [LX source guide](docs/lx-music-source.md) |
| **External Music Service Protocol v1** | `/cm/music-service/v1/*` | Built on **CurrentStation Passport** (OAuth 2.0 + PKCE), exposing unified multi-platform search, playback, lyrics, and library APIs to third-party clients. [Protocol](docs/music-service-api.md) · [Passport](docs/passport-api.md) |
| **Admin Remote MCP Server** | `/mcp` · Streamable HTTP | OAuth 2.1 + PKCE (S256) + RFC 7591 dynamic client registration with **40** admin tools and 5 read-only resources for AI clients such as Magpie, Claude, Cursor, VS Code, and Codex. [MCP guide](docs/admin-mcp-api.md) |

## Platforms & Features

### Multi-Platform Matrix

| Platform (`provider`) | Catalog / Search / Discovery | Quality & Spatial Audio | Word-Level Lyrics / Subtitles | Personal Account & Sync | Separate Upstream |
| --- | --- | --- | --- | --- | --- |
| **NetEase Cloud Music** (`netease`) | Search, lyric search, daily picks, charts, Personal FM, comments, MV, cloud | Anonymous server SVIP URL resolution; automatic best quality (Dolby / Vivid / Master) | Official YRC → LDDC fallback → synthetic `wSynth` | Linked NetEase account, playlists/likes, live play-history sync | `api-enhanced` (`CM_NCM_BASE`) |
| **QQ Music** (`qqmusic`) | Search, discovery, charts, comments, MV, roaming, radio | Server Cookie-injected playback across all 11 quality categories (14 tiers: Dolby / 360RA / DTS:X / Master 4.0 / Atmos 4.0 / Atmos 2.0 / Hi-Res / Lossless / HQ / NAC / Standard) with direct-first HTTPS CDN & proxy fallback | LDDC-verified QRC word timings with official translations | QR session, per-account QQ library, playlist import | `QQ Music API v3.3.6` (`CM_QQ_MUSIC_BASE`) & playback adapter (`CM_QQ_PLAYBACK_BASE`) |
| **KuGou Concept** (`kugou`) | Search, lyric search, charts, playlist directory, artists, MV, podcasts | Concept-tier resolution and streaming media proxy | Preserves KuGou word timings, translations, and romanization | Personal session and playlist sync | `KuGouMusicApi` (`platform=lite`, `CM_KUGOU_BASE`) |
| **Bilibili** (`bilibili`) | Keyword / BV / URL video parts & MV, bangumi episodes | DASH audio & E-AC-3 JOC spatial audio (Web OpenJOC binaural / Android Media3 native) | LDDC lyric matching and normalized danmaku | Included in aggregate library | TZFC Bilibili adapter (`CM_BILIBILI_BASE`) |
| **YouTube Music** (`ytmusic`) | Song, video, album, artist, playlist search, suggest & details | Proxied audio streaming; also part of cross-platform playback fallback | Lyrics retrieval | — | Standalone adapter (`CM_YTMUSIC_BASE`) |
| **Qishui Music** (`qishui`) | Aggregate playlist track references & filtering | Marked `directOnly` / direct playback for capable clients | — | Included in cross-platform Favorites and mixed playlists | None required on server |
| **CurrentTV** (`currenttv`) | Video sources, search, details, and episodes (separate from music catalog) | Proxied HLS playback | — | Excluded from music favorites/history | LibreTV (`CM_CURRENTTV_BASE`) |

### Core Features

| Area | Capabilities |
| --- | --- |
| **Discovery & Search** | Global platform switcher, categorized search, lyric search with surrounding context, public album catalog supplementation, daily recommendations, charts, Personal FM, Heartbeat mode, radio, and podcasts. |
| **Playback, Quality & Spatial Audio** | Automatic highest-quality negotiation, 5-stage cross-platform fallback chain (NetEase official → QQ Music → KuGou Concept → YouTube Music → grey-track matching), Web software spatial decoding (**OpenJOC WASM** for Dolby E-AC-3 JOC + **AV3A WASM** for Audio Vivid), Android Media3 native JOC playback, real Web Audio spectrum, chorus jump, and alternate versions. |
| **Word-Level Lyrics** | Official NetEase YRC first, then standalone GPL-3.0 LDDC bridge across QQ / KuGou / NetEase with official text verification, falling back to synthetic `wSynth` timings; bilingual translations, romanization, and glowing word-by-word rendering (graceful downgrade on legacy WebViews). |
| **Aggregate Library & Sync** | Built-in cross-platform “Favorites” aggregate playlist (unifying likes from NetEase, QQ, KuGou, Qishui, and Bilibili), mixed-platform custom playlists, native App / aggregate source switching, account and public URL playlist import, direct-only badges, recent plays, and listening stats. |
| **Rooms, Social & AI** | SSE-synced listening rooms with queue controls, public chat, friends / groups / community feed / image & video profile banners, share cards and server-rendered share images, **CurrentMusicAI** (z.ai primary + DeepSeek fallback, web search, catalog search & cards), and AI-assisted feedback with diagnostic bundles. |
| **Security, Appearance & Ops** | WebAuthn passkeys, TOTP 2FA, email/SMS verification codes, CurrentStation OAuth 2.0 Passport, light/dark themes with Material You dynamic colors / Frost Glass / Aimo styles, **admin remote MCP server**, Gatus status page & email notifications, per-platform traffic stats, and mirror latency checks. |

## Architecture

```mermaid
flowchart TB
  subgraph Clients["Clients & Open Ecosystem"]
    Web["CurrentMusic Web / Android Shell (MDUI 2 · OpenJOC & AV3A WASM · Media3)"]
    CMX["CurrentMusicX (Community Native Android · Direct / External Protocol)"]
    Win["CurrentMusic for Windows (WinUI 3 / MyGo 2.0)"]
    Ext["Third-Party Ecosystem (External Protocol v1 · LX Source · AI MCP Clients)"]
  end

  subgraph Edge["Edge & Static Layer"]
    Proxy["HTTPS Reverse Proxy (Nginx / Caddy / PHP Entry · RealIP · Unbuffered SSE)"]
    Static["Static Sites (Website /home · API Docs /api-docs · Gatus /status)"]
  end

  subgraph Engine["CurrentMusic Engine (Python 3.11+ Stdlib · SQLite WAL · ThreadingHTTPServer)"]
    Auth["Accounts / Passkeys / 2FA / CurrentStation OAuth 2.0"]
    Core["Aggregate Library · Rooms / Chat SSE · Community · AI Assistant"]
    Playback["Multi-Platform Orchestration (5-Stage Fallback · ffprobe Validation)"]
    AdminMCP["Admin Remote MCP Server (/mcp · Streamable HTTP · OAuth 2.1)"]
  end

  subgraph Upstreams["Separately Deployed Upstreams & Optional Services (Loopback)"]
    NCM["NCM API (api-enhanced)"]
    QQ["QQ Music API v3.3.6 & Playback Adapter"]
    KG["KuGouMusicApi (Concept Mode)"]
    BiliYT["Bilibili / YouTube Music / CurrentTV (LibreTV)"]
    LDDC["LDDC Lyrics Bridge (Separate GPL-3.0 Process)"]
    Aux["AI (z.ai / DeepSeek) · SMTP / SMS · AV3A Runtime Assets"]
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

### 1. Client Routing & External Protocol

- **CurrentMusic Web** sends search, details, lyrics, playback resolution, accounts, and community calls to `/cm/` by default. The optional LeiZ source talks directly to LeiZ; cloud uploads request tokens and register metadata through the engine while sending file payloads directly to object storage.
- **CurrentMusicX** defaults to direct platform playback. Connected builds discover capabilities from `/cm/music-service/descriptor`, routing accounts, aggregate playlists, rooms, community, and cloud bindings through the engine. Without a local NetEase session, selected personal features can reuse the engine's saved binding. Lyrics sources are configurable independently.
- Third-party clients integrate through **CurrentStation Passport** (OAuth 2.0 + PKCE) and `/cm/music-service/v1/{operation}`. [Music service protocol](docs/music-service-api.md) · [Passport guide](docs/passport-api.md)

### 2. Request Pipeline, RealIP Isolation & 5-Stage Playback Fallback

1. An HTTPS reverse proxy overwrites `X-Real-IP` and forwards `/cm/` to the Python backend (client-supplied `realIP` query parameters are rejected). Search and playback caches are partitioned by client IP. Chat and listening rooms stream updates over SSE with proxy buffering disabled.
2. Personal NetEase, QQ, and KuGou operations use separate authentication paths: the engine validates the CurrentMusic session and uses server-side bindings or session digests without sending personal cookies to matchers.
3. **Anonymous SVIP resolution**: Signed-in CurrentMusic users request `GET /cm/ncm/song/url`; the engine reads `CM_NCM_COOKIE` and injects the server SVIP cookie into the upstream `/song/url/v1` request. “Anonymous” means no personal NetEase binding is required.
4. **5-stage cross-platform fallback**: When official resolution fails or returns a preview, resolution proceeds strictly in order: **NetEase official → QQ Music (server Cookie-injected) → KuGou Concept → YouTube Music → grey-track matching (UNM / Vkeys QQ)**. Candidates must pass audio-header and `ffprobe` full-duration validation; matcher requests use public metadata only and never carry user or server NetEase cookies. [Playback resolution](docs/playback-sources.md) · [RealIP handling](docs/realip.md)

### 3. Spatial Audio & Open-Source Boundaries

- Web tries native EC-3 / Android Atmos first; when software spatial decoding is enabled in non-native browsers, **OpenJOC WASM** decodes `dolby` (E-AC-3 JOC) and **AV3A WASM** decodes `vivid` (Audio Vivid, requiring WASM SIMD128).
- `wasm/av3a-wasm/` strips all upstream UWA model/table files during CI compilation and replaces static embeds with length + FNV-1a-verified runtime initialization; **zero UWA bytes are stored in this repository or the compiled WASM**. Assets are served externally from `CM_AV3A_ASSETS_DIR`. [AV3A upstream notice](wasm/av3a-wasm/UPSTREAM.md)
- **LDDC** runs as an isolated GPL-3.0-only loopback service; its source is not included in this repository.

### 4. Admin Remote MCP Security Model

- Exposed at `/mcp` (alias `/cm/mcp`) with Streamable HTTP, RFC 9728 / RFC 8414 metadata, RFC 7591 dynamic registration, and mandatory PKCE S256.
- Only administrator accounts may authorize `mcp.admin.*` scopes. Every tool call enforces **`OAuth Scope ∩ effective cm_permissions`** in real time; demoting or disabling an admin invalidates active tokens immediately.
- High-risk operations (role/policy changes, password resets, donation edits, private diagnostic ZIP & media downloads) are excluded from MCP. All registrations and tool calls are audited and revocable from Settings. [Admin MCP guide](docs/admin-mcp-api.md)

<details>
<summary>View classic client-to-NetEase routing diagram</summary>

[![CurrentMusic architecture diagram](docs/images/architecture.png)](docs/images/architecture.png)

Deployment notes also describe a separate `ncm-inject` entry point that injects the server SVIP cookie on allowlisted requests arriving without a caller cookie before forwarding to NCM API. The diagram above details the default `/cm/` routing for Web and CurrentMusicX. [Deployment topology](docs/api-5-phase-plan.md#1-实测拓扑)

</details>

## Self-hosting & Builds

### Requirements

| Component | Environment |
| --- | --- |
| Backend engine | Python 3.11+ (stdlib + SQLite WAL; no external DB required) |
| Web / Website / API Docs | Node.js 20+ (CI uses Node.js 22) |
| Android shell | JDK 17, Android SDK Platform 37, Build Tools 34.0.0 (`minSdk 24` / Android 7.0+) |
| Windows clients | WinUI 3 v1.0.0: .NET 10 SDK + Windows SDK 26100; MyGo 2.0 prototype: Go 1.27.3 |
| Optional upstreams & tools | `api-enhanced`, QQ Music API v3.3.6, KuGouMusicApi, TZFC Bilibili, YT Music, LibreTV, LDDC, FFmpeg / `ffprobe` |

### Start the backend

Run from the repository root:

```bash
python3 -m venv .venv
. .venv/bin/activate
python3 -m pip install -r deploy/requirements-auth.txt -r deploy/requirements-search.txt
mkdir -p data
cp deploy/backend.env.example data/backend.env
# Set CM_DATA_DIR, CM_DB, and other paths in data/backend.env to absolute paths for this instance.
set -a
. data/backend.env
set +a
python3 backend/manage.py init-db
python3 backend/manage.py create-owner admin --nickname admin
python3 backend/cm_server.py
```

The backend listens on `127.0.0.1:3010` by default. Check `GET /health` for status and `GET /cm/station/api-catalog` for the machine-readable endpoint catalog. Omitting the owner password generates a random one shown once.

Account and playlist features run standalone; configure `CM_NCM_BASE` and optional platform upstreams as needed. See production systemd, Nginx/SSE, LDDC, backups, Gatus status page, PHP entry, and mail setup in: [Backend guide](backend/README.md) · [Deployment templates](deploy/README.md) · [PHP entry](deploy/php/README.md) · [Exim mail](deploy/mail/README.md).

### Build & deploy the Web app

```bash
npm --prefix web ci
python3 tools/check-js-refs.py
npm --prefix web run build
python3 tools/deploy-web.py --target data/app
```

Output is written to `app/src/main/assets/www/`. The deployment script syncs static assets first and atomically switches to the content-fingerprinted `index.html`.

For Bilibili tracks with JOC audio, choose the software binaural spatial audio option in the Web quality menu (first use loads OpenJOC and headphone rendering assets for 48 kHz stereo output).

<details>
<summary>Advanced builds: Android APK, Windows clients, AV3A WASM, website, and API docs</summary>

**Android shell** (version defaults to `web/src/version.js`, override with `VER_NAME` / `VER_CODE`; set signing password via `CM_KS_PASS` and keep keystore/password local):

```bash
export ANDROID_HOME=/path/to/android-sdk
bash build.sh
```

The APK is written to `dist/`. Android uses Media3 to play native Bilibili E-AC-3 JOC tracks when supported by the system decoder and output device.

**Windows clients**:

- WinUI 3 v1.0.0 (.NET 10 / WiX MSI, x64 & ARM64): see [windows/README.md](windows/README.md) and `.github/workflows/windows.yml`.
- Windows 2.0 native prototype (Go 1.27.3 + MyGo): see [windows/mygo/README.md](windows/mygo/README.md).

**AV3A WASM decoder**: see [wasm/av3a-wasm/UPSTREAM.md](wasm/av3a-wasm/UPSTREAM.md) and `.github/workflows/wasm-av3a.yml`. Runtime assets are provisioned externally via `CM_AV3A_ASSETS_DIR`.

**Website & API docs**:

```bash
# Website reuses web/ dependencies and outputs to data/www
node site/build.mjs

# API docs build from backend routes/registry; set NCM_API_DIR to include upstream parameter excerpts
npm --prefix api-docs ci
npm --prefix api-docs run build
npm --prefix api-docs run publish
```

See [site/README.md](site/README.md) and [api-docs/README.md](api-docs/README.md).

</details>

## Repository Layout

| Directory | Contents |
| --- | --- |
| `backend/` | Python CurrentMusic Engine: accounts, Passport, multi-platform gateways & playback, aggregate library, SSE rooms/chat, AI, and remote MCP server |
| `web/` | Shared Web and Android frontend (MDUI 2, dynamic colors, word-level lyrics, spatial audio Workers, esbuild) |
| `app/` | Android Java WebView shell, Media3 ExoPlayer audio bridge, and built frontend assets |
| `windows/` | Windows clients: WinUI 3 v1.0.0 and `mygo/` native Go 2.0 prototype |
| `wasm/` | `av3a-wasm/` Audio Vivid WASM build scripts and asset-stripping layer |
| `site/` | Project landing page and `engine/` CurrentMusic Engine microsite |
| `api-docs/` | Docusaurus API documentation source |
| `deploy/` | systemd, Nginx, RealIP, env, LDDC installer, backup scripts, plus `gatus/`, `mail/`, and `php/` |
| `assets/` | Brand icons and visual assets ([brand README](assets/brand/README.md)) |
| `tools/` | Build, atomic deploy, regression tests, doc generators, OSS scanners, and upstream installers |
| `docs/` | Platform, protocol, operations, appearance, and roadmap documentation |

## Documentation

Key entry points: [Backend](backend/README.md) · [Deployment](deploy/README.md) · [Music Service Protocol](docs/music-service-api.md) · [Playback Sources](docs/playback-sources.md) · [Aggregate Library](docs/aggregate-library-api.md) · [Lyrics API](docs/lyrics-api.md) · [Passport](docs/passport-api.md) · [Admin MCP](docs/admin-mcp-api.md)

<details>
<summary>Browse all topic guides and subproject READMEs (by domain)</summary>

Most detailed API specifications under `docs/` are maintained in Chinese.

#### Platforms & Playback Sources

- [NetEase Cloud Music API](docs/netease-music-api.md) · [QQ Music API](docs/qq-music-api.md) · [KuGou Concept API](docs/kugou-concept-api.md) · [Bilibili API](docs/bilibili-api.md) · [YouTube Music API](docs/ytmusic-api.md) · [CurrentTV API](docs/currenttv-api.md)
- [Playback Sources & Matching](docs/playback-sources.md) · [Audio Sources API](docs/audio-sources-api.md) · [LX Music Custom Source](docs/lx-music-source.md) · [Music Service Protocol v1](docs/music-service-api.md)

#### Library, Lyrics & Search

- [Aggregate Library & Sync](docs/aggregate-library-api.md) · [Lyrics API](docs/lyrics-api.md) · [Bilibili LDDC Lyrics](docs/bilibili-lyrics-api.md) · [Search by Lyrics](docs/search-lyrics-api.md) · [Search Catalog](docs/search-catalog.md)
- [Search History Sync](docs/search-history-api.md) · [Play History Sync](docs/play-history-sync.md) · [Listening Status](docs/listening-status-api.md) · [Private Roaming](docs/private-roaming-api.md) · [Song Insights](docs/song-insights-api.md)

#### Accounts, Auth & Security

- [CurrentStation Passport](docs/passport-api.md) · [Passkeys (WebAuthn)](docs/passkeys-api.md) · [Two-Factor Auth (TOTP)](docs/two-factor-api.md) · [Password Reset & Change](docs/password-api.md) · [Third-Party NetEase Sync](docs/third-party-ncm-sync.md)
- [RealIP Handling](docs/realip.md) · [Security Hardening](docs/security-hardening.md)

#### Social, Community & AI

- [Listening Rooms](docs/rooms-design.md) · [Chat & SSE](docs/chat-api.md) · [Profiles, Banners & Community](docs/community-api.md) · [Social, Friends & Groups](docs/social-api.md) · [NetEase Comments](docs/ncm-comments-api.md) · [Comment Blacklists](docs/comment-blocks-api.md)
- [Share API](docs/share-api.md) · [CurrentMusicAI](docs/currentmusic-ai.md) · [User Levels & Trials](docs/user-levels-api.md) · [Feedback & Issues](docs/feedback-api.md) · [Donations](docs/donations-api.md)

#### Ops, Admin, Appearance & Roadmaps

- [Admin MCP](docs/admin-mcp-api.md) · [Admin Overview](docs/admin-overview-api.md) · [Admin Status & Access](docs/admin-status-access-api.md) · [Status Mail Unsubscribe](docs/status-mail-api.md) · [API & Traffic Usage](docs/usage-api.md)
- [Network Lines](docs/network-lines-api.md) · [Network Performance](docs/network-performance.md) · [Player Appearance & Spectrum](docs/player-appearance.md) · [Web Loading & Motion](docs/web-loading-motion.md) · [Engine Badge API](docs/engine-badge-api.md)
- [CurrentMusicX CI Polls](docs/x-feature-polls-api.md) · [CurrentMusicX CI Releases](docs/x-releases-api.md) · [Windows 1.0.0 Delivery](docs/windows-delivery.md) · [Windows 5-Phase Plan](docs/windows-five-phase-plan.md)
- [Web-to-X 5-Phase Plan](docs/web-x-five-phase-plan.md) · [API Enhanced 5-Phase Plan](docs/api-5-phase-plan.md) · [CI & Branch Rules](docs/ci-and-branch-rules.md) · [Open-Source Checklist](docs/open-source-checklist.md)

#### Subproject & Ops Guides

- [backend/README.md](backend/README.md) · [deploy/README.md](deploy/README.md) · [deploy/php/README.md](deploy/php/README.md) · [deploy/mail/README.md](deploy/mail/README.md) · [site/README.md](site/README.md) · [api-docs/README.md](api-docs/README.md)
- [windows/README.md](windows/README.md) · [windows/mygo/README.md](windows/mygo/README.md) · [wasm/av3a-wasm/UPSTREAM.md](wasm/av3a-wasm/UPSTREAM.md) · [assets/brand/README.md](assets/brand/README.md)

</details>

## Testing & Contributing

Issues and pull requests are welcome. Run the checks covering your change before opening a PR; backend tests strictly use temporary databases and data directories.

[Report an issue](https://github.com/CurrentMusic-Team/CurrentMusic/issues) · [Contributing guide](CONTRIBUTING.md) · [CI & branch rules](docs/ci-and-branch-rules.md) · [Changelog](CHANGELOG.md) · [Open-source checklist](docs/open-source-checklist.md) · [Security policy](SECURITY.md)

<details>
<summary>Common validation commands</summary>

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

This repository preserves the commits, tags, and releases of the original public frontend repository; backend and other components were added as reviewed source snapshots. Runtime data and service credentials stay in the deployment environment.

## License & Credits

The project's own code is licensed under MIT. Third-party dependencies, upstream documentation, fonts, and standalone services keep their respective licenses:

- **LDDC** runs as a separate GPL-3.0-only program over loopback HTTP; its source is not included here.
- **AV3A WASM** builds from an MIT upstream and excludes all UWA model and normative table assets.
- Music, cover artwork, user avatars, and third-party video content follow their respective licenses.

[MIT License](LICENSE) · [Third-party notices](THIRD_PARTY_NOTICES.md)
