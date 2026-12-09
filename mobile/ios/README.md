# WEPO iOS

原生 SwiftUI iPhone 客户端工程，复用 `https://oa.wepo2021.org` 的 WEPO OA 服务。

> **交付前请先阅读 [PROJECT.md](PROJECT.md)（产品/页面/资产/核对清单）与 [DEVELOPMENT.md](DEVELOPMENT.md)（架构/接口/构建/排错）。**
> App 名称：**WEPO Office / 维科办公**；Bundle ID：`org.wepo2021.app`；最低 iOS 17.0。

## 当前交付状态

已建立：

- XcodeGen 工程配置、iOS 17+ SwiftUI App、Keychain、网络层、Codable 模型和 WebSocket。
- 首次中英语言选择、法律门禁、登录/短信登录、会话恢复、冻结拦截、退出。
- 主标签导航、工作台、全局搜索（含服务端历史消息）、通讯录和成员资料。
- 原生好友中心（好友/新朋友/添加朋友）、申请接受/拒绝/撤回、删除好友、组织架构树与部门成员。
- 原生会话列表与群聊创建、消息分页/发送、图片/视频/文件/语音附件、转发、收藏、撤回、已读回执、置顶/免打扰、清空记录。
- 原生群管理：改名、群公告、成员增删、退群、解散；DING 强提醒。
- 原生考勤打卡、日程与待办、审批、公文、公告。
- 原生云盘：文件夹浏览、搜索、新建/重命名/删除、图片与文件分片上传/取消、下载预览、系统分享、聊天附件转存。
- 原生通知中心、AI OA 助手、账号安全（改密、登录设备、换手机号、服务端会话注销）、完整注册表单与个人资料/头像/封面编辑。
- 原生朋友圈（发布、范围、点赞、评论、删除、封面）、视频号（ feed、喜欢/收藏、播放、评论回复、会话分享）。
- 原生会议列表、筛选、房间号/密码加入、预约与参会人选择、邀请、主持人结束；仅会议房间与一对一通话复用 WebRTC Web 容器。
- 原生人事、工具箱、管理后台；工作台所有业务模块均指向原生页面，没有通用 WebView 兜底。
- 原生主题切换、跟随系统、隐私/通知/减少动效设置与缓存清理；深浅色使用动态语义色。
- 原生底部 `TabView`，iOS 26 由系统呈现 Liquid Glass 标签栏；设计系统在新 SDK 使用 `glassEffect`，旧系统回退材质。
- App 图标、登录与品牌 Logo 取自 Android 原始资源。
- E2EE：ECDH P-256 + AES-256-GCM，私钥存 Keychain，公钥注册服务端，与 Web/Android 协议一致。
- 本地通知、通知点击深链与 `wepo://` 路由；远程 APNs 待服务端证书。
- 1841 条静态 + 185 条动态中英界面词条，并生成 2888 条 `Localizable.strings` 格式词条（含常用变量组合），支持运行时切换 SwiftUI 文本。
- 131 个服务端路由、115 个 Android API 方法、29 个网页路由的覆盖矩阵。

**尚未完成/未验证：**

- 本机为 Windows，没有 Xcode/Swift/Mac，尚未执行 `xcodegen generate`、`xcodebuild`、iOS 模拟器或真机测试；当前只有源码结构、括号、路由映射、重复类型与国际化静态检查。
- E2EE 跨设备互通、WebRTC 双向音视频、APNs 证书与系统分享扩展仍需真机验收。
- Apple 签名团队、Bundle ID、隐私清单与 TestFlight 尚未配置。
- iPhone 18 Pro Max、小屏 iPhone、iPad、动态字体、VoiceOver 与 Liquid Glass 实际渲染需在 Mac 模拟器/真机验收。
- iOS VPN/全球加速按用户决定明确排除。

## 在 macOS 上构建

要求：macOS + XcodeGen。使用 Xcode 26（Swift 6.2）可启用 iOS 26 Liquid Glass；旧版 Xcode 会自动回退为 `ultraThinMaterial`。

```bash
brew install xcodegen
xcodegen generate
open WEPO.xcodeproj
```

命令行测试：

```bash
xcodebuild test \
  -project WEPO.xcodeproj \
  -scheme WEPO \
  -destination 'platform=iOS Simulator,name=iPhone 16 Pro Max' \
  CODE_SIGNING_ALLOWED=NO
```

iPhone 18 Pro Max 对应模拟器名称以本机 Xcode 实际列表为准：

```bash
xcrun simctl list devices available
```

## 静态审计（可在 Windows/macOS 运行）

```bash
node scripts/audit_parity.mjs
node scripts/static_check.mjs
node scripts/i18n_coverage.mjs
```

本轮基线：`SWIFT_FILES=45`、`PARITY_ROUTES=131 ANDROID_APIS=115`、`native-or-shared-api=125`、`excluded=6`、`web-bridge=0`、`MISSING_LITERALS=0`。这些不是 Xcode 编译或真机通过证据。

覆盖矩阵：`docs/feature-matrix.md`、`docs/parity-matrix.json`。

## 安全说明

- 令牌仅存 Keychain，不写入 UserDefaults 或日志。
- 网络请求默认 HTTPS，WebSocket 使用 WSS。
- 不在源码中保存大模型密钥；AI 翻译通过服务端 `/api/translate`。
- E2EE 私钥仅存本机 Keychain；与 Web/Android 算法一致，但同一账号在不同设备会各自注册公钥，历史加密消息只保证在生成密钥的设备可解密。
- 正式发布前需核对 Bundle ID、签名团队、隐私清单、APNs、关联域名和 App Group。

## 功能真实性原则

“Web 桥接可用”与“原生实现完成”在矩阵中分别记录；“源码存在”不等于“测试通过”。所有功能必须在 macOS/iOS 上完成实际操作与独立 Review 后，才能标记为验收通过。
