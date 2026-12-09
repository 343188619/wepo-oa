import SwiftUI

struct ConversationListView: View {
    @EnvironmentObject var state: AppState
    @State private var filter = 0
    @State private var query = ""
    @State private var deepLinkChat: Conversation?

    private var conversations: [Conversation] {
        let all = state.bootstrap?.conversations ?? []
        return all.filter { conv in
            if filter == 1, (state.bootstrap?.unreadCounts?[conv.id] ?? 0) <= 0 { return false }
            if filter == 2, conv.type == "direct" { return false }
            if !query.isEmpty, !conv.name.localizedCaseInsensitiveContains(query) { return false }
            return true
        }.sorted { left, right in
            let meId = state.me?.id ?? ""
            let leftPinned = left.pinned?.contains(meId) == true
            let rightPinned = right.pinned?.contains(meId) == true
            if leftPinned != rightPinned { return leftPinned }
            // 最近有消息的会话排在最前；时间相同再按名称稳定排序。
            let leftDate = lastActivity(left)
            let rightDate = lastActivity(right)
            if leftDate == rightDate { return left.name < right.name }
            return leftDate > rightDate
        }
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 0) {
                    HStack {
                        Text("消息").font(.system(size: 32, weight: .black, design: .rounded))
                        Spacer()
                        NavigationLink { GlobalSearchView() } label: { Image(systemName: "magnifyingglass") }
                        NavigationLink { NewConversationView() } label: { Image(systemName: "square.and.pencil") }
                    }
                    .padding(.horizontal, 18).padding(.top, 8)

                    HStack(spacing: 8) {
                        ForEach(["全部", "未读", "群聊"].indices, id: \.self) { index in
                            Button { filter = index } label: {
                                Text(["全部", "未读", "群聊"][index])
                                    .font(.caption.bold())
                                    .padding(.horizontal, 14).padding(.vertical, 8)
                                    .background(filter == index ? WTheme.acid : WTheme.panel, in: Capsule())
                                    .foregroundStyle(filter == index ? WTheme.onAcid : WTheme.muted)
                            }
                        }
                        Spacer()
                    }
                    .padding(.horizontal, 18).padding(.vertical, 12)

                    if let notices = state.bootstrap?.notifications?.filter({ !($0.read ?? false) }).prefix(1), let first = notices.first {
                        NavigationLink { NotificationsView() } label: {
                            HStack(spacing: 12) {
                                Image(systemName: "bell.badge.fill").foregroundStyle(WTheme.ink)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text("系统通知").font(.subheadline.bold())
                                    Text(first.title).font(.caption).foregroundStyle(WTheme.muted).lineLimit(1)
                                }
                                Spacer()
                            }
                            .padding(14).background(WTheme.panel, in: RoundedRectangle(cornerRadius: 16))
                            .padding(.horizontal, 18).padding(.bottom, 8)
                        }
                        .buttonStyle(.plain)
                    }

                    LazyVStack(spacing: 2) {
                        ForEach(conversations) { conversation in
                            NavigationLink { ChatView(conversation: conversation) } label: {
                                ConversationRow(conversation: conversation)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    if conversations.isEmpty { EmptyStateView(title: "暂无会话", detail: "发起单聊或群聊开始协作") }
                }
            }
            .background(WTheme.paper)
            .refreshable { await state.refresh(silent: true) }
            .navigationBarHidden(true)
            .navigationDestination(item: $deepLinkChat) { conv in ChatView(conversation: conv) }
            .onAppear {
                consumePendingConversation()
                Task { await state.refresh(silent: true) }
            }
            .onChange(of: state.pendingConversationId) { _, _ in consumePendingConversation() }
            .onChange(of: state.bootstrap?.conversations.count) { _, _ in consumePendingConversation() }
            .onChange(of: state.liveTick) { _, _ in consumePendingConversation() }
        }
    }

    private func consumePendingConversation() {
        guard let id = state.pendingConversationId,
              let conversation = state.bootstrap?.conversations.first(where: { $0.id == id }) else { return }
        state.pendingConversationId = nil
        deepLinkChat = conversation
    }

    /// 会话最近活跃时间：取该会话最新一条消息时间，没有消息时退回会话创建时间。
    private func lastActivity(_ conversation: Conversation) -> Date {
        let latest = (state.bootstrap?.messages ?? [])
            .filter { $0.conversationId == conversation.id }
            .map(\.createdAt)
            .max()
        return DateFormat.parse(latest) ?? DateFormat.parse(conversation.createdAt) ?? .distantPast
    }
}

