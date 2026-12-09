import SwiftUI
import Combine
import UIKit

@MainActor
final class AppState: ObservableObject {
    @Published var language: LanguageCode {
        didSet {
            preferences.language = language
            I18n.shared.language = language
        }
    }
    @Published var languageSelected: Bool
    @Published var legalConsented: Bool
    @Published var bootstrap: Bootstrap?
    @Published var isLoading = false
    @Published var errorMessage: String?
    @Published var toast: ToastMessage?
    @Published var selectedTab: AppTab = .messages
    @Published var path = NavigationPath()
    @Published var translating: Set<String> = []
    @Published var translations: [String: String] = [:]
    @Published var decryptedMessages: [String: String] = [:]
    @Published var frozenUser: User?
    @Published var pendingConversationId: String?
    @Published var registerToken: String?
    @Published var pendingWebDestination: WebDestination?
    @Published var pendingVideoId: String?
    @Published var pendingFriendRequest: Bool?
    @Published var pendingProfileUserId: String?
    @Published var historyClearedAt: [String: String] = [:]
    @Published var liveTick = 0
    @Published var e2eEnabled: Bool {
        didSet { preferences.e2eEnabled = e2eEnabled; if e2eEnabled { registerE2EIdentity() } }
    }

    let preferences: AppPreferences
    private var socket: WebSocketClient?
    private var refreshTask: Task<Void, Never>?
    private var refreshGeneration = 0
    private var activeRefreshGenerations: Set<Int> = []
    private var lastLinkActions: [String: Date] = [:]
    private var e2eRegisteredFor: String?

    init(preferences: AppPreferences = AppPreferences()) {
        self.preferences = preferences
        self.language = preferences.language
        self.languageSelected = preferences.languageSelected
        self.legalConsented = preferences.legalConsentVersion >= LegalDocs.version
        self.e2eEnabled = preferences.e2eEnabled
        I18n.shared.language = language
        if KeychainStore.shared.token != nil {
            Task {
                await refresh()
                if bootstrap != nil { connectSocket() }
            }
        }
    }

    var me: User? { bootstrap?.me }
    var isLoggedIn: Bool { KeychainStore.shared.token != nil }

    func chooseLanguage(_ code: LanguageCode) {
        language = code
        languageSelected = true
        translations.removeAll()
    }

    func acceptLegal() {
        preferences.legalConsentVersion = LegalDocs.version
        legalConsented = true
    }

