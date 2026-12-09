import SwiftUI

struct ChatView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var scenePhase
    let conversation: Conversation
    @State private var messages: [Message] = []
    @State private var draft = ""
    @State private var sendingText = false
    @State private var sendClientId: String?
    @State private var didLeaveConversation = false
    @State private var failedSendText: String?
    @State private var failedReplyId: String?
    @State private var loading = true
    @State private var loadingMore = false
    @State private var hasMore = false
    @State private var historyCursor: Message?
    @State private var historyBefore: String?
    @State private var historyBeforeId: String?
    @State private var lastHistoryClear: String?
    @State private var scrollPosition: String?
    @State private var stickToBottom = true
    @State private var replyTo: Message?
    @State private var showDetails = false
    @State private var popAfterDetails = false
    @State private var showPhotoPicker = false
    @State private var showDocumentPicker = false
    @State private var previewItem: PreviewItem?
    @State private var forwardMessage: Message?
    @State private var showForward = false
    @State private var showMentions = false
    @State private var showEmoji = false
    @StateObject private var transfer = FileTransferManager()
    @StateObject private var voice = VoiceRecorder()

    private static let quickEmojis = ["👍", "👏", "🎉", "❤️", "😂", "😄", "🙏", "💪", "🔥", "✅", "👌", "😊", "🤝", "🚀", "📌", "⏰"]

    private var conversationSignature: String {
        (state.bootstrap?.conversations ?? []).map(\.id).joined(separator: ",")
    }

    private var canSendText: Bool {
        !sendingText && !draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    private func handleConversationAvailability() {
        guard !didLeaveConversation, state.bootstrap != nil else { return }
        let visible = state.bootstrap?.conversations.contains { $0.id == conversation.id } ?? false
        guard !visible else { return }
        didLeaveConversation = true
        state.toast = ToastMessage(text: "你已退出或该会话已解散", kind: .error)
        dismiss()
    }

    private var e2eStatus: String? {
        guard state.e2eEnabled else { return nil }
        if conversation.type == "direct" {
            let peer = conversation.memberIds.first(where: { $0 != state.me?.id })
            let ready = peer.flatMap { state.bootstrap?.publicKeys?[$0] } != nil
            return (ready ? "端到端加密 · 仅收发双方可读" : "端到端加密未就绪").localized
        }
        if conversation.type == "group", !conversation.organizationGroup {
            return (conversation.e2e != nil ? "群密钥端到端加密" : "首条消息将创建群密钥").localized
        }
        return nil
    }

    var body: some View {
        VStack(spacing: 0) {
            if let e2eStatus {
                HStack(spacing: 5) {
                    Image(systemName: "lock.fill").font(.system(size: 8))
                    Text(e2eStatus).font(.system(size: 10))
                }
                .foregroundStyle(WTheme.muted)
                .frame(maxWidth: .infinity).padding(.vertical, 4)
                .background(WTheme.panel.opacity(0.7))
            }
            ScrollViewReader { proxy in
                ScrollView {
                    LazyVStack(spacing: 10) {
                        if hasMore {
                            Button {
                                Task {
                                    let anchor = messages.first?.id
                                    await loadOlder()
                                    if let anchor { withAnimation { proxy.scrollTo(anchor, anchor: .top) } }
                                }
                            } label: {
                                HStack(spacing: 6) {
                                    if loadingMore { ProgressView().controlSize(.small) }
                                    Text(loadingMore ? "加载中…" : "加载更早消息").font(.caption)
                                }
                                .padding(.vertical, 8)
                            }
                            .disabled(loadingMore)
                        }
                        if loading && messages.isEmpty { ProgressView().padding(.top, 30) }
                        ForEach(messages) { message in
                            MessageBubble(
                                message: message,
                                isMine: message.senderId == state.me?.id,
                                readState: readState(for: message),
                                quoted: quotePreview(for: message)
                            )
                            .id(message.id)
                            .contextMenu { contextMenu(for: message) }
                        }
                    }
                    .padding(.horizontal, 12).padding(.vertical, 12)
                    .scrollTargetLayout()
                }
                .scrollPosition(id: $scrollPosition)
                .scrollDismissesKeyboard(.interactively)
                .onChange(of: messages.last?.id) { _, _ in
                    guard stickToBottom, let last = messages.last else { return }
                    withAnimation { proxy.scrollTo(last.id, anchor: .bottom) }
                }
                .onChange(of: scrollPosition) { _, position in
                    guard let position, let index = messages.firstIndex(where: { $0.id == position }) else { return }
                    stickToBottom = index >= max(0, messages.count - 2)
                }
            }

            if let replyTo {
                HStack {
                    Text("回复 \(senderName(replyTo.senderId))：\(replyPreviewText(replyTo))").font(.caption).lineLimit(1)
                    Spacer()
                    Button { self.replyTo = nil } label: { Image(systemName: "xmark") }
                }
                .padding(10).background(WTheme.panel)
            }

            if showEmoji {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 14) {
                        ForEach(Self.quickEmojis, id: \.self) { emoji in
                            Button(emoji) { draft += emoji }
                                .font(.system(size: 24))
                        }
                    }
                    .padding(.horizontal, 14).padding(.vertical, 6)
                }
                .background(WTheme.panel)
            }

            HStack(alignment: .bottom, spacing: 10) {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 13) {
                        Button { showPhotoPicker = true } label: { Image(systemName: "photo.on.rectangle") }
                        Button { showDocumentPicker = true } label: { Image(systemName: "paperclip") }
                        Button { toggleVoice() } label: {
                            Image(systemName: voice.recording ? "stop.circle.fill" : "mic")
                                .foregroundStyle(voice.recording ? WTheme.danger : WTheme.muted)
                        }
                        if conversation.type == "group" {
                            Button { showMentions = true } label: { Image(systemName: "at") }
                        }
                        Button { withAnimation(.easeInOut(duration: 0.18)) { showEmoji.toggle() } } label: {
                            Image(systemName: showEmoji ? "keyboard" : "face.smiling")
                        }
                    }
                    .font(.system(size: 18))
                    .foregroundStyle(WTheme.muted)
                    .padding(.vertical, 4)
                }
                .frame(width: voice.recording ? 88 : 132)
                if voice.recording {
                    Text("\(voice.seconds)s")
                        .font(.caption).foregroundStyle(WTheme.danger)
                        .fixedSize()
                }
                TextField("输入消息", text: $draft, axis: .vertical)
                    .lineLimit(1...5)
                    .submitLabel(.send)
                    .disabled(sendingText)
                    .onSubmit {
                        guard !draft.trimmingCharacters(in: .whitespaces).isEmpty else { return }
                        sendDraft()
                    }
                    .padding(.horizontal, 13).padding(.vertical, 9)
                    .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 18))
                    .overlay(RoundedRectangle(cornerRadius: 18).stroke(WTheme.line))
                Button {
                    sendDraft()
                } label: {
                    if sendingText {
                        ProgressView().frame(width: 32, height: 32)
                    } else {
                        Image(systemName: "arrow.up.circle.fill").font(.system(size: 32))
                            .foregroundStyle(canSendText ? WTheme.ink : WTheme.faint)
                    }
                }
                .disabled(!canSendText)
            }
            .padding(.horizontal, 12).padding(.vertical, 8)
            .background(.ultraThinMaterial)
        }
        .background(WTheme.paper)
        .navigationTitle(conversation.name)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button { showDetails = true } label: { Image(systemName: "ellipsis.circle") }
            }
        }
        .onDisappear { VoicePlaybackController.shared.stop() }
        .sheet(isPresented: $showDetails) {
            ConversationDetailsView(
                conversation: conversation,
                onHistoryCleared: {
                    showDetails = false
                    Task { await load(silent: true, resetHistory: true) }
                },
                onConversationRemoved: {
                    didLeaveConversation = true
                    popAfterDetails = true
                    showDetails = false
                }
            )
        }
        .onChange(of: showDetails) { _, isPresented in
            if !isPresented && popAfterDetails {
                popAfterDetails = false
                dismiss()
            }
        }
        .sheet(isPresented: $showForward) {
            if let forwardMessage { ForwardSheet(message: forwardMessage) }
        }
        .sheet(isPresented: $showMentions) {
            MentionPickerView(conversation: conversation) { name in
                let prefix = draft.isEmpty || draft.hasSuffix(" ") ? "" : " "
                draft += prefix + "@" + name + " "
                showMentions = false
            }
        }
        .task {
            await load()
            await markConversationRead()
        }
        .onAppear { Task { await markConversationRead() } }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { Task { await markConversationRead() } }
        }
        .onChange(of: state.bootstrap?.messages.count) { _, _ in
            Task { await load(silent: true) }
        }
        .onChange(of: state.liveTick) { _, _ in
            Task {
                let clearedAt = state.historyClearedAt[conversation.id]
                let forceReload = clearedAt != nil && clearedAt != lastHistoryClear
                await load(silent: !forceReload, resetHistory: forceReload)
                await markConversationRead()
            }
        }
        .onChange(of: state.historyClearedAt[conversation.id]) { _, clearedAt in
            // bootstrap 回前台同步也可能带来另一台设备的清空水位。
            guard let clearedAt, clearedAt != lastHistoryClear else { return }
            Task { await load(silent: false, resetHistory: true) }
        }
        .onChange(of: conversationSignature) { _, _ in
            handleConversationAvailability()
        }
        .onAppear { handleConversationAvailability() }
        .sheet(isPresented: $showPhotoPicker) {
            PhotoPicker { datas, names in
                Task { await sendPhotos(datas, names: names) }
            }
        }
        .sheet(isPresented: $showDocumentPicker) {
            DocumentPicker { url in
                Task { await sendFile(url) }
            }
        }
        .sheet(item: $previewItem) { item in
            QuickLookView(url: item.url).ignoresSafeArea()
        }
        .overlay(alignment: .top) {
            if transfer.uploading {
                HStack(spacing: 10) {
                    VStack(spacing: 6) {
                        ProgressView(value: transfer.progress)
                        Text("上传中 \(Int(transfer.progress * 100))%").font(.caption2)
                    }
                    Button("取消") { Task { await transfer.cancelUpload() } }
                        .font(.caption.bold()).foregroundStyle(WTheme.danger)
                }
                .padding(12)
                .wepoGlass(corner: 16)
                .padding(.horizontal, 28)
            }
        }
    }

    @ViewBuilder
    private func contextMenu(for message: Message) -> some View {
        let mine = message.senderId == state.me?.id
        let recalled = message.recalled == true
        let favorited = message.favoritedBy?.contains(state.me?.id ?? "") == true
        if !recalled && message.type == "text",
           message.encrypted != true || state.decryptedMessages[message.id] != nil {
            Button { state.startTranslation(message) } label: { Label("翻译消息", systemImage: "translate") }
        }
        if !recalled && !message.content.isEmpty {
            Button {
                UIPasteboard.general.string = state.decryptedMessages[message.id] ?? message.content
            } label: { Label("复制内容", systemImage: "doc.on.doc") }
        }
        if !recalled {
            Button { replyTo = message } label: { Label("回复", systemImage: "arrowshape.turn.up.left") }
            Button {
                forwardMessage = message
                showForward = true
            } label: { Label("转发", systemImage: "arrowshape.turn.up.right") }
            Button { Task { await toggleFavorite(message) } } label: {
                Label(favorited ? "取消收藏" : "收藏", systemImage: favorited ? "star.slash" : "star")
            }
        }
        if let path = message.meta?.url, message.type != "text", !recalled {
            Button { Task { await downloadPreview(path, preferredName: message.meta?.name) } } label: { Label("打开附件", systemImage: "arrow.down.doc") }
        }
        if let fileId = message.meta?.fileId, !fileId.isEmpty, !recalled {
            Button { Task { await saveToDrive(fileId) } } label: { Label("保存到云盘", systemImage: "externaldrive.badge.plus") }
        }
        if (mine && canRecall(message)) || state.me?.role == "admin" {
            Button(role: .destructive) { Task { await recall(message) } } label: {
                Label("撤回", systemImage: "arrow.uturn.backward")
            }
        }
    }

    private func senderName(_ id: String) -> String {
        state.bootstrap?.users.first(where: { $0.id == id })?.name ?? id
    }

    private func readState(for message: Message) -> String? {
        guard message.senderId == state.me?.id, conversation.memberCount > 1, message.recalled != true else { return nil }
        let others = (message.readBy ?? []).filter { $0 != state.me?.id && $0 != "bot" }
        return others.isEmpty ? "未读" : "已读"
    }

    private func canRecall(_ message: Message) -> Bool {
        guard message.senderId == state.me?.id, message.recalled != true else { return false }
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let date = formatter.date(from: message.createdAt) ?? ISO8601DateFormatter().date(from: message.createdAt)
        guard let date else { return false }
        return Date().timeIntervalSince(date) < 3 * 60
    }

    private func toggleFavorite(_ message: Message) async {
        let favorited = message.favoritedBy?.contains(state.me?.id ?? "") == true
        do {
            _ = try await OAService.json("POST", "/api/messages/\(message.id)/favorite", body: ["favorite": !favorited])
            state.toast = ToastMessage(text: favorited ? "已取消收藏" : "已收藏", kind: .success)
            await load(silent: true)
        } catch { state.report(error) }
    }

    private func recall(_ message: Message) async {
        do {
            _ = try await OAService.json("POST", "/api/messages/\(message.id)/recall")
            state.toast = ToastMessage(text: "消息已撤回", kind: .success)
            await load(silent: true)
        } catch { state.report(error) }
    }

    private func sendDraft() {
        let text = draft
        guard !sendingText, !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
        let replyId = replyTo?.id
        // 只有原文、原回复对象都未改变时才复用幂等键；编辑后的内容必须作为新消息发送。
        let canRetry = sendClientId != nil && failedSendText == text && failedReplyId == replyId
        let operationId = canRetry ? (sendClientId ?? UUID().uuidString) : UUID().uuidString
        sendClientId = operationId
        sendingText = true
        draft = ""
        stickToBottom = true
        Task {
            let sent = await state.sendText(text, conversationId: conversation.id, replyTo: replyId, clientId: operationId)
            sendingText = false
            if sent {
                sendClientId = nil
                failedSendText = nil
                failedReplyId = nil
                replyTo = nil
                await load(silent: true)
            } else {
                // 仅原文重试复用 operationId；用户修改内容后会生成新 ID，避免新内容被去重响应吞掉。
                draft = text
                sendClientId = operationId
                failedSendText = text
                failedReplyId = replyId
            }
        }
    }

    private func toggleVoice() {
        if voice.recording {
            guard let result = voice.stop() else { return }
            Task { await sendVoice(result.0, seconds: result.1) }
        } else {
            Task {
                if !(await voice.start()) {
                    state.toast = ToastMessage(text: "无法使用麦克风，请检查权限", kind: .error)
                }
            }
        }
    }

    private func sendPhotos(_ datas: [Data], names: [String]) async {
        stickToBottom = true
        for (index, data) in datas.enumerated() {
            let name = index < names.count ? names[index] : "image.jpg"
            do {
                let uploaded = try await transfer.upload(data: data, name: name)
                let isVideo = ["mp4", "mov", "m4v"].contains((name as NSString).pathExtension.lowercased())
                let type = isVideo ? "video" : "image"
                var meta: [String: Any] = ["url": uploaded.url, "name": name, "size": uploaded.size, "fileId": uploaded.fileId]
                if type == "image" { meta["width"] = 1080; meta["height"] = 1440 }
                _ = await state.sendAttachment(type: type, content: "", meta: meta, conversationId: conversation.id)
            } catch is CancellationError {
                return
            } catch { state.report(error) }
        }
        await load(silent: true)
    }

    private func sendFile(_ url: URL) async {
        stickToBottom = true
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        guard let data = try? Data(contentsOf: url) else {
            state.toast = ToastMessage(text: "无法读取所选文件", kind: .error)
            return
        }
        do {
            let uploaded = try await transfer.upload(data: data, name: url.lastPathComponent)
            let meta: [String: Any] = ["url": uploaded.url, "name": uploaded.name, "size": uploaded.size, "fileId": uploaded.fileId]
            _ = await state.sendAttachment(type: "file", content: "", meta: meta, conversationId: conversation.id)
            await load(silent: true)
        } catch { state.report(error) }
    }

    private func sendVoice(_ data: Data, seconds: Int) async {
        stickToBottom = true
        do {
            let uploaded = try await transfer.upload(data: data, name: "voice-\(Int(Date().timeIntervalSince1970)).m4a")
            let meta: [String: Any] = ["url": uploaded.url, "duration": seconds, "size": uploaded.size, "fileId": uploaded.fileId]
            _ = await state.sendAttachment(type: "voice", content: "", meta: meta, conversationId: conversation.id)
            await load(silent: true)
        } catch { state.report(error) }
    }

    private func downloadPreview(_ path: String, preferredName: String? = nil) async {
        do {
            let url = try await transfer.download(path: path, preferredName: preferredName)
            previewItem = PreviewItem(url: url)
        } catch { state.report(error) }
    }

    private func saveToDrive(_ fileId: String) async {
        do {
            _ = try await OAService.json("POST", "/api/drive/\(fileId)/save", body: [:])
            state.toast = ToastMessage(text: "已保存到云盘", kind: .success)
            await state.refresh(silent: true)
        } catch { state.report(error) }
    }

    private func markConversationRead() async {
        await state.markRead(conversation.id)
        if var current = state.bootstrap, current.unreadCounts != nil {
            current.unreadCounts?[conversation.id] = 0
            state.bootstrap = current
        }
    }

    private func load(silent: Bool = false, resetHistory: Bool = false) async {
        if !silent { loading = true }
        defer { if !silent { loading = false } }
        do {
            let response: MessagesResponse = try await APIClient.shared.get("/api/conversations/\(conversation.id)/messages?limit=50")
            let latest = Self.orderedUnique(response.messages)
            if silent, !resetHistory, !messages.isEmpty {
                // 保留用户已经展开的较早历史，不能让实时刷新把列表截断回最近 50 条。
                let existing = Set(latest.map(\.id))
                let olderLoaded = messages.filter { !existing.contains($0.id) }
                messages = Self.orderedUnique(olderLoaded + latest)
            } else {
                messages = latest
                historyCursor = messages.first
                historyBefore = messages.first?.createdAt
                historyBeforeId = messages.first?.id
            }
            lastHistoryClear = state.historyClearedAt[conversation.id]
            state.decryptMessages(latest)
            if !silent || resetHistory { hasMore = response.hasMore ?? false }
        } catch { state.report(error) }
    }

    private func loadOlder() async {
        guard hasMore, !loadingMore else { return }
        let first = historyCursor ?? messages.first
        guard let before = historyBefore ?? first?.createdAt else { return }
        let beforeId = historyBeforeId ?? first?.id
        loadingMore = true
        defer { loadingMore = false }
        do {
            // beforeId 与服务端 (createdAt,id) 联合游标配合，避免同毫秒消息被整页跳过。
            // 旧服务端不识别 beforeId 时，使用 before+1ms，并在下方按消息顺序继续推进。
            var query = "limit=100&before=\(Self.queryEncoded(before))"
            if let beforeId { query += "&beforeId=\(Self.queryEncoded(beforeId))" }
            var response: MessagesResponse = try await APIClient.shared.get("/api/conversations/\(conversation.id)/messages?\(query)")
            var usedLegacyCursor = false
            if response.messages.isEmpty, let date = DateFormat.parse(before) {
                // 旧服务端只按 before<T 过滤；T 这一毫秒还有未加载消息时会返回空页。
                // 放宽 1ms 重取，客户端再按已有 ID 去重；新服务端正常情况下不会进入此分支。
                let legacyBefore = ISO.cursorString(date.addingTimeInterval(0.001))
                let legacyQuery = "limit=100&before=\(Self.queryEncoded(legacyBefore))"
                response = try await APIClient.shared.get("/api/conversations/\(conversation.id)/messages?\(legacyQuery)")
                usedLegacyCursor = true
            }
            let existing = Set(messages.map(\.id))
            let older = response.messages.filter { !existing.contains($0.id) }
            messages = Self.orderedUnique(older + messages)
            historyCursor = messages.first
            if let oldest = response.messages.first {
                historyBefore = oldest.createdAt
                historyBeforeId = oldest.id
            } else if let current = messages.first {
                historyBefore = current.createdAt
                historyBeforeId = current.id
            }
            state.decryptMessages(older)
            if usedLegacyCursor, older.isEmpty {
                // 旧接口无法表达同毫秒 ID 游标；重复同一页时必须停止，避免无限“加载更早”。
                hasMore = false
            } else {
                hasMore = response.hasMore ?? false
            }
        } catch { state.report(error) }
    }

    private static func queryEncoded(_ value: String) -> String {
        value.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? value
    }

    private static func orderedUnique(_ list: [Message]) -> [Message] {
        var byId: [String: Message] = [:]
        for message in list { byId[message.id] = message }
        return byId.values.sorted { ($0.createdAt, $0.id) < ($1.createdAt, $1.id) }
    }

    /// 被引用消息的预览：发送人 + 文本/类型占位，供气泡顶部展示。
    private func quotePreview(for message: Message) -> QuotePreview? {
        guard let replyId = message.replyTo, !replyId.isEmpty,
              let target = messages.first(where: { $0.id == replyId }) else { return nil }
        return QuotePreview(sender: senderName(target.senderId), text: replyPreviewText(target))
    }

    /// 回复栏与被引用气泡共用的文本预览。
    private func replyPreviewText(_ target: Message) -> String {
        if target.recalled == true { return "消息已撤回" }
        if let decrypted = state.decryptedMessages[target.id] { return decrypted }
        if target.encrypted == true { return "🔒 加密消息" }
        switch target.type {
        case "image": return "[图片]"
        case "video": return "[视频]"
        case "voice": return "[语音] \(Int(target.meta?.duration ?? 0))″"
        case "file": return "[文件] \(target.meta?.name ?? "")"
        default: return target.content
        }
    }
}

