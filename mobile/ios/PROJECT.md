# WEPO iOS 项目文档（产品与功能核对）

> 本文件与 `DEVELOPMENT.md` 一同随工程打包。交给其他 AI / 开发者时，请先读完这两份文档，再改动代码。
> 撰写时间：2026-12-08。当前状态：**源码完成，Windows 静态检查通过，尚未在 Mac / Xcode / 真机上编译验收**。

---

## 1. 应用基本信息

| 项目 | 值 |
|---|---|
| App 名称（展示名） | **WEPO Office** |
| 中文名 | **维科办公** |
| Bundle Identifier | `org.wepo2021.app` |
| 测试 Target | `WEPOiOSTests`（`org.wepo2021.app.tests`） |
| Xcode Scheme | `WEPO` |
| 最低系统版本 | iOS 17.0 |
| 支持设备 | iPhone / iPad（`TARGETED_DEVICE_FAMILY = 1,2`） |
| 方向 | 竖屏 + 左右横屏 |
| 服务端 | `https://oa.wepo2021.org`（WebSocket：`wss://oa.wepo2021.org/ws`） |
| 工程生成方式 | XcodeGen（`project.yml`） |
| 主语言 | 简体中文 / English（运行时可切换） |

App 名称出现在：
- `WEPO/Resources/Info.plist` → `CFBundleDisplayName = WEPO Office`
- `project.yml` → `name: WEPO`
- 登录页文案 `WEPO OFFICE`
- README 与本文档

---

## 2. 资产清单（图标 / LOGO / 启动屏）

所有资源位于 `WEPO/Resources/Assets.xcassets`：

| 资源 | 路径 | 规格 | 来源与说明 |
|---|---|---|---|
| App 图标 | `AppIcon.appiconset/AppIcon-1024.png` | 1024×1024，**无 Alpha 通道（24bpp RGB）** | 由 Android `mipmap-xxxhdpi/ic_launcher.png` 双三次放大到 1024，并按 Android 自适应图标背景渐变（`#096870 → #48CB9B`）铺满透明圆角，满足 App Store 不允许透明图标的要求 |
| 品牌 LOGO | `BrandLogo.imageset/brand_logo.png` | 372×460，保留原图 | 原样取自 Android `drawable-nodpi/brand_logo.png`；登录页与首次语言选择页使用，并加白色圆角底衬保证深色模式可读 |
| 主色 | `AccentColor.colorset` | sRGB `0.78/0.94/0.36` | 与设计系统 `WTheme.acid` 一致 |
| 启动屏 | `Info.plist → UILaunchScreen` | 空字典（系统默认背景） | 当前为静态启动屏，无 storyboard |

资产规范：
1. 新增图片一律放进 `Assets.xcassets` 的 imageset，不要在 Swift 代码里直接引用磁盘绝对路径。
2. App 图标必须是 1024×1024 PNG 且 **无透明像素**，否则 App Store Connect 会拒绝。
3. 需要品牌启动动画时，建议在 `WEPOApp.RootView` 首次出现时用 `BrandLogo` 做 0.6s 的淡入 + 轻微缩放，再过渡到语言/登录页；当前未实现（见 `DEVELOPMENT.md`「可选增强」）。

---

## 3. 导航结构

### 3.1 底部主菜单（原生 TabView，6 个 Tab）

iOS 26 由系统自动渲染 Liquid Glass 标签栏；旧系统为系统默认材质。代码：`WEPO/Features/Home/MainShellView.swift`。

| Tab | 名称 | 根页面 |
|---|---|---|
| 1 | 消息 | `ConversationListView` 会话列表 |
| 2 | 通讯录 | `ContactsView` |
| 3 | 工作台 | `WorkbenchView`（全部业务模块入口 + AI 助手 + 全局搜索） |
| 4 | 视频 | `VideosView` 视频号 |
| 5 | 云盘 | `DriveView` → `DriveBrowserView` |
| 6 | 我的 | `MeView` |

### 3.2 页面清单（按模块）