    func login(username: String, password: String) async {
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }
        do {
            let result: LoginResponse = try await APIClient.shared.post("/api/login", body: LoginRequest(username: username, password: password), authenticated: false)
            KeychainStore.shared.token = result.token
            frozenUser = result.user.status == "frozen" ? result.user : nil
            await refresh()
            if bootstrap != nil { connectSocket() }
        } catch {
            report(error)
        }
    }

    func loginSms(phone: String, code: String) async {
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }
        do {
            let result: LoginResponse = try await APIClient.shared.post("/api/login/sms", body: SmsLoginRequest(phone: phone, code: code), authenticated: false)
            KeychainStore.shared.token = result.token
            await refresh()
            if bootstrap != nil { connectSocket() }
        } catch { report(error) }
    }

    func sendLoginSms(phone: String) async -> Bool {
        do {
            let _: SimpleResult = try await APIClient.shared.post("/api/login/sms/send", body: PhoneRequest(phone: phone), authenticated: false)
            toast = ToastMessage(text: "验证码已发送，请留意短信", kind: .success)
            return true
        } catch { report(error); return false }
    }

    func logout() {
        let token = KeychainStore.shared.token
        socket?.disconnect()
        socket = nil
        KeychainStore.shared.token = nil
        NotificationManager.shared.syncBadge(0)
        bootstrap = nil
        frozenUser = nil
        activeRefreshGenerations.removeAll()
        isLoading = false
        decryptedMessages.removeAll()
        translations.removeAll()
        historyClearedAt.removeAll()
        pendingConversationId = nil
        pendingVideoId = nil
        pendingWebDestination = nil
        pendingFriendRequest = nil
        pendingProfileUserId = nil
        e2eRegisteredFor = nil
        path = NavigationPath()
        selectedTab = .messages
        // 服务端会话注销失败不阻塞本地退出；令牌已从 Keychain 删除，重试也不能再使用它。
        if let token, !token.isEmpty, let url = URL(string: "/api/logout", relativeTo: APIClient.shared.baseURL) {
            Task.detached {
                var request = URLRequest(url: url)
                request.httpMethod = "POST"
                request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
                request.timeoutInterval = 12
                _ = try? await URLSession.shared.data(for: request)
            }
        }
    }

    func refresh(silent: Bool = false) async {
        refreshGeneration &+= 1
        let generation = refreshGeneration
        let requestToken = KeychainStore.shared.token
        if !silent {
            activeRefreshGenerations.insert(generation)
            isLoading = true
        }
        defer {
            if !silent {
                activeRefreshGenerations.remove(generation)
                isLoading = !activeRefreshGenerations.isEmpty
            }
        }
        do {
            let next: Bootstrap = try await APIClient.shared.get("/api/bootstrap")
            // 慢网期间可能已退出、切换账号或发起更新的刷新；旧响应不能覆盖新状态。
            guard KeychainStore.shared.token == requestToken, generation == refreshGeneration else { return }
            bootstrap = next
            if let cleared = next.historyClearedAt { historyClearedAt = cleared }
            let unreadMessages = (next.unreadCounts ?? [:]).values.reduce(0, +)
            let unreadNotices = next.notifications?.filter { !($0.read ?? false) }.count ?? 0
            NotificationManager.shared.syncBadge(unreadMessages + unreadNotices)
            AppearanceManager.shared.syncAccountPreferences(next.me.settings)
            if next.me.status == "frozen" { frozenUser = next.me }
            registerE2EIdentity()
        } catch APIError.unauthorized {
            if KeychainStore.shared.token == requestToken, generation == refreshGeneration { logout() }
        } catch {
            if KeychainStore.shared.token == requestToken, generation == refreshGeneration, !silent { report(error) }
        }
    }

    func connectSocket() {
        guard socket == nil else { return }
        socket = WebSocketClient(tokenProvider: { KeychainStore.shared.token }) { [weak self] event in
            Task { @MainActor in self?.handle(event) }
        }
        socket?.onConnected = { [weak self] in
            Task { @MainActor in self?.reconcileAfterReconnect() }
        }
        socket?.connect()
    }

    private func handle(_ event: [String: Any]) {
        guard let type = event["type"] as? String else { return }
        switch type {
        case "message:new":
            notifyMessage(event)
            liveTick += 1
            Task { await self.refresh(silent: true) }
        case "account:status":
            if let status = event["status"] as? String, status == "frozen" {
                frozenUser = me
            } else { frozenUser = nil }
            Task { await refresh(silent: true) }
        case "message:recall", "message:favorite":
            liveTick += 1
            scheduleRefresh()
        case "conversation:read":
            // 对方读到消息后，服务端只推送 messageIds；触发当前聊天页重新拉取回执。
            liveTick += 1
        case "conversation:history-cleared":
            // 同一账号的另一台设备清空历史后，当前页也要移除旧消息。
            if let conversationId = event["conversationId"] as? String,
               let clearedAt = event["clearedAt"] as? String {
                historyClearedAt[conversationId] = clearedAt
            }
            liveTick += 1
            scheduleRefresh()
        case "friend:update":
            liveTick += 1
            scheduleRefresh()
        case "conversation:removed", "conversation:new", "conversation:update", "approval:update",
             "announcement:new", "moment:new", "meeting:ended":
            scheduleRefresh()
        case "notification:new":
            notifyPayload(event["notification"] as? [String: Any])
            scheduleRefresh()
        default:
            break
        }
    }

    private func notifyMessage(_ event: [String: Any]) {
        guard let message = event["message"] as? [String: Any],
              let senderId = message["senderId"] as? String, senderId != me?.id else { return }
        let conversationId = message["conversationId"] as? String ?? ""
        if let conv = bootstrap?.conversations.first(where: { $0.id == conversationId }),
           conv.muted?.contains(me?.id ?? "") == true { return }
        if UIApplication.shared.applicationState == .active { return }
        let sender = bootstrap?.users.first(where: { $0.id == senderId })?.name ?? "WEPO"
        var body = message["content"] as? String ?? "你收到一条新消息"
        if message["encrypted"] as? Bool == true {
            body = "你收到一条端到端加密消息"
        } else if let type = message["type"] as? String, type != "text" {
            switch type {
            case "image": body = "[图片]"
            case "video": body = "[视频]"
            case "voice": body = "[语音]"
            case "file": body = "[文件]"
            default: break
            }
        }
        NotificationManager.shared.post(
            title: sender,
            body: String(body.prefix(80)),
            userInfo: ["link": "/chat/\(conversationId)"]
        )
    }

    private func notifyPayload(_ item: [String: Any]?) {
        guard let item else { return }
        let type = item["type"] as? String ?? ""
        let title = item["title"] as? String ?? "WEPO"
        let body = item["body"] as? String ?? ""
        let link = item["link"] as? String ?? ""
        if UIApplication.shared.applicationState == .active && !["ding", "call", "meeting"].contains(type) { return }
        NotificationManager.shared.post(title: title, body: body, userInfo: ["link": link])
    }

    func handleLink(_ raw: String) {
        // 同一系统 URL 可能同时触发 onOpenURL 与通知回调；仅合并 1.2 秒内的完全重复投递。
        let linkKey = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        let now = Date()
        if let last = lastLinkActions[linkKey], now.timeIntervalSince(last) < 1.2 { return }
        lastLinkActions[linkKey] = now
        lastLinkActions = lastLinkActions.filter { now.timeIntervalSince($0.value) < 30 }
        var path = raw
        if let url = URL(string: raw), let scheme = url.scheme?.lowercased(), !scheme.isEmpty {
            let internalSchemes: Set<String> = [
                "wepo", "chat", "profile", "user", "contact", "meeting", "call", "rtc",
                "approvals", "approval", "documents", "document", "announcements", "announcement",
                "notifications", "notification", "contacts", "friends", "friend-request", "videos", "video"
            ]
            if scheme == "wepo" {
                path = "/" + (url.host ?? "") + url.path
            } else if internalSchemes.contains(scheme) {
                let identifier = url.host?.isEmpty == false ? url.host : url.path
                let cleanId = identifier?.trimmingCharacters(in: CharacterSet(charactersIn: "/")) ?? ""
                path = "/" + scheme + (cleanId.isEmpty ? "" : "/" + cleanId)
            } else {
                path = url.path
            }
        }
        if let url = URL(string: raw), url.scheme?.lowercased() == "wepo",
           let host = url.host?.lowercased(), ["contact", "user", "profile"].contains(host) {
            selectedTab = .contacts
            let id = url.pathComponents.filter { $0 != "/" }.first
                ?? URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first(where: { $0.name == "id" || $0.name == "user" })?.value
            if let id, !id.isEmpty { pendingProfileUserId = id }
            return
        }
        let queryItems = URLComponents(string: raw)?.queryItems
        let components = path.split(separator: "/").map(String.init)
        guard let requestedFirst = components.first else { return }
        let aliases: [String: String] = [
            "approval": "approvals", "document": "documents", "announcement": "announcements",
            "meeting": "meetings", "call": "meetings", "rtc": "meetings",
            "video": "videos", "notification": "notifications",
            "friends": "contacts", "friend-request": "contacts"
        ]
        let first = aliases[requestedFirst] ?? requestedFirst
        switch first {
        case "register":
            if components.count > 1, !isLoggedIn { registerToken = components[1] }
        case "chat":
            selectedTab = .messages
            if components.count > 1 { pendingConversationId = components[1] }
        case "contacts", "contact", "user", "profile":
            selectedTab = .contacts
            let query = queryItems ?? []
            let mode = query.first(where: { $0.name == "friends" })?.value
            if mode == "requests" || components.contains("requests") || requestedFirst == "friend-request" {
                pendingFriendRequest = true
            }
            let queryUserId = query.first(where: { ["friend", "other", "userId", "id"].contains($0.name) })?.value
            if let queryUserId, !queryUserId.isEmpty {
                pendingProfileUserId = queryUserId
            } else if let friendIndex = components.firstIndex(of: "friend"), friendIndex + 1 < components.count {
                pendingProfileUserId = components[friendIndex + 1]
            } else if let otherIndex = components.firstIndex(of: "other"), otherIndex + 1 < components.count {
                pendingProfileUserId = components[otherIndex + 1]
            } else if ["contact", "user", "profile"].contains(first), components.count > 1 {
                pendingProfileUserId = components[1]
            }
        case "drive": selectedTab = .drive
        case "notifications":
            selectedTab = .workbench
            pendingWebDestination = WebDestination(module: .notifications)
        case "videos":
            selectedTab = .videos
            if components.count > 1 { pendingVideoId = components[1] }
        case "settings", "me": selectedTab = .me
        case "moments":
            selectedTab = .workbench
            pendingWebDestination = WebDestination(module: .moments)
        case "meetings":
            selectedTab = .workbench
            if components.count > 1 {
                pendingWebDestination = WebDestination(module: .meetings, path: components[1])
            } else {
                pendingWebDestination = WebDestination(module: .meetings)
            }
        case "attendance", "approvals", "documents", "announcements", "calendar", "hr", "tools", "admin":
            selectedTab = .workbench
            let module = ModuleCatalog(rawValue: first) ?? .announcements
            pendingWebDestination = WebDestination(
                module: module,
                path: components.count > 1 ? components[1] : nil
            )
        case "workbench":
            selectedTab = .workbench
        default:
            selectedTab = .messages
            if components.count > 1 { pendingConversationId = components[1] }
        }
    }

    private func reconcileAfterReconnect() {
        // 首次连接与每次重连都做一次轻量对账，弥补断线期间遗漏的消息、审批和好友事件。
        Task { await refresh(silent: true) }
    }

    private func scheduleRefresh() {
        refreshTask?.cancel()
        refreshTask = Task {
            try? await Task.sleep(nanoseconds: 350_000_000)
            guard !Task.isCancelled else { return }
            await refresh(silent: true)
        }
    }

    func sendText(_ text: String, conversationId: String, replyTo: String? = nil, mentions: [String] = [], clientId: String? = nil) async -> Bool {
        guard !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return false }
        let operationId = clientId ?? UUID().uuidString
        let payload = await encryptText(text, conversationId: conversationId)
        do {
            let request = SendMessageRequest(
                type: "text",
                content: payload?.content ?? text,
                clientId: operationId,
                replyTo: replyTo,
                mentions: mentions,
                encrypted: payload != nil,
                iv: payload?.iv,
                e2e: payload?.type
            )
            let review: MessageResponse = try await APIClient.shared.post("/api/conversations/\(conversationId)/messages", body: request)
            if payload != nil { decryptedMessages[review.message.id] = text }
            await refresh(silent: true)
            return true
        } catch {
            // 超时也可能已经落库；保留同一 clientId，重试时由服务端幂等去重。
            report(error)
            return false
        }
    }

    /// 按 Android/Web 协议加密文本；未开启或条件不满足时返回 nil，回退为明文。
    private func encryptText(_ text: String, conversationId: String) async -> (content: String, iv: String, type: String)? {
        guard e2eEnabled, let data = bootstrap, let meId = me?.id,
              let conv = data.conversations.first(where: { $0.id == conversationId }) else { return nil }
        if conv.type == "direct" {
            guard let peerId = conv.memberIds.first(where: { $0 != meId }),
                  let peerKey = data.publicKeys?[peerId],
                  let encrypted = E2ECrypto.encryptDirect(userId: meId, conversationId: conv.id, peer: peerKey, text: text) else { return nil }
            return (encrypted.content, encrypted.iv, "direct")
        }
        guard conv.type == "group", conv.allHands != true, conv.departmentId == nil else { return nil }
        var state = conv.e2e
        if state == nil {
            guard let keys = data.publicKeys,
                  let created = E2ECrypto.createGroupKey(userId: meId, conversationId: conv.id, publicKeys: keys, memberIds: conv.memberIds) else { return nil }
            var envelopes: [String: Any] = [:]
            for (memberId, envelope) in created.1 {
                envelopes[memberId] = ["iv": envelope.iv, "data": envelope.data]
            }
            guard let response = try? await OAService.json("POST", "/api/conversations/\(conv.id)/e2e", body: ["envelopes": envelopes, "createdBy": meId]),
                  let stored = response["e2e"],
                  JSONSerialization.isValidJSONObject(stored),
                  let storedData = try? JSONSerialization.data(withJSONObject: stored),
                  let parsed = try? JSONDecoder().decode(E2EState.self, from: storedData) else { return nil }
            state = parsed
            if var current = bootstrap {
                for index in current.conversations.indices where current.conversations[index].id == conv.id {
                    current.conversations[index].e2e = parsed
                }
                bootstrap = current
            }
        }
        guard let groupState = state,
              let creatorId = groupState.createdBy,
              let creatorKey = data.publicKeys?[creatorId] ?? data.publicKeys?[meId],
              let encrypted = E2ECrypto.encryptGroup(userId: meId, conversationId: conv.id, e2e: groupState, creator: creatorKey, text: text) else { return nil }
        return (encrypted.content, encrypted.iv, "group")
    }

    func decryptMessages(_ list: [Message]) {
        guard let meId = me?.id, let data = bootstrap else { return }
        for message in list where message.encrypted == true && decryptedMessages[message.id] == nil {
            guard let iv = message.iv,
                  let conv = data.conversations.first(where: { $0.id == message.conversationId }) else { continue }
            var plain: String?
            if message.e2e == "direct" {
                let peerId = conv.memberIds.first(where: { $0 != meId })
                plain = E2ECrypto.decryptDirect(
                    userId: meId,
                    conversationId: conv.id,
                    peer: peerId.flatMap { data.publicKeys?[$0] },
                    content: message.content,
                    iv: iv
                )
            } else if message.e2e == "group" {
                let creatorId = conv.e2e?.createdBy
                let creator = creatorId.flatMap { data.publicKeys?[$0] } ?? data.publicKeys?[meId]
                plain = E2ECrypto.decryptGroup(
                    userId: meId,
                    conversationId: conv.id,
                    e2e: conv.e2e,
                    creator: creator,
                    content: message.content,
                    iv: iv
                )
            }
            if let plain { decryptedMessages[message.id] = plain }
        }
    }

    private func registerE2EIdentity() {
        guard let meId = me?.id, let jwk = E2ECrypto.ensureIdentity(userId: meId) else { return }
        let remote = bootstrap?.publicKeys?[meId]
        let matches = remote?.x == jwk.x && remote?.y == jwk.y && remote?.crv == jwk.crv
        if matches {
            e2eRegisteredFor = meId
            return
        }
        guard e2eRegisteredFor != meId else { return }
        if var current = bootstrap {
            var keys = current.publicKeys ?? [:]
            keys[meId] = jwk
            current.publicKeys = keys
            bootstrap = current
        }
        Task { [weak self] in
            do {
                _ = try await OAService.json("POST", "/api/keys", body: ["publicKey": jwk.dictionary])
                await MainActor.run { self?.e2eRegisteredFor = meId }
            } catch {}
        }
    }

    func markRead(_ conversationId: String) async {
        let _: SimpleResult? = try? await APIClient.shared.post("/api/conversations/\(conversationId)/read")
    }

    func sendAttachment(type: String, content: String, meta: [String: Any], conversationId: String) async -> Bool {
        do {
            _ = try await OAService.json("POST", "/api/conversations/\(conversationId)/messages", body: [
                "type": type, "content": content, "meta": meta, "clientId": UUID().uuidString
            ])
            await refresh(silent: true)
            return true
        } catch {
            report(error)
            return false
        }
    }

    func forward(_ message: Message, to conversationId: String) async -> Bool {
        var type = message.type
        var content = message.content
        if message.encrypted == true {
            guard let plain = decryptedMessages[message.id] else {
                toast = ToastMessage(text: "加密消息尚未解密，无法转发", kind: .error)
                return false
            }
            type = "text"
            content = plain
        }
        var body: [String: Any] = [
            "type": type,
            "content": content,
            "clientId": UUID().uuidString
        ]
        if message.encrypted != true, let meta = message.meta,
           let encoded = try? JSONEncoder().encode(meta),
           let dictionary = try? JSONSerialization.jsonObject(with: encoded) as? [String: Any] {
            body["meta"] = dictionary
        }
        do {
            _ = try await OAService.json("POST", "/api/conversations/\(conversationId)/messages", body: body)
            await refresh(silent: true)
            return true
        } catch {
            report(error)
            return false
        }
    }

    func translate(_ message: Message, target: LanguageCode) async {
        guard !translating.contains(message.id), translations[message.id] == nil else { return }
        translating.insert(message.id)
        defer { translating.remove(message.id) }
        do {
            let source = decryptedMessages[message.id] ?? message.content
            let result = try await APIClient.shared.translate(messageId: message.id, text: source, target: target)
            if !result.translatedText.isEmpty { translations[message.id] = result.translatedText }
        } catch { report(error) }
    }

    func startTranslation(_ message: Message) {
        guard !translating.contains(message.id) else { return }
        Task { await translate(message, target: language == .english ? .english : .chinese) }
    }

    func report(_ error: Error) {
        if let apiError = error as? APIError, apiError == .unauthorized {
            // 任意业务请求发现会话失效都要回到登录页，不能只弹提示让用户停留在死页面。
            // 延迟到下一轮主线程，避免在 View 更新过程中同步改写根路由状态。
            if bootstrap != nil || frozenUser != nil {
                DispatchQueue.main.async { [weak self] in
                    guard let self, KeychainStore.shared.token != nil else { return }
                    self.logout()
                    let text = I18n.shared.tr(APIError.unauthorized.errorDescription ?? "登录已失效，请重新登录")
                    self.errorMessage = text
                    self.toast = ToastMessage(text: text, kind: .error)
                }
                return
            }
        }
        let text = I18n.shared.tr((error as? LocalizedError)?.errorDescription ?? error.localizedDescription)
        errorMessage = text
        toast = ToastMessage(text: text, kind: .error)
    }

    func tr(_ source: String) -> String { I18n.shared.tr(source) }
}

