import SwiftUI

struct MeetingsView: View {
    @EnvironmentObject var state: AppState
    var initialMeetingId: String? = nil
    @State private var handledInitialMeetingId: String?
    @State private var filter = 0
    @State private var showCreate = false
    @State private var pendingCreatedMeeting: Meeting?
    @State private var joinCode = ""
    @State private var queryingCode = false
    @State private var joining = false
    @State private var activeMeeting: Meeting?
    @State private var passwordMeeting: Meeting?
    @State private var password = ""
    @State private var joinError = ""
    @State private var inviteMeeting: Meeting?
    @State private var endMeeting: Meeting?
    @State private var ending = false

    private var meetings: [Meeting] {
        (state.bootstrap?.meetings ?? [])
            .filter { $0.kind != "call" }
            .filter { meeting in
                if filter == 0 { return meeting.status != "ended" }
                if filter == 1 { return meeting.status == "ended" }
                return true
            }
            .sorted { ($0.start ?? "") > ($1.start ?? "") }
    }

    var body: some View {
        List {
            Section("加入会议") {
                HStack(spacing: 10) {
                    TextField("输入房间号，如 WEPO-1234", text: $joinCode)
                        .textInputAutocapitalization(.characters)
                        .autocorrectionDisabled()
                        .onChange(of: joinCode) { _, value in
                            joinCode = value.uppercased().filter { $0.isLetter || $0.isNumber || $0 == "-" }
                        }
                    Button(queryingCode ? "查询中…" : "加入") { Task { await queryCode() } }
                        .disabled(queryingCode || joining || joinCode.trimmingCharacters(in: .whitespaces).isEmpty)
                }
                if !joinError.isEmpty {
                    Text(joinError).font(.caption).foregroundStyle(WTheme.danger)
                }
            }

            Section {
                Picker("会议状态", selection: $filter) {
                    Text("进行中").tag(0)
                    Text("已结束").tag(1)
                    Text("全部").tag(2)
                }
                .pickerStyle(.segmented)
            }

            Section("会议列表") {
                ForEach(meetings) { meeting in
                    MeetingRow(
                        meeting: meeting,
                        isHost: meeting.hostId == state.me?.id,
                        onOpen: { Task { await enter(meeting) } },
                        onInvite: { inviteMeeting = meeting },
                        onEnd: { endMeeting = meeting }
                    )
                }
                if meetings.isEmpty {
                    EmptyStateView(title: "暂无会议", detail: "点击右上角预约，或输入房间号加入")
                }
            }
        }
        .listStyle(.insetGrouped)
        .navigationTitle("视频会议")
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button { showCreate = true } label: { Label("预约会议", systemImage: "plus") }
            }
        }
        .sheet(isPresented: $showCreate, onDismiss: {
            if let meeting = pendingCreatedMeeting {
                pendingCreatedMeeting = nil
                activeMeeting = meeting
            }
        }) {
            MeetingCreateView { meeting in
                pendingCreatedMeeting = meeting
            }
        }
        .sheet(item: $inviteMeeting) { meeting in
            MeetingInviteView(meeting: meeting)
        }
        .alert("结束会议？", isPresented: Binding(
            get: { endMeeting != nil },
            set: { if !$0 { endMeeting = nil } }
        )) {
            Button("取消", role: .cancel) { endMeeting = nil }
            Button(ending ? "结束中…" : "结束会议", role: .destructive) {
                Task { await endActiveMeeting() }
            }
            .disabled(ending)
        } message: {
            Text("结束后所有成员将离开，且不能继续加入；会议纪要会保留。")
        }
        .sheet(item: $passwordMeeting) { meeting in
            MeetingPasswordView(meeting: meeting, password: $password, error: joinError, joining: joining) {
                Task { await joinWithPassword(meeting) }
            }
        }
        .navigationDestination(item: $activeMeeting) { meeting in
            MeetingRoomView(meetingId: meeting.id)
        }
        .refreshable { await state.refresh(silent: true) }
        .task { await consumeInitialMeeting() }
    }

    private func consumeInitialMeeting() async {
        guard let initialMeetingId, handledInitialMeetingId != initialMeetingId else { return }
        handledInitialMeetingId = initialMeetingId
        if let meeting = state.bootstrap?.meetings?.first(where: { $0.id == initialMeetingId }) {
            await prepareJoin(meeting)
            return
        }
        // 通知可能在 bootstrap 刷新前到达；先同步列表，避免把已结束会议送去 /join。
        await state.refresh(silent: true)
        if let meeting = state.bootstrap?.meetings?.first(where: { $0.id == initialMeetingId }) {
            await prepareJoin(meeting)
            return
        }
        // 对 bootstrap 尚未包含的私密会议，仍尝试原加入接口，由服务端校验密码和邀请范围。
        do {
            let response: MeetingResponse = try await APIClient.shared.post(
                "/api/meetings/\(initialMeetingId)/join",
                body: MeetingJoinRequest(password: "")
            )
            activeMeeting = response.meeting
        } catch {
            state.report(error)
        }
    }

    private func queryCode() async {
        let code = joinCode.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        guard !code.isEmpty, !queryingCode, !joining else { return }
        if let local = state.bootstrap?.meetings?.first(where: {
            $0.roomCode?.uppercased() == code && $0.status == "ended"
        }) {
            joinCode = ""
            activeMeeting = local
            return
        }
        queryingCode = true
        joinError = ""
        defer { queryingCode = false }
        do {
            let response: MeetingResponse = try await APIClient.shared.get(
                "/api/meetings/by-code/\(code.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? code)"
            )
            await prepareJoin(response.meeting)
        } catch {
            joinError = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
        }
    }

    private func enter(_ meeting: Meeting) async {
        guard meeting.status != "ended" else {
            activeMeeting = meeting
            return
        }
        await prepareJoin(meeting)
    }

    private func prepareJoin(_ meeting: Meeting) async {
        guard meeting.status != "ended" else {
            activeMeeting = meeting
            return
        }
        let isHostOrAdmin = meeting.hostId == state.me?.id || state.me?.role == "admin"
        if meeting.hasPassword == true && !isHostOrAdmin {
            password = ""
            joinError = ""
            passwordMeeting = meeting
            return
        }
        await join(meeting, password: "")
    }

    private func joinWithPassword(_ meeting: Meeting) async {
        guard password.count >= 4 else {
            joinError = "请输入至少 4 位会议密码"
            return
        }
        await join(meeting, password: password)
    }

    private func join(_ meeting: Meeting, password: String) async {
        guard !joining, meeting.status != "ended" else { return }
        joining = true
        joinError = ""
        defer { joining = false }
        do {
            let response: MeetingResponse = try await APIClient.shared.post(
                "/api/meetings/\(meeting.id)/join",
                body: MeetingJoinRequest(password: password)
            )
            passwordMeeting = nil
            joinCode = ""
            await state.refresh(silent: true)
            activeMeeting = response.meeting
        } catch {
            joinError = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
            state.report(error)
        }
    }

    private func endActiveMeeting() async {
        guard let meeting = endMeeting, !ending else { return }
        ending = true
        defer { ending = false }
        do {
            _ = try await OAService.json("POST", "/api/meetings/\(meeting.id)/end", body: [:])
            endMeeting = nil
            state.toast = ToastMessage(text: "会议已结束，不能继续加入", kind: .success)
            await state.refresh(silent: true)
        } catch { state.report(error) }
    }
}