/// 引用消息摘要。
struct QuotePreview: Hashable {
    let sender: String
    let text: String
}

struct PreviewItem: Identifiable {
    let id = UUID()
    let url: URL
}

struct MessageBubble: View {
    @EnvironmentObject var state: AppState
    @ObservedObject private var playback = VoicePlaybackController.shared
    let message: Message
    let isMine: Bool
    var readState: String?
    var quoted: QuotePreview?
    private var translation: String? { state.translations[message.id] }
    private var translating: Bool { state.translating.contains(message.id) }

    var body: some View {
        HStack(alignment: .top) {
            if isMine { Spacer(minLength: 48) }
            VStack(alignment: isMine ? .trailing : .leading, spacing: 4) {
                Text(senderName)
                    .font(.system(size: 9)).foregroundStyle(WTheme.faint)
                VStack(alignment: .leading, spacing: 7) {
                    if let quoted, message.recalled != true {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(quoted.sender)
                                .font(.system(size: 9, weight: .bold))
                                .foregroundStyle(isMine ? WTheme.onAcid.opacity(0.75) : WTheme.muted)
                            Text(quoted.text)
                                .font(.system(size: 11))
                                .lineLimit(2)
                                .foregroundStyle(isMine ? WTheme.onAcid.opacity(0.85) : WTheme.muted)
                        }
                        .padding(.horizontal, 8).padding(.vertical, 6)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(
                            (isMine ? WTheme.onAcid : WTheme.ink).opacity(0.10),
                            in: RoundedRectangle(cornerRadius: 8, style: .continuous)
                        )
                    }
                    if message.type == "image", message.recalled != true {
                        ChatImageAttachment(message: message, isMine: isMine)
                    } else if message.type == "voice", message.recalled != true, let url = voiceURL {
                        Button {
                            playback.toggle(messageId: message.id, url: url)
                        } label: {
                            HStack(spacing: 8) {
                                Image(systemName: playback.isPlaying(message.id) ? "stop.circle.fill" : "play.circle.fill")
                                    .font(.system(size: 22))
                                Text("\(Int(message.meta?.duration ?? 0))″")
                                    .font(.system(size: 13, weight: .semibold))
                                Image(systemName: "waveform")
                                    .font(.system(size: 12))
                                    .opacity(playback.isPlaying(message.id) ? 1 : 0.6)
                            }
                            .foregroundStyle(isMine ? WTheme.onAcid : WTheme.ink)
                            .padding(.horizontal, 10).padding(.vertical, 4)
                            .background((isMine ? WTheme.onAcid : WTheme.ink).opacity(0.10), in: Capsule())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(playback.isPlaying(message.id) ? "停止播放语音" : "播放语音")
                    } else {
                        Text(displayContent)
                            .font(.system(size: 14)).foregroundStyle(isMine ? WTheme.onAcid : WTheme.ink)
                            .textSelection(.enabled)
                    }
                    if message.type == "card", message.meta?.videoId != nil {
                        NavigationLink { SharedVideoView(videoId: message.meta?.videoId ?? "") } label: {
                            Label("打开视频", systemImage: "play.rectangle.fill")
                                .font(.caption.bold())
                                .padding(.horizontal, 11).padding(.vertical, 7)
                                .foregroundStyle(isMine ? WTheme.onAcid : WTheme.ink)
                                .background(.ultraThinMaterial, in: Capsule())
                        }
                    }
                    if translating || translation != nil {
                        Divider().overlay(WTheme.onAcid.opacity(0.16))
                        Text(translating ? "AI 翻译中…" : "AI 译文")
                            .font(.system(size: 8, weight: .bold))
                            .foregroundStyle(isMine ? WTheme.onAcid.opacity(0.68) : WTheme.muted)
                        if let translation {
                            Text(translation).font(.system(size: 12)).foregroundStyle(isMine ? WTheme.onAcid : WTheme.ink)
                                .textSelection(.enabled)
                        }
                    }
                }
                .padding(.horizontal, 12).padding(.vertical, 9)
                .background(isMine ? WTheme.acid : WTheme.panel, in: RoundedRectangle(cornerRadius: 17, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 17).stroke(WTheme.line))
                HStack(spacing: 6) {
                    Text(DateFormat.relative(message.createdAt)).font(.system(size: 8)).foregroundStyle(WTheme.faint)
                    if isMine, let readState {
                        Text(readState).font(.system(size: 8)).foregroundStyle(WTheme.faint)
                    }
                }
            }
            if !isMine { Spacer(minLength: 48) }
        }
        .frame(maxWidth: 720)
        .frame(maxWidth: .infinity)
    }

