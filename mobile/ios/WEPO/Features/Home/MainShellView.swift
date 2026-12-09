import SwiftUI

struct MainShellView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.scenePhase) private var scenePhase
    @State private var entryAnnouncement: Announcement?
    @State private var pendingAnnouncements: [Announcement] = []
    @State private var presentedAnnouncementIds: Set<String> = []

    private var totalUnread: Int {
        (state.bootstrap?.unreadCounts ?? [:]).values.reduce(0, +)
    }

    var body: some View {
        TabView(selection: $state.selectedTab) {
            ConversationListView()
                .tabItem { Label(AppTab.messages.title.localized, systemImage: AppTab.messages.systemImage) }
                .badge(totalUnread)
                .tag(AppTab.messages)
            ContactsView()
                .tabItem { Label(AppTab.contacts.title.localized, systemImage: AppTab.contacts.systemImage) }
                .tag(AppTab.contacts)
            WorkbenchView()
                .tabItem { Label(AppTab.workbench.title.localized, systemImage: AppTab.workbench.systemImage) }
                .tag(AppTab.workbench)
            VideosView()
                .tabItem { Label(AppTab.videos.title.localized, systemImage: AppTab.videos.systemImage) }
                .tag(AppTab.videos)
            DriveView()
                .tabItem { Label(AppTab.drive.title.localized, systemImage: AppTab.drive.systemImage) }
                .tag(AppTab.drive)
            MeView()
                .tabItem { Label(AppTab.me.title.localized, systemImage: AppTab.me.systemImage) }
                .tag(AppTab.me)
        }
        .tint(WTheme.ink)
        .background(WTheme.paper)
        .onAppear {
            NotificationManager.shared.requestAuthorization()
            presentEntryAnnouncement()
        }
        .onChange(of: state.bootstrap?.announcements?.count) { _, _ in presentEntryAnnouncement() }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { presentEntryAnnouncement() }
        }
        .sheet(item: $entryAnnouncement, onDismiss: {
            entryAnnouncement = nil
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) { presentEntryAnnouncement() }
        }) { item in
            NavigationStack {
                AnnouncementDetailView(announcement: item)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("关闭") { entryAnnouncement = nil }
                        }
                    }
            }
        }
    }

    private func presentEntryAnnouncement() {
        guard entryAnnouncement == nil else { return }
        let shown = Set(UserDefaults.standard.stringArray(forKey: "wepo.shownAnnouncements") ?? [])
        let candidates = (state.bootstrap?.announcements ?? [])
            .filter { $0.showOnEntry == true }
            .sorted { left, right in
                if (left.pinned == true) != (right.pinned == true) { return left.pinned == true }
                return (left.createdAt ?? "") > (right.createdAt ?? "")
            }
        pendingAnnouncements = candidates.filter {
            !presentedAnnouncementIds.contains($0.id) && ($0.showOnce != true || !shown.contains($0.id))
        }
        guard let item = pendingAnnouncements.first else { return }
        presentedAnnouncementIds.insert(item.id)
        if item.showOnce == true {
            var updated = shown
            updated.insert(item.id)
            UserDefaults.standard.set(updated.sorted(), forKey: "wepo.shownAnnouncements")
        }
        entryAnnouncement = item
    }
}

struct WorkbenchView: View {
    @EnvironmentObject var state: AppState
    @State private var destination: WebDestination?
    private let columns = [GridItem(.adaptive(minimum: 92), spacing: 12)]
    private var visibleModules: [ModuleCatalog] {
        ModuleCatalog.allCases.filter { module in
            module != .admin || ["admin", "exec"].contains(state.me?.role)
        }
    }
    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    HStack {
                        VStack(alignment: .leading, spacing: 4) {
                            Text("工作台").font(.system(size: 30, weight: .black, design: .rounded))
                            Text(state.bootstrap?.tenant?.name ?? "WEPO").font(.caption).foregroundStyle(WTheme.muted)
                        }
                        Spacer()
                        NavigationLink { AssistantView() } label: { Image(systemName: "sparkles") }
                        NavigationLink { GlobalSearchView() } label: { Image(systemName: "magnifyingglass") }
                    }
                    .padding(.horizontal, 18).padding(.top, 10)

