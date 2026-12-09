import SwiftUI

struct ContactsView: View {
    @EnvironmentObject var state: AppState
    @State private var query = ""
    @State private var segment = 0
    @State private var showFriendRequests = false
    @State private var pendingProfile: User?

    private var users: [User] {
        // 组织通讯录展示所有成员；searchableByViewer 只约束“搜索”，不能把成员从组织列表隐藏。
        var list = state.bootstrap?.users.filter { $0.role != "bot" } ?? []
        if segment == 1 {
            let friendIds = Set(state.bootstrap?.friends?.map(\.id) ?? [])
            list = list.filter { friendIds.contains($0.id) }
        }
        if query.isEmpty { return list }
        return list.filter {
            $0.searchableByViewer != false &&
                ($0.name + ($0.title ?? "") + ($0.employeeNo ?? "") + ($0.username ?? "") + ($0.phone ?? "") + departmentName($0.deptId))
                .localizedCaseInsensitiveContains(query)
        }
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    HStack(spacing: 12) {
                        NavigationLink { FriendsCenterView(initialTab: 1) } label: { ContactShortcut(icon: "person.crop.circle.badge.plus", title: "新的朋友") }
                        NavigationLink { OrganizationView() } label: { ContactShortcut(icon: "building.2", title: "组织架构") }
                        NavigationLink { GlobalSearchView() } label: { ContactShortcut(icon: "magnifyingglass", title: "搜索") }
                    }
                    .buttonStyle(.plain)
                }
                Section {
                    Picker("", selection: $segment) {
                        Text("全部成员").tag(0)
                        Text("好友").tag(1)
                    }
                    .pickerStyle(.segmented)
                }
                Section(segment == 0 ? "全部成员" : "好友") {
                    ForEach(users) { user in
                        NavigationLink { ProfileView(user: user) } {
                            HStack(spacing: 12) {
                                AvatarView(name: user.name, url: APIClient.shared.fileURL(user.avatarUrl), size: 40)
                                VStack(alignment: .leading, spacing: 3) {
                                    HStack {
                                        Text(user.name).font(.system(size: 14, weight: .semibold))
                                        if user.online == true { Circle().fill(Color.green).frame(width: 6, height: 6) }
                                    }
                                    Text("\(user.title ?? "") · \(departmentName(user.deptId))").font(.caption).foregroundStyle(WTheme.muted).lineLimit(1)
                                }
                            }
                        }
                    }
                }
            }
            .listStyle(.insetGrouped)
            .searchable(text: $query, prompt: "搜索姓名、职位或工号")
            .navigationTitle("通讯录")
            .refreshable { await state.refresh(silent: true) }
            .navigationDestination(isPresented: $showFriendRequests) {
                FriendsCenterView(initialTab: 1)
            }
            .navigationDestination(item: $pendingProfile) { user in
                ProfileView(user: user)
            }
            .onAppear { consumePendingLinks() }
            .onChange(of: state.pendingFriendRequest) { _, _ in consumePendingLinks() }
            .onChange(of: state.pendingProfileUserId) { _, _ in consumePendingLinks() }
            .onChange(of: state.bootstrap?.users.count) { _, _ in consumePendingLinks() }
            .onChange(of: state.liveTick) { _, _ in consumePendingLinks() }
        }
    }

    private func consumePendingLinks() {
        if state.pendingFriendRequest == true {
            state.pendingFriendRequest = nil
            showFriendRequests = true
        }
        if let userId = state.pendingProfileUserId {
            state.pendingProfileUserId = nil
            if let user = state.bootstrap?.users.first(where: { $0.id == userId }) {
                pendingProfile = user
            } else {
                // 新成员或 bootstrap 尚未返回时，先同步一次；仍不存在再给出明确反馈。
                Task {
                    await state.refresh(silent: true)
                    if let user = state.bootstrap?.users.first(where: { $0.id == userId }) {
                        pendingProfile = user
                    } else {
                        state.toast = ToastMessage(text: "未找到该成员，可能已离开组织或无权查看", kind: .error)
                    }
                }
            }
        }
    }

    private func departmentName(_ id: String?) -> String {
        state.bootstrap?.departments.first(where: { $0.id == id })?.name ?? "未分配部门"
    }
}

struct ContactShortcut: View {
    let icon: String
    let title: String
    var body: some View {
        VStack(spacing: 7) {
            Image(systemName: icon).font(.system(size: 20)).frame(width: 42, height: 42).background(WTheme.panel, in: RoundedRectangle(cornerRadius: 13))
            Text(title).font(.system(size: 10, weight: .medium)).lineLimit(1)
        }.frame(maxWidth: .infinity)
    }
}

struct CallMeeting: Identifiable, Hashable {
    let id: String
}

struct ProfileView: View {
    @EnvironmentObject var state: AppState
    let user: User
    @State private var directConversation: Conversation?
    @State private var callMeeting: CallMeeting?
    @State private var showCallOptions = false
    @State private var busy = false
    private var isFriend: Bool {
        state.bootstrap?.friends?.contains(where: { $0.id == user.id }) ?? false
    }
    private var outgoingPending: Bool {
        state.bootstrap?.friendRequests?.contains {
            $0.status == "pending" && $0.direction == "outgoing" && $0.to == user.id
        } ?? false
    }