private struct MeetingRow: View {
    @EnvironmentObject private var state: AppState
    let meeting: Meeting
    let isHost: Bool
    let onOpen: () -> Void
    let onInvite: () -> Void
    let onEnd: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 9) {
            HStack(spacing: 7) {
                Text(meeting.title).font(.subheadline.weight(.semibold)).lineLimit(1)
                Spacer()
                Text(statusText).font(.caption2).foregroundStyle(statusColor)
            }
            Text("\(ISO.displayDateTime(meeting.start ?? "")) · \(meeting.duration ?? 30) 分钟 · \(meeting.roomCode ?? "")")
                .font(.caption2).foregroundStyle(WTheme.muted)
            Text("主持人 \(hostName) · \(meeting.participants?.count ?? 0) 人")
                .font(.caption2).foregroundStyle(WTheme.faint)
            HStack(spacing: 10) {
                Button(meeting.status == "ended" ? "查看纪要" : "进入会议", action: onOpen)
                    .font(.caption.bold())
                if meeting.status != "ended" {
                    if meeting.participants?.contains(state.me?.id ?? "") == true {
                        Button("邀请", action: onInvite).font(.caption)
                    }
                    if isHost {
                        Button("结束", role: .destructive, action: onEnd).font(.caption)
                    }
                }
            }
            .buttonStyle(.bordered)
            .controlSize(.small)
        }
        .padding(.vertical, 4)
    }

    private var hostName: String {
        state.bootstrap?.users.first(where: { $0.id == meeting.hostId })?.name ?? meeting.hostId ?? "—"
    }

    private var statusText: String {
        switch meeting.status {
        case "ended": return "已结束"
        case "live", "active", "ongoing": return "进行中"
        default: return "待开始"
        }
    }

    private var statusColor: Color { meeting.status == "ended" ? WTheme.faint : WTheme.danger }
}

