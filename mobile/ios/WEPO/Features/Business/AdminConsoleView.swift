import SwiftUI
import UIKit
import UniformTypeIdentifiers

struct AdminConsoleView: View {
    @EnvironmentObject private var state: AppState
    @State private var tab: AdminTab = .overview
    @State private var base: BusinessBootstrap?
    @State private var stats: AdminStats?
    @State private var loading = false
    @State private var approvingAll = false
    @State private var showApproveAllConfirmation = false

    enum AdminTab: String, CaseIterable, Identifiable {
        case overview, members, org, audit, register, ding, release
        var id: String { rawValue }
        var title: String {
            switch self {
            case .overview: return "概览"
            case .members: return "成员"
            case .org: return "组织"
            case .audit: return "审计日志"
            case .register: return "注册链接"
            case .ding: return "DING 音频"
            case .release: return "版本"
            }
        }
    }

    private var isAdmin: Bool { state.me?.role == "admin" }
    private var hasAccess: Bool { ["admin", "exec"].contains(state.me?.role) }
    private var members: [BusinessMember] {
        if let users = base?.users { return users.filter { $0.role != "bot" } }
        return (state.bootstrap?.users ?? []).map(BusinessMember.init).filter { $0.role != "bot" }
    }
    private var departments: [Department] { base?.departments ?? state.bootstrap?.departments ?? [] }

    var body: some View {
        Group {
            if !hasAccess {
                VStack(spacing: 14) {
                    Image(systemName: "lock.shield").font(.system(size: 42)).foregroundStyle(WTheme.muted)
                    EmptyStateView(title: "没有访问权限", detail: "仅平台管理员与高管可访问管理后台")
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        BusinessPageHeader(
                            eyebrow: "13 / ADMIN",
                            title: "管理后台",
                            detail: "组织、成员、权限、审计与安全工具。所有管理操作由服务端写入审计日志。",
                            trailing: isAdmin ? "ADMIN" : "EXEC"
                        )
                        tabBar
                        if loading && base == nil { BusinessLoadingRow() }
                        switch tab {
                        case .overview: overview
                        case .members: AdminMembersSection(members: members, departments: departments, canWrite: isAdmin, onChanged: { Task { await reload() } })
                        case .org: AdminOrgSection(members: members, departments: departments, canWrite: isAdmin, onChanged: { Task { await reload() } })
                        case .audit: AdminAuditSection(members: members)
                        case .register: if isAdmin { AdminRegisterSection(departments: departments) } else { noPermission }
                        case .ding: AdminDingAudioSection(members: members)
                        case .release: AdminReleaseSection(canWrite: hasAccess)
                        }
                    }
                    .padding(.bottom, 30)
                }
                .refreshable { await reload() }
            }
        }
        .background(WTheme.paper)
        .navigationTitle("管理后台")
        .navigationBarTitleDisplayMode(.inline)
        .task { if hasAccess { await reload() } }
        .alert("一键通过全部待办？", isPresented: $showApproveAllConfirmation) {
            Button("取消", role: .cancel) {}
            Button(approvingAll ? "处理中…" : "确认全部通过", role: .destructive) {
                Task { await approveAllPending() }
            }
            .disabled(approvingAll)
        } message: {
            Text("将以管理员权限逐节点通过全部待审批审批与公文，并写入审计日志。此操作不可撤销。")
        }
        .onChange(of: tab) { _, next in
            guard next == .overview else { return }
            Task { await loadStats() }
        }
    }

    private var tabBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 7) {
                ForEach(AdminTab.allCases.filter { $0 != .register || isAdmin }) { item in
                    Button { tab = item } label: {
                        Text(item.title.localized)
                            .font(.system(size: 12, weight: .bold))
                            .padding(.horizontal, 13)
                            .frame(minHeight: 36)
                            .foregroundStyle(tab == item ? WTheme.onAcid : WTheme.muted)
                            .background(tab == item ? WTheme.acid : WTheme.panel, in: Capsule())
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, WTheme.horizontal)
        }
    }

    private var noPermission: some View {
        EmptyStateView(title: "仅管理员可管理注册链接", detail: "高管可查看审计、组织与版本信息")
    }

    private var overview: some View {
        VStack(alignment: .leading, spacing: 14) {
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 145), spacing: 9)], spacing: 9) {
                BusinessMetric(value: "\(stats?.users ?? members.count)", label: "成员总数")
                BusinessMetric(value: "\(stats?.conversations ?? base?.conversations?.count ?? 0)", label: "会话总数")
                BusinessMetric(value: "\((stats?.pendingApprovals ?? 0) + (stats?.pendingDocuments ?? 0))", label: "待处理事项")
                BusinessMetric(value: BusinessFormat.bytes(stats?.storage ?? base?.drive?.reduce(0) { $0 + ($1.size ?? 0) }), label: "存储占用")
            }
            .padding(.horizontal, WTheme.horizontal)

            if isAdmin {
                Button {
                    showApproveAllConfirmation = true
                } label: {
                    HStack(spacing: 11) {
                        Image(systemName: "checkmark.shield.fill").font(.system(size: 20))
                        VStack(alignment: .leading, spacing: 3) {
                            Text(approvingAll ? "正在一键处理…" : "一键通过全部待办")
                                .font(.system(size: 14, weight: .bold))
                            Text("管理员最高权限 · 全部审批与公文")
                                .font(.caption2).foregroundStyle(WTheme.muted)
                        }
                        Spacer()
                        if approvingAll { ProgressView().controlSize(.small) }
                    }
                    .padding(14)
                    .background(WTheme.danger.opacity(0.10), in: RoundedRectangle(cornerRadius: 16))
                    .overlay(RoundedRectangle(cornerRadius: 16).stroke(WTheme.danger.opacity(0.28)))
                }
                .buttonStyle(.plain)
                .disabled(approvingAll)
                .padding(.horizontal, WTheme.horizontal)
            }

            BusinessCard {
                Text("部门人员分布").font(.headline)
                ForEach(Array(departments.enumerated()), id: \.element.id) { index, dept in
                    let count = members.filter { $0.deptId == dept.id }.count
                    VStack(alignment: .leading, spacing: 5) {
                        HStack {
                            Text(dept.name).font(.caption)
                            Spacer()
                            Text("\(count)").font(.caption.monospaced()).foregroundStyle(WTheme.muted)
                        }
                        GeometryReader { proxy in
                            Capsule().fill(WTheme.line)
                            Capsule().fill(index == 0 ? WTheme.acid : WTheme.ink)
                                .frame(width: max(4, proxy.size.width * CGFloat(count) / CGFloat(max(1, members.count))))
                        }
                        .frame(height: 5)
                    }
                    .padding(.top, 8)
                }
            }
            .padding(.horizontal, WTheme.horizontal)

            if let pending = base?.approvals?.filter({ $0.status == "pending" }), !pending.isEmpty {
                BusinessCard {
                    Text("待处理审批").font(.headline)
                    ForEach(pending.prefix(5)) { approval in
                        VStack(alignment: .leading, spacing: 3) {
                            Text(approval.title).font(.system(size: 13, weight: .semibold)).lineLimit(2)
                            Text("\(memberName(approval.applicantId)) · \(DateFormat.relative(approval.createdAt ?? ""))")
                                .font(.caption2).foregroundStyle(WTheme.muted)
                        }
                        .padding(.top, 8)
                    }
                }
                .padding(.horizontal, WTheme.horizontal)
            }

            if let logs = base?.auditLogs, !logs.isEmpty {
                BusinessCard {
                    Text("最近操作").font(.headline)
                    ForEach(logs.prefix(5)) { log in
                        VStack(alignment: .leading, spacing: 3) {
                            Text("\(log.action) · \(log.target)").font(.caption).lineLimit(2)
                            Text("\(memberName(log.userId)) · \(log.ip ?? "") · \(DateFormat.relative(log.createdAt ?? ""))")
                                .font(.caption2).foregroundStyle(WTheme.faint)
                        }
                        .padding(.top, 8)
                    }
                }
                .padding(.horizontal, WTheme.horizontal)
            }
        }
    }

    private func memberName(_ id: String?) -> String {
        guard let id else { return "未知" }
        return members.first { $0.id == id }?.name ?? id
    }

    private func reload() async {
        loading = true
        defer { loading = false }
        do {
            async let fresh = APIClient.shared.get("/api/bootstrap", as: BusinessBootstrap.self)
            async let statistics = APIClient.shared.get("/api/admin/stats", as: AdminStats.self)
            base = try await fresh
            stats = try? await statistics
        } catch { state.report(error) }
    }

    private func loadStats() async {
        stats = try? await APIClient.shared.get("/api/admin/stats")
    }

    private func approveAllPending() async {
        guard !approvingAll else { return }
        approvingAll = true
        defer { approvingAll = false }
        do {
            let result = try await OAService.json("POST", "/api/admin/approve-pending", body: [:])
            let approvals = result["approvals"] as? Int ?? 0
            let documents = result["documents"] as? Int ?? 0
            BusinessFeedback.success(state, "已通过 \(approvals) 个审批节点、\(documents) 个公文节点")
            await reload()
            await state.refresh(silent: true)
        } catch { state.report(error) }
    }
}