    private var senderName: String {
        if message.senderId == "bot" { return "WEPO 助手" }
        if isMine { return "我" }
        return state.bootstrap?.users.first(where: { $0.id == message.senderId })?.name ?? message.senderId
    }

    /// 语音/附件统一走带令牌的下载地址，供 AVPlayer 直接流式播放。
    private var voiceURL: URL? {
        if let path = message.meta?.url, !path.isEmpty {
            return APIClient.shared.fileURL(path)
        }
        if let fileId = message.meta?.fileId, !fileId.isEmpty {
            return APIClient.shared.fileURL("/api/files/\(fileId)")
        }
        return nil
    }

    private var displayContent: String {
        if message.recalled == true { return "消息已撤回".localized }
        if let decrypted = state.decryptedMessages[message.id] { return decrypted }
        if message.encrypted == true { return "🔒 加密消息".localized }
        switch message.type {
        case "image": return "[图片]".localized
        case "video": return "[视频]".localized
        case "voice": return "[语音] \(Int(message.meta?.duration ?? 0))s".localized
        case "file": return "[文件] \(message.meta?.name ?? "")".localized
        default: return message.content
        }
    }
}

/// 聊天图片缩略图；点击后下载到本地并用 QuickLook 查看，避免把鉴权 URL 交给外部。
private struct ChatImageAttachment: View {
    @EnvironmentObject private var state: AppState
    let message: Message
    let isMine: Bool
    @StateObject private var transfer = FileTransferManager()
    @State private var preview: PreviewItem?
    @State private var working = false

