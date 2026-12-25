package org.wepo2021.office.designsystem.i18n

import androidx.compose.runtime.staticCompositionLocalOf

enum class WeLang(val code: String) {
    Zh("zh"),
    En("en");

    companion object {
        fun from(code: String?): WeLang = if (code?.startsWith("en") == true) En else Zh
    }
}

val LocalStrings = staticCompositionLocalOf<WeStrings> { ZhStrings }

/**
 * 全部界面文案的唯一出口。中文与英文一一对应，不堆营销词。
 */
interface WeStrings {
    val appName: String
    val appLatin: String
    val tagline: String

    // 语言
    val languageTitle: String
    val languageSubtitle: String
    val languageZh: String
    val languageEn: String
    val continueText: String

    // 条款
    val termsTitle: String
    val termsSubtitle: String
    val termsUser: String
    val termsPrivacy: String
    val termsChildren: String
    val termsAccept: String
    val termsExampleNotice: String
    val termsMustAccept: String

    // 登录
    val loginTitle: String
    val loginSubtitle: String
    val loginAccount: String
    val loginPassword: String
    val loginButton: String
    val loginToSms: String
    val loginToPassword: String
    val loginPhone: String
    val loginCode: String
    val loginSendCode: String
    val loginResendIn: String
    val loginNeedTerms: String

    // 冻结
    val frozenTitle: String
    val frozenFallbackReason: String
    val frozenDept: String
    val frozenContact: String
    val logout: String

    // 门禁
    val permissionsTitle: String
    val permissionsSubtitle: String
    val permissionNotification: String
    val permissionNotificationWhy: String
    val permissionLocation: String
    val permissionLocationWhy: String
    val permissionCamera: String
    val permissionCameraWhy: String
    val permissionMic: String
    val permissionMicWhy: String
    val permissionStorage: String
    val permissionStorageWhy: String
    val permissionAllow: String
    val permissionSkip: String
    val permissionSkippedHint: String

    // 公告 / 更新
    val announcementBadge: String
    val announcementRead: String
    val gotIt: String
    val updateTitle: String
    val updateNow: String
    val updateLater: String
    val updateForceHint: String
    val updateDownloading: String
    val updatePaused: String
    val updateDownloaded: String
    val updateInstall: String
    val updatePause: String
    val updateResume: String
    val updateResumeHint: String
    val updateKeepHint: String

    // 主导航
    val tabMessages: String
    val tabContacts: String
    val tabWorkbench: String
    val tabMe: String

    // 消息
    val messagesAll: String
    val messagesUnread: String
    val messagesGroup: String
    val messagesSearch: String
    val messagesShortcutApproval: String
    val messagesShortcutDoc: String
    val messagesShortcutTodo: String
    val messagesShortcutAnnouncement: String
    val messagesEmpty: String
    val messagesEmptyHint: String
    val messagesNoUnread: String
    val messagesNoUnreadHint: String

    // 通用状态
    val loading: String
    val retry: String
    val cancel: String
    val confirm: String
    val save: String
    val saving: String
    val done: String
    val refresh: String

    // 错误
    val errNetwork: String
    val errTimeout: String
    val errUnauthorized: String
    val errForbidden: String
    val errNotFound: String
    val errConflict: String
    val errRevisionConflict: String
    val errRateLimited: String
    val errQuota: String
    val errTooLarge: String
    val errValidation: String
    val errServer: String
    val errUnknown: String
    val errUpgrade: String
    val errTerms: String
    val errLoginFailed: String

    fun errorText(kind: String): String
}

object ZhStrings : WeStrings {
    override val appName = "维科办公"
    override val appLatin = "WEPO"
    override val tagline = "弥合发展与保护的鸿沟"

    override val languageTitle = "先选择界面语言"
    override val languageSubtitle = "之后可以在「我的 · 设置」里随时更换。"
    override val languageZh = "简体中文"
    override val languageEn = "English"
    override val continueText = "继续"

    override val termsTitle = "服务条款"
    override val termsSubtitle = "请阅读并同意以下三份文件，才能使用维科办公。"
    override val termsUser = "用户协议"
    override val termsPrivacy = "隐私政策"
    override val termsChildren = "儿童个人信息保护规则"
    override val termsAccept = "同意并继续"
    override val termsExampleNotice = "最近更新：2026 年 8 月 · 维科生态协会 WEPO"
    override val termsMustAccept = "需要同意条款才能继续"

    override val loginTitle = "登录"
    override val loginSubtitle = "用维科账号继续"
    override val loginAccount = "账号 / 姓名 / 手机号"
    override val loginPassword = "密码"
    override val loginButton = "登录"
    override val loginToSms = "用短信验证码登录"
    override val loginToPassword = "用账号密码登录"
    override val loginPhone = "手机号"
    override val loginCode = "6 位验证码"
    override val loginSendCode = "获取验证码"
    override val loginResendIn = "秒后重发"
    override val loginNeedTerms = "请先阅读并同意服务条款"

    override val frozenTitle = "账号已被冻结"
    override val frozenFallbackReason = "如有疑问，请联系处理部门了解原因。"
    override val frozenDept = "处理部门"
    override val frozenContact = "处理完成后重新登录即可恢复使用。"
    override val logout = "退出登录"