struct LoginRequest: Encodable { let username: String; let password: String }
struct SmsLoginRequest: Encodable { let phone: String; let code: String }
struct PhoneRequest: Encodable { let phone: String }
struct SendMessageRequest: Encodable {
    let type: String
    let content: String
    var clientId: String?
    var replyTo: String?
    var mentions: [String]?
    var encrypted: Bool?
    var iv: String?
    var e2e: String?
}

enum AppTab: String, CaseIterable, Identifiable {
    case messages, contacts, workbench, videos, drive, me
    var id: String { rawValue }
    var title: String {
        switch self {
        case .messages: return "消息"
        case .contacts: return "通讯录"
        case .workbench: return "工作台"
        case .videos: return "视频"
        case .drive: return "云盘"
        case .me: return "我的"
        }
    }
    var systemImage: String {
        switch self {
        case .messages: return "message"
        case .contacts: return "person.2"
        case .workbench: return "square.grid.2x2"
        case .videos: return "play.rectangle"
        case .drive: return "externaldrive"
        case .me: return "person.crop.circle"
        }
    }
}

struct WebDestination: Identifiable, Hashable {
    let id = UUID()
    let module: ModuleCatalog
    var path: String?
}

struct ToastMessage: Identifiable, Equatable {
    let id = UUID()
    let text: String
    var kind: ToastKind = .info
}
enum ToastKind { case info, success, error }

enum LegalDocs { static let version = 1 }
