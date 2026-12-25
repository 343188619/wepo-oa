<div align="center">

<img src="../../docs/brand_logo.png" width="88" alt="WEPO Logo" />

# WEPO OA · Android

**维科办公 Android 原生客户端**

以即时通讯为入口，将消息、通讯录、审批、公文、考勤、云盘、会议与全球加速收进同一个原生应用。

[![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com)
[![Version](https://img.shields.io/badge/Version-3.4.8-111111?style=flat-square)](https://github.com/343188619/wepo-oa/releases)
[![License](https://img.shields.io/badge/License-MIT-111111?style=flat-square)](../../LICENSE)

[功能特性](#-功能特性) · [架构总览](#-架构总览) · [模块划分](#-模块划分) · [全球加速](#-全球加速专线) · [构建指南](#-构建指南) · [目录结构](#-目录结构)

</div>

---

## 界面预览

<div align="center">
  <img src="../../docs/screenshots/02-messages.png" width="23%" alt="消息" />
  <img src="../../docs/screenshots/03-chat.png" width="23%" alt="会话" />
  <img src="../../docs/screenshots/04-contacts.png" width="23%" alt="通讯录" />
  <img src="../../docs/screenshots/05-workbench.png" width="23%" alt="工作台" />
</div>

<div align="center">
  <img src="../../docs/screenshots/06-drive.png" width="23%" alt="云盘" />
  <img src="../../docs/screenshots/11-approvals.png" width="23%" alt="审批" />
  <img src="../../docs/screenshots/12-meetings.png" width="23%" alt="会议" />
</div>

> 设计语言与 Web 端保持一致：纸白墨黑、细线分区、零圆角，明亮绿 `#7DF7A3` 作为唯一强调色。
>
> 以上预览图均由 [`preview-server`](preview-server/README.md) 本地 Mock 服务提供虚构演示数据后在本机模拟器截取，**不包含任何真实 WEPO 账号、消息或组织数据**。

---

## ✨ 功能特性

<table>
<tr>
<td width="33%" valign="top">

### 💬 即时通讯
- 单聊 / 群聊 / 全员群
- 文本、图片、视频、文件、语音
- @成员与 @所有人、引用、转发、收藏
- 撤回、已读回执、置顶、免打扰
- DING 强提醒与来电弹窗
- 端到端加密（ECDH P-256 + AES-256-GCM）

</td>
<td width="33%" valign="top">

### 🧩 协同办公
- 考勤打卡、外勤与补卡
- 审批流转、会签、转交与加签
- 公文收发、密级与红头版式
- 公告、日程待办、云盘分片上传
- WebRTC 多人会议与屏幕共享
- 企业朋友圈、视频号

</td>
<td width="33%" valign="top">

### ⚡ 体验与稳定
- Jetpack Compose 原生渲染，60fps 动效
- 多模块解耦，按需加载与构建缓存
- 实时 WebSocket 长连接与断线重连
- 前台服务 + 心跳保活 + 开机自启
- 桌面小组件、控制中心磁贴快捷入口
- 强制更新、权限门禁与使用条款合规

</td>
</tr>
</table>

### 🌐 全球加速专线

客户端内置 mihomo 内核原生接入 **WEPO 全球加速（WEPO GLOBAL）**：

- **双节点 60 并发**：香港、日本两个逻辑节点，每节点 30 个并发端口，客户端内按连接负载均衡。
- **极速传输**：VLESS + XTLS-Vision + REALITY，服务端 BBR + fq + 大缓冲调优。
- **智能容错**：端口主动健康检查，异常端口自动剔除，同节点内保持出口 IP 一致。
- **远控可见性**：入口与底部导航按钮由管理员后台按成员开启，默认关闭，开关实时生效。
- **原生体验**：无需额外 VPN 应用，授权 OA 账号即可一键连接，支持规则 / 全局两种分流模式。

> 全球加速仅对管理员已开启入口的成员显示；关闭后客户端自动隐藏入口并停止隧道。

---

## 🏗 架构总览

```mermaid
flowchart LR
    subgraph App["WEPO OA Android"]
        direction TB
        UI["feature:* · Compose UI"] --> NAV["navigation · 路由与外壳"]
        NAV --> CORE["core · 网络 / 仓库 / 模型 / 加密"]
        CORE --> NET["OkHttp · WebSocket"]
        CORE --> ACCEL["feature:accel · 全球加速"]
        APP["app · 入口 / 保活 / 小组件"] --> NAV
        DS["design-system · 设计系统"] --> UI
    end

    NET --> OA["OA Server<br/>REST · WebSocket"]
    ACCEL --> GA["WEPO GLOBAL<br/>订阅 · 账号 · 节点"]
    ACCEL --> CORE_K["mihomo 内核"]
    CORE_K --> NODE["日本 / 香港节点<br/>60 并发端口"]
```

### 技术栈

| 层面 | 选型 |
| --- | --- |
| 语言 | Kotlin 2.0（JDK 17） |
| UI | Jetpack Compose · Material 3 · Navigation Compose |
| 网络 | OkHttp 4 · kotlinx.serialization · WebSocket |
| 媒体 | Media3 / ExoPlayer · Coil · ZXing |
| 异步 | Kotlin Coroutines · Flow · StateFlow |
| 后台 | WorkManager · Foreground Service · 桌面小组件 |
| 安全 | 端到端加密（ECDH P-256 / AES-256-GCM） · Android Keystore |
| 加速内核 | mihomo（VLESS + XTLS-Vision + REALITY） |

---

## 🧱 模块划分

| 模块 | 职责 | 关键能力 |
| --- | --- | --- |
| `:app` | 应用入口与系统集成 | `MainActivity`、保活服务、通知与 DING、桌面小组件、快捷动作 |
| `:core` | 基础能力层 | REST / WebSocket 客户端、GaApi、数据模型、会话存储、E2EE、仓库层 |
| `:design-system` | 设计系统 | 颜色 / 字体 / 图标 / 动效令牌、通用组件与开屏艺术 |
| `:navigation` | 页面装配 | 根路由、底部导航与侧栏、二级页面注册、深链处理 |
| `:feature:auth` | 身份与合规 | 登录注册、权限门禁、版本更新、条款与协议 |
| `:feature:messages` | 消息 | 会话列表、聊天页、输入与媒体、消息操作 |
| `:feature:contacts` | 通讯录 | 组织架构、成员搜索、好友请求、个人资料 |
| `:feature:workbench` | 工作台 | 应用聚合入口、待办 / 审批 / 公告概览 |
| `:feature:me` | 我的 | 个人资料、安全、通知、偏好与设置 |
| `:feature:accel` | 全球加速 | mihomo 内核桥接、VPN 服务、订阅与节点选择、流量面板 |

---

## 🚀 构建指南

### 环境要求

| 工具 | 版本 |
| --- | --- |
| JDK | 17 及以上 |
| Android SDK | compileSdk 36 |
| Gradle | 随仓库 Wrapper 提供 |

### 构建命令

```bash
cd mobile/android

# 调试包（仅 x86_64 内核，适合模拟器）
./gradlew :app:assembleDebug

# 正式包（仅 arm64-v8a 内核，开启 R8 压缩与资源裁剪）
./gradlew :app:assembleRelease
```

构建产物位于 `app/build/outputs/apk/<variant>/`。

### 配置项

| 名称 | 说明 | 来源 |
| --- | --- | --- |
| `wepo.oaBase` | OA 服务地址，默认 `https://oa.wepo2021.org` | `gradle.properties` 或 `-P` 覆盖 |
| `wepo.gaBase` | 全球加速服务地址，默认 `https://ga.wepo2021.org` | `gradle.properties` 或 `-P` 覆盖 |
| `WEPO_STORE_FILE` | 发布签名 keystore 路径 | 环境变量 |
| `WEPO_STORE_PASSWORD` | keystore 口令 | 环境变量 |
| `WEPO_KEY_ALIAS` | 密钥别名，默认 `wepo` | 环境变量 |
| `WEPO_KEY_PASSWORD` | 密钥口令，默认同 store 口令 | 环境变量 |

> 仓库不包含任何签名文件、口令或真实密钥；未配置签名环境变量时生成未签名包。

### 未纳入仓库的本机资源

以下二进制体积较大，已通过 `.gitignore` 排除，构建前请放入对应路径：

```text
feature/accel/src/main/jniLibs/
├── arm64-v8a/libclash.so      # mihomo 内核（真机）
└── x86_64/libclash.so         # mihomo 内核（模拟器）

feature/accel/src/main/assets/accel/
├── ASN.mmdb
├── GEOIP.dat
├── GEOSITE.dat
└── GEOIP.metadb
```

`feature/accel/libs/clash-core.jar` 为内核桥接接口，已随源码提交。

---

## 📁 目录结构

```text
mobile/android
├── app/                        # 应用入口、保活、小组件、通知
├── core/                       # 网络、模型、会话、加密、仓库
├── design-system/              # 设计令牌与通用组件
├── navigation/                 # 路由、底部导航与页面装配
├── feature/
│   ├── accel/                  # 全球加速（mihomo / VPN / 订阅）
│   ├── auth/                   # 登录、权限门禁、更新与条款
│   ├── contacts/               # 通讯录与好友
│   ├── me/                     # 个人中心与设置
│   ├── messages/               # 消息与会话
│   └── workbench/              # 工作台
├── gradle/libs.versions.toml   # 统一依赖版本管理
├── build.gradle.kts            # 根构建脚本
├── settings.gradle.kts         # 模块注册
└── gradle.properties           # 构建参数与服务地址
```

---

## 🧪 界面预览与截图

预览图不依赖真实线上数据。仓库内置轻量 Mock 服务 [`preview-server/server.py`](preview-server/server.py)，仅返回脚本生成的虚构演示数据（演示账号、会话、审批、日程、会议、云盘与公告）。

```bash
# 1. 启动本地预览服务（默认 8791 端口）
python3 mobile/android/preview-server/server.py

# 2. 构建预览包（指向模拟器宿主机 10.0.2.2，并开启 PREVIEW_MODE）
cd mobile/android
./gradlew :app:assembleDebug \
  -Pwepo.oaBase=http://10.0.2.2:8791 \
  -Pwepo.gaBase=http://10.0.2.2:8791 \
  -Pwepo.preview=true
```

`PREVIEW_MODE` 仅在构建参数显式开启时生效：预览包跳过首次权限门禁与使用向导、自动登录演示账号，便于稳定截取各页面；**正式包该值恒为 `false`**，强制权限门禁、使用条款与更新检查保持原样。详细说明见 [`preview-server/README.md`](preview-server/README.md)。

---

## 🔐 安全与合规

- 通讯内容支持端到端加密，服务端仅保存密文与公钥。
- 签名凭据与本地 SDK 路径通过环境变量 / `local.properties` 注入，不进入版本库。
- 发布包开启 R8 代码混淆与资源裁剪，并启用 v1 / v2 / v3 签名方案。
- 使用全球加速前需同意《全球加速使用条款与责任声明》，入口由管理员后台统一管控。

---

## 🤝 参与贡献

欢迎提交 Issue 与 Pull Request。提交前请确认：

1. 代码通过 `./gradlew :app:assembleDebug` 构建；
2. 不包含任何密钥、签名文件、真实用户数据或构建产物；
3. 遵循现有模块边界与设计规范（见 [`DESIGN.md`](DESIGN.md) 与仓库根目录 [`CONTRIBUTING.md`](../../CONTRIBUTING.md)）。

---

<div align="center">

**维科生态协会 · WEPO**  
[官网 wepo2021.org](https://wepo2021.org) · [回到主仓库](../../README.md)

<sub>© 2026 WEPO · 维科生态协会</sub>

</div>
