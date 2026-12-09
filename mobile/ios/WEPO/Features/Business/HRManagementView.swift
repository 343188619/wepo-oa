import SwiftUI
import UIKit
import CoreFoundation

struct HRManagementView: View {
    @EnvironmentObject private var state: AppState
    @State private var members: [BusinessMember] = []
    @State private var departments: [Department] = []
    @State private var approvals: [Approval] = []
    @State private var loading = false
    @State private var query = ""
    @State private var tab: HRTab = .staff
    @State private var showOnboard = false
    @State private var lifecycleRequest: HRLifecycleRequest?

    enum HRTab: String, CaseIterable, Identifiable {
        case staff, departments, lifecycle, contracts
        var id: String { rawValue }
        var title: String {
            switch self {
            case .staff: return "员工档案"
            case .departments: return "部门"
            case .lifecycle: return "入转调离"
            case .contracts: return "合同"
            }
        }
    }

    private var visibleMembers: [BusinessMember] {
        let keyword = query.trimmingCharacters(in: .whitespaces)
        guard !keyword.isEmpty else { return members }
        return members.filter { member in
            let dept = departmentName(member.deptId)
            return [member.name, member.title ?? "", member.employeeNo ?? "", dept]
                .joined(separator: " ").localizedCaseInsensitiveContains(keyword)
        }
    }

    private var newHires: [BusinessMember] {
        let calendar = Calendar.current
        let now = Date()
        let start = calendar.date(byAdding: .month, value: -2, to: now) ?? now
        return members.filter { member in
            guard let join = BusinessDate.parse(member.joinDate) else { return false }
            // 滚动两个月而不是比较月份数字，避免 1 月漏掉上年 12 月入职。
            return join >= calendar.startOfDay(for: start) && join <= now
        }
    }

    private var expiring: [BusinessMember] {
        members.filter { member in
            guard let days = BusinessDate.days(to: contractEnd(member)) else { return false }
            return days >= 0 && days < 120
        }
    }