    private var url: URL? {
        if let raw = message.meta?.url, !raw.isEmpty { return APIClient.shared.fileURL(raw) }
        if let fileId = message.meta?.fileId, !fileId.isEmpty {
            return APIClient.shared.fileURL("/api/files/\(fileId)")
        }
        return nil
    }

    var body: some View {
        Button {
            Task { await open() }
        } label: {
            ZStack {
                if let url {
                    AsyncImage(url: url) { phase in
                        switch phase {
                        case .success(let image):
                            image.resizable().scaledToFill()
                        case .failure:
                            VStack(spacing: 5) {
                                Image(systemName: "photo").font(.title3)
                                Text("点击重试").font(.caption2)
                            }
                            .foregroundStyle(isMine ? WTheme.onAcid.opacity(0.7) : WTheme.muted)
                        default:
                            ProgressView()
                        }
                    }
                } else {
                    Image(systemName: "photo")
                }
                if working {
                    Color.black.opacity(0.25)
                    ProgressView().tint(.white)
                }
            }
            .frame(width: 210, height: 150)
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
        .buttonStyle(.plain)
        .sheet(item: $preview) { item in
            QuickLookView(url: item.url).ignoresSafeArea()
        }
    }

    private func open() async {
        guard !working else { return }
        working = true
        defer { working = false }
        let path = message.meta?.url ?? message.meta?.fileId.map { "/api/files/\($0)" }
        guard let path else { return }
        do {
            let local = try await transfer.download(path: path, preferredName: message.meta?.name)
            preview = PreviewItem(url: local)
        } catch { state.report(error) }
    }
}

struct ForwardSheet: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    let message: Message
    @State private var query = ""
    @State private var sending = false