// MARK: - 成员、配额与冻结

private struct AdminMembersSection: View {
    @EnvironmentObject private var state: AppState
    let members: [BusinessMember]
    let departments: [Department]
    let canWrite: Bool
    let onChanged: () -> Void
    @State private var query = ""
    @State private var showCreate = false

    private var filtered: [BusinessMember] {
        let keyword = query.trimmingCharacters(in: .whitespaces)
        guard !keyword.isEmpty else { return members }
        return members.filter {
            ($0.name + ($0.title ?? "") + ($0.employeeNo ?? "")).localizedCaseInsensitiveContains(keyword)
        }
    }

    var body: some View {
        LazyVStack(spacing: 9) {
            HStack(spacing: 10) {
                BusinessSearchField(text: $query, placeholder: "搜索姓名、职位或工号")
                if canWrite {
                    Button { showCreate = true } label: { Image(systemName: "person.badge.plus").font(.title3) }
                        .buttonStyle(.plain)
                        .accessibilityLabel("新增成员")
                }
            }
            .padding(.horizontal, WTheme.horizontal)
            Text(canWrite ? "点击成员可修改角色、存储配额、冻结状态与原因。" : "高管为只读权限；成员写操作仅管理员可执行。")
                .font(.caption2).foregroundStyle(WTheme.faint)
                .padding(.horizontal, WTheme.horizontal)
            if filtered.isEmpty { EmptyStateView(title: "没有找到成员") }
            ForEach(filtered) { member in
                Group {
                    if canWrite {
                        NavigationLink {
                            AdminMemberEditor(member: member, isSelf: member.id == state.me?.id, onSaved: onChanged)
                        } label: { memberCard(member) }
                    } else {
                        memberCard(member)
                    }
                }
                .buttonStyle(.plain)
                .padding(.horizontal, WTheme.horizontal)
            }
        }
        .sheet(isPresented: $showCreate) {
            AdminCreateUserView(departments: departments, onCreated: onChanged)
                .environmentObject(state)
        }
    }

