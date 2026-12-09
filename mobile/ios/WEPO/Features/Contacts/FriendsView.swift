import SwiftUI

struct FriendsResponse: Codable { let friends: [User] }
struct FriendRequestsResponse: Codable { let requests: [FriendRequest] }
struct FriendSearchResponse: Codable { let users: [FriendSearchUser] }

struct FriendSearchUser: Codable, Identifiable, Hashable {
    let id: String
    var name: String = ""
    var username: String?
    var title: String?
    var deptId: String?
    var employeeNo: String?
    var avatarUrl: String?
    var isFriend: Bool?
    var requestStatus: String?
}

struct FriendsCenterView: View {
    @EnvironmentObject var state: AppState
    @State private var tab = 0
    @State private var friends: [User] = []
    @State private var requests: [FriendRequest] = []
    @State private var loading = false
    @State private var query = ""
    @State private var results: [FriendSearchUser] = []
    @State private var searching = false
    @State private var searchError: String?
    @State private var requestTarget: FriendSearchUser?
    @State private var requestMessage = ""
    @State private var sendingRequest = false
    @State private var requestError: String?

    init(initialTab: Int = 0) {
        _tab = State(initialValue: initialTab)
    }

    var body: some View {
        VStack(spacing: 0) {
            Picker("", selection: $tab) {
                Text("好友").tag(0)
                Text("新的朋友").tag(1)
                Text("添加朋友").tag(2)
            }
            .pickerStyle(.segmented)
            .padding(.horizontal, 16).padding(.vertical, 10)

            List {
                switch tab {
                case 0: friendSection
                case 1: requestSection
                default: searchSection
                }
            }
            .listStyle(.insetGrouped)
        }
        .background(WTheme.paper)
        .navigationTitle("通讯录")
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .refreshable { await load() }
        .onChange(of: state.liveTick) { _, _ in
            Task {
                async let friendsResult = try? APIClient.shared.get("/api/friends", as: FriendsResponse.self)
                async let requestsResult = try? APIClient.shared.get("/api/friends/requests", as: FriendRequestsResponse.self)
                if let result = await friendsResult { friends = result.friends }
                if let result = await requestsResult { requests = result.requests }
            }
        }
        .sheet(item: $requestTarget) { user in
            NavigationStack {
                Form {
                    Section {
                        Text("向 \(user.name) 发送好友申请").font(.subheadline)
                        TextField("申请留言（选填，最多 200 字）", text: $requestMessage, axis: .vertical)
                            .lineLimit(2...4)
                            .onChange(of: requestMessage) { _, value in
                                requestMessage = String(value.prefix(200))
                            }
                        if let requestError {
                            Text(requestError).font(.caption).foregroundStyle(WTheme.danger)
                        }
                    }
                }
                .navigationTitle("添加朋友")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("取消") { requestTarget = nil }
                            .disabled(sendingRequest)
                    }
                    ToolbarItem(placement: .confirmationAction) {
                        Button(sendingRequest ? "发送中…" : "发送") { Task { await sendRequest(to: user) } }
                            .disabled(sendingRequest)
                    }
                }
            }
            .presentationDetents([.medium])
        }
    }

    @ViewBuilder private var friendSection: some View {
        if loading && friends.isEmpty {
            ProgressView().frame(maxWidth: .infinity).listRowBackground(Color.clear)
        } else if friends.isEmpty {
            Text("还没有好友，去「添加朋友」搜索同事吧").font(.subheadline).foregroundStyle(WTheme.muted)
        } else {
            Section("好友 · \(friends.count)") {
                ForEach(friends) { user in
                    NavigationLink { ProfileView(user: user) } {
                        HStack(spacing: 12) {
                            AvatarView(name: user.name, url: APIClient.shared.fileURL(user.avatarUrl), size: 40)
                            VStack(alignment: .leading, spacing: 3) {
                                Text(user.name).font(.system(size: 14, weight: .semibold))
                                Text(user.title ?? "同事").font(.caption).foregroundStyle(WTheme.muted).lineLimit(1)
                            }
                        }
                    }
                    .swipeActions(edge: .trailing) {
                        Button("删除", role: .destructive) { Task { await removeFriend(user) } }
                    }
                }
            }
        }
    }

    @ViewBuilder private var requestSection: some View {
        if requests.isEmpty {
            Text("暂无好友申请").font(.subheadline).foregroundStyle(WTheme.muted)
        } else {
            ForEach(requests) { request in
                VStack(alignment: .leading, spacing: 8) {
                    HStack(spacing: 10) {
                        let other = request.direction == "outgoing" ? request.toUser : request.fromUser
                        AvatarView(name: other?.name ?? "?", url: APIClient.shared.fileURL(other?.avatarUrl), size: 38)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(other?.name ?? "成员").font(.system(size: 14, weight: .semibold))
                            Text(request.direction == "outgoing" ? "我发起的申请" : "请求添加你为好友")
                                .font(.caption2).foregroundStyle(WTheme.muted)
                        }
                        Spacer()
                        Text(statusText(request.status)).font(.caption2).foregroundStyle(WTheme.muted)
                    }
                    if let message = request.message, !message.isEmpty {
                        Text(message).font(.caption).foregroundStyle(WTheme.muted)
                    }
                    if request.status == "pending" {
                        HStack(spacing: 10) {
                            if request.direction == "incoming" {
                                Button("接受") { Task { await respond(request, accept: true) } }
                                    .buttonStyle(.borderedProminent).controlSize(.small)
                                Button("拒绝") { Task { await respond(request, accept: false) } }
                                    .buttonStyle(.bordered).controlSize(.small)
                            } else {
                                Button("撤回申请") { Task { await withdraw(request) } }
                                    .buttonStyle(.bordered).controlSize(.small)
                            }
                        }
                    }
                }
                .padding(.vertical, 4)
            }
        }
    }

    @ViewBuilder private var searchSection: some View {
        Section {
            HStack {
                TextField("手机号、用户名或姓名（至少 2 位）", text: $query)
                    .textInputAutocapitalization(.never)
                    .onSubmit { Task { await search() } }
                Button {
                    Task { await search() }
                } label: {
                    if searching { ProgressView() } else { Image(systemName: "magnifyingglass") }
                }
                .disabled(searching || query.trimmingCharacters(in: .whitespaces).count < 2)
            }
            if let searchError { Text(searchError).font(.caption).foregroundStyle(WTheme.danger) }
        }
        if !results.isEmpty {
            Section("搜索结果") {
                ForEach(results) { user in
                    HStack(spacing: 12) {
                        AvatarView(name: user.name, url: APIClient.shared.fileURL(user.avatarUrl), size: 38)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(user.name).font(.system(size: 14, weight: .semibold))
                            Text("\(user.title ?? "") · \(departmentName(user.deptId))").font(.caption).foregroundStyle(WTheme.muted).lineLimit(1)
                        }
                        Spacer()
                        if user.isFriend == true {
                            Text("已是好友").font(.caption2).foregroundStyle(WTheme.muted)
                        } else if user.requestStatus == "pending" {
                            Text("已申请").font(.caption2).foregroundStyle(WTheme.muted)
                        } else {
                            Button("添加") {
                                requestMessage = ""
                                requestError = nil
                                requestTarget = user
                            }
                            .buttonStyle(.borderedProminent).controlSize(.small)
                        }
                    }
                }
            }
        }
    }

    private func departmentName(_ id: String?) -> String {
        state.bootstrap?.departments.first(where: { $0.id == id })?.name ?? "未分配部门"
    }

    private func statusText(_ status: String?) -> String {
        switch status {
        case "pending": return "待处理".localized
        case "accepted": return "已通过".localized
        case "rejected": return "已拒绝".localized
        case "withdrawn": return "已撤回".localized
        default: return ""
        }
    }

    private func load() async {
        loading = true
        defer { loading = false }
        if let result: FriendsResponse = try? await APIClient.shared.get("/api/friends") {
            friends = result.friends
        }
        if let result: FriendRequestsResponse = try? await APIClient.shared.get("/api/friends/requests") {
            requests = result.requests
        }
        await state.refresh(silent: true)
    }

    private func search() async {
        let q = query.trimmingCharacters(in: .whitespaces)
        guard q.count >= 2 else { searchError = "请输入至少 2 位"; return }
        searching = true
        defer { searching = false }
        do {
            let encoded = q.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? q
            let response: FriendSearchResponse = try await APIClient.shared.get("/api/friends/search?q=\(encoded)")
            results = response.users
            searchError = response.users.isEmpty ? "没有找到匹配的成员" : nil
        } catch {
            results = []
            searchError = I18n.shared.tr((error as? LocalizedError)?.errorDescription ?? error.localizedDescription)
        }
    }

    private func sendRequest(to user: FriendSearchUser) async {
        guard !sendingRequest else { return }
        let message = requestMessage.trimmingCharacters(in: .whitespacesAndNewlines)
        guard message.count <= 200 else {
            requestError = "申请留言不能超过 200 字"
            return
        }
        sendingRequest = true
        requestError = nil
        defer { sendingRequest = false }
        do {
            _ = try await OAService.json("POST", "/api/friends/requests", body: ["to": user.id, "message": message])
            requestTarget = nil
            requestMessage = ""
            state.toast = ToastMessage(text: "好友申请已发送", kind: .success)
            await load()
            await search()
        } catch {
            requestError = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
            state.report(error)
        }
    }

    private func respond(_ request: FriendRequest, accept: Bool) async {
        do {
            _ = try await OAService.json("POST", "/api/friends/requests/\(request.id)/\(accept ? "accept" : "reject")")
            state.toast = ToastMessage(text: accept ? "已添加为好友" : "已拒绝申请", kind: .success)
            await load()
        } catch { state.report(error) }
    }

    private func withdraw(_ request: FriendRequest) async {
        do {
            _ = try await OAService.json("POST", "/api/friends/requests/\(request.id)/withdraw")
            state.toast = ToastMessage(text: "申请已撤回", kind: .success)
            await load()
        } catch { state.report(error) }
    }

    private func removeFriend(_ user: User) async {
        do {
            _ = try await OAService.json("DELETE", "/api/friends/\(user.id)")
            state.toast = ToastMessage(text: "已删除好友", kind: .success)
            await load()
        } catch { state.report(error) }
    }
}