struct MeetingResponse: Codable { let meeting: Meeting }
private struct MeetingJoinRequest: Encodable { let password: String }

private struct MeetingPasswordView: View {
    @Environment(\.dismiss) private var dismiss
    let meeting: Meeting
    @Binding var password: String
    let error: String
    var joining: Bool = false
    let onJoin: () -> Void
    @State private var visible = false

    var body: some View {
        NavigationStack {
            Form {
                Section("会议密码") {
                    Group {
                        if visible { TextField("至少 4 位密码", text: $password) }
                        else { SecureField("至少 4 位密码", text: $password) }
                    }
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    Button(visible ? "隐藏密码" : "显示密码") { visible.toggle() }
                        .font(.caption)
                }
                Section {
                    Text("「\(meeting.title)」需要密码；密码由主持人提供。")
                        .font(.caption).foregroundStyle(WTheme.muted)
                    if !error.isEmpty {
                        Text(error).font(.caption).foregroundStyle(WTheme.danger)
                    }
                }
            }
            .navigationTitle("加入私密会议")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }.disabled(joining)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(joining ? "加入中…" : "加入") { onJoin() }
                        .disabled(joining || password.count < 4)
                }
            }
        }
        .presentationDetents([.medium])
    }
}

struct MeetingCreateView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    @State private var title = ""
    @State private var start = Date().addingTimeInterval(1800)
    @State private var duration = 30
    @State private var visibility = "public"
    @State private var password = ""
    @State private var participants: Set<String> = []
    @State private var showMembers = false
    @State private var busy = false
    var onCreated: ((Meeting) -> Void)?

    private var selectedNames: String {
        let names = (state.bootstrap?.users ?? []).filter { participants.contains($0.id) }.map(\.name)
        return names.isEmpty ? "暂不邀请，可在创建后补充" : names.joined(separator: "、")
    }

    init(onCreated: (@escaping (Meeting) -> Void)? = nil) {
        self.onCreated = onCreated
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("会议信息") {
                    TextField("会议主题", text: $title)
                    DatePicker("开始时间", selection: $start, in: Date()...)
                    Picker("时长", selection: $duration) {
                        Text("15 分钟").tag(15)
                        Text("30 分钟").tag(30)
                        Text("60 分钟").tag(60)
                        Text("90 分钟").tag(90)
                    }
                }
                Section("安全与可见范围") {
                    Picker("可见范围", selection: $visibility) {
                        Text("企业公开").tag("public")
                        Text("仅受邀成员").tag("private")
                    }
                    SecureField("会议密码（至少 4 位，可留空）", text: $password)
                    Text(visibility == "private"
                         ? "非公开会议不会出现在公开列表；可凭密码或邀请加入。"
                         : "设置密码后，非主持人加入时仍需输入密码。")
                        .font(.caption).foregroundStyle(WTheme.muted)
                }
                Section("受邀成员 · \(participants.count)") {
                    Button("选择成员") { showMembers = true }
                    Text(selectedNames).font(.caption).foregroundStyle(WTheme.muted)
                    if visibility == "private" && participants.isEmpty {
                        Text("私密会议至少选择一位受邀成员，否则只有主持人能加入。")
                            .font(.caption2).foregroundStyle(WTheme.danger)
                    }
                }
            }
            .navigationTitle("预约会议")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(busy ? "创建中…" : "创建") { Task { await create() } }
                        .disabled(busy || title.trimmingCharacters(in: .whitespaces).isEmpty || (!password.isEmpty && password.count < 4) || (visibility == "private" && participants.isEmpty))
                }
            }
            .sheet(isPresented: $showMembers) {
                MeetingMemberPicker(selected: $participants, title: "邀请成员")
            }
        }
    }

    private func create() async {
        busy = true
        defer { busy = false }
        let titleValue = title.trimmingCharacters(in: .whitespacesAndNewlines)
        do {
            let response: MeetingResponse = try await APIClient.shared.post("/api/meetings", body: MeetingCreateRequest(
                title: titleValue,
                start: ISO.string(start),
                duration: duration,
                participants: Array(participants),
                password: password,
                visibility: visibility
            ))
            await state.refresh(silent: true)
            dismiss()
            onCreated?(response.meeting)
        } catch { state.report(error) }
    }
}