    override val permissionsTitle = "开通必要权限"
    override val permissionsSubtitle = "按需申请，跳过也不影响浏览消息与公告。"
    override val permissionNotification = "通知"
    override val permissionNotificationWhy = "新消息、审批与公告提醒"
    override val permissionLocation = "定位"
    override val permissionLocationWhy = "仅考勤打卡时使用，非外勤必须带定位"
    override val permissionCamera = "相机"
    override val permissionCameraWhy = "拍照发图、扫码"
    override val permissionMic = "麦克风"
    override val permissionMicWhy = "语音消息、会议通话"
    override val permissionStorage = "存储"
    override val permissionStorageWhy = "选择图片与文件上传"
    override val permissionAllow = "允许"
    override val permissionSkip = "以后再说"
    override val permissionSkippedHint = "已跳过，用到时再向你申请。"

    override val announcementBadge = "公告"
    override val announcementRead = "标记已读"
    override val gotIt = "知道了"
    override val updateTitle = "有新版本"
    override val updateNow = "立即更新"
    override val updateLater = "稍后"
    override val updateForceHint = "此版本必须更新后才能继续使用，无法跳过。"
    override val updateDownloading = "正在下载安装包…"
    override val updatePaused = "下载已暂停"
    override val updateDownloaded = "安装包已下载完成"
    override val updateInstall = "立即安装"
    override val updatePause = "暂停下载"
    override val updateResume = "继续下载"
    override val updateResumeHint = "支持断点续传，点击继续将从已下载的位置接着下载。"
    override val updateKeepHint = "安装包会保留在本机，下载完成后可直接点击安装。"

    override val tabMessages = "消息"
    override val tabContacts = "通讯录"
    override val tabWorkbench = "工作台"
    override val tabMe = "我的"

    override val messagesAll = "全部"
    override val messagesUnread = "未读"
    override val messagesGroup = "群聊"
    override val messagesSearch = "搜索会话、成员"
    override val messagesShortcutApproval = "审批"
    override val messagesShortcutDoc = "公文"
    override val messagesShortcutTodo = "待办"
    override val messagesShortcutAnnouncement = "公告"
    override val messagesEmpty = "还没有会话"
    override val messagesEmptyHint = "发起一个，或在通讯录里找人。"
    override val messagesNoUnread = "没有未读消息"
    override val messagesNoUnreadHint = "都看过了，可以歇一会儿。"

    override val loading = "加载中"
    override val retry = "重试"
    override val cancel = "取消"
    override val confirm = "确定"
    override val save = "保存"
    override val saving = "保存中"
    override val done = "完成"
    override val refresh = "刷新"

    override val errNetwork = "网络没连上，请检查网络后重试。"
    override val errTimeout = "请求超时了，请再试一次。"
    override val errUnauthorized = "登录已失效，请重新登录。"
    override val errForbidden = "你没有权限做这件事。"
    override val errNotFound = "内容不存在或已被删除。"
    override val errConflict = "状态已变化，请刷新后再试。"
    override val errRevisionConflict = "审批已在其他地方更新，已为你刷新，请确认后重试。"
    override val errRateLimited = "操作太频繁，稍等一下再试。"
    override val errQuota = "云盘空间不够了，清理一些文件再上传。"
    override val errTooLarge = "内容超出大小限制。"
    override val errValidation = "填写的内容不符合要求，请检查后重试。"
    override val errServer = "服务暂时不可用，请稍后重试。"
    override val errUnknown = "出了点问题，请重试。"
    override val errUpgrade = "当前版本过低，需要更新后才能继续。"
    override val errTerms = "需要先同意服务条款。"
    override val errLoginFailed = "账号或密码不正确。"

    override fun errorText(kind: String): String = when (kind) {
        "Network" -> errNetwork
        "Timeout" -> errTimeout
        "Unauthorized" -> errUnauthorized
        "Forbidden" -> errForbidden
        "NotFound" -> errNotFound
        "RevisionConflict" -> errRevisionConflict
        "Conflict" -> errConflict
        "RateLimited" -> errRateLimited
        "QuotaExceeded" -> errQuota
        "TooLarge" -> errTooLarge
        "Validation" -> errValidation
        "Server" -> errServer
        "UpgradeRequired" -> errUpgrade
        "TermsRequired" -> errTerms
        else -> errUnknown
    }
}

object EnStrings : WeStrings {
    override val appName = "WEPO Office"
    override val appLatin = "WEPO"
    override val tagline = "Bridging development and conservation"

    override val languageTitle = "Choose your language"
    override val languageSubtitle = "You can change this later in Me · Settings."
    override val languageZh = "简体中文"
    override val languageEn = "English"
    override val continueText = "Continue"

    override val termsTitle = "Terms"
    override val termsSubtitle = "Please read and accept all three documents to use WEPO Office."
    override val termsUser = "User Agreement"
    override val termsPrivacy = "Privacy Policy"
    override val termsChildren = "Children's Data Rules"
    override val termsAccept = "Accept and continue"
    override val termsExampleNotice = "Last updated: August 2026 · Weco Ecology Protection Organization (WEPO)"
    override val termsMustAccept = "You need to accept the terms to continue"