    private func memberCard(_ member: BusinessMember) -> some View {
        BusinessCard {
            VStack(spacing: 8) {
                BusinessMemberRow(
                    member: member,
                    department: departments.first { $0.id == member.deptId }?.name,
                    trailing: member.employeeNo
                )
                HStack(spacing: 8) {
                    BusinessBadge(text: BusinessFormat.role(member.role), tone: .accent)
                    if member.status == "frozen" { BusinessBadge(text: "冻结", tone: .danger) }
                    Spacer()
                    Text("存储 \(BusinessFormat.gib(member.storageUsed)) / \(BusinessFormat.gib(member.storageQuota)) GiB")
                        .font(.system(size: 9, design: .monospaced)).foregroundStyle(WTheme.muted)
                }
                if let reason = member.freezeReason, !reason.isEmpty {
                    Text(reason).font(.caption2).foregroundStyle(WTheme.danger).frame(maxWidth: .infinity, alignment: .leading)
                }
            }
        }
    }
}

private struct AdminCreateUserView: View {
    @EnvironmentObject private var state: AppState
    @Environment(\.dismiss) private var dismiss
    let departments: [Department]
    let onCreated: () -> Void
    @State private var name = ""
    @State private var title = "新成员"
    @State private var employeeNo = ""
    @State private var deptId = ""
    @State private var role = "employee"
    @State private var busy = false
    @State private var created: CreatedUserResponse?

    var body: some View {
        NavigationStack {
            Form {
                if let created {
                    Section("账号已创建") {
                        LabeledContent("用户名", value: created.user.username ?? "—")
                        LabeledContent("初始密码", value: created.initialPassword ?? "—")
                        Button("复制用户名和初始密码") {
                            UIPasteboard.general.string = "用户名：\(created.user.username ?? "")\n初始密码：\(created.initialPassword ?? "")"
                            BusinessFeedback.success(state, "账号信息已复制")
                        }
                        Text("请通过安全渠道交给成员，并提醒首次登录后修改密码。初始密码不会再次显示。")
                            .font(.caption).foregroundStyle(WTheme.muted)
                    }
                } else {
                    Section("成员信息") {
                        TextField("姓名", text: $name)
                        TextField("职位", text: $title)
                        TextField("工号（留空自动生成）", text: $employeeNo)
                        BusinessPickerField(label: "部门", selection: $deptId, options: departments.map { ($0.name, $0.id) })
                        BusinessPickerField(label: "角色", selection: $role, options: [
                            ("员工", "employee"), ("管理者", "manager"), ("高管", "exec"), ("管理员", "admin")
                        ])
                    }
                }
            }
            .navigationTitle(created == nil ? "新增成员" : "创建成功")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(created == nil ? "取消" : "完成") { dismiss() } }
                if created == nil {
                    ToolbarItem(placement: .confirmationAction) {
                        Button(busy ? "创建中…" : "创建") { Task { await create() } }
                            .disabled(busy || name.trimmingCharacters(in: .whitespaces).isEmpty || deptId.isEmpty)
                    }
                }
            }
            .task {
                if deptId.isEmpty { deptId = departments.first?.id ?? "" }
            }
        }
    }

    private func create() async {
        guard !busy else { return }
        busy = true
        defer { busy = false }
        var body: [String: Any] = [
            "name": name.trimmingCharacters(in: .whitespacesAndNewlines),
            "title": title.trimmingCharacters(in: .whitespacesAndNewlines),
            "deptId": deptId,
            "role": role
        ]
        if !employeeNo.trimmingCharacters(in: .whitespaces).isEmpty {
            body["employeeNo"] = employeeNo.trimmingCharacters(in: .whitespaces)
        }
        do {
            let response: CreatedUserResponse = try await APIClient.shared.post("/api/admin/users", body: BusinessAnyBody(body))
            created = response
            onCreated()
        } catch { state.report(error) }
    }
}

private struct AdminMemberEditor: View {
    @EnvironmentObject private var state: AppState
    @Environment(\.dismiss) private var dismiss
    let member: BusinessMember
    let isSelf: Bool
    let onSaved: () -> Void

    @State private var role: String
    @State private var status: String
    @State private var quota: String
    @State private var freezeReason: String
    @State private var busy = false
    @State private var confirmation: BusinessConfirmation?

    private var unlimitedRole: Bool { ["admin", "exec"].contains(role) }

    init(member: BusinessMember, isSelf: Bool, onSaved: @escaping () -> Void) {
        self.member = member
        self.isSelf = isSelf
        self.onSaved = onSaved
        _role = State(initialValue: member.role ?? "employee")
        _status = State(initialValue: member.status == "frozen" ? "frozen" : "active")
        _quota = State(initialValue: String(max(0, (member.storageQuota ?? 0) / 1024 / 1024 / 1024)))
        _freezeReason = State(initialValue: member.freezeReason ?? "")
    }

