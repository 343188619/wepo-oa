# WEPO iOS 开发文档

> 配套 `PROJECT.md`（产品/页面/资产说明）。本文件面向编译者与维护者，重点是架构、数据契约、构建、排错，以及本轮修复记录。

---

## 1. 工程结构

```
wepo-ios/
├─ project.yml                     # XcodeGen 工程定义（iOS 17.0，target WEPO / WEPOiOSTests）
├─ WEPO/
│  ├─ App/WEPOApp.swift            # @main、RootView 路由、语言选择、法律门禁、SessionLoadingView
│  ├─ Core/
│  │  ├─ Network/API.swift         # APIClient（actor）、错误映射、fileURL（带 token 的鉴权 URL）
│  │  ├─ Network/WebSocketClient.swift
│  │  ├─ Models/Models.swift       # Bootstrap/User/Message/Approval/Document/Meeting/... 与各响应壳
│  │  ├─ Storage/KeychainStore.swift
│  │  ├─ Security/E2ECrypto.swift  # ECDH P-256 + AES-256-GCM
│  │  └─ I18n/                     # AppState、I18n、I18nDictionary（自动生成，勿手改）
│  ├─ DesignSystem/Theme.swift     # WTheme 动态色、WButton、WField、GlassSurface、Toast
│  ├─ Services/
│  │  ├─ MediaServices.swift       # PhotoPicker/DocumentPicker、FileTransferManager、VoiceRecorder、VoicePlaybackController、QuickLook、ShareSheet
│  │  └─ NotificationManager.swift # 本地通知与点击深链
│  ├─ Features/                    # 按业务分模块（Auth/Chat/Contacts/Home/Moments/Videos/Meetings/OA/Drive/Profile/Business/Assistant/WebModules）
│  └─ Resources/                   # Info.plist、entitlements、Assets.xcassets、en/zh-Hans/Base Localizable.strings
├─ WEPOiOSTests/                   # 可移植单测（模型解码、错误映射、E2EE 往返）
├─ scripts/                        # static_check / audit_parity / i18n_coverage / generate_i18n / translate_missing
├─ docs/                           # feature-matrix.md、parity-matrix.json（脚本生成）
├─ .github/workflows/ios.yml       # macOS CI：xcodegen + xcodebuild test
├─ PROJECT.md / DEVELOPMENT.md     # 本文档
└─ README.md
```

约定：
- 一个页面一个文件，文件名与主类型同名。
- 只有 `Features/WebModules/ModuleWebView.swift` 允许使用 WKWebView，且只能被会议/通话房间使用。
- `I18nDictionary.swift` 与 `Localizable.strings` 由脚本生成，**不要手改**。

---

## 2. 关键类型与职责

| 类型 | 位置 | 职责 |
|---|---|---|
| `AppState` | `Core/I18n/I18n.swift` | 全局状态：登录、bootstrap、Tab、深链、E2EE、翻译、Toast、退出注销 |
| `APIClient` | `Core/Network/API.swift` | actor 网络层：`request/get/post/patch/delete/raw/fileURL`，错误映射，45s 超时 |
| `OAService` | `Features/OA/OAService.swift` | 轻量 JSON 字典请求（OA/业务写操作常用） |
| `LocationFetcher` | `Features/OA/OAService.swift` | 考勤定位授权与坐标 |
| `FileTransferManager` | `Services/MediaServices.swift` | 4MB 分片上传、进度、取消（`cancelUpload`）、下载 |
| `VoiceRecorder` | `Services/MediaServices.swift` | 录音（m4a），返回 Data + 秒数 |
| `VoicePlaybackController` | `Services/MediaServices.swift` | 全局唯一语音播放器，`toggle(messageId:url:)` / `stop()` |
| `DateFormat` | `Features/Chat/ConversationListView.swift` | `parse`/`relative`，会话排序与时间展示共用 |
| `QuotePreview` | `Features/Chat/ChatView.swift` | 引用消息摘要（发送人 + 文本/类型占位） |
| `WTheme` | `DesignSystem/Theme.swift` | 动态语义色（浅/深色），`onAcid`/`onDanger` 保证可读性 |
| `ModuleDestinationView` | `Features/WebModules/ModuleCatalog.swift` | 工作台模块路由到原生页面，支持审批/公文/公告/会议详情 ID |

---

## 3. 数据契约（与服务端一致）

服务端：`D:\AI项目\Trae\wepo-web\server\index.js`。关键约定：