struct FlatDepartment: Identifiable {
    let department: Department
    let depth: Int
    var id: String { department.id }
}

struct OrganizationView: View {
    @EnvironmentObject var state: AppState
    @State private var query = ""

    private var departments: [Department] { state.bootstrap?.departments ?? [] }
    private var users: [User] { state.bootstrap?.users.filter { $0.role != "bot" } ?? [] }
    private var flatDepartments: [FlatDepartment] {
        let roots = departments.filter { dept in dept.parentId == nil || !departments.contains(where: { $0.id == dept.parentId }) }
        var result: [FlatDepartment] = []
        var visited = Set<String>()
        func append(_ dept: Department, depth: Int) {
            guard depth < 8, !visited.contains(dept.id) else { return }
            visited.insert(dept.id)
            result.append(FlatDepartment(department: dept, depth: depth))
            for child in departments where child.parentId == dept.id {
                append(child, depth: depth + 1)
            }
        }
        roots.forEach { append($0, depth: 0) }
        for dept in departments where !visited.contains(dept.id) { append(dept, depth: 0) }
        return result
    }
    private var matchedUsers: [User] {
        guard !query.isEmpty else { return [] }
        return users.filter { $0.searchableByViewer != false && ($0.name + ($0.title ?? "") + ($0.employeeNo ?? "")).localizedCaseInsensitiveContains(query) }
    }