struct ConversationRow: View {
    @EnvironmentObject var state: AppState
    let conversation: Conversation
    private var unread: Int { state.bootstrap?.unreadCounts?[conversation.id] ?? 0 }
    private var isPinned: Bool { conversation.pinned?.contains(state.me?.id ?? "") == true }
    private var isMuted: Bool { conversation.muted?.contains(state.me?.id ?? "") == true }
    private var directPeerAvatar: URL? {
        guard conversation.type == "direct",
              let peerId = conversation.memberIds.first(where: { $0 != state.me?.id && $0 != "bot" }),
              let raw = state.bootstrap?.users.first(where: { $0.id == peerId })?.avatarUrl else { return nil }
        return APIClient.shared.fileURL(raw)
    }
    private var lastMessage: Message? {
        state.bootstrap?.messages
            .filter { $0.conversationId == conversation.id }
            .max { ($0.createdAt, $0.id) < ($1.createdAt, $1.id) }
    }
    var body: some View {
        HStack(spacing: 12) {
            ZStack(alignment: .bottomTrailing) {
                AvatarView(
                    name: conversation.name,
                    url: conversation.type == "direct" ? directPeerAvatar : nil,
                    size: 52
                )
                if conversation.organizationGroup {
                    Image(systemName: "building.2.crop.circle.fill").font(.caption).foregroundStyle(WTheme.ink).background(Circle().fill(WTheme.acid))
                }
            }
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 5) {
                    Text(conversation.name).font(.system(size: 15, weight: .bold)).lineLimit(1)
                    if isPinned { Image(systemName: "pin.fill").font(.system(size: 8)).foregroundStyle(WTheme.muted) }
                    if isMuted { Image(systemName: "bell.slash.fill").font(.system(size: 8)).foregroundStyle(WTheme.faint) }
                    if conversation.allHands == true { Text("全员").font(.system(size: 8, weight: .bold)).padding(.horizontal, 5).padding(.vertical, 2).background(WTheme.acid, in: Capsule()) }
                    if conversation.departmentId != nil { Text("部门").font(.system(size: 8, weight: .bold)).padding(.horizontal, 5).padding(.vertical, 2).background(WTheme.panel, in: Capsule()) }
                    Spacer()
                    if let date = lastMessage?.createdAt { Text(DateFormat.relative(date)).font(.system(size: 9)).foregroundStyle(WTheme.faint) }
                }
                HStack {
                    Text(lastMessagePreview).font(.system(size: 12)).foregroundStyle(WTheme.muted).lineLimit(1)
                    Spacer()
                    if unread > 0 {
                        Text(unread > 99 ? "99+" : "\(unread)")
                            .font(.system(size: 9, weight: .bold)).foregroundStyle(WTheme.onDanger)
                            .padding(.horizontal, 6).frame(minHeight: 18).background(WTheme.danger, in: Capsule())
                    }
                }
            }
        }
        .padding(.horizontal, 18).padding(.vertical, 10)
        .contentShape(Rectangle())
    }
    private var lastMessagePreview: String {
        guard let message = lastMessage else { return "暂无消息".localized }
        switch message.type {
        case "image": return "[图片]".localized
        case "video": return "[视频]".localized
        case "voice": return "[语音]".localized
        case "file": return "[文件] \(message.meta?.name ?? "")".localized
        default: return message.recalled == true ? "消息已撤回".localized : message.content
        }
    }
}

