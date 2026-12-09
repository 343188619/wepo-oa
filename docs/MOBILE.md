# 移动端说明

## 设计原则

- 除音视频通话与会议房间外，所有业务页面均为原生实现，不内嵌网页。
- 两端共享服务端 REST 与 `/ws` 协议，字段与 Web 保持一致。
- 主题、图标与品牌资源保持跨端一致；深浅色均使用动态语义色。

## Android

### 结构

```text
mobile/android/
├── app/src/main/java/com/wepo/oa/
│   ├── data/      # 网络、会话、加密、上传、通知、缓存
│   └── ui/        # Compose 页面与设计系统
├── app/src/main/res/   # 图标、字符串、铃声
└── app/build.gradle.kts
```

### 构建

要求 JDK 17+、Android SDK 36。

```bash
cd mobile/android
gradle :app:assembleDebug
```

发布构建：

1. 创建你自己的 keystore。
2. 在项目根目录创建 `keystore.properties`：

```properties
storeFile=keystore/your-release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

3. 执行 `gradle :app:assembleRelease`。

**仓库不包含签名文件。** 请勿提交 `keystore.properties`、`.jks` 或 `.keystore`。

### 服务器地址

在 `app/build.gradle.kts` 中修改：

```kotlin
buildConfigField("String", "DEFAULT_SERVER_URL", "\"https://oa.example.com\"")
```

调试构建可通过 `-PwepoServer=http://10.0.2.2:8787` 覆盖。

### 未包含的二进制

为控制仓库体积与第三方许可风险，以下内容**不在仓库中**：

- `app/src/main/jniLibs/**/libclash.so`
- `app/src/main/assets/accel/**`（GeoIP / GeoSite / ASN 数据）

如不使用全球加速，可移除相关页面与依赖；如需要，请自行按许可放置对应文件。

### 原生能力

- 相机、麦克风、定位、文件选择、通知权限
- 应用内更新、APK SHA-256 校验、安装引导
- 消息、通讯录、工作台、云盘、考勤、审批、公文、公告、会议列表、人事、工具箱、管理后台
- 会议房间通过受控 WebView 承载 WebRTC

## iOS

### 结构

```text
mobile/ios/
├── WEPO/
│   ├── App/           # 入口与根路由
│   ├── Core/          # 网络、模型、国际化
│   ├── DesignSystem/  # 主题与液态玻璃
│   ├── Features/      # 各业务页面
│   └── Services/      # 媒体、通知、文件传输
├── WEPOiOSTests/
└── project.yml
```

### 构建

要求 macOS + Xcode 15+ + XcodeGen。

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

### 配置

- Bundle ID、签名团队与 APNs 需替换为你自己的配置。
- 服务端地址在 `WEPO/Core/Network/API.swift` 中配置。
- iOS 端不包含 VPN / 全球加速模块。

### 原生能力

- SwiftUI 原生页面、原生 TabView（iOS 26 Liquid Glass，旧系统材质回退）
- Keychain 会话与加密私钥
- URLSession WebSocket 实时同步与断线重连对账
- 图片 / 视频 / 文件 / 语音消息、分片上传与取消
- 考勤定位、扫码、通知深链、本地通知
- 会议列表与房间加入；会议房间通过 WebRTC Web 容器承载

### 已知边界

- 仓库以源码与静态检查交付。首次在 macOS 构建时，请验证 SwiftUI 导航、液态玻璃渲染、WebRTC 双向音视频与 APNs。
- E2EE 跨设备互通、系统分享扩展与 TestFlight 分发仍需真机验收。

## 三端功能对照

| 能力 | Web | Android | iOS |
| --- | :---: | :---: | :---: |
| 消息与群聊 | ✅ | ✅ | ✅ |
| 端到端加密 | ✅ | ✅ | ✅ |
| 通讯录与好友 | ✅ | ✅ | ✅ |
| 审批 / 公文 / 公告 | ✅ | ✅ | ✅ |
| 考勤 / 日程 / 待办 | ✅ | ✅ | ✅ |
| 云盘 | ✅ | ✅ | ✅ |
| 会议 | ✅ | ✅ | ✅ |
| 朋友圈 / 视频号 | ✅ | ✅ | ✅ |
| 人事 / 管理后台 | ✅ | ✅ | ✅ |
| 全球加速 | ✅ | ✅ | ➖（按产品决定排除） |
| 音视频通话 | ✅ | WebView | WebView |

> ✅ 原生实现；WebView 表示仅媒体房间复用 Web；➖ 表示不提供。