                    LazyVGrid(columns: columns, spacing: 12) {
                        ForEach(visibleModules) { module in
                            if let tab = tabDestination(for: module) {
                                Button {
                                    state.selectedTab = tab
                                } label: {
                                    moduleLabel(module)
                                }
                                .buttonStyle(.plain)
                            } else {
                                NavigationLink { ModuleDestinationView(module: module) } label: {
                                    moduleLabel(module)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                    .padding(.horizontal, 18)

                    if let announcements = state.bootstrap?.announcements?.prefix(3), !announcements.isEmpty {
                        SectionHeading(title: "公告")
                        ForEach(announcements) { item in
                            NavigationLink { AnnouncementDetailView(announcement: item) } label: {
                                HStack {
                                    Text(item.title).font(.subheadline.weight(.medium)).lineLimit(1)
                                    Spacer()
                                    Image(systemName: "chevron.right").font(.caption).foregroundStyle(WTheme.faint)
                                }
                                .padding(14)
                                .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 14))
                                .padding(.horizontal, 18)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                .padding(.bottom, 24)
            }
            .background(WTheme.paper)
            .refreshable { await state.refresh(silent: true) }
            .navigationBarHidden(true)
            .navigationDestination(item: $destination) { dest in
                ModuleDestinationView(module: dest.module, detailId: dest.path)
            }
            .onAppear { consumeDestination() }
            .onChange(of: state.pendingWebDestination?.id) { _, _ in consumeDestination() }
        }
    }

    private func consumeDestination() {
        guard let next = state.pendingWebDestination else { return }
        state.pendingWebDestination = nil
        if let tab = tabDestination(for: next.module), next.path == nil {
            state.selectedTab = tab
        } else {
            destination = next
        }
    }

    private func tabDestination(for module: ModuleCatalog) -> AppTab? {
        switch module {
        case .chat: return .messages
        case .contacts, .profile: return .contacts
        case .videos: return .videos
        case .drive: return .drive
        default: return nil
        }
    }
}

private func moduleLabel(_ module: ModuleCatalog) -> some View {
    VStack(spacing: 9) {
        Image(systemName: module.icon).font(.system(size: 22, weight: .medium))
            .frame(width: 44, height: 44)
            .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 14))
        Text(module.title.localized).font(.system(size: 11, weight: .semibold)).lineLimit(1)
    }
    .foregroundStyle(WTheme.ink)
    .frame(maxWidth: .infinity)
    .padding(.vertical, 12)
    .background(WTheme.panel.opacity(0.62), in: RoundedRectangle(cornerRadius: 18))
}

struct MessageSearchHit: Identifiable {
    let message: Message
    let conversation: Conversation
    var id: String { message.id }
}

struct GlobalSearchView: View {
    @EnvironmentObject var state: AppState
    @State private var query = ""
    @State private var remoteMessages: [Message] = []
    @FocusState private var searchFocused: Bool

    private var keyword: String { query.trimmingCharacters(in: .whitespaces) }
    private var users: [User] {
        guard !keyword.isEmpty else { return [] }
        return (state.bootstrap?.users ?? []).filter {
            $0.role != "bot" && $0.searchableByViewer != false &&
                ($0.name + ($0.title ?? "") + ($0.employeeNo ?? "")).localizedCaseInsensitiveContains(keyword)
        }
    }
    private var conversations: [Conversation] {
        guard !keyword.isEmpty else { return [] }
        return (state.bootstrap?.conversations ?? []).filter { $0.name.localizedCaseInsensitiveContains(keyword) }
    }
    private var announcements: [Announcement] {
        guard !keyword.isEmpty else { return [] }
        return (state.bootstrap?.announcements ?? []).filter {
            ($0.title + ($0.content ?? "")).localizedCaseInsensitiveContains(keyword)
        }
    }
    private var approvals: [Approval] {
        guard !keyword.isEmpty else { return [] }
        return (state.bootstrap?.approvals ?? []).filter {
            ($0.title + ($0.reason ?? "")).localizedCaseInsensitiveContains(keyword)
        }
    }
    private var documents: [Document] {
        guard !keyword.isEmpty else { return [] }
        return (state.bootstrap?.documents ?? []).filter {
            ($0.title + ($0.content ?? "")).localizedCaseInsensitiveContains(keyword)
        }
    }
    private var files: [DriveItem] {
        guard !keyword.isEmpty else { return [] }
        return (state.bootstrap?.drive ?? []).filter { $0.name.localizedCaseInsensitiveContains(keyword) }
    }
    private var messageHits: [MessageSearchHit] {
        guard !keyword.isEmpty else { return [] }
        let conversations = state.bootstrap?.conversations ?? []
        var seen = Set<String>()
        let candidates = (state.bootstrap?.messages ?? []) + remoteMessages
        return candidates.compactMap { message in
            guard !seen.contains(message.id) else { return nil }
            seen.insert(message.id)
            let searchable = state.decryptedMessages[message.id] ?? message.content
            guard message.recalled != true, message.encrypted != true || state.decryptedMessages[message.id] != nil,
                  searchable.localizedCaseInsensitiveContains(keyword),
                  let conversation = conversations.first(where: { $0.id == message.conversationId }) else { return nil }
            return MessageSearchHit(message: message, conversation: conversation)
        }
    }

    private func searchPreview(_ message: Message) -> String {
        if let plain = state.decryptedMessages[message.id] { return plain }
        if message.encrypted == true { return "🔒 加密消息".localized }
        return message.content
    }
    private var isEmpty: Bool {
        users.isEmpty && conversations.isEmpty && announcements.isEmpty && approvals.isEmpty && documents.isEmpty && files.isEmpty && messageHits.isEmpty
    }