- 认证：`Authorization: Bearer <token>`；文件/图片/头像/封面等 GET 资源也接受 `?token=`。
- `GET /api/bootstrap` 返回 `me/users/departments/conversations/messages/moments/approvals/documents/announcements/drive/events/todos/meetings/attendance/notifications/publicKeys/friends/friendRequests/unreadCounts`。
- 消息：`POST /api/conversations/:id/messages`，`type ∈ text/image/video/file/voice/link/card`，支持 `replyTo`、`clientId` 幂等、`mentions`、`encrypted/iv/e2e`。
- 语音：附件 `meta = { url, fileId, duration, size }`。
- 审批动作：`/api/approvals/:id/action|transfer|add-signer|withdraw|resubmit`，body 带 `revision`、`stepIndex`。
- 公文动作：`/api/documents/:id/action`，签发节点必须提交真实 PNG dataURL 签名。
- 公告：`POST /api/announcements` 支持 `category/pinned/showOnEntry/showOnce`；仅 `admin/exec/manager` 可发布。
- 会议：`GET /api/meetings/by-code/:code`；`POST /api/meetings/:id/join` 私密会议需 `password`；`/invite`、`/end`。
- 视频：`/api/videos/feed|mine|:id|:id/like|:id/favorite|:id/comments`。
- 朋友圈：`/api/moments`、`/:id/like`、`/:id/comments`、`DELETE /:id`、`DELETE /:id/comments/:commentId`。
- 云盘：`/api/drive`、`/api/drive/folder`、`/api/drive/uploads/init|:id|:id/complete`、`DELETE /api/drive/uploads/:id`、`POST /api/drive/:id/save`。
- 资料：`PATCH /api/me` 支持 `name/title/email/phone+smsCode/avatarUrl/coverUrl/settings`。
- 后台：`POST /api/admin/users` 返回 `{ user, initialPassword }`；`POST /api/admin/approve-pending` 返回 `{ approvals, documents }`。

> 修改任何请求体前，先对照 `server/index.js` 对应路由，避免“UI 有控件但服务端静默忽略”。

---

## 4. 构建与验证

### 4.1 macOS（首次）
```bash
brew install xcodegen
cd wepo-ios
xcodegen generate
open WEPO.xcodeproj
```

### 4.2 命令行测试
```bash
xcodebuild test \
  -project WEPO.xcodeproj \
  -scheme WEPO \
  -destination 'platform=iOS Simulator,name=iPhone 16 Pro Max' \
  CODE_SIGNING_ALLOWED=NO
```

### 4.3 Windows 静态检查（当前唯一可执行证据）
```bash
node scripts/static_check.mjs      # 括号/必需文件/密钥/fatalError/Bootstrap 非可选数组二次可选链
node scripts/audit_parity.mjs      # 服务端路由 × iOS 覆盖；可用 WEPO_WEB_ROOT / WEPO_ANDROID_ROOT 指定源工程
node scripts/i18n_coverage.mjs     # 中文硬编码遗漏
```

未放置同级 `wepo-web` / `wepo-android` 时，`audit_parity.mjs` 使用 `docs/parity-matrix.json` 的 131 路由、115 API 基线快照，并输出 `routeSource=bundled-baseline-snapshot`，不会因缺少 Windows 绝对路径而失败。

当前基线：`SWIFT_FILES=45`、`PARITY_ROUTES=131 ANDROID_APIS=115`、`native-or-shared-api=125`、`excluded=6`、`MISSING_LITERALS=0`、`STATIC_CHECK_PASS`。

> 这些**不是**编译通过证据。无 Mac 时必须在交付说明中标注 blocked。

---

## 5. 本轮（2026-12-08）修复记录