    private var canManageHR: Bool {
        guard let me = state.me else { return false }
        if ["admin", "exec"].contains(me.role) { return true }
        if me.title?.range(of: #"人事|人力资源|\bHR\b"#, options: [.regularExpression, .caseInsensitive]) != nil { return true }
        let dept = departmentName(me.deptId)
        return dept.range(of: "人事|人力资源", options: .regularExpression) != nil
    }

    private var isAdmin: Bool { state.me?.role == "admin" }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                BusinessPageHeader(
                    eyebrow: "14 / PEOPLE",
                    title: "人事管理",
                    detail: "员工档案、部门、合同与入转调离。人事异动经审批通过后自动同步组织档案。",
                    trailing: canManageHR ? "可办理" : "只读视图"
                )

                HStack(spacing: 9) {
                    BusinessMetric(value: "\(members.count)", label: "在职及离职成员")
                    BusinessMetric(value: "\(newHires.count)", label: "近两月入职")
                    BusinessMetric(value: "\(expiring.count)", label: "合同将到期")
                }
                .padding(.horizontal, WTheme.horizontal)

                Picker("人事模块", selection: $tab) {
                    ForEach(HRTab.allCases) { item in Text(item.title.localized).tag(item) }
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, WTheme.horizontal)

                BusinessSearchField(text: $query, placeholder: "搜索员工、职位、工号或部门")
                    .padding(.horizontal, WTheme.horizontal)

                if loading && members.isEmpty {
                    BusinessLoadingRow()
                } else {
                    switch tab {
                    case .staff: staffSection
                    case .departments: departmentSection
                    case .lifecycle: lifecycleSection
                    case .contracts: contractSection
                    }
                }
            }
            .padding(.bottom, 28)
        }
        .background(WTheme.paper)
        .navigationTitle("人事管理")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if isAdmin {
                ToolbarItem(placement: .topBarTrailing) {
                    Button { showOnboard = true } label: { Label("办理入职", systemImage: "person.badge.plus") }
                }
            }
        }
        .task { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $showOnboard) {
            HROnboardView(departments: departments) {
                Task { await load() }
            }
            .environmentObject(state)
        }
        .sheet(item: $lifecycleRequest) { request in
            HRLifecycleEditor(
                request: request,
                members: members,
                departments: departments,
                applicantName: state.me?.name ?? "",
                canManage: canManageHR
            ) {
                Task { await load() }
            }
            .environmentObject(state)
        }
    }

    private var staffSection: some View {
        LazyVStack(spacing: 9) {
            if visibleMembers.isEmpty {
                EmptyStateView(title: "没有找到员工", detail: "换个姓名、职位、工号或部门关键词")
            }
            ForEach(visibleMembers) { member in
                NavigationLink {
                    HRMemberDetailView(
                        member: member,
                        department: departmentName(member.deptId),
                        departments: departments,
                        canManageHR: canManageHR
                    ) { Task { await load() } }
                } label: {
                    BusinessMemberRow(
                        member: member,
                        department: departmentName(member.deptId),
                        trailing: BusinessDate.day(member.joinDate)
                    )
                    .padding(12)
                    .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 15))
                    .padding(.horizontal, WTheme.horizontal)
                }
                .buttonStyle(.plain)
            }
        }
    }

    private var departmentSection: some View {
        LazyVStack(spacing: 9) {
            if departments.isEmpty { EmptyStateView(title: "暂无部门", detail: "请联系管理员在管理后台创建部门") }
            ForEach(departments) { dept in
                let count = members.filter { $0.deptId == dept.id }.count
                let leader = members.first { $0.id == dept.leaderId }?.name ?? "未指定"
                BusinessCard {
                    HStack(spacing: 12) {
                        Image(systemName: "building.2.fill").foregroundStyle(WTheme.acid)
                        VStack(alignment: .leading, spacing: 4) {
                            Text(dept.name).font(.system(size: 15, weight: .bold))
                            Text("负责人 \(leader) · \(count) 名成员").font(.caption).foregroundStyle(WTheme.muted)
                        }
                        Spacer()
                        Text("\(dept.memberCount ?? count)")
                            .font(.system(size: 20, weight: .black, design: .rounded))
                            .foregroundStyle(WTheme.faint)
                    }
                }
                .padding(.horizontal, WTheme.horizontal)
            }
        }
    }

    private var lifecycleSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            if canManageHR {
                BusinessCard {
                    Text("办理入口").font(.headline)
                    Text("入职由管理员创建账号；转正、调岗调薪、合同续签和离职均生成人事审批单。")
                        .font(.caption).foregroundStyle(WTheme.muted)
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 130), spacing: 8)], spacing: 8) {
                        ForEach(["转正", "调岗调薪", "合同续签", "离职"], id: \.self) { kind in
                            Button {
                                lifecycleRequest = HRLifecycleRequest(kind: kind, userId: members.first?.id ?? "")
                            } label: {
                                Text(kind.localized).font(.system(size: 13, weight: .bold))
                                    .frame(maxWidth: .infinity).frame(minHeight: 42)
                                    .background(WTheme.raised, in: RoundedRectangle(cornerRadius: 12))
                            }
                            .buttonStyle(.plain)
                            .disabled(members.isEmpty)
                        }
                    }
                    .padding(.top, 4)
                }
                .padding(.horizontal, WTheme.horizontal)
            }

            SectionHeading(title: "近期人事异动", detail: "\(personnelApprovals.count) 条")
            if personnelApprovals.isEmpty {
                EmptyStateView(title: "暂无人事异动记录", detail: "提交人事审批后可在这里查看进度")
            }
            ForEach(personnelApprovals.prefix(20)) { approval in
                BusinessCard {
                    HStack(alignment: .top, spacing: 10) {
                        Image(systemName: "person.text.rectangle").foregroundStyle(WTheme.muted)
                        VStack(alignment: .leading, spacing: 4) {
                            Text(approval.title).font(.system(size: 14, weight: .semibold))
                            Text(BusinessFormat.approvalStatus(approval.status))
                                .font(.caption).foregroundStyle(WTheme.muted)
                        }
                        Spacer()
                        Text(DateFormat.relative(approval.createdAt ?? ""))
                            .font(.caption2).foregroundStyle(WTheme.faint)
                    }
                }
                .padding(.horizontal, WTheme.horizontal)
            }
        }
    }

    private var contractSection: some View {
        LazyVStack(spacing: 9) {
            Text("未单独保存合同到期日的成员，按入职日期起三年估算；已保存的合同日期优先。")
                .font(.caption2).foregroundStyle(WTheme.faint)
                .padding(.horizontal, WTheme.horizontal)
            ForEach(visibleMembers) { member in
                let end = contractEnd(member)
                let days = BusinessDate.days(to: end)
                NavigationLink {
                    HRMemberDetailView(
                        member: member,
                        department: departmentName(member.deptId),
                        departments: departments,
                        canManageHR: canManageHR
                    ) { Task { await load() } }
                } label: {
                    BusinessCard {
                        HStack(spacing: 10) {
                            AvatarView(name: member.name, url: APIClient.shared.fileURL(member.avatarUrl), size: 34)
                            VStack(alignment: .leading, spacing: 3) {
                                Text(member.name).font(.system(size: 14, weight: .semibold))
                                Text("固定期限 · 3 年 · 入职 \(BusinessDate.day(member.joinDate))")
                                    .font(.caption2).foregroundStyle(WTheme.muted)
                            }
                            Spacer()
                            VStack(alignment: .trailing, spacing: 4) {
                                Text(BusinessDate.day(end)).font(.caption.monospaced())
                                Text(daysText(days)).font(.caption2)
                                    .foregroundStyle((days ?? 0) < 90 ? WTheme.danger : WTheme.muted)
                            }
                        }
                    }
                    .padding(.horizontal, WTheme.horizontal)
                }
                .buttonStyle(.plain)
            }
        }
    }

    private var personnelApprovals: [Approval] {
        approvals.filter { $0.type == "人事" }
    }

    private func contractEnd(_ member: BusinessMember) -> String? {
        if let stored = member.contractEnd, !stored.isEmpty { return stored }
        let start = BusinessDate.parse(member.joinDate) ?? Date()
        let end = Calendar.current.date(byAdding: .year, value: 3, to: start) ?? start
        return BusinessDate.dayString(end)
    }

    private func daysText(_ days: Int?) -> String {
        guard let days else { return "日期未知" }
        return days > 0 ? "剩余 \(days) 天" : "已到期"
    }

    private func departmentName(_ id: String?) -> String {
        guard let id else { return "" }
        return departments.first { $0.id == id }?.name ?? ""
    }

    private func load() async {
        loading = true
        defer { loading = false }
        if members.isEmpty {
            // 先用共享数据呈现；随后业务 bootstrap 会补齐 joinDate/contractEnd 等字段。
            members = (state.bootstrap?.users ?? []).map(BusinessMember.init)
            departments = state.bootstrap?.departments ?? []
            approvals = state.bootstrap?.approvals ?? []
        }
        do {
            let fresh: BusinessBootstrap = try await APIClient.shared.get("/api/bootstrap")
            members = fresh.users.filter { $0.role != "bot" }
            departments = fresh.departments
            approvals = fresh.approvals ?? []
        } catch {
            if members.isEmpty { state.report(error) }
        }
    }
}