    var body: some View {
        Form {
            Section("成员") {
                LabeledContent("姓名", value: member.name)
                LabeledContent("工号", value: member.employeeNo ?? "—")
                LabeledContent("已用存储", value: "\(BusinessFormat.gib(member.storageUsed)) GiB")
            }
            Section("权限") {
                BusinessPickerField(label: "角色", selection: $role, options: [
                    ("员工", "employee"), ("管理者", "manager"), ("高管", "exec"), ("管理员", "admin")
                ])
                if isSelf { Text("不能冻结或降级当前登录的管理员。").font(.caption).foregroundStyle(WTheme.danger) }
            }
            Section("账号状态") {
                BusinessPickerField(label: "状态", selection: $status, options: [("在职", "active"), ("冻结", "frozen")])
                if status == "frozen" {
                    TextField("冻结原因（必填，最多 200 字）", text: $freezeReason, axis: .vertical)
                        .lineLimit(3...6)
                        .onChange(of: freezeReason) { _, next in
                            if next.count > 200 { freezeReason = String(next.prefix(200)) }
                        }
                }
            }
            Section("个人云盘上限") {
                WField(label: "上限（GiB，0 表示不可上传）", text: $quota, placeholder: "20", keyboard: .numberPad)
                    .disabled(unlimitedRole)
                if unlimitedRole { Text("管理员与高管不限制容量，服务端忽略普通配额限制。").font(.caption2).foregroundStyle(WTheme.muted) }
                if let used = member.storageUsed, used > (Int64(quota) ?? 0) * 1024 * 1024 * 1024 {
                    Text("新上限不能低于现有用量 \(BusinessFormat.gib(used)) GiB。").font(.caption2).foregroundStyle(WTheme.danger)
                }
            }
            Section {
                WButton(title: busy ? "保存中…" : "保存管理变更", enabled: !busy && !isSelf) { requestSave() }
            }
        }
        .navigationTitle("成员管理")
        .navigationBarTitleDisplayMode(.inline)
        .businessConfirmation($confirmation)
    }

    private func requestSave() {
        let reason = freezeReason.trimmingCharacters(in: .whitespacesAndNewlines)
        if status == "frozen" && reason.isEmpty {
            state.toast = ToastMessage(text: "请填写冻结原因，原因会展示给该成员", kind: .error)
            return
        }
        let gib = Int64(quota.trimmingCharacters(in: .whitespaces)) ?? -1
        if !unlimitedRole && (gib < 0 || gib > 15360) {
            state.toast = ToastMessage(text: "请输入 0～15360 之间的整数 GiB", kind: .error)
            return
        }
        if let used = member.storageUsed, !unlimitedRole, gib >= 0, used > gib * 1024 * 1024 * 1024 {
            state.toast = ToastMessage(text: "存储上限不能低于现有用量", kind: .error)
            return
        }
        let needsConfirm = ["admin", "exec"].contains(role) || status == "frozen"
        if needsConfirm {
            confirmation = BusinessConfirmation(
                title: status == "frozen" ? "确认冻结 \(member.name)？" : "确认调整 \(member.name) 的权限？",
                message: status == "frozen"
                    ? "冻结后对方仍可登录，但会看到冻结原因并收到实时状态提醒。"
                    : (role == "admin" ? "管理员可管理成员、部门、注册链接并发布版本，请确认授权范围。" : "高管可查看管理后台、审计日志及全部审批和公文。"),
                confirmTitle: status == "frozen" ? "确认冻结" : "确认保存",
                destructive: status == "frozen",
                action: { Task { await save(reason: reason, gib: gib) } }
            )
        } else {
            Task { await save(reason: reason, gib: gib) }
        }
    }

    private func save(reason: String, gib: Int64) async {
        busy = true
        defer { busy = false }
        var body: [String: Any] = ["role": role, "status": status]
        if status == "frozen" { body["freezeReason"] = reason }
        if !unlimitedRole { body["storageQuota"] = gib * 1024 * 1024 * 1024 }
        do {
            let _: UserResponse = try await APIClient.shared.patch("/api/admin/users/\(member.id)", body: BusinessAnyBody(body))
            BusinessFeedback.success(state, "成员资料与权限已更新")
            onSaved()
            await state.refresh(silent: true)
            dismiss()
        } catch { state.report(error) }
    }
}

private struct UserResponse: Codable { let user: BusinessMember }

// MARK: - 部门

private struct AdminOrgSection: View {
    @EnvironmentObject private var state: AppState
    let members: [BusinessMember]
    let departments: [Department]
    let canWrite: Bool
    let onChanged: () -> Void
    @State private var query = ""
    @State private var editing: Department?
    @State private var creating = false
    @State private var confirmation: BusinessConfirmation?

    private var filtered: [Department] {
        let keyword = query.trimmingCharacters(in: .whitespaces)
        guard !keyword.isEmpty else { return departments }
        return departments.filter { dept in
            let leader = members.first { $0.id == dept.leaderId }?.name ?? ""
            return dept.name.localizedCaseInsensitiveContains(keyword) || leader.localizedCaseInsensitiveContains(keyword)
        }
    }