    var body: some View {
        VStack(spacing: 0) {
            // 工作台隐藏了系统导航栏，nav-bar 的 .searchable 会失去点击区域，
            // 因此全局搜索使用页面内的原生输入框并自动聚焦。
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass").font(.footnote).foregroundStyle(WTheme.faint)
                TextField("搜索姓名、会话、公告、审批或文件", text: $query)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .submitLabel(.search)
                    .focused($searchFocused)
                if !query.isEmpty {
                    Button { query = "" } label: { Image(systemName: "xmark.circle.fill") }
                        .buttonStyle(.plain)
                        .foregroundStyle(WTheme.faint)
                }
            }
            .padding(.horizontal, 12)
            .frame(minHeight: 44)
            .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 13, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 13).stroke(WTheme.line))
            .contentShape(Rectangle())
            .onTapGesture { searchFocused = true }
            .padding(.horizontal, 16).padding(.top, 8).padding(.bottom, 4)

            List {
            if keyword.isEmpty {
                Section {
                    Text("搜索成员、会话、公告、审批、公文、云盘与聊天记录")
                        .font(.subheadline).foregroundStyle(WTheme.muted)
                }
            } else {
                if !users.isEmpty {
                    Section("成员 · \(users.count)") {
                        ForEach(users) { user in
                            NavigationLink { ProfileView(user: user) } {
                                HStack(spacing: 12) {
                                    AvatarView(name: user.name, url: APIClient.shared.fileURL(user.avatarUrl), size: 34)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(user.name).font(.system(size: 14, weight: .semibold))
                                        Text(user.title ?? "同事").font(.caption).foregroundStyle(WTheme.muted)
                                    }
                                }
                            }
                        }
                    }
                }
                if !conversations.isEmpty {
                    Section("会话 · \(conversations.count)") {
                        ForEach(conversations) { conversation in
                            NavigationLink { ChatView(conversation: conversation) } {
                                Label(conversation.name, systemImage: conversation.type == "group" ? "person.3" : "message")
                            }
                        }
                    }
                }
                if !messageHits.isEmpty {
                    Section("聊天记录 · \(messageHits.count)") {
                        ForEach(Array(messageHits.prefix(20))) { hit in
                            NavigationLink { ChatView(conversation: hit.conversation) } {
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(hit.conversation.name).font(.caption).foregroundStyle(WTheme.muted)
                                    Text(searchPreview(hit.message)).font(.system(size: 13)).lineLimit(2)
                                }
                            }
                        }
                    }
                }
                if !announcements.isEmpty {
                    Section("公告 · \(announcements.count)") {
                        ForEach(announcements) { item in
                            NavigationLink { AnnouncementDetailView(announcement: item) } {
                                Label(item.title, systemImage: "megaphone")
                            }
                        }
                    }
                }
                if !approvals.isEmpty {
                    Section("审批 · \(approvals.count)") {
                        ForEach(approvals) { item in
                            NavigationLink { ApprovalDetailView(approval: item) } {
                                Label(item.title, systemImage: "checklist")
                            }
                        }
                    }
                }
                if !documents.isEmpty {
                    Section("公文 · \(documents.count)") {
                        ForEach(documents) { item in
                            NavigationLink { DocumentDetailView(document: item) } {
                                Label(item.title, systemImage: "doc.text")
                            }
                        }
                    }
                }
                if !files.isEmpty {
                    Section("云盘 · \(files.count)") {
                        ForEach(files) { item in
                            NavigationLink { DriveBrowserView(folder: item.type == "folder" ? item : nil, initialItemId: item.type == "folder" ? nil : item.id) } {
                                Label(item.name, systemImage: item.type == "folder" ? "folder" : "doc")
                            }
                        }
                    }
                }
                if isEmpty {
                    Section { EmptyStateView(title: "没有找到结果", detail: "换个关键词试试") }
                }
            }
            }
            .listStyle(.insetGrouped)
            .scrollDismissesKeyboard(.interactively)
        }
        .background(WTheme.paper)
        .navigationTitle("搜索")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { searchFocused = true }
        .task(id: keyword) { await searchServerMessages() }
    }

    private func searchServerMessages() async {
        guard !keyword.isEmpty else {
            remoteMessages = []
            return
        }
        try? await Task.sleep(nanoseconds: 350_000_000)
        guard !Task.isCancelled else { return }
        let encoded = keyword.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? keyword
        do {
            let response: SearchMessagesResponse = try await APIClient.shared.get("/api/search?q=\(encoded)")
            guard !Task.isCancelled else { return }
            remoteMessages = response.messages
            state.decryptMessages(response.messages)
        } catch is CancellationError {
            return
        } catch {
            // 本地索引仍可用；历史消息搜索失败不打断输入。
        }
    }
}

private struct SearchMessagesResponse: Decodable { var messages: [Message] = [] }

