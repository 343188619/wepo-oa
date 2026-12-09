<div align="center">

<img src="docs/brand_logo.png" width="92" alt="WEPO Logo" />

# WEPO OA

**以即时通讯为入口的企业协同办公平台**

消息 · 通讯录 · 审批 · 公文 · 考勤 · 云盘 · 会议 · 人事 · 管理后台

[![License](https://img.shields.io/badge/License-MIT-111111?style=flat-square)](LICENSE)
[![Node](https://img.shields.io/badge/Node.js-%E2%89%A522-339933?style=flat-square&logo=node.js&logoColor=white)](https://nodejs.org)
[![React](https://img.shields.io/badge/React-19-61DAFB?style=flat-square&logo=react&logoColor=111111)](web)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](mobile/android)
[![SwiftUI](https://img.shields.io/badge/SwiftUI-iOS%2017%2B-F05138?style=flat-square&logo=swift&logoColor=white)](mobile/ios)
[![PRs Welcome](https://img.shields.io/badge/PRs-welcome-7DF7A3?style=flat-square)](CONTRIBUTING.md)
[![CI](https://github.com/343188619/wepo-oa/actions/workflows/ci.yml/badge.svg)](https://github.com/343188619/wepo-oa/actions/workflows/ci.yml)

[功能总览](#功能总览) · [架构](#系统架构) · [快速开始](#快速开始) · [移动端](#移动端构建) · [截图](#界面预览) · [安全](#安全设计)

</div>

---

## 简介

WEPO OA 是一套**可私有化部署**的全栈办公协同系统：Web 端、Android 原生客户端与 iOS 原生客户端共享同一套 REST / WebSocket 服务。

它把日常办公收进一个入口：在聊天里发起审批、在通讯录里找到同事、在云盘里协作文件、在会议里同步进度，并把考勤、公文、公告、人事和管理后台串成完整闭环。数据默认落在自己的服务器磁盘上，不依赖第三方对象存储。

> **设计取向**：纸白墨黑、细线分区、零圆角；明亮绿 `#7DF7A3` 作为唯一强调色。桌面、移动 Web 与两端原生客户端共用同一套视觉语言。

<div align="center">
  <img src="docs/screenshots/02-messages.png" width="24%" alt="消息" />
  <img src="docs/screenshots/05-workbench.png" width="24%" alt="工作台" />
  <img src="docs/screenshots/06-drive.png" width="24%" alt="云盘" />
  <img src="docs/screenshots/12-meetings.png" width="24%" alt="会议" />
</div>

## 功能总览

| 模块 | 能力 |
| --- | --- |
| **消息** | 单聊、群聊、全员群、文本 / 图片 / 视频 / 文件 / 语音、@成员与@所有人、引用、转发、收藏、撤回、已读回执、置顶、免打扰、DING 强提醒、会话搜索、历史分页 |
| **加密通讯** | 单聊与普通群聊端到端加密（ECDH P-256 + AES-256-GCM），服务端仅保存密文与公钥 |
| **通讯录** | 组织树、部门成员、员工档案、全局搜索、好友申请 / 接受 / 拒绝 / 撤回 / 删除 |
| **工作台** | 应用分组与搜索、未读消息、待我审批、进行待办、今日日程、公告、组织概览 |
| **考勤** | GPS / 外勤打卡、上下班状态校验、打卡记录、迟到统计、办公区半径校验 |
| **审批** | 请假 / 报销 / 采购 / 出差 / 付款 / 通用、流程节点、表单、同意 / 驳回 / 转交 / 加签、修订号并发保护 |
| **公文** | 发文 / 收文 / 签报、密级、红头版式、核稿 / 会签 / 签发 / 归档、退回后由拟稿人重新提交 |
| **公告** | 发布、范围、分类、置顶、已读统计、DING 催读、进入工作台弹窗 |
| **云盘** | 文件夹、分片上传、下载预览、重命名、删除、跨目录搜索、可见性继承、存储配额 |
| **日程待办** | 月历、创建 / 修改 / 删除日程、参与人、待办增删改与勾选 |
| **会议** | WebRTC 多人音视频、屏幕共享、房间号 / 密码加入、邀请参会人、会议聊天与纪要、主持人结束会议 |
| **朋友圈** | 发布、可见范围、图片、点赞、评论、删除、封面、内容搜索 |
| **视频号** | 推荐流、喜欢、收藏、评论、会话分享、播放进度 |
| **人事** | 员工档案、入转调离、合同、部门、办理入职、人事流程与审批联动 |
| **工具箱** | 扫一扫、我的二维码、收藏、文件传输助手、笔记 |
| **AI 助手** | 接入 OpenAI 兼容大模型，结合待办、审批、考勤与会议数据回答 |
| **管理后台** | 成员角色、冻结账号、组织分布、审计日志、注册链接、部门管理、版本发布 |
| **国际化** | 中文 / English 运行时切换，服务端与三端客户端共享词条体系 |

## 系统架构

```mermaid
flowchart LR
  subgraph Clients["客户端"]
    W["Web<br/>React 19 + Vite"]
    A["Android<br/>Kotlin + Compose"]
    I["iOS<br/>SwiftUI"]
  end

  subgraph Edge["接入层"]
    N["Nginx / Caddy<br/>TLS · 静态资源 · 反向代理"]
  end

  subgraph Core["应用层"]
    S["Node.js + Express<br/>REST API · WebSocket"]
    X["业务模块<br/>IM / OA / 云盘 / 会议信令"]
    L["AI 助手<br/>OpenAI 兼容接口"]
  end

  subgraph Storage["数据层"]
    D[("JSON 快照<br/>原子写入 + 备份")]
    F[("本地文件<br/>上传 / 头像 / 附件")]
  end

  W --> N
  A --> N
  I --> N
  N --> S
  S --> X
  S --> L
  X --> D
  X --> F
```

- **单端口运行**：默认 `8787` 同时提供 REST、WebSocket 与构建后的前端静态资源，部署只需要一个 Node 进程。
- **实时同步**：会话、消息、审批、公告、好友、会议状态通过 `/ws` 推送；断线重连后客户端会主动对账。
- **本地优先存储**：JSON 快照 + 写入前备份，上传文件保存在 `WEPO_UPLOAD_DIR`，可整体迁移或挂载到独立磁盘。
- **音视频**：会议与一对一通话使用 WebRTC，服务端只负责信令与权限；iOS / Android 通过受控 WebView 承载会议房间，其余页面均为原生实现。

## 技术栈

| 层 | 技术 |
| --- | --- |
| Web | React 19、TypeScript、Vite 6、React Router 7、Framer Motion、Lucide |
| 服务端 | Node.js 22+、Express 4、`ws`、Node Crypto（scrypt / AES-GCM / ECDH） |
| Android | Kotlin 2.0、Jetpack Compose Material3、OkHttp、kotlinx.serialization、Coil、ZXing |
| iOS | SwiftUI、iOS 17+、XcodeGen、URLSession WebSocket、Keychain、CryptoKit |
| 存储 | JSON 快照（原子写入 + 备份）、本地文件目录 |
| 部署 | Docker / docker-compose、Nginx / Caddy、systemd |

## 仓库结构

```text
wepo-oa/
├── server/                 # Express API、WebSocket、业务模块、AI 模拟
├── web/                    # React 管理端与办公端
├── tests/                  # API / 实时 / UI 回归测试
├── scripts/                # 备份、迁移、数据库工具
├── deploy/                 # Nginx / Caddy / systemd 示例
├── mobile/
│   ├── android/            # Kotlin + Jetpack Compose 原生客户端
│   └── ios/                # SwiftUI 原生客户端（XcodeGen 工程）
├── docs/                   # 架构、部署、配置、API、移动端说明与截图
├── docker-compose.yml
├── Dockerfile
└── .env.example
```

## 快速开始

### 方式一：Docker（推荐）

```bash
git clone https://github.com/343188619/wepo-oa.git
cd wepo-oa
cp .env.example .env
# 编辑 .env，至少修改管理员账号、LLM 配置与 TLS 口令（如启用 HTTPS）
docker compose up -d --build
```

打开 `http://localhost:8787`。

### 方式二：本机运行

要求 **Node.js ≥ 22**。

```bash
npm install
npm run build
npm start
```

首次启动会生成干净的数据库，只包含组织架构、一个管理员与内置助手，不包含演示用户或业务数据。管理员初始密码有两种方式：

```bash
# 方式 A：显式指定
ADMIN_USERNAME=admin ADMIN_PASSWORD='你的强密码' npm start

# 方式 B：不指定，启动日志会打印随机初始密码
npm start
```

> 需要演示数据时，可设置 `WEPO_SEED=demo` 启动。演示成员、聊天与业务数据均为**虚构内容**，仅用于界面预览。

### 常用命令

```bash
npm run dev:server     # 仅启动 API
npm run dev:web        # 启动 Vite 开发服务器
npm run build          # 构建 Web 静态资源
npm test               # 运行 API 回归
npm run test:realtime  # WebSocket 实时测试
npm run typecheck      # Web TypeScript 检查
```

## 配置

复制 `.env.example` 后按需修改。完整说明见 [docs/CONFIGURATION.md](docs/CONFIGURATION.md)。

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `PORT` | `8787` | HTTP 端口 |
| `HOST` | `0.0.0.0` | 监听地址 |
| `TZ` | `Asia/Shanghai` | 业务时区 |
| `WEPO_DATA_DIR` | `./data` | JSON 数据目录 |
| `WEPO_UPLOAD_DIR` | `./uploads` | 上传文件目录 |
| `SESSION_TTL_MS` | `604800000` | 会话有效期（7 天） |
| `ADMIN_USERNAME` | `admin` | 首次启动管理员账号 |
| `ADMIN_PASSWORD` | 随机生成 | 首次启动管理员密码 |
| `WEPO_SEED` | 空 | 设为 `demo` 加载虚构演示数据 |
| `LLM_BASE_URL` | 空 | OpenAI 兼容接口地址 |
| `LLM_API_KEY` | 空 | 大模型密钥，**不要提交到仓库** |
| `LLM_MODEL` | 空 | 模型名 |
| `OFFICE_LAT` / `OFFICE_LNG` | 空 | 办公区坐标 |
| `ATTENDANCE_RADIUS` | `500` | 打卡半径（米） |
| `WEPO_TLS_PFX` | `certs/wepo-rtc.p12` | HTTPS / WSS 证书 |
| `WEPO_TLS_PASSPHRASE` | 无默认值 | 证书口令，启用 HTTPS 时必填 |

## 移动端构建

### Android

源码位于 [`mobile/android`](mobile/android)。要求 JDK 17+、Android SDK 36。

```bash
cd mobile/android
gradle :app:assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`。

- 发布包必须使用**你自己的 keystore**，通过 `keystore.properties` 注入；仓库不包含任何签名文件。
- 正式环境服务器地址在 `app/build.gradle.kts` 的 `DEFAULT_SERVER_URL` 中配置。
- 为控制仓库体积与第三方许可风险，**未包含**全球加速所需的 `libclash.so` 与 Geo 数据；按需自行放置到 `app/src/main/jniLibs` 与 `app/src/main/assets/accel`，或移除加速模块。
- 音视频、屏幕共享与实时转写通过受控 WebView 承载 WebRTC 房间，其余页面均为原生 Compose。

### iOS

源码位于 [`mobile/ios`](mobile/ios)。要求 macOS + Xcode 15+ + XcodeGen。

```bash
cd mobile/ios
brew install xcodegen
xcodegen generate
open WEPO.xcodeproj
```

命令行验证：

```bash
xcodebuild test \
  -project WEPO.xcodeproj -scheme WEPO \
  -destination 'platform=iOS Simulator,name=iPhone 16 Pro Max' \
  CODE_SIGNING_ALLOWED=NO
```

- Bundle ID、签名团队与 APNs 证书需替换为你自己的配置。
- iOS 端不包含 VPN / 全球加速模块。
- 工程当前以源码与静态检查交付；首次在 macOS 构建时请按 [mobile/ios/DEVELOPMENT.md](mobile/ios/DEVELOPMENT.md) 逐项验收。

## 测试与质量

```bash
npm test
```

服务端回归覆盖登录 / 注册、好友、会话与消息、已读与撤回、审批、公文、公告、考勤、云盘、日程、会议、人事与权限边界，共 **81** 项断言场景。

- API 路由：**131** 个
- Web 页面：**20** 个
- Android 原生 Kotlin 文件：**40+**
- iOS Swift 文件：**46** 个
- 国际化：中文 / English 全量词条，iOS 侧 **1841** 条静态词条 + **185** 条动态模板

## 安全设计

- **密码**：`scrypt` 加盐散列，登录使用恒定时间比较。
- **端到端加密**：单聊与普通群聊使用 ECDH P-256 协商 + AES-256-GCM；私钥仅保存在客户端安全存储中。
- **会话**：Bearer Token + 可配置有效期；支持服务端会话注销与登录设备管理。
- **文件**：上传、下载与附件均经过鉴权，不暴露磁盘绝对路径。
- **权限**：审批、公文、会议、人事、管理后台均在服务端校验角色、部门与节点归属。
- **部署**：建议由 Nginx / Caddy 终止 TLS；证书口令必须通过环境变量提供，仓库不含任何默认口令。
- **敏感数据**：`data/`、`uploads/`、`certs/`、`.env`、签名文件均已加入忽略规则，请勿提交真实数据。

发现安全问题请阅读 [SECURITY.md](SECURITY.md)，不要在公开 Issue 中披露细节。

## 界面预览

| 消息 | 会话 | 工作台 |
| :---: | :---: | :---: |
| ![消息](docs/screenshots/02-messages.png) | ![会话](docs/screenshots/03-chat.png) | ![工作台](docs/screenshots/05-workbench.png) |

| 通讯录 | 云盘 | 审批 |
| :---: | :---: | :---: |
| ![通讯录](docs/screenshots/04-contacts.png) | ![云盘](docs/screenshots/06-drive.png) | ![审批](docs/screenshots/11-approvals.png) |

## 路线图

- [x] Web / Android / iOS 三端共享同一套 API 与实时事件
- [x] 端到端加密单聊、群聊与多设备公钥注册
- [x] 审批、公文、公告、考勤、云盘、会议、人事、管理后台
- [x] 中文 / English 运行时切换
- [ ] iOS 真机与 TestFlight 验收
- [ ] 对象存储适配（S3 / 兼容 COS）
- [ ] 更细粒度的审计与数据导出
- [ ] 开放 API 与 Webhook

## 贡献

欢迎提交 Issue 与 Pull Request。开始之前请阅读 [CONTRIBUTING.md](CONTRIBUTING.md) 与 [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md)。

## 许可证

本项目基于 [MIT License](LICENSE) 开源。

## 免责声明

- 仓库中的成员姓名、聊天内容、部门与业务数据均为**虚构演示数据**，不代表任何真实个人或组织。
- 本项目按“现状”提供，不附带任何明示或暗示担保；生产部署前请自行完成安全评估、备份策略与合规审查。
- 使用本项目搭建的服务应遵守所在地法律法规，不得用于未经授权的监控、骚扰或数据采集。

<div align="center">
  <sub>Built with care by the WEPO team · 用一套系统，连接每一次协作。</sub>
</div>