    private var conversations: [Conversation] {
        (state.bootstrap?.conversations ?? []).filter { $0.id != message.conversationId }
    }
    private var filtered: [Conversation] {
        guard !query.isEmpty else { return conversations }
        return conversations.filter { $0.name.localizedCaseInsensitiveContains(query) }
    }

    var body: some View {
        NavigationStack {
            List(filtered) { conv in
                Button {
                    Task { await forward(to: conv) }
                } label: {
                    HStack(spacing: 12) {
                        AvatarView(name: conv.name, size: 36)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(conv.name).font(.system(size: 14, weight: .semibold))
                            Text(conv.type == "group" ? "群聊 · \(conv.memberCount) 人" : "单聊")
                                .font(.caption2).foregroundStyle(WTheme.muted)
                        }
                        Spacer()
                    }
                }
                .buttonStyle(.plain)
                .disabled(sending)
            }
            .searchable(text: $query, prompt: "搜索会话")
            .navigationTitle("转发到")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } } }
        }
    }

    private func forward(to conv: Conversation) async {
        sending = true
        defer { sending = false }
        if await state.forward(message, to: conv.id) {
            state.toast = ToastMessage(text: "已转发到「\(conv.name)」", kind: .success)
            dismiss()
        }
    }
}

struct ConversationDetailsView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    let conversation: Conversation
    var onHistoryCleared: (() -> Void)?
    var onConversationRemoved: (() -> Void)?

    @State private var pinned = false
    @State private var muted = false
    @State private var displayName = ""
    @State private var announcement = ""
    @State private var showDing = false
    @State private var dingText = ""
    @State private var showRename = false
    @State private var nameDraft = ""
    @State private var showAnnouncementEditor = false
    @State private var announcementDraft = ""
    @State private var showAddMembers = false
    @State private var pendingAction: DestructiveAction?
    @State private var showConfirm = false
    @State private var busy = false
    @State private var memberIds: [String] = []
    @State private var adminIds: Set<String> = []

    enum DestructiveAction: String, Identifiable {
        case clear, leave, dissolve
        var id: String { rawValue }
    }

    private var meId: String { state.me?.id ?? "" }
    private var isOwnerOrAdmin: Bool {
        conversation.ownerId == meId || state.me?.role == "admin" || state.me?.role == "exec"
    }
    private var canManage: Bool {
        guard conversation.type == "group", !conversation.organizationGroup else { return false }
        return isOwnerOrAdmin || (conversation.adminIds ?? []).contains(meId)
    }
    private var memberUsers: [User] { state.bootstrap?.users ?? [] }

    var body: some View {
        NavigationStack {
            List {
                Section("会话设置") {
                    Toggle("置顶会话", isOn: Binding(get: { pinned }, set: { value in Task { await setPin(value) } }))
                    Toggle("消息免打扰", isOn: Binding(get: { muted }, set: { value in Task { await setMute(value) } }))
                }

                Section("提醒") {
                    Button {
                        dingText = ""
                        showDing = true
                    } label: {
                        Label("发送 DING 强提醒", systemImage: "bell.badge")
                    }
                    .alert("发送 DING", isPresented: $showDing) {
                        TextField("提醒内容（最多 200 字）", text: $dingText)
                        Button("发送") { Task { await sendDing() } }
                        Button("取消", role: .cancel) {}
                    } message: {
                        Text("DING 会向会话成员发送强提醒")
                    }
                }

                if conversation.type == "group" {
                    Section("群资料") {
                        HStack {
                            Text("群名称")
                            Spacer()
                            Text(displayName).foregroundStyle(WTheme.muted).lineLimit(1)
                        }
                        if canManage {
                            Button("修改群名称") {
                                nameDraft = displayName
                                showRename = true
                            }
                        }
                        if let description = conversation.description, !description.isEmpty {
                            VStack(alignment: .leading, spacing: 4) {
                                Text("群描述").font(.caption).foregroundStyle(WTheme.muted)
                                Text(description)
                            }
                        }
                        if !announcement.isEmpty {
                            VStack(alignment: .leading, spacing: 4) {
                                Text("群公告").font(.caption).foregroundStyle(WTheme.muted)
                                Text(announcement)
                            }
                        }
                        if canManage {
                            Button("编辑群公告") {
                                announcementDraft = announcement
                                showAnnouncementEditor = true
                            }
                        }
                    }
                }

                Section("成员 · \(memberIds.count)") {
                    if conversation.organizationGroup {
                        Text("该群由组织架构自动同步，成员不可手动增删。")
                            .font(.caption).foregroundStyle(WTheme.muted)
                    }
                    ForEach(memberIds, id: \.self) { id in
                        HStack {
                            AvatarView(name: name(of: id), size: 34)
                            Text(name(of: id))
                            if id == conversation.ownerId { Spacer(); Text("群主").font(.caption).foregroundStyle(WTheme.muted) }
                            else if adminIds.contains(id) { Spacer(); Text("管理员").font(.caption).foregroundStyle(WTheme.muted) }
                        }
                        .swipeActions(edge: .trailing) {
                            if canManage, id != meId, id != conversation.ownerId {
                                Button("移出", role: .destructive) { Task { await removeMember(id) } }
                            }
                        }
                        .contextMenu {
                            if canManage, id != conversation.ownerId, id != meId, isOwnerOrAdmin {
                                Button(adminIds.contains(id) ? "取消管理员" : "设为管理员") {
                                    Task { await toggleAdmin(id) }
                                }
                            }
                        }
                    }
                    if canManage {
                        Button {
                            showAddMembers = true
                        } label: { Label("添加成员", systemImage: "person.badge.plus") }
                    }
                }

                Section("管理") {
                    Button(role: .destructive) {
                        pendingAction = .clear
                        showConfirm = true
                    } label: { Label("清空聊天记录", systemImage: "trash") }

                    if conversation.type == "group", !conversation.organizationGroup {
                        if isOwnerOrAdmin {
                            Button(role: .destructive) {
                                pendingAction = .dissolve
                                showConfirm = true
                            } label: { Label("解散群聊", systemImage: "trash.slash") }
                        }
                    }
                    if !conversation.organizationGroup {
                        Button(role: .destructive) {
                            pendingAction = .leave
                            showConfirm = true
                        } label: { Label(conversation.type == "group" ? "退出群聊" : "删除会话", systemImage: "rectangle.portrait.and.arrow.right") }
                    }
                }
            }
            .navigationTitle("会话信息")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("完成") { dismiss() } } }
            .task {
                displayName = conversation.name
                announcement = conversation.announcement ?? ""
                pinned = conversation.pinned?.contains(meId) == true
                muted = conversation.muted?.contains(meId) == true
                memberIds = conversation.memberIds
                adminIds = Set(conversation.adminIds ?? [])
            }
            .alert("确认操作", isPresented: $showConfirm, presenting: pendingAction) { action in
                Button("确认", role: .destructive) { Task { await perform(action) } }
                Button("取消", role: .cancel) {}
            } message: { action in
                Text(confirmMessage(action))
            }
            .sheet(isPresented: $showRename) {
                NavigationStack {
                    Form { TextField("群名称", text: $nameDraft) }
                        .navigationTitle("修改群名称")
                        .navigationBarTitleDisplayMode(.inline)
                        .toolbar {
                            ToolbarItem(placement: .cancellationAction) { Button("取消") { showRename = false } }
                            ToolbarItem(placement: .confirmationAction) {
                                Button("保存") { Task { await renameGroup() } }
                                    .disabled(nameDraft.trimmingCharacters(in: .whitespaces).isEmpty)
                            }
                        }
                }
                .presentationDetents([.medium])
            }
            .sheet(isPresented: $showAnnouncementEditor) {
                NavigationStack {
                    Form {
                        TextField("群公告内容", text: $announcementDraft, axis: .vertical)
                            .lineLimit(4...10)
                    }
                    .navigationTitle("群公告")
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) { Button("取消") { showAnnouncementEditor = false } }
                        ToolbarItem(placement: .confirmationAction) {
                            Button("保存") { Task { await saveAnnouncement() } }
                        }
                    }
                }
                .presentationDetents([.medium, .large])
            }
            .sheet(isPresented: $showAddMembers) {
                AddMembersSheet(conversation: conversation)
            }
        }
    }

    private func name(of id: String) -> String {
        memberUsers.first(where: { $0.id == id })?.name ?? id
    }

    private func confirmMessage(_ action: DestructiveAction?) -> String {
        switch action {
        case .clear: return "将清空你在本设备上的聊天记录；重新进入会话不会恢复。其他成员不受影响。".localized
        case .leave: return (conversation.type == "group" ? "退出后将不再接收该群消息。" : "删除后该会话将从你的列表中移除。").localized
        case .dissolve: return "解散后所有成员都将无法继续访问该群，且不可恢复。".localized
        case nil: return ""
        }
    }

    private func perform(_ action: DestructiveAction?) async {
        guard let action else { return }
        busy = true
        defer { busy = false }
        do {
            switch action {
            case .clear:
                _ = try await OAService.json("DELETE", "/api/conversations/\(conversation.id)/messages")
                state.toast = ToastMessage(text: "聊天记录已清空", kind: .success)
                await state.refresh(silent: true)
            case .leave:
                _ = try await OAService.json("POST", "/api/conversations/\(conversation.id)/leave")
                state.toast = ToastMessage(text: "已退出会话", kind: .success)
            case .dissolve:
                _ = try await OAService.json("DELETE", "/api/conversations/\(conversation.id)")
                state.toast = ToastMessage(text: "群聊已解散", kind: .success)
            }
            await state.refresh(silent: true)
            if action == .clear {
                onHistoryCleared?()
            } else if action == .leave || action == .dissolve {
                onConversationRemoved?()
            } else {
                dismiss()
            }
        } catch { state.report(error) }
    }

    private func setPin(_ value: Bool) async {
        let old = pinned
        pinned = value
        do {
            let result = try await OAService.json("POST", "/api/conversations/\(conversation.id)/pin")
            pinned = result["pinned"] as? Bool ?? value
            await state.refresh(silent: true)
        } catch {
            pinned = old
            state.report(error)
        }
    }

    private func setMute(_ value: Bool) async {
        let old = muted
        muted = value
        do {
            let result = try await OAService.json("POST", "/api/conversations/\(conversation.id)/mute")
            muted = result["muted"] as? Bool ?? value
            await state.refresh(silent: true)
        } catch {
            muted = old
            state.report(error)
        }
    }

    private func sendDing() async {
        do {
            let text = dingText.trimmingCharacters(in: .whitespacesAndNewlines)
            _ = try await OAService.json("POST", "/api/conversations/\(conversation.id)/ding", body: ["text": text.isEmpty ? "请尽快查看会话" : text])
            state.toast = ToastMessage(text: "DING 已发送", kind: .success)
            await state.refresh(silent: true)
        } catch { state.report(error) }
    }

    private func renameGroup() async {
        let value = nameDraft.trimmingCharacters(in: .whitespaces)
        guard !value.isEmpty else { return }
        do {
            _ = try await OAService.json("PATCH", "/api/conversations/\(conversation.id)", body: ["name": value])
            displayName = value
            showRename = false
            state.toast = ToastMessage(text: "群名称已更新", kind: .success)
            await state.refresh(silent: true)
        } catch { state.report(error) }
    }

    private func saveAnnouncement() async {
        do {
            _ = try await OAService.json("PATCH", "/api/conversations/\(conversation.id)", body: ["announcement": announcementDraft])
            announcement = announcementDraft
            showAnnouncementEditor = false
            state.toast = ToastMessage(text: "群公告已更新", kind: .success)
            await state.refresh(silent: true)
        } catch { state.report(error) }
    }

    private func removeMember(_ id: String) async {
        do {
            _ = try await OAService.json("DELETE", "/api/conversations/\(conversation.id)/members/\(id)")
            memberIds.removeAll { $0 == id }
            adminIds.remove(id)
            state.toast = ToastMessage(text: "已移出成员", kind: .success)
            await state.refresh(silent: true)
        } catch { state.report(error) }
    }

    private func toggleAdmin(_ id: String) async {
        var next = Array(adminIds)
        if adminIds.contains(id) { next.removeAll { $0 == id } } else { next.append(id) }
        do {
            _ = try await OAService.json("PATCH", "/api/conversations/\(conversation.id)", body: ["adminIds": next])
            adminIds = Set(next)
            state.toast = ToastMessage(text: adminIds.contains(id) ? "已设为管理员" : "已取消管理员", kind: .success)
            await state.refresh(silent: true)
        } catch { state.report(error) }
    }
}