    private var isMe: Bool { user.id == state.me?.id }
    private var phoneText: String {
        guard let phone = user.phone, !phone.isEmpty else { return isMe ? "未绑定" : "未公开" }
        // 服务端对不可见手机号返回脱敏字符串，客户端不尝试还原或额外请求。
        return phone
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                VStack(spacing: 10) {
                    AvatarView(name: user.name, url: APIClient.shared.fileURL(user.avatarUrl), size: 82)
                    Text(user.name).font(.title2.bold())
                    Text("\(user.title ?? "") · \(departmentName)").font(.subheadline).foregroundStyle(WTheme.muted)
                    if let no = user.employeeNo { Text(no).font(.caption).foregroundStyle(WTheme.faint) }
                }
                .frame(maxWidth: .infinity).padding(22).background(WTheme.panel, in: RoundedRectangle(cornerRadius: 20))

                VStack(alignment: .leading, spacing: 12) {
                    InfoRow(label: "手机号", value: phoneText)
                    InfoRow(label: "邮箱", value: user.email?.isEmpty == false ? user.email! : "未公开")
                    InfoRow(label: "部门", value: departmentName)
                }
                .padding(16).background(WTheme.panel, in: RoundedRectangle(cornerRadius: 16))

                if isMe {
                    NavigationLink { ProfileEditorView() } label: {
                        Label("编辑资料、头像与封面", systemImage: "square.and.pencil")
                            .font(.system(size: 15, weight: .semibold))
                            .frame(maxWidth: .infinity)
                            .frame(minHeight: 50)
                            .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 16))
                    }
                    .buttonStyle(.plain)
                } else {
                    HStack(spacing: 12) {
                        WButton(title: "发消息", icon: "message") { Task { await startDirect() } }
                        WButton(title: "音视频", icon: "video", kind: .secondary) { showCallOptions = true }
                    }
                    HStack(spacing: 12) {
                        WButton(
                            title: isFriend ? "删除好友" : (outgoingPending ? "好友申请已发送" : "加为好友"),
                            icon: isFriend ? "person.badge.minus" : "person.badge.plus",
                            kind: .secondary,
                            enabled: !outgoingPending
                        ) {
                            Task { await toggleFriend() }
                        }
                        .disabled(busy || outgoingPending)
                    }
                }
                NavigationLink { MomentsView(authorId: user.id) } label: { Label("查看朋友圈", systemImage: "circle.grid.3x3") }
                    .frame(maxWidth: .infinity).padding(14).background(WTheme.panel, in: RoundedRectangle(cornerRadius: 14))
            }
            .padding(18)
        }
        .background(WTheme.paper)
        .navigationTitle("成员资料")
        .navigationDestination(item: $directConversation) { conv in ChatView(conversation: conv) }
        .navigationDestination(item: $callMeeting) { item in
            MeetingRoomView(meetingId: item.id)
        }
        .confirmationDialog("发起通话", isPresented: $showCallOptions, titleVisibility: .visible) {
            Button("语音通话") { Task { await startCall("audio") } }
            Button("视频通话") { Task { await startCall("video") } }
        }
    }

    private var departmentName: String { state.bootstrap?.departments.first(where: { $0.id == user.deptId })?.name ?? "未分配部门" }

    private func startDirect() async {
        do {
            let response: ConversationResponse = try await APIClient.shared.post("/api/conversations", body: CreateConversationRequest(type: "direct", memberIds: [user.id]))
            await state.refresh(silent: true)
            directConversation = response.conversation
        } catch { state.report(error) }
    }

    private func toggleFriend() async {
        busy = true
        defer { busy = false }
        if isFriend {
            do {
                _ = try await OAService.json("DELETE", "/api/friends/\(user.id)")
                state.toast = ToastMessage(text: "已删除好友", kind: .success)
                await state.refresh(silent: true)
            } catch { state.report(error) }
        } else {
            do {
                _ = try await OAService.json("POST", "/api/friends/requests", body: ["to": user.id, "message": ""])
                state.toast = ToastMessage(text: "好友申请已发送", kind: .success)
                await state.refresh(silent: true)
            } catch { state.report(error) }
        }
    }

    private func startCall(_ mode: String) async {
        do {
            let response: CallResponse = try await APIClient.shared.post("/api/calls", body: CallRequest(peerId: user.id, mode: mode))
            callMeeting = CallMeeting(id: response.meeting.id)
        } catch { state.report(error) }
    }
}

struct CreateConversationRequest: Encodable { let type: String; var name: String? = nil; let memberIds: [String] }
struct CallRequest: Encodable { let peerId: String; let mode: String }
struct CallResponse: Codable { let meeting: Meeting }

struct InfoRow: View {
    let label: String
    let value: String
    var body: some View {
        HStack { Text(label.localized).foregroundStyle(WTheme.muted); Spacer(); Text(value).lineLimit(1) }
            .font(.subheadline)
    }
}