| 问题 | 根因 | 修复 |
|---|---|---|
| 他人头像/封面全部加载失败 | `APIClient.fileURL` 用 `appendingPathComponent` 拼接，把 `/api/users/u2/avatar?v=3` 中的 `?` 转义成 `%3F`，导致 404 | 改为字符串拼接 + `URLComponents`，保留原查询串，并去重追加 `token` |
| 语音消息无法播放 | 气泡只显示 `[语音] Ns` 文本，从未创建播放器 | 新增 `VoicePlaybackController`；语音气泡改为播放/停止按钮 + 时长 + 波形，离开聊天自动停止 |
| 引用消息气泡与普通气泡相同 | `Message.replyTo` 未渲染 | 新增 `QuotePreview`；`ChatView.quotePreview(for:)` 解析被引用消息（含撤回/加密/附件占位），气泡顶部展示引用块；输入栏回复提示同步支持 |
| 全局搜索点击无反应 | 工作台 `navigationBarHidden(true)`，`.searchable` 的搜索框在导航栏里不可点 | `GlobalSearchView` 改为页面内原生 `TextField` + `@FocusState` 自动聚焦，保留分组结果 |
| 会话列表不按最近聊天排序 | 用字符串比较 ISO 时间，格式不一致时顺序错误 | 新增 `DateFormat.parse`，`lastActivity` 返回 `Date`，置顶优先 + 时间倒序 |
| 编译阻断：`MeEnvelope` 未定义 | 重写 `PreferencesView.swift` 时误删 | 在 `Core/Models/Models.swift` 增加 `MeEnvelope` |
| 编译阻断：`ScannerRoute` 未定义 | 子代理遗留 | `ToolsView.swift` 增加 `ScannerRoute`（contact/document/attendance） |
| 编译阻断：`ToolsView` 对非可选数组用 `users?` | 可选链多余 | 移除多余 `?`（4 处） |
| 编译阻断：`APIClient.post` 无 `authenticated` 参数 | 注册页匿名请求 | `post` 增加 `authenticated` 参数并透传 |
| 静态检查器误报括号 | 扫描器未正确识别 `\"` 转义 | 修正 `scripts/static_check.mjs` 字符串转义状态机 |
| App 图标带透明通道 | Android 图标含圆角透明 | 用 Android 背景渐变铺满并导出 24bpp RGB PNG |

### 5.1 第二轮深度用户路径审计（2026-12-08 晚）

- 修复 `KeychainStore.AppPreferences` 缺少 `Combine`、`WebDestination` 与 `CallMeeting` 未实现 `Hashable` 三个确定性编译阻断。
- 清理 18 处 `bootstrap?.users?` / `departments?` / `messages?` 对非可选数组的二次可选链，并把该规则加入 `static_check.mjs`。
- 修复 `MainShellView` 多余/缺失括号导致的结构性错误；工作台“消息中心、通讯录、视频号、云盘”改为切换底部 Tab，不再压入带独立导航栈的页面造成无法返回。
- 修复 `wepo://contact/<id>` 与 `/contacts?friend=<id>` 深链解析，并兼容 Android 的 `chat:`、`profile:`、`meeting:`、`call:`、`rtc:` 等内部 scheme；目标成员/会话尚未同步时等待 bootstrap 更新，登出时清空待处理深链。
- 审批、公文、公告和会议通知按 ID 打开目标；目标不在当前 bootstrap 时先刷新/加入，无权限或已删除时给出提示，会议密码继续走原生密码页。
- 启动公告增加 `presentedAnnouncementIds`，`showOnce=false` 的公告关闭后不会立刻重复弹出；多条公告仍按顺序展示。
- 全局聊天搜索接入 `/api/search` 并做 350ms 防抖；云盘搜索结果可定位文件夹或直接预览文件。
- 聊天静默刷新保留已加载的较早历史；增加 `scrollPosition`，用户翻看历史时不再被新消息强制拉回底部；自己发送消息时回到底部。
- 历史翻页请求放宽 1ms 并按消息 ID 去重，降低同毫秒消息漏项风险；仍需在高速消息流真机验证。
- 图片/文件/云盘/收藏/视频下载保留真实文件名，避免 QuickLook 因 `download` 或无扩展名无法识别；系统分享不暴露带 token 的 URL。
- `APIClient`、`OAService`、分片上传、WebSocket 和会议 WebView 统一使用 `APIClient.baseURL`；WS 自动映射 HTTP→WS、HTTPS→WSS；文件 token 只发给同工作空间 `/api/` 地址。
- DING 播放使用 `.playback` 音频会话；bootstrap 同步消息+通知角标，登出清零；消息 Tab 显示未读总数。
- 考勤日期固定为 `Asia/Shanghai`，上传真实 `horizontalAccuracy`，从系统设置返回后重新请求定位。
- 提高深色模式 `faint` 文本对比度；“降低透明效果”接入玻璃背景，账号偏好随 bootstrap 同步；大屏聊天内容最大宽度 720pt。
- 收藏公告改用标准 `navigationDestination`，移除可能失效的手动查找 `UINavigationController`；移除 `ToolsView` 重复的 `NavigationStack`。
- 会议 WebView 的登录令牌仅在主框架且 host 为当前工作空间时注入；外部域名判断不再写死生产 host。
- 新增深链错误、日程只读及变量模板翻译；当前 1841 静态词条 + 185 动态模板、2888 条资源词条，`MISSING_LITERALS=0`。
- 审批通过/驳回/转交/加签始终发送 `revision ?? 0`，修复种子及历史数据缺字段时的稳定 409；非创建者日程只读；仅参会成员可邀请会议；HR 标题匹配对齐服务端（忽略大小写与 `\bHR\b`）。
- 刷新请求校验发起时 token，避免退出/换号后旧响应覆盖新会话；WebSocket 增加连接代次，旧连接的接收、心跳与延时重连全部失效。
- 国际化源语料保存在 `scripts/i18n-data/`，生成脚本不再依赖工程外绝对路径；parity 脚本支持 `WEPO_WEB_ROOT` / `WEPO_ANDROID_ROOT`，外部工程缺失时使用随包基线快照。