struct HRLifecycleRequest: Identifiable {
    let id = UUID()
    let kind: String
    let userId: String
}

private struct HRLifecycleEditor: View {
    @EnvironmentObject private var state: AppState
    @Environment(\.dismiss) private var dismiss
    let request: HRLifecycleRequest
    let members: [BusinessMember]
    let departments: [Department]
    let applicantName: String
    let canManage: Bool
    let onSubmitted: () -> Void

    @State private var kind: String
    @State private var userId: String
    @State private var reason = ""
    @State private var targetDept = ""
    @State private var targetTitle = ""
    @State private var effectiveAt: Date
    @State private var contractEnd: Date
    @State private var busy = false

    private let kinds = ["转正", "调岗调薪", "离职", "合同续签"]

    init(request: HRLifecycleRequest, members: [BusinessMember], departments: [Department], applicantName: String, canManage: Bool, onSubmitted: @escaping () -> Void) {
        self.request = request
        self.members = members
        self.departments = departments
        self.applicantName = applicantName
        self.canManage = canManage
        self.onSubmitted = onSubmitted
        _kind = State(initialValue: request.kind)
        _userId = State(initialValue: request.userId)
        let selected = members.first { $0.id == request.userId } ?? members.first
        _targetDept = State(initialValue: selected?.deptId ?? "")
        _targetTitle = State(initialValue: selected?.title ?? "")
        _effectiveAt = State(initialValue: Date())
        let end = BusinessDate.parse(BusinessDate.defaultContractDate(joinDate: selected?.joinDate)) ?? Date()
        _contractEnd = State(initialValue: end)
    }