private struct MeetingCreateRequest: Encodable {
    let title: String
    let start: String
    let duration: Int
    let participants: [String]
    let password: String
    let visibility: String
}

private struct MeetingInviteView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    let meeting: Meeting
    @State private var selected: Set<String> = []
    @State private var busy = false

    private var candidates: [User] {
        (state.bootstrap?.users ?? []).filter {
            $0.role != "bot" && $0.id != state.me?.id && !(meeting.participants?.contains($0.id) == true)
        }
    }

    var body: some View {
        NavigationStack {
            List {
                if candidates.isEmpty {
                    EmptyStateView(title: "没有可邀请的成员", detail: "其他成员已经在参会名单中")
                }
                ForEach(candidates) { user in
                    Button {
                        if selected.contains(user.id) { selected.remove(user.id) } else { selected.insert(user.id) }
                    } label: {
                        HStack(spacing: 11) {
                            AvatarView(name: user.name, url: APIClient.shared.fileURL(user.avatarUrl), size: 36)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(user.name).font(.subheadline.weight(.semibold))
                                Text(user.title ?? "成员").font(.caption).foregroundStyle(WTheme.muted)
                            }
                            Spacer()
                            Image(systemName: selected.contains(user.id) ? "checkmark.circle.fill" : "circle")
                                .foregroundStyle(selected.contains(user.id) ? WTheme.acid : WTheme.faint)
                        }
                    }
                    .buttonStyle(.plain)
                }
            }
            .navigationTitle("邀请成员")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(busy ? "发送中…" : "发送邀请") { Task { await invite() } }
                        .disabled(busy || selected.isEmpty)
                }
            }
        }
    }

    private func invite() async {
        busy = true
        defer { busy = false }
        do {
            _ = try await OAService.json("POST", "/api/meetings/\(meeting.id)/invite", body: ["userIds": Array(selected)])
            state.toast = ToastMessage(text: "邀请已发送", kind: .success)
            await state.refresh(silent: true)
            dismiss()
        } catch { state.report(error) }
    }
}

private struct MeetingMemberPicker: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    @Binding var selected: Set<String>
    let title: String
    @State private var query = ""

    private var users: [User] {
        let list = (state.bootstrap?.users ?? []).filter { $0.role != "bot" && $0.id != state.me?.id }
        guard !query.isEmpty else { return list }
        return list.filter { $0.name.localizedCaseInsensitiveContains(query) || ($0.title ?? "").localizedCaseInsensitiveContains(query) }
    }

    var body: some View {
        NavigationStack {
            List(users) { user in
                Button {
                    if selected.contains(user.id) { selected.remove(user.id) } else { selected.insert(user.id) }
                } label: {
                    HStack {
                        AvatarView(name: user.name, url: APIClient.shared.fileURL(user.avatarUrl), size: 36)
                        Text(user.name)
                        Spacer()
                        Image(systemName: selected.contains(user.id) ? "checkmark.circle.fill" : "circle")
                    }
                }
                .buttonStyle(.plain)
            }
            .searchable(text: $query, prompt: "搜索成员")
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("完成") { dismiss() } } }
        }
    }
}

/// 会议房间仍使用完整 WebRTC 页面；会议列表、创建、邀请与加入均为原生。
struct MeetingRoomView: View {
    let meetingId: String
    var body: some View {
        ModuleWebView(module: .meetings, detailId: meetingId)
            .navigationTitle("会议房间")
            .navigationBarTitleDisplayMode(.inline)
            .ignoresSafeArea(edges: .bottom)
    }
}