    var body: some View {
        List {
            if !query.isEmpty {
                Section("搜索结果 · \(matchedUsers.count)") {
                    ForEach(matchedUsers) { user in
                        NavigationLink { ProfileView(user: user) } {
                            HStack(spacing: 12) {
                                AvatarView(name: user.name, url: APIClient.shared.fileURL(user.avatarUrl), size: 38)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(user.name).font(.system(size: 14, weight: .semibold))
                                    Text("\(user.title ?? "") · \(departmentName(user.deptId))").font(.caption).foregroundStyle(WTheme.muted).lineLimit(1)
                                }
                            }
                        }
                    }
                }
            } else {
                Section("组织架构 · \(departments.count) 个部门") {
                    ForEach(flatDepartments) { item in
                        NavigationLink { DepartmentMembersView(department: item.department) } label: {
                            HStack(spacing: 8) {
                                if item.depth > 0 {
                                    Rectangle().fill(WTheme.line).frame(width: 1, height: 16)
                                        .padding(.leading, CGFloat(min(item.depth, 6)) * 14)
                                }
                                Image(systemName: item.depth == 0 ? "building.2" : "chevron.right.2")
                                    .font(.system(size: item.depth == 0 ? 14 : 9))
                                    .foregroundStyle(WTheme.muted)
                                Text(item.department.name).font(.system(size: 14))
                                Spacer()
                                Text("\(memberCount(item.department.id)) 人").font(.caption2).foregroundStyle(WTheme.muted)
                            }
                        }
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .searchable(text: $query, prompt: "搜索成员")
        .navigationTitle("组织架构")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func departmentName(_ id: String?) -> String {
        departments.first(where: { $0.id == id })?.name ?? "未分配部门"
    }

    private func memberCount(_ id: String) -> Int {
        let direct = users.filter { $0.deptId == id }.count
        return direct > 0 ? direct : (departments.first(where: { $0.id == id })?.memberCount ?? 0)
    }
}

struct DepartmentMembersView: View {
    @EnvironmentObject var state: AppState
    let department: Department
    @State private var query = ""

    private var members: [User] {
        let list = state.bootstrap?.users.filter { $0.deptId == department.id && $0.role != "bot" } ?? []
        if query.isEmpty { return list }
        return list.filter { $0.searchableByViewer != false && ($0.name + ($0.title ?? "") + ($0.employeeNo ?? "")).localizedCaseInsensitiveContains(query) }
    }

    var body: some View {
        List {
            if members.isEmpty {
                Text("该部门暂无直属成员").font(.subheadline).foregroundStyle(WTheme.muted)
            } else {
                ForEach(members) { user in
                    NavigationLink { ProfileView(user: user) } {
                        HStack(spacing: 12) {
                            AvatarView(name: user.name, url: APIClient.shared.fileURL(user.avatarUrl), size: 40)
                            VStack(alignment: .leading, spacing: 3) {
                                Text(user.name).font(.system(size: 14, weight: .semibold))
                                Text(user.title ?? "同事").font(.caption).foregroundStyle(WTheme.muted)
                            }
                        }
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .searchable(text: $query, prompt: "搜索部门成员")
        .navigationTitle(department.name)
        .navigationBarTitleDisplayMode(.inline)
    }
}