struct MentionPickerView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    let conversation: Conversation
    let onPick: (String) -> Void
    @State private var query = ""

    private var members: [User] {
        let ids = Set(conversation.memberIds)
        let list = (state.bootstrap?.users ?? []).filter { ids.contains($0.id) && $0.role != "bot" }
        guard !query.isEmpty else { return list }
        return list.filter { $0.name.localizedCaseInsensitiveContains(query) }
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Button {
                        onPick("所有人")
                        dismiss()
                    } label: {
                        Label("所有人", systemImage: "person.3.fill")
                    }
                }
                Section("选择成员") {
                    ForEach(members) { user in
                        Button {
                            onPick(user.name)
                            dismiss()
                        } label: {
                            HStack(spacing: 10) {
                                AvatarView(name: user.name, url: APIClient.shared.fileURL(user.avatarUrl), size: 32)
                                Text(user.name)
                                if user.id == conversation.ownerId {
                                    Spacer()
                                    Text("群主").font(.caption2).foregroundStyle(WTheme.muted)
                                }
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .searchable(text: $query, prompt: "搜索成员")
            .navigationTitle("提醒谁看")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}

struct AddMembersSheet: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    let conversation: Conversation
    @State private var selected: Set<String> = []
    @State private var query = ""
    @State private var saving = false

    private var candidates: [User] {
        let memberIds = Set(conversation.memberIds)
        let list = (state.bootstrap?.users ?? []).filter { $0.role != "bot" && !memberIds.contains($0.id) }
        guard !query.isEmpty else { return list }
        return list.filter { ($0.name + ($0.title ?? "") + ($0.employeeNo ?? "")).localizedCaseInsensitiveContains(query) }
    }

    var body: some View {
        NavigationStack {
            List(candidates) { user in
                Button {
                    if selected.contains(user.id) { selected.remove(user.id) } else { selected.insert(user.id) }
                } label: {
                    HStack(spacing: 12) {
                        AvatarView(name: user.name, url: APIClient.shared.fileURL(user.avatarUrl), size: 36)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(user.name).font(.system(size: 14, weight: .semibold))
                            Text(user.title ?? "同事").font(.caption).foregroundStyle(WTheme.muted)
                        }
                        Spacer()
                        Image(systemName: selected.contains(user.id) ? "checkmark.circle.fill" : "circle")
                            .foregroundStyle(selected.contains(user.id) ? WTheme.ink : WTheme.faint)
                    }
                }
                .buttonStyle(.plain)
            }
            .searchable(text: $query, prompt: "搜索成员")
            .navigationTitle("添加成员")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("添加（\(selected.count)）") { Task { await add() } }
                        .disabled(selected.isEmpty || saving)
                }
            }
        }
    }

    private func add() async {
        saving = true
        defer { saving = false }
        do {
            _ = try await OAService.json("POST", "/api/conversations/\(conversation.id)/members", body: ["memberIds": Array(selected)])
            state.toast = ToastMessage(text: "成员已添加", kind: .success)
            await state.refresh(silent: true)
            dismiss()
        } catch { state.report(error) }
    }
}