    var body: some View {
        LazyVStack(spacing: 9) {
            HStack {
                BusinessSearchField(text: $query, placeholder: "搜索部门或负责人")
                if canWrite {
                    Button { creating = true } label: { Image(systemName: "plus.circle.fill").font(.title2) }
                        .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, WTheme.horizontal)

            ForEach(filtered) { dept in
                BusinessCard {
                    VStack(spacing: 9) {
                        HStack {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(dept.name).font(.system(size: 15, weight: .bold))
                                Text("负责人 \(members.first { $0.id == dept.leaderId }?.name ?? "未指定") · \(members.filter { $0.deptId == dept.id }.count) 人")
                                    .font(.caption).foregroundStyle(WTheme.muted)
                            }
                            Spacer()
                            Text("独立部门").font(.caption2).foregroundStyle(WTheme.faint)
                        }
                        if canWrite {
                            HStack {
                                Button("编辑") { editing = dept }.font(.caption)
                                Spacer()
                                Button("删除", role: .destructive) { requestDelete(dept) }.font(.caption).foregroundStyle(WTheme.danger)
                            }
                        }
                    }
                }
                .padding(.horizontal, WTheme.horizontal)
            }

            SectionHeading(title: "角色分布")
            BusinessCard {
                ForEach(["admin", "exec", "manager", "employee"], id: \.self) { role in
                    HStack {
                        Text(BusinessFormat.role(role)).font(.caption)
                        Spacer()
                        Text("\(members.filter { $0.role == role }.count)").font(.caption.monospaced())
                    }
                    .padding(.vertical, 3)
                }
                HStack {
                    Text("在线成员").font(.caption)
                    Spacer()
                    Text("\(members.filter { $0.online == true }.count)").font(.caption.monospaced())
                }
                .padding(.vertical, 3)
            }
            .padding(.horizontal, WTheme.horizontal)
        }
        .sheet(isPresented: $creating) {
            AdminDepartmentEditor(department: nil, members: members, onSaved: onChanged).environmentObject(state)
        }
        .sheet(item: $editing) { dept in
            AdminDepartmentEditor(department: dept, members: members, onSaved: onChanged).environmentObject(state)
        }
        .businessConfirmation($confirmation)
    }

    private func requestDelete(_ dept: Department) {
        confirmation = BusinessConfirmation(
            title: "删除部门「\(dept.name)」？",
            message: "只有部门下没有成员和下级部门时才能删除。删除后不可恢复，需要时可重新创建同名部门。",
            confirmTitle: "确认删除",
            destructive: true,
            action: {
                Task {
                    do {
                        let _: SimpleResult = try await APIClient.shared.delete("/api/admin/departments/\(dept.id)")
                        BusinessFeedback.success(state, "部门已删除")
                        onChanged()
                    } catch { state.report(error) }
                }
            }
        )
    }
}

private struct AdminDepartmentEditor: View {
    @EnvironmentObject private var state: AppState
    @Environment(\.dismiss) private var dismiss
    let department: Department?
    let members: [BusinessMember]
    let onSaved: () -> Void
    @State private var name = ""
    @State private var leaderId = ""
    @State private var busy = false

    var body: some View {
        NavigationStack {
            Form {
                Section("部门信息") {
                    WField(label: "部门名称", text: $name, placeholder: "例如：项目管理部")
                    LabeledContent("组织关系", value: "独立部门（平行组织）")
                    BusinessPickerField(label: "负责人", selection: $leaderId, options: [("未指定", "")] + members.map { ($0.name + " · " + ($0.title ?? ""), $0.id) })
                }
            }
            .navigationTitle(department == nil ? "新增部门" : "编辑部门")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(busy ? "保存中…" : "保存") { Task { await save() } }
                        .disabled(busy || name.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
            .onAppear {
                guard name.isEmpty else { return }
                name = department?.name ?? ""
                leaderId = department?.leaderId ?? ""
            }
        }
    }

    private func save() async {
        busy = true
        defer { busy = false }
        let trimmed = name.trimmingCharacters(in: .whitespaces)
        do {
            if let department {
                let body: [String: Any] = ["name": trimmed, "parentId": "", "leaderId": leaderId]
                let _: DepartmentResponse = try await APIClient.shared.patch("/api/admin/departments/\(department.id)", body: BusinessAnyBody(body))
            } else {
                let body: [String: Any] = ["name": trimmed, "parentId": "", "leaderId": leaderId]
                let created: DepartmentResponse = try await APIClient.shared.post("/api/admin/departments", body: BusinessAnyBody(body))
                // 服务端新增部门时先重置负责人；创建后补一次 PATCH，完整保留表单选择。
                if !leaderId.isEmpty {
                    let update: [String: Any] = ["name": trimmed, "parentId": "", "leaderId": leaderId]
                    let _: DepartmentResponse = try await APIClient.shared.patch("/api/admin/departments/\(created.department.id)", body: BusinessAnyBody(update))
                }
            }
            BusinessFeedback.success(state, "部门已保存")
            onSaved()
            await state.refresh(silent: true)
            dismiss()
        } catch { state.report(error) }
    }
}

// MARK: - 审计与 CSV

private struct AdminAuditSection: View {
    @EnvironmentObject private var state: AppState
    let members: [BusinessMember]
    @State private var query = ""
    @State private var logs: [AuditLog] = []
    @State private var total = 0
    @State private var loading = false
    @State private var exporting = false
    @State private var shareItem: ShareItem?

    var body: some View {
        LazyVStack(spacing: 9) {
            HStack {
                BusinessSearchField(text: $query, placeholder: "搜索操作人、动作、对象或 IP")
                Button { Task { await exportCSV() } } label: {
                    Image(systemName: "square.and.arrow.up").font(.title3)
                }
                .disabled(exporting)
                .buttonStyle(.plain)
            }
            .padding(.horizontal, WTheme.horizontal)
            HStack {
                Text(loading ? "搜索中…" : "共 \(total) 条").font(.caption2).foregroundStyle(WTheme.muted)
                Spacer()
                if exporting { ProgressView().controlSize(.small) }
                Text("导出当前筛选结果").font(.caption2).foregroundStyle(WTheme.faint)
            }
            .padding(.horizontal, WTheme.horizontal)

            if logs.isEmpty && !loading { EmptyStateView(title: "暂无审计日志", detail: "更换关键词或稍后重试") }
            ForEach(logs) { log in
                BusinessCard {
                    VStack(alignment: .leading, spacing: 5) {
                        HStack {
                            BusinessBadge(text: log.action, tone: .accent)
                            Spacer()
                            Text(BusinessDate.dateTime(log.createdAt)).font(.system(size: 9, design: .monospaced)).foregroundStyle(WTheme.faint)
                        }
                        Text(log.target).font(.system(size: 13)).lineLimit(3)
                        Text("\(memberName(log.userId)) · \(log.ip ?? "—")").font(.caption2).foregroundStyle(WTheme.muted)
                    }
                }
                .padding(.horizontal, WTheme.horizontal)
            }
        }
        .task(id: query) {
            try? await Task.sleep(nanoseconds: 280_000_000)
            guard !Task.isCancelled else { return }
            await load()
        }
        .refreshable { await load() }
        .sheet(item: $shareItem) { item in ShareSheet(items: [item.url]) }
    }