| 模块 | 页面 / 视图 | 文件 |
|---|---|---|
| 启动与门禁 | 首次语言选择 `LanguageSelectionView`、法律条款 `LegalGateView`、会话同步 `SessionLoadingView` | `WEPO/App/WEPOApp.swift` |
| 登录注册 | 密码/验证码登录 `LoginView`；原生注册表单 `RegisterView`；注册链接入口 `RegisterLinkEntryView` | `Features/Auth/` |
| 消息 | 会话列表、未读/群聊筛选、系统通知条 | `Features/Chat/ConversationListView.swift` |
| 聊天 | 消息流、语音播放、引用气泡、图片/视频/文件/语音发送、转发、收藏、撤回、@、表情、DING、群资料 | `Features/Chat/ChatView.swift` |
| 通讯录 | 全部成员 / 好友、搜索、组织架构、部门成员、成员资料、加好友、发消息、音视频通话 | `Features/Contacts/` |
| 工作台 | 18 个业务入口、公告摘要、AI 助手、全局搜索 | `Features/Home/MainShellView.swift` |
| 朋友圈 | 全部/本部门/我的、封面更换、发布（最多 9 图、可见范围）、点赞、评论、删除 | `Features/Moments/MomentsView.swift` |
| 视频号 | 推荐/喜欢/收藏、竖滑播放、点赞/收藏/评论回复/删除、分享到会话或系统、深链打开 | `Features/Videos/VideosView.swift` |
| 会议 | 列表筛选、房间号加入、密码加入、预约（时长/可见范围/邀请成员）、邀请、结束 | `Features/Meetings/MeetingsView.swift` |
| 会议房间 / 通话 | WebRTC 容器（唯一允许的 WebView 场景） | `ModuleWebView` + `MeetingRoomView` |
| 考勤 | 定位打卡、外勤、今日状态、历史记录 | `Features/OA/AttendanceView.swift` |
| 日程待办 | 日程 CRUD + 参与人；待办 CRUD（优先级、截止、关联、完成） | `Features/OA/CalendarTodosView.swift` |
| 审批 | 待我审批/我发起/全部、创建（类型/金额/自选审批人/流程预览）、通过/驳回/转交/加签/撤回/重提 | `Features/OA/ApprovalsView.swift` |
| 公文 | 拟稿（发文/收文/签报、密级）、流转、手写签名签发、退回重提 | `Features/OA/DocumentsView.swift` |
| 公告 | 列表（置顶/分类/未读）、发布（范围/分类/置顶/进入弹窗/仅一次）、已读、DING 催读、删除、启动弹窗 | `Features/OA/AnnouncementsView.swift` |
| 云盘 | 文件夹浏览/搜索/新建/重命名/删除、分片上传与取消、预览、系统分享、缓存清理 | `Features/Drive/DriveView.swift` |
| 通知 | 通知列表、已读、全部已读、删除、DING 音频播放、深链跳转 | `Features/Notifications/NotificationsView.swift` |
| 我的 | 个人资料、编辑资料（头像/封面/手机号/邮箱）、账号安全（改密/设备/换手机号）、收藏、设置、管理后台、工具箱、人事 | `Features/Profile/` |
| AI 助手 | OA 智能问答（待办、考勤、会议、公告） | `Features/Assistant/AssistantView.swift` |
| 人事 | 成员档案、转正/调岗调薪/续签/离职审批发起、合同到期提醒 | `Features/Business/HRManagementView.swift` |
| 工具箱 | 扫一扫、我的二维码、收藏与笔记、文件传输助手、缓存管理、隐私与权限 | `Features/Business/ToolsView.swift` |
| 管理后台 | 概览、成员（新增/初始密码/配额/冻结）、部门、审计（搜索/CSV 导出）、注册链接、DING 音频、Android 版本清单 | `Features/Business/AdminConsoleView.swift` |
| 通用设计 | `WTheme` 动态语义色、`WButton`、`WField`、`GlassSurface`、`ToastHost`、`EmptyStateView` | `WEPO/DesignSystem/Theme.swift` |

---

## 4. 功能核对清单（逐项验收用）