    private var selectedMember: BusinessMember? { members.first { $0.id == userId } }

    var body: some View {
        NavigationStack {
            Form {
                Section("员工与事项") {
                    BusinessPickerField(label: "员工", selection: $userId, options: members.map { ($0.name + " · " + ($0.title ?? ""), $0.id) })
                    BusinessPickerField(label: "事项", selection: $kind, options: kinds.map { ($0, $0) })
                }
                if kind == "调岗调薪" {
                    Section("调岗信息") {
                        BusinessPickerField(label: "目标部门", selection: $targetDept, options: [("保持当前部门", "")] + departments.map { ($0.name, $0.id) })
                        WField(label: "新职位", text: $targetTitle, placeholder: "例如：基础设施负责人")
                    }
                }
                if kind == "合同续签" {
                    Section("合同") {
                        DatePicker("新合同到期日", selection: $contractEnd, displayedComponents: .date)
                    }
                }
                Section("生效与说明") {
                    DatePicker("生效日期", selection: $effectiveAt, in: ...Date(), displayedComponents: .date)
                    Text("当前流程在审批通过后立即执行，因此生效日期不能晚于今天。")
                        .font(.caption2).foregroundStyle(WTheme.muted)
                    TextField("原因、交接安排或说明", text: $reason, axis: .vertical).lineLimit(3...6)
                }
                if kind == "离职" {
                    Text("全部审批通过后将冻结账号并使该成员的登录会话失效；提交前请确认已完成工作交接。")
                        .font(.caption).foregroundStyle(WTheme.danger)
                }
                if !canManage {
                    Text("当前账号没有 HR 异动发起权限，服务端也会拒绝提交。")
                        .font(.caption).foregroundStyle(WTheme.danger)
                }
            }
            .navigationTitle("\(kind)流程")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(busy ? "提交中…" : "提交审批") { Task { await submit() } }
                        .disabled(busy || !canManage || userId.isEmpty)
                }
            }
            .onChange(of: userId) { _, next in
                guard let member = members.first(where: { $0.id == next }) else { return }
                targetDept = member.deptId ?? ""
                targetTitle = member.title ?? ""
                if kind == "合同续签" { resetContractEnd(for: member) }
            }
            .onChange(of: kind) { _, next in
                if next == "合同续签", let member = selectedMember { resetContractEnd(for: member) }
            }
        }
    }

    private func resetContractEnd(for member: BusinessMember) {
        contractEnd = BusinessDate.parse(BusinessDate.defaultContractDate(joinDate: member.joinDate)) ?? Date()
    }

    private func submit() async {
        guard let member = selectedMember else { return }
        let today = BusinessDate.dayString(Date())
        if BusinessDate.dayString(effectiveAt) > today {
            state.toast = ToastMessage(text: "生效日期不能晚于今天；未来生效需等待服务端支持定时执行", kind: .error)
            return
        }
        if kind == "调岗调薪" && targetDept.isEmpty && targetTitle.trimmingCharacters(in: .whitespaces).isEmpty {
            state.toast = ToastMessage(text: "请填写目标部门或新职位", kind: .error)
            return
        }
        busy = true
        defer { busy = false }
        let deptName = departments.first { $0.id == targetDept }?.name ?? ""
        let currentDeptName = departments.first { $0.id == member.deptId }?.name ?? ""
        var form: [String: Any] = [
            "员工": member.name,
            "事项": kind,
            "部门": deptName.isEmpty ? currentDeptName : deptName
        ]
        if kind == "调岗调薪" { form["新职位"] = targetTitle }
        if kind == "合同续签" { form["合同到期"] = BusinessDate.dayString(contractEnd) }
        let hrAction: [String: Any] = [
            "kind": kind,
            "userId": member.id,
            "deptId": kind == "调岗调薪" ? targetDept : "",
            "title": kind == "调岗调薪" ? targetTitle.trimmingCharacters(in: .whitespaces) : "",
            "contractEnd": kind == "合同续签" ? BusinessDate.dayString(contractEnd) : "",
            "effectiveAt": BusinessDate.dayString(effectiveAt)
        ]
        let body: [String: Any] = [
            "title": "\(member.name) · \(kind)",
            "type": "人事",
            "reason": reason.trimmingCharacters(in: .whitespaces).isEmpty
                ? "\(kind)流程，发起人：\(applicantName)"
                : reason,
            "approverIds": [String](),
            "form": form,
            "hrAction": hrAction
        ]
        do {
            _ = try await OAService.json("POST", "/api/approvals", body: body)
            BusinessFeedback.success(state, "人事流程已发起，审批通过后自动同步档案")
            onSubmitted()
            await state.refresh(silent: true)
            dismiss()
        } catch { state.report(error) }
    }
}