struct AvatarView: View {
    let name: String
    var url: URL?
    var size: CGFloat = 42
    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: size * 0.3, style: .continuous).fill(WTheme.acid.opacity(0.55))
            if let url {
                AsyncImage(url: url) { image in image.resizable().scaledToFill() } placeholder: { initials }
                    .frame(width: size, height: size).clipShape(RoundedRectangle(cornerRadius: size * 0.3))
            } else { initials }
        }
        .frame(width: size, height: size)
    }
    private var initials: some View {
        Text(String(name.suffix(2))).font(.system(size: size * 0.32, weight: .black)).foregroundStyle(WTheme.ink)
    }
}

enum DateFormat {
    static func parse(_ raw: String?) -> Date? {
        guard let raw, !raw.isEmpty else { return nil }
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let date = formatter.date(from: raw) { return date }
        formatter.formatOptions = [.withInternetDateTime]
        return formatter.date(from: raw)
    }

    static func relative(_ raw: String) -> String {
        guard let date = parse(raw) else { return "" }
        let seconds = Date().timeIntervalSince(date)
        if seconds < 60 { return "刚刚".localized }
        if seconds < 3600 { return "\(Int(seconds / 60)) 分钟前".localized }
        let calendar = Calendar.current
        if calendar.isDateInToday(date) {
            let f = DateFormatter(); f.dateFormat = "HH:mm"; return f.string(from: date)
        }
        if calendar.isDateInYesterday(date) {
            let f = DateFormatter(); f.dateFormat = "HH:mm"; return "昨天 \(f.string(from: date))".localized
        }
        let f = DateFormatter(); f.dateFormat = "MM-dd"; return f.string(from: date)
    }
}

struct NewConversationView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    @State private var isGroup = false
    @State private var name = ""
    @State private var query = ""
    @State private var selected: Set<String> = []
    @State private var creating = false
    @State private var created: Conversation?

    private var users: [User] {
        let list = (state.bootstrap?.users ?? []).filter { $0.role != "bot" && $0.id != state.me?.id }
        guard !query.isEmpty else { return list }
        return list.filter { ($0.name + ($0.title ?? "") + ($0.employeeNo ?? "")).localizedCaseInsensitiveContains(query) }
    }
    private var canCreate: Bool {
        let base = isGroup ? (!name.trimmingCharacters(in: .whitespaces).isEmpty && selected.count >= 1) : selected.count == 1
        return base && !creating
    }

    var body: some View {
        VStack(spacing: 0) {
            Picker("", selection: $isGroup) {
                Text("单聊").tag(false)
                Text("群聊").tag(true)
            }
            .pickerStyle(.segmented)
            .padding(.horizontal, 16).padding(.vertical, 10)

            if isGroup {
                TextField("群聊名称", text: $name)
                    .padding(12)
                    .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 12))
                    .padding(.horizontal, 16).padding(.bottom, 8)
            }

            List(users) { user in
                Button {
                    if isGroup {
                        if selected.contains(user.id) { selected.remove(user.id) } else { selected.insert(user.id) }
                    } else {
                        selected = [user.id]
                    }
                } label: {
                    HStack(spacing: 12) {
                        AvatarView(name: user.name, url: APIClient.shared.fileURL(user.avatarUrl), size: 38)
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
            .listStyle(.plain)
            .searchable(text: $query, prompt: "搜索成员")
        }
        .background(WTheme.paper)
        .navigationTitle("发起会话")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .confirmationAction) {
                Button(creating ? "创建中…" : "创建") { Task { await create() } }
                    .disabled(!canCreate)
            }
        }
        .navigationDestination(item: $created) { conv in ChatView(conversation: conv) }
    }

    private func create() async {
        creating = true
        defer { creating = false }
        do {
            let request = CreateConversationRequest(
                type: isGroup ? "group" : "direct",
                name: isGroup ? name.trimmingCharacters(in: .whitespaces) : nil,
                memberIds: Array(selected)
            )
            let response: ConversationResponse = try await APIClient.shared.post("/api/conversations", body: request)
            await state.refresh(silent: true)
            created = response.conversation
        } catch { state.report(error) }
    }
}