### 4.1 登录与账号
- [ ] 密码登录、短信登录、验证码倒计时
- [ ] 会话恢复（杀进程后仍登录）
- [ ] 服务端会话注销（退出登录会调用 `POST /api/logout`）
- [ ] 冻结账号全屏提示
- [ ] 注册链接校验、原生注册（短信、部门、性别、生日、头像、封面）
- [ ] 修改密码后其他设备下线
- [ ] 登录设备列表与远程下线
- [ ] 换手机号（短信验证）
- [ ] 编辑资料：姓名/职位/邮箱/头像/封面/手机号

### 4.2 消息
- [ ] 会话按最近消息时间倒序（置顶优先）
- [ ] 未读/群聊筛选、系统通知入口
- [ ] 文本、表情、@成员、引用回复（气泡显示被引用内容）
- [ ] 图片/视频/文件发送与预览
- [ ] **语音录制与播放**（点击语音气泡播放/停止，离开聊天自动停止）
- [ ] 撤回（3 分钟内）、复制、收藏、转发
- [ ] 已读回执、置顶、免打扰、清空记录
- [ ] DING 强提醒
- [ ] 端到端加密（单聊 / 普通群）、AI 翻译

### 4.3 通讯录与资料
- [ ] 全部成员、好友、组织架构、部门成员
- [ ] 搜索（受 `searchableByViewer` 隐私限制）
- [ ] 好友申请接受/拒绝/撤回/删除
- [ ] 成员资料：手机号脱敏、发消息、语音/视频通话、查看 TA 的朋友圈
- [ ] **他人头像正常加载**（`/api/users/:id/avatar?v=` 带 token 查询参数）

### 4.4 工作台
- [ ] 18 个模块入口均可进入对应原生页面；管理后台仅 admin/exec 显示，消息/通讯录/视频/云盘入口切换到底部 Tab
- [ ] **全局搜索**：点击输入框即可输入，结果按成员/会话/聊天记录/公告/审批/公文/云盘分组；聊天记录含服务端历史结果
- [ ] AI 助手问答
- [ ] 启动公告弹窗（置顶优先、showOnce 持久化、同次启动每条仅弹一次）

### 4.5 朋友圈 / 视频号
- [ ] 发布动态、可见范围（全员/仅自己/部门）、9 图上传
- [ ] 点赞、评论、删除评论（本人/作者/管理员）、删除动态
- [ ] 封面更换/移除
- [ ] 视频推荐/喜欢/收藏、播放/暂停、评论回复、删除评论、分享到会话、系统分享
- [ ] `wepo://videos/<id>` 深链打开
- [ ] `wepo://contact/<id>` 与 `/contacts?friend=<id>` 打开成员资料；好友申请通知打开新的朋友

### 4.6 会议与通话
- [ ] 会议列表（进行中/已结束/全部）、主持人显示
- [ ] 房间号加入、私密会议密码加入
- [ ] 预约会议（时长、公开/私密、密码、邀请成员）
- [ ] 邀请成员、主持人结束会议
- [ ] 会议房间/一对一通话 WebRTC 音视频（需真机验收）

### 4.7 OA
- [ ] 定位考勤、外勤打卡、记录
- [ ] 日程创建/编辑/删除/参与人
- [ ] 待办创建/编辑/完成/删除（优先级、截止、关联）
- [ ] 审批列表权限（仅当前节点或管理员可处理）、创建与流程预览、全部动作
- [ ] 公文拟稿/流转/签名/退回重提
- [ ] 公告发布/已读/催读/删除/启动弹窗
- [ ] 云盘 CRUD、分片上传与取消、预览、分享、聊天附件转存
- [ ] 通知中心、已读、删除、DING 音频

### 4.8 后台与工具
- [ ] 新增成员并展示初始密码（可复制）
- [ ] 部门新增/编辑/删除（服务端固定为平行部门）
- [ ] 成员角色/配额/冻结
- [ ] 审计日志搜索与 CSV 导出
- [ ] 注册链接创建/撤销
- [ ] Android 版本清单发布（明确不代表 iOS 发布）
- [ ] 扫一扫（摄像头权限、二维码识别）
- [ ] 我的二维码、分享
- [ ] 文件传输助手、缓存清理、隐私权限入口