    private func memberName(_ id: String?) -> String {
        guard let id else { return "未知" }
        return members.first { $0.id == id }?.name ?? id
    }

    private func encodedQuery() -> String {
        let allowed = CharacterSet(charactersIn: "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-._~")
        return query.addingPercentEncoding(withAllowedCharacters: allowed) ?? ""
    }

    private func load() async {
        let requestedQuery = query
        loading = true
        defer { if query == requestedQuery { loading = false } }
        do {
            let result: AuditLogResponse = try await APIClient.shared.get("/api/admin/audit?limit=200&q=\(encodedQuery())")
            guard query == requestedQuery, !Task.isCancelled else { return }
            logs = result.logs
            total = result.total
        } catch {
            guard query == requestedQuery, !Task.isCancelled else { return }
            state.report(error)
        }
    }

    private func exportCSV() async {
        exporting = true
        defer { exporting = false }
        do {
            let data = try await APIClient.shared.raw("GET", "/api/admin/audit/export?q=\(encodedQuery())")
            let prefix = String(decoding: data.prefix(16), as: UTF8.self)
            guard prefix.contains("时间") || prefix.hasPrefix("\u{FEFF}") || prefix.hasPrefix("\"") else {
                throw APIError.message("审计导出格式不正确")
            }
            let formatter = DateFormatter()
            formatter.dateFormat = "yyyy-MM-dd"
            let name = "wepo-audit-\(formatter.string(from: Date())).csv"
            let url = FileManager.default.temporaryDirectory.appendingPathComponent(name)
            try data.write(to: url, options: .atomic)
            shareItem = ShareItem(url: url)
            BusinessFeedback.success(state, "审计 CSV 已生成")
        } catch { state.report(error) }
    }
}

// MARK: - 注册链接

private struct AdminRegisterSection: View {
    @EnvironmentObject private var state: AppState
    let departments: [Department]
    @State private var links: [RegisterLink] = []
    @State private var loading = false
    @State private var deptId = ""
    @State private var name = ""
    @State private var title = ""
    @State private var hours = "24"
    @State private var uses = "1"
    @State private var busy = false
    @State private var confirmation: BusinessConfirmation?

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            BusinessCard {
                VStack(alignment: .leading, spacing: 12) {
                    Text("生成注册链接").font(.headline)
                    Text("成员可自助设置用户名与密码加入组织；默认仅员工角色，可预设姓名、部门和职位。")
                        .font(.caption).foregroundStyle(WTheme.muted)
                    WField(label: "预设姓名", text: $name, placeholder: "可选，填写后注册页锁定姓名")
                    BusinessPickerField(label: "预设部门", selection: $deptId, options: [("由成员自行选择", "")] + departments.map { ($0.name, $0.id) })
                    WField(label: "职位", text: $title, placeholder: "例如：产品经理")
                    BusinessPickerField(label: "有效期", selection: $hours, options: [
                        ("1 小时", "1"), ("24 小时", "24"), ("3 天", "72"), ("7 天", "168"), ("30 天", "720")
                    ])
                    BusinessPickerField(label: "可注册人数", selection: $uses, options: [
                        ("1 人（一次性）", "1"), ("5 人", "5"), ("10 人", "10"), ("50 人", "50")
                    ])
                    WButton(title: busy ? "正在生成…" : "生成并复制链接", icon: "link", enabled: !busy) { Task { await create() } }
                }
            }
            .padding(.horizontal, WTheme.horizontal)