private struct HROnboardView: View {
    @EnvironmentObject private var state: AppState
    @Environment(\.dismiss) private var dismiss
    let departments: [Department]
    let onCreated: () -> Void

    @State private var name = ""
    @State private var title = "新成员"
    @State private var deptId = ""
    @State private var role = "employee"
    @State private var busy = false
    @State private var created: CreatedUserResponse?

    var body: some View {
        NavigationStack {
            Group {
                if let created {
                    credentialView(created)
                } else {
                    Form {
                        Section("新成员") {
                            WField(label: "姓名", text: $name, placeholder: "新成员姓名")
                            WField(label: "职位", text: $title, placeholder: "例如：产品经理")
                            BusinessPickerField(label: "部门", selection: $deptId, options: departments.map { ($0.name, $0.id) })
                            BusinessPickerField(label: "角色", selection: $role, options: [
                                ("员工", "employee"), ("管理者", "manager"), ("管理员", "admin")
                            ])
                        }
                        Text("创建后自动生成个人云盘目录并发送欢迎通知。初始密码仅展示一次，请通过安全渠道交给新成员。")
                            .font(.caption).foregroundStyle(WTheme.muted)
                    }
                }
            }
            .navigationTitle(created == nil ? "办理入职" : "账号创建成功")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(created == nil ? "取消" : "关闭") { dismiss() }
                        .disabled(busy)
                }
                if created == nil {
                    ToolbarItem(placement: .confirmationAction) {
                        Button(busy ? "创建中…" : "确认入职") { Task { await submit() } }
                            .disabled(busy || name.trimmingCharacters(in: .whitespaces).isEmpty || deptId.isEmpty)
                    }
                } else {
                    ToolbarItem(placement: .confirmationAction) { Button("完成") { finish() } }
                }
            }
            .onAppear { if deptId.isEmpty { deptId = departments.first?.id ?? "d2" } }
        }
    }

    private func credentialView(_ result: CreatedUserResponse) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("初始密码仅显示这一次，请复制并通过安全渠道交给成员，提醒首次登录后修改。")
                    .font(.caption).foregroundStyle(WTheme.muted)
                BusinessCard {
                    VStack(alignment: .leading, spacing: 10) {
                        LabeledContent("成员", value: result.user.name)
                        LabeledContent("账号", value: result.user.username ?? "")
                        LabeledContent("初始密码", value: result.initialPassword ?? "")
                    }
                }
                WButton(title: "复制账号与密码", icon: "doc.on.doc", kind: .secondary) {
                    UIPasteboard.general.string = "账号：\(result.user.username ?? "")\n初始密码：\(result.initialPassword ?? "")"
                    BusinessFeedback.success(state, "账号凭据已复制")
                }
                WButton(title: "我已保存") { finish() }
            }
            .padding(18)
        }
    }

    private func finish() {
        onCreated()
        dismiss()
    }

    private func submit() async {
        busy = true
        defer { busy = false }
        do {
            let body: [String: Any] = [
                "name": name.trimmingCharacters(in: .whitespaces),
                "title": title.trimmingCharacters(in: .whitespaces),
                "deptId": deptId,
                "role": role
            ]
            let result: CreatedUserResponse = try await APIClient.shared.post("/api/admin/users", body: BusinessAnyBody(body))
            created = result
            onCreated()
        } catch { state.report(error) }
    }
}