    override val loginTitle = "Sign in"
    override val loginSubtitle = "Continue with your WEPO account"
    override val loginAccount = "Username, name, or phone"
    override val loginPassword = "Password"
    override val loginButton = "Sign in"
    override val loginToSms = "Use an SMS code"
    override val loginToPassword = "Use password instead"
    override val loginPhone = "Phone number"
    override val loginCode = "6-digit code"
    override val loginSendCode = "Send code"
    override val loginResendIn = "s to resend"
    override val loginNeedTerms = "Please read and accept the terms first"

    override val frozenTitle = "Account frozen"
    override val frozenFallbackReason = "Contact the department below if you need details."
    override val frozenDept = "Handled by"
    override val frozenContact = "Sign in again once it is resolved."
    override val logout = "Sign out"

    override val permissionsTitle = "Allow what you need"
    override val permissionsSubtitle = "Ask only when needed. Skipping still lets you read messages."
    override val permissionNotification = "Notifications"
    override val permissionNotificationWhy = "New messages, approvals, and announcements"
    override val permissionLocation = "Location"
    override val permissionLocationWhy = "Only for clock-in; office check-in requires it"
    override val permissionCamera = "Camera"
    override val permissionCameraWhy = "Send photos, scan codes"
    override val permissionMic = "Microphone"
    override val permissionMicWhy = "Voice messages, meeting calls"
    override val permissionStorage = "Storage"
    override val permissionStorageWhy = "Pick images and files to upload"
    override val permissionAllow = "Allow"
    override val permissionSkip = "Not now"
    override val permissionSkippedHint = "Skipped. We'll ask again when it's needed."

    override val announcementBadge = "Notice"
    override val announcementRead = "Mark as read"
    override val gotIt = "Got it"
    override val updateTitle = "Update available"
    override val updateNow = "Update now"
    override val updateLater = "Later"
    override val updateForceHint = "This update is required to keep using the app and cannot be skipped."
    override val updateDownloading = "Downloading update…"
    override val updatePaused = "Download paused"
    override val updateDownloaded = "Installer ready"
    override val updateInstall = "Install now"
    override val updatePause = "Pause"
    override val updateResume = "Resume"
    override val updateResumeHint = "Resume is supported — continue from where the download stopped."
    override val updateKeepHint = "The installer is kept on this device and can be installed once downloaded."

    override val tabMessages = "Messages"
    override val tabContacts = "Contacts"
    override val tabWorkbench = "Workbench"
    override val tabMe = "Me"

    override val messagesAll = "All"
    override val messagesUnread = "Unread"
    override val messagesGroup = "Groups"
    override val messagesSearch = "Search chats and people"
    override val messagesShortcutApproval = "Approvals"
    override val messagesShortcutDoc = "Documents"
    override val messagesShortcutTodo = "To-dos"
    override val messagesShortcutAnnouncement = "Notices"
    override val messagesEmpty = "No chats yet"
    override val messagesEmptyHint = "Start one, or find someone in Contacts."
    override val messagesNoUnread = "Nothing unread"
    override val messagesNoUnreadHint = "You're all caught up."

    override val loading = "Loading"
    override val retry = "Retry"
    override val cancel = "Cancel"
    override val confirm = "OK"
    override val save = "Save"
    override val saving = "Saving"
    override val done = "Done"
    override val refresh = "Refresh"

    override val errNetwork = "No network. Check your connection and try again."
    override val errTimeout = "The request timed out. Try again."
    override val errUnauthorized = "Your session expired. Please sign in again."
    override val errForbidden = "You don't have permission to do that."
    override val errNotFound = "It doesn't exist or was removed."
    override val errConflict = "Something changed. Refresh and try again."
    override val errRevisionConflict = "This approval changed elsewhere. We refreshed it — please confirm and retry."
    override val errRateLimited = "Too many requests. Wait a moment and try again."
    override val errQuota = "Not enough drive space. Free up some files first."
    override val errTooLarge = "That's larger than the limit."
    override val errValidation = "Some fields are invalid. Please check and retry."
    override val errServer = "The service is unavailable. Try again later."
    override val errUnknown = "Something went wrong. Try again."
    override val errUpgrade = "This version is too old. Update to continue."
    override val errTerms = "Please accept the terms first."
    override val errLoginFailed = "Incorrect account or password."

    override fun errorText(kind: String): String = when (kind) {
        "Network" -> errNetwork
        "Timeout" -> errTimeout
        "Unauthorized" -> errUnauthorized
        "Forbidden" -> errForbidden
        "NotFound" -> errNotFound
        "RevisionConflict" -> errRevisionConflict
        "Conflict" -> errConflict
        "RateLimited" -> errRateLimited
        "QuotaExceeded" -> errQuota
        "TooLarge" -> errTooLarge
        "Validation" -> errValidation
        "Server" -> errServer
        "UpgradeRequired" -> errUpgrade
        "TermsRequired" -> errTerms
        else -> errUnknown
    }
}