            SectionHeading(title: "已生成链接", detail: "\(links.count) 条")
            if loading && links.isEmpty { BusinessLoadingRow() }
            if !loading && links.isEmpty { EmptyStateView(title: "暂无注册链接", detail: "生成链接后发送给成员即可注册") }
            ForEach(links) { link in
                BusinessCard {
                    VStack(alignment: .leading, spacing: 7) {
                        HStack {
                            BusinessBadge(text: BusinessFormat.linkStatus(link.status), tone: link.status == "active" ? .accent : (link.status == "revoked" ? .danger : .neutral))
                            Text("\(link.usedCount)/\(link.maxUses) 人").font(.caption2).foregroundStyle(WTheme.muted)
                            Spacer()
                            Text("有效至 \(BusinessDate.dateTime(link.expiresAt))").font(.caption2).foregroundStyle(WTheme.faint)
                        }
                        Text(link.url).font(.system(size: 9, design: .monospaced)).textSelection(.enabled)
                        Text("\(link.name?.isEmpty == false ? link.name! : "姓名自选") · \(departments.first { $0.id == link.deptId }?.name ?? "自选部门")\(link.title?.isEmpty == false ? " · \(link.title!)" : "")")
                            .font(.caption2).foregroundStyle(WTheme.muted)
                        HStack {
                            Button("复制") {
                                UIPasteboard.general.string = link.url
                                BusinessFeedback.success(state, "注册链接已复制")
                            }.font(.caption)
                            Spacer()
                            if link.status == "active" {
                                Button("撤销", role: .destructive) { requestRevoke(link) }
                                    .font(.caption).foregroundStyle(WTheme.danger)
                            }
                        }
                    }
                }
                .padding(.horizontal, WTheme.horizontal)
            }
        }
        .task { await load() }
        .refreshable { await load() }
        .businessConfirmation($confirmation)
    }

    private func load() async {
        loading = true
        defer { loading = false }
        do {
            let result: RegisterLinksResponse = try await APIClient.shared.get("/api/admin/register-links")
            links = result.links
        } catch { state.report(error) }
    }

    private func create() async {
        busy = true
        defer { busy = false }
        let body: [String: Any] = [
            "deptId": deptId,
            "name": name.trimmingCharacters(in: .whitespaces),
            "title": title.trimmingCharacters(in: .whitespaces),
            "expiresInHours": Int(hours) ?? 24,
            "maxUses": Int(uses) ?? 1
        ]
        do {
            let result: RegisterLinkResponse = try await APIClient.shared.post("/api/admin/register-links", body: BusinessAnyBody(body))
            links.insert(result.link, at: 0)
            UIPasteboard.general.string = result.link.url
            BusinessFeedback.success(state, "注册链接已生成并复制")
        } catch { state.report(error) }
    }

    private func requestRevoke(_ link: RegisterLink) {
        confirmation = BusinessConfirmation(
            title: "撤销这条注册链接？",
            message: "撤销后立即失效且不能恢复；如仍需邀请成员，请生成新链接。",
            confirmTitle: "确认撤销",
            destructive: true,
            action: {
                Task {
                    do {
                        let result: RegisterLinkResponse = try await APIClient.shared.post("/api/admin/register-links/\(link.id)/revoke")
                        if let index = links.firstIndex(where: { $0.id == link.id }) { links[index] = result.link }
                        BusinessFeedback.success(state, "链接已撤销")
                    } catch { state.report(error) }
                }
            }
        )
    }
}

// MARK: - DING 音频

private struct AdminDingAudioSection: View {
    @EnvironmentObject private var state: AppState
    let members: [BusinessMember]
    @State private var targetId = ""
    @State private var text = ""
    @State private var audioData: Data?
    @State private var audioName = ""
    @State private var showPicker = false
    @State private var busy = false

    var body: some View {
        BusinessCard {
            VStack(alignment: .leading, spacing: 12) {
                Text("发送 DING 语音").font(.headline)
                Text("向指定成员发送语音提醒。音频最大 10MB，支持服务端可识别的音频格式；接口限制每 10 分钟 30 次。")
                    .font(.caption).foregroundStyle(WTheme.muted)
                BusinessPickerField(label: "接收成员", selection: $targetId, options: members.map { ($0.name + " · " + ($0.title ?? ""), $0.id) })
                WField(label: "提醒文字（可选，最多 100 字）", text: $text, placeholder: "例如：请立即查看待办事项")
                Button { showPicker = true } label: {
                    HStack {
                        Image(systemName: "waveform.circle")
                        Text(audioData == nil ? "选择音频文件" : "\(audioName) · \(BusinessFormat.bytes(Int64(audioData?.count ?? 0)))")
                            .lineLimit(1)
                        Spacer()
                        Image(systemName: "folder")
                    }
                    .font(.system(size: 13, weight: .semibold))
                    .padding(13)
                    .background(WTheme.raised, in: RoundedRectangle(cornerRadius: 13))
                }
                .buttonStyle(.plain)
                if audioData?.count ?? 0 > 10 * 1024 * 1024 {
                    Text("音频超过 10MB，请重新选择。").font(.caption).foregroundStyle(WTheme.danger)
                }
                WButton(
                    title: busy ? "发送中…" : "发送 DING 语音",
                    icon: "bell.badge",
                    enabled: !busy && !targetId.isEmpty && audioData != nil && (audioData?.count ?? 0) <= 10 * 1024 * 1024
                ) { Task { await send() } }
            }
        }
        .padding(.horizontal, WTheme.horizontal)
        .onAppear { if targetId.isEmpty { targetId = members.first?.id ?? "" } }
        .sheet(isPresented: $showPicker) {
            AudioDocumentPicker { url in
                let scoped = url.startAccessingSecurityScopedResource()
                defer { if scoped { url.stopAccessingSecurityScopedResource() } }
                if let data = try? Data(contentsOf: url) {
                    audioData = data
                    audioName = url.lastPathComponent
                } else {
                    state.toast = ToastMessage(text: "无法读取所选音频", kind: .error)
                }
            }
        }
    }

    private func send() async {
        guard let data = audioData else { return }
        busy = true
        defer { busy = false }
        let ext = audioName.isEmpty ? "m4a" : audioName.split(separator: ".").last.map(String.init)?.lowercased() ?? "m4a"
        let mime: String
        switch ext {
        case "mp3": mime = "audio/mpeg"
        case "wav": mime = "audio/wav"
        case "aac": mime = "audio/aac"
        case "m4a", "mp4": mime = "audio/mp4"
        case "ogg": mime = "audio/ogg"
        default: mime = "audio/m4a"
        }
        let dataURL = "data:\(mime);base64,\(data.base64EncodedString())"
        let body: [String: Any] = ["to": targetId, "dataUrl": dataURL, "name": audioName, "text": String(text.prefix(100))]
        do {
            let _: DingAudioResult = try await APIClient.shared.post("/api/admin/ding/audio", body: BusinessAnyBody(body))
            BusinessFeedback.success(state, "DING 语音已发送")
            audioData = nil
            audioName = ""
            text = ""
        } catch { state.report(error) }
    }
}