---

## 5. 权限与隐私

| 权限 | 用途 | Info.plist 键 |
|---|---|---|
| 相机 | 扫码、拍照、视频通话 | `NSCameraUsageDescription` |
| 麦克风 | 语音消息、DING、通话 | `NSMicrophoneUsageDescription` |
| 定位（使用期间） | 考勤打卡 | `NSLocationWhenInUseUsageDescription` |
| 相册 | 头像/封面/图片/视频 | `NSPhotoLibraryUsageDescription` |
| 本地网络 | 音视频连接 | `NSLocalNetworkUsageDescription` |
| 通知 | 消息/审批/公告提醒 | 运行时请求 |

- 令牌仅存 Keychain（`WEPO/Core/Storage/KeychainStore.swift`），不写 UserDefaults。
- 下载/预览 URL 通过 `?token=` 携带令牌；**系统分享只分享本地文件，不交出带令牌的 URL**。
- E2EE 私钥仅存本机 Keychain。

---

## 6. 已知限制（交给下一位开发者时务必知晓）

1. **无 macOS 环境，未执行 `xcodegen generate` 与 `xcodebuild`**。所有“通过”仅指 Windows 上的静态检查（括号、文件存在、路由映射、i18n 覆盖、JSON/Plist 解析）。
2. 会议房间与一对一通话使用 WKWebView 承载 WebRTC（用户明确允许的例外），其余页面均为原生 SwiftUI。
3. APNs 远程推送需要服务端证书与推送通道，当前只有本地通知与前台 WebSocket 提醒。
4. iOS 不包含 VPN / 全球加速（产品决定）。
5. 管理后台“版本”页只发布 Android APK 清单，不代表 iOS 已发布。
6. 服务端部门模型已改为“独立平行部门”，因此 iOS 部门编辑不提供上级部门选择（提供也会被服务端清空）。

---

## 7. 交给其他 AI 的快速上手步骤

1. 先读 `DEVELOPMENT.md` 的「架构」「构建」「排错」三节。
2. 在 macOS 上执行：
   ```bash
   brew install xcodegen
   xcodegen generate
   xcodebuild test -project WEPO.xcodeproj -scheme WEPO \
     -destination 'platform=iOS Simulator,name=iPhone 16 Pro Max' \
     CODE_SIGNING_ALLOWED=NO
   ```
3. 出现编译错误时，按文件定位：单一页面通常对应 `Features/<模块>/<页面>.swift`，共享模型在 `Core/Models/Models.swift`，网络在 `Core/Network/API.swift`。
4. 修改 UI 文案后，把新中文加入 `scripts/i18n-data/i18n-extra.json`，再运行：
   ```bash
   node scripts/generate_i18n.mjs
   node scripts/i18n_coverage.mjs   # 必须 MISSING_LITERALS=0
   ```
5. 新增服务端接口调用后运行 `node scripts/audit_parity.mjs`，确认覆盖矩阵没有回退为 `web-bridge`。
6. 不要伪造编译或真机结果；无法验证的项请在文档与提交说明中明确标注。

---

## 8. 本轮已修复的问题（2026-12-08）

- 他人头像/封面加载失败：`APIClient.fileURL` 不再破坏 URL 查询串，正确附带 `token`。
- 语音消息无法播放：新增原生语音播放器，点击气泡播放/停止，离开聊天自动停止。
- 引用消息气泡与普通气泡相同：气泡顶部新增引用块（发送人 + 被引用内容/类型占位）。
- 全局搜索点击无反应：改为页面内搜索框并自动聚焦。
- 会话列表顺序：按最近消息时间倒序，置顶优先。
- 修复 4 处会导致 Xcode 编译失败的问题（`MeEnvelope`、`ScannerRoute`、多余可选链、`post` 缺少 `authenticated`）。
- App 图标去除透明通道，满足 App Store 要求。
- 新增本文件与 `DEVELOPMENT.md`，随工程打包。