---

## 6. 常见问题排查

| 现象 | 排查顺序 |
|---|---|
| 头像/图片空白 | ① 打印 `APIClient.shared.fileURL(path)`；② 确认 URL 含 `?token=`；③ 服务端 `GET /api/users/:id/avatar` 是否 200 |
| 语音无声 | ① 检查 `AVAudioSession` 是否 `.playback`；② `fileURL` 是否有效；③ 服务端文件是否存在；④ 静音开关 |
| 引用块不显示 | 被引用消息可能不在当前 50 条分页内；可改为按 `replyTo` 单独拉取（当前仅本地查找） |
| 全局搜索无结果 | 成员/审批等来自 `bootstrap`；聊天记录已在 350ms 防抖后调用 `GET /api/search`，服务端最多返回 10 条历史消息，加密消息仅在本机已解密时展示 |
| 会话顺序异常 | 确认 `createdAt` 为 ISO8601；`DateFormat.parse` 兼容带/不带毫秒 |
| 会议密码错误 | `Meeting.hasPassword` 来自服务端 `publicMeeting`；主持人/管理员不弹密码 |
| 上传中断 | `FileTransferManager.cancelUpload()` 会取消当前任务、使旧上传代次失效并通知服务端删除会话；重新选择文件即可。若完成请求已落库，服务端返回 409，可在云盘保留文件 |
| 消息发送失败后重试 | 原文且原回复对象不变时复用 `clientId`，服务端据此去重；修改过内容后会生成新 ID。若请求实际已落库，重试返回原消息 |
| 历史消息翻页重复/断层 | 新版服务端使用 `before` + `beforeId` 联合游标；旧服务端仅识别 `before`。检查消息 ISO 时间是否可解析、`hasMore` 与最早一条响应是否正常 |
| 另一台设备清空历史 | bootstrap 的本人 `historyClearedAt` 与 `conversation:history-cleared` 事件共同触发当前会话重置；该水位不会出现在公开成员资料中 |
| 重复打卡 | 上班/下班均以首次服务端记录为准；重复请求返回 `duplicate=true` 和原记录，不覆盖时间。下班卡需先有上班卡 |
| i18n 遗漏 | 新中文写入 `scripts/i18n-data/i18n-extra.json` → `node scripts/generate_i18n.mjs` → `node scripts/i18n_coverage.mjs` |

---

## 7. 可选增强（尚未实现）

1. 品牌启动动画：`RootView` 首次显示 `BrandLogo` 淡入 + 缩放 0.6s。
2. 服务端 `/api/search` 目前只返回最近 10 条消息、8 个文件等有限结果；如需“搜索全部历史并翻页”，需扩展服务端分页参数。
3. 引用消息跨分页补拉（当前被引用消息不在内存时引用块不显示）。
4. 视频消息/卡片的站内直接播放与封面预览（当前支持图片缩略图、视频详情深链和附件打开）。
5. APNs 远程推送（需服务端证书）。
6. 系统分享扩展（Share Extension），从其他 App 分享文件到 WEPO。

---

## 8. 交付与打包

```powershell
# 排除 dist / _tmp / .git 后打包
Compress-Archive -Path (Get-ChildItem -Recurse -File | Where-Object {
  $_.FullName -notmatch '\\dist\\|\\_tmp\\|\\.git\\'
}) -DestinationPath dist/wepo-ios-<date>.zip
```

交付包应包含：`WEPO/`、`WEPOiOSTests/`、`project.yml`、`scripts/`、`docs/`、`.github/`、`PROJECT.md`、`DEVELOPMENT.md`、`README.md`、`.trae/specs/`。

**不得**包含：`_tmp/`（翻译缓存）、`dist/`（历史压缩包）、任何密钥或令牌。