private struct AudioDocumentPicker: UIViewControllerRepresentable {
    let onPicked: (URL) -> Void

    func makeUIViewController(context: Context) -> UIDocumentPickerViewController {
        let controller = UIDocumentPickerViewController(forOpeningContentTypes: [UTType.audio], asCopy: true)
        controller.allowsMultipleSelection = false
        controller.delegate = context.coordinator
        return controller
    }

    func updateUIViewController(_ uiViewController: UIDocumentPickerViewController, context: Context) {}

    func makeCoordinator() -> Coordinator { Coordinator(onPicked: onPicked) }

    final class Coordinator: NSObject, UIDocumentPickerDelegate {
        let onPicked: (URL) -> Void
        init(onPicked: @escaping (URL) -> Void) { self.onPicked = onPicked }
        func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
            if let url = urls.first { onPicked(url) }
        }
    }
}

// MARK: - Android 版本清单（不是 iOS 发布）

private struct AdminReleaseSection: View {
    @EnvironmentObject private var state: AppState
    let canWrite: Bool
    @State private var release: AppRelease?
    @State private var versionCode = "1"
    @State private var versionName = "1.0.0"
    @State private var apkUrl = "/downloads/wepo-android.apk"
    @State private var notes = ""
    @State private var minSupported = "1"
    @State private var force = false
    @State private var busy = false
    @State private var confirmation: BusinessConfirmation?

    private var iosVersion: String {
        Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0.0"
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            BusinessCard {
                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        Text("服务端 Android 版本").font(.headline)
                        Spacer()
                        BusinessBadge(text: "ANDROID", tone: .accent)
                    }
                    if let release {
                        LabeledContent("最新版本", value: "\(release.versionName ?? "—") (\(release.versionCode ?? 0))")
                        LabeledContent("最低支持版本号", value: "\(release.minSupportedVersionCode ?? 1)")
                        LabeledContent("强制更新", value: release.force == true ? "是" : "否")
                        LabeledContent("安装包大小", value: BusinessFormat.bytes(release.size))
                        LabeledContent("发布时间", value: BusinessDate.dateTime(release.publishedAt))
                        if let notes = release.notes, !notes.isEmpty { Text(notes).font(.caption).foregroundStyle(WTheme.muted) }
                        if let sha = release.sha256, !sha.isEmpty {
                            Text("SHA-256\n\(sha)").font(.system(size: 9, design: .monospaced)).foregroundStyle(WTheme.faint).textSelection(.enabled)
                        }
                    } else {
                        BusinessLoadingRow()
                    }
                    Text("当前 iOS 版本 \(iosVersion)。此接口只发布 Android APK 清单，不代表 iOS 版本已发布，也不会提交 App Store。")
                        .font(.caption2).foregroundStyle(WTheme.muted)
                }
            }
            .padding(.horizontal, WTheme.horizontal)

            if canWrite {
                BusinessCard {
                    VStack(alignment: .leading, spacing: 12) {
                        Text("发布 Android 版本清单").font(.headline)
                        HStack(spacing: 10) {
                            WField(label: "版本名", text: $versionName, placeholder: "1.0.0")
                            WField(label: "versionCode", text: $versionCode, placeholder: "1", keyboard: .numberPad)
                        }
                        WField(label: "最低支持 versionCode", text: $minSupported, keyboard: .numberPad)
                        WField(label: "APK 地址", text: $apkUrl, placeholder: "/downloads/wepo-android.apk")
                        TextField("更新说明", text: $notes, axis: .vertical).lineLimit(3...5)
                        Toggle("强制更新", isOn: $force)
                        WButton(title: busy ? "发布中…" : "确认发布 Android 版本", enabled: !busy) { requestPublish() }
                    }
                }
                .padding(.horizontal, WTheme.horizontal)
            }
        }
        .task { await load() }
        .refreshable { await load() }
        .businessConfirmation($confirmation)
    }

    private func load() async {
        release = try? await APIClient.shared.get("/api/app/version")
        guard let release else { return }
        versionCode = String(release.versionCode ?? 1)
        versionName = release.versionName ?? "1.0.0"
        apkUrl = release.apkUrl ?? "/downloads/wepo-android.apk"
        notes = release.notes ?? ""
        minSupported = String(release.minSupportedVersionCode ?? 1)
        force = release.force ?? false
    }

    private func requestPublish() {
        guard let code = Int(versionCode), code > 0, !versionName.trimmingCharacters(in: .whitespaces).isEmpty else {
            state.toast = ToastMessage(text: "请填写有效的版本名和正整数 versionCode", kind: .error)
            return
        }
        confirmation = BusinessConfirmation(
            title: "发布 Android \(versionName) (\(code))？",
            message: "发布后 Android 客户端会读取到新的版本清单。此操作不会发布 iOS 版本。",
            confirmTitle: "确认发布",
            action: { Task { await publish(code: code) } }
        )
    }

    private func publish(code: Int) async {
        busy = true
        defer { busy = false }
        let body: [String: Any] = [
            "versionCode": code,
            "versionName": versionName.trimmingCharacters(in: .whitespaces),
            "apkUrl": apkUrl.trimmingCharacters(in: .whitespaces),
            "notes": notes,
            "force": force,
            "minSupportedVersionCode": Int(minSupported) ?? 1
        ]
        do {
            let updated: AppRelease = try await APIClient.shared.post("/api/app/release", body: BusinessAnyBody(body))
            release = updated
            BusinessFeedback.success(state, "Android 版本清单已发布")
        } catch { state.report(error) }
    }
}