### 8.1 第二轮深度审计追加

- 修复 3 个确定性编译阻断：缺少 `Combine`、`WebDestination`/`CallMeeting` 未实现 `Hashable`；清理 18 处非可选数组二次可选链并加入静态检查。
- 修复工作台 Tab 页面重复嵌套导致无法返回、工具箱重复 `NavigationStack`、收藏公告手动寻找导航控制器失效等导航问题。
- 通知与二维码深链覆盖成员、好友申请、会话、视频、审批、公文、公告和会议；目标未同步时等待刷新或按 ID 请求，失败有明确提示。
- 公告自动弹窗同次启动不重复；消息 Tab 与桌面图标同步未读数；DING 使用可出声的音频会话。
- 聊天支持服务端历史搜索、保留已加载历史、翻看旧消息时不被新消息拉回底部；附件下载保留文件名。
- 统一 API/OA/上传/WebSocket/会议 WebView 的服务器地址；鉴权文件 URL 只向同工作空间发送 token。
- 考勤按 `Asia/Shanghai` 计算日期并上报真实定位精度；深色辅助文字、降低透明度和大屏聊天宽度已优化。
- 修复历史审批缺少 `revision` 导致通过/驳回/转交/加签 409（统一发送 `revision ?? 0`）；非创建者日程只读、未参会成员不显示会议邀请、HR 权限正则与服务端对齐；扫码器离开页面时确保排队中的采集启动后仍会停止。
- 最新国际化基线：1825 静态词条 + 185 动态模板，2872 条 `Localizable.strings`；`MISSING_LITERALS=0`，并补齐剩余次数、存储、会议、考勤等变量模板。
- 仍未执行 Xcode 编译、模拟器或真机验收；以上修复需要在下一次 Mac 构建中优先验证 SwiftUI `scrollPosition`、导航深链和会议加入流程。

### 8.2 第三轮深度审计与弱网/状态修复

- 修复附件“打开附件”引用未定义 `message` 的编译阻断，改为显式传入附件文件名。
- 视频推荐/喜欢/收藏快速切换增加请求代次与分类校验，旧响应和旧分页不再覆盖当前分类；点赞、收藏继续防重入。
- 登录短信与换绑手机号发送增加进行中/倒计时禁用；匿名登录或注册的 401 不再误判为现有会话失效。
- 任意已登录业务请求收到 401 后清理会话并回到登录页，不再停留在失效页面；刷新接口同时校验 token 与请求代次，慢网旧响应不能覆盖较新数据。
- 文本发送增加进行中状态、固定 `clientId` 与原文失败重试；只有原文和回复对象未改变才复用幂等键，避免编辑后的新内容被去重响应吞掉。
- 聊天历史采用 `(createdAt,id)` 联合游标；服务端新增 `beforeId`，同毫秒消息可连续翻页。旧服务端仍按时间游标工作。实时刷新保留已加载的更早历史，另一台设备清空历史时通过 `historyClearedAt` 强制重置。
- 处理 `conversation:read` 实时事件；回到前台时当前会话重新上报已读，避免发送方回执和后台期间未读状态停滞。
- 分片上传增加取消代次与任务取消，初始化/分片/完成后均校验；取消后即使最后一个请求晚返回，也不会继续把文件作为消息附件发送。
- 公文“与我相关”纳入待办处理人；已退回/已归档公文不再显示办理操作，服务端同步拒绝继续流转，必须由拟稿人重新提交。
- 考勤按上班/下班状态禁用按钮；服务端重复打卡幂等返回原记录且不覆盖首次时间，兼顾弱网响应丢失重试。
- 审批金额若填写必须是有限非负数，但保持 Web/Android 现有“金额可选”契约；HR 未来生效日期在当前“终审即执行”模式下前后端均拒绝，合同到期日在切换员工或事项时按当前员工重算。
- 服务端 `node --check server/index.js` 通过，`npm test` **81/81** 通过；新增重复打卡、退回公文、非法金额、未来人事日期和 `beforeId` 连续翻页回归。
- 最新国际化：1834 静态 + 185 动态模板，2881 条 `Localizable.strings`，`MISSING_LITERALS=0`。
- 仍未执行 Xcode 编译、iOS 模拟器或真机验收；本轮新增的 Task 取消、`onChange`、联合游标和跨设备清空需在 Mac 上重点验证。