/// 允许嵌套任意 JSON 对象的请求体，仅供本业务模块使用。
struct BusinessAnyBody: Encodable {
    let value: [String: Any]
    init(_ value: [String: Any]) { self.value = value }
    func encode(to encoder: Encoder) throws {
        let data = try JSONSerialization.data(withJSONObject: value)
        let json = try JSONSerialization.jsonObject(with: data)
        try AnyJSONEncodable(json).encode(to: encoder)
    }
}

private struct AnyJSONEncodable: Encodable {
    let value: Any
    init(_ value: Any) { self.value = value }

    func encode(to encoder: Encoder) throws {
        var container = encoder.singleValueContainer()
        switch value {
        case let string as String: try container.encode(string)
        case let number as NSNumber:
            if CFGetTypeID(number) == CFBooleanGetTypeID() {
                try container.encode(number.boolValue)
            } else {
                try container.encode(number.doubleValue)
            }
        case let array as [Any]: try container.encode(array.map(AnyJSONEncodable.init))
        case let object as [String: Any]:
            var nested = encoder.container(keyedBy: DynamicCodingKey.self)
            for (key, item) in object {
                try nested.encode(AnyJSONEncodable(item), forKey: DynamicCodingKey(key))
            }
        case is NSNull: try container.encodeNil()
        default:
            throw EncodingError.invalidValue(value, EncodingError.Context(codingPath: encoder.codingPath, debugDescription: "不支持的 JSON 值"))
        }
    }
}

struct DynamicCodingKey: CodingKey {
    let stringValue: String
    var intValue: Int? { nil }
    init(_ string: String) { stringValue = string }
    init?(stringValue: String) { self.stringValue = stringValue }
    init?(intValue: Int) { nil }
}

private struct HRMemberDetailView: View {
    @EnvironmentObject private var state: AppState
    let member: BusinessMember
    let department: String
    let departments: [Department]
    let canManageHR: Bool
    let onChanged: () -> Void
    @State private var request: HRLifecycleRequest?

    var body: some View {
        List {
            Section {
                HStack(spacing: 14) {
                    AvatarView(name: member.name, url: APIClient.shared.fileURL(member.avatarUrl), size: 62)
                    VStack(alignment: .leading, spacing: 4) {
                        Text(member.name).font(.title3.bold())
                        Text(member.title ?? "").font(.subheadline).foregroundStyle(WTheme.muted)
                        Text("\(department) · \(BusinessFormat.role(member.role))").font(.caption).foregroundStyle(WTheme.faint)
                    }
                }
            }
            Section("档案信息") {
                LabeledContent("工号", value: member.employeeNo ?? "—")
                LabeledContent("入职日期", value: BusinessDate.day(member.joinDate))
                LabeledContent("司龄", value: "\(BusinessDate.years(from: member.joinDate)) 年")
                LabeledContent("合同到期", value: BusinessDate.day(member.contractEnd))
                LabeledContent("邮箱", value: member.email ?? "—")
                LabeledContent("状态", value: member.status == "active" ? "在职" : (member.status == "frozen" ? "冻结/离职" : (member.status ?? "—")))
                if let leftAt = member.leftAt { LabeledContent("离职生效", value: BusinessDate.day(leftAt)) }
            }
            if canManageHR {
                Section("人事办理") {
                    Button("发起转正") { request = HRLifecycleRequest(kind: "转正", userId: member.id) }
                    Button("调岗调薪") { request = HRLifecycleRequest(kind: "调岗调薪", userId: member.id) }
                    Button("续签合同") { request = HRLifecycleRequest(kind: "合同续签", userId: member.id) }
                    Button("离职交接", role: .destructive) { request = HRLifecycleRequest(kind: "离职", userId: member.id) }
                }
            } else {
                Section { Text("当前为只读视图，无 HR 异动办理权限。").font(.caption).foregroundStyle(WTheme.muted) }
            }
        }
        .navigationTitle("员工档案")
        .navigationBarTitleDisplayMode(.inline)
        .sheet(item: $request) { request in
            HRLifecycleEditor(
                request: request,
                members: [member],
                departments: departments,
                applicantName: state.me?.name ?? "",
                canManage: canManageHR,
                onSubmitted: onChanged
            )
            .environmentObject(state)
        }
    }
}