### 8.3 第四轮持续改进

- 隐私设置文案与真实语义对齐：`searchable` 为“允许被搜索”，`momentsScope` 为“新动态默认公开”；保存响应按字段合并并为每个开关维护请求代次，旧响应不会覆盖连续操作。
- 好友申请留言限制 200 字并增加发送中锁；`friend:update` 同时刷新好友与申请，他端接受、删除后无需重进页面。
- 换绑手机号增加合法手机号、6 位验证码和发送中状态；输入当前号码时直接提示，不再引导必然失败的发码。
- HR“近两月入职”改为滚动两个月区间，修复跨年漏报；已过期且天数为负的合同不再计入“即将到期”。
- 已结束会议的通知、深链和本地房间号查询直接进入纪要页，不再调用 `/join`；查询与加入状态拆分，密码弹窗和加入按钮均防重复提交。
- 扫码打开公文、会议时改为传递 ID 给原生详情模块，由模块负责刷新和失败提示，不再因本地 bootstrap 缺少目标而误报“不存在”或只能复制房间号。
- 审计日志搜索校验关键词与任务状态，旧响应不会覆盖新关键词；补齐 `friend:update`、`moment:new`、`meeting:ended` 的前台对账；成员深链在本地缺失时先刷新再打开。
- 最新国际化：1838 静态 + 185 动态模板、2885 条 `Localizable.strings`，`MISSING_LITERALS=0`。静态检查与 131/115 覆盖审计通过；本轮未改服务端，沿用上一轮 81/81 API 回归。
- 仍需 Mac 编译与真机验证：会议密码弹窗的加入状态、扫码导航、设置连续切换和好友实时刷新。

### 8.4 第五轮极致化：生命周期、弱网与状态一致性

- 管理员可撤回超过 3 分钟的他人消息，客户端不再被本人 3 分钟时限误挡；普通成员仍只能在时限内撤回自己的消息。
- 清空聊天、退群、解散的导航回调彻底分流：清空只重置当前历史，退群/解散关闭资料页并返回会话列表；远程会话消失也会自动退出失效聊天页。
- 收藏列表不再因原会话不可见而隐藏整条收藏；新增独立收藏详情，支持文本、发送人、时间和附件查看，能打开会话时才显示“打开会话”。
- 云盘根目录新建文件夹默认私有，子目录按父级可见性继承；兼容历史 `visibility=nil` 按企业可见的服务端语义，避免误收窄共享目录。
- 相册视频保留 MOV/M4V 容器扩展名，聊天按真实扩展名识别视频，不再把 MOV 当图片发送。
- 视频点赞、收藏与评论数改为父级统一状态，使用明确的更新事件逐字段合并；乐观更新、服务端校准和失败回滚不会互相覆盖，滑走或复用后状态保持。
- 完全相同的深链在 1.2 秒内去重，避免 `onOpenURL` 与通知回调重复打开页面；超过窗口后的再次通知仍可正常打开。
- WebSocket 在真实 `didOpenWithProtocol` 后触发首次及重连对账，不再等待首条业务消息；显式刷新用请求集合管理 loading，并发刷新或退出登录不会让登录按钮滞留禁用。
- 登录手机号/验证码即时限制为数字和规定长度。
- 最新国际化：1841 静态 + 185 动态模板、2888 条资源词条，`MISSING_LITERALS=0`；46 个 Swift 文件，静态与 131/115 覆盖审计通过；服务端 81/81 回归通过。
- 独立只读复核未发现本轮剩余可确证的类型/导航/连接阻断；仍需 Mac 上验证 SwiftUI 表单、`onChange`、视频复用、WebSocket 弱网重连和真实导航行为。
