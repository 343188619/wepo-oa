import SwiftUI

struct ApprovalsView: View {
    @EnvironmentObject var state: AppState
    var initialApprovalId: String? = nil
    @State private var handledInitialApprovalId: String?
    @State private var deepLinkApproval: Approval?
    @State private var filter = 0
    @State private var showCreate = false

    private var approvals: [Approval] {
        let all = state.bootstrap?.approvals ?? []
        let me = state.me?.id
        switch filter {
        case 0:
            return all.filter { approval in
                guard approval.status == "pending" else { return false }
                if me == nil { return false }
                if state.me?.role == "admin" { return true }
                guard let index = approval.steps?.firstIndex(where: { ["current", "pending"].contains($0.status) }) else { return false }
                return approval.steps?[index].approverId == me
            }
        case 1: return all.filter { $0.applicantId == me }
        default: return all
        }
    }

    var body: some View {
        VStack(spacing: 0) {
            Picker("筛选", selection: $filter) {
                Text("待我审批").tag(0)
                Text("我发起的").tag(1)
                Text("全部").tag(2)
            }
            .pickerStyle(.segmented)
            .padding(.horizontal, 18).padding(.vertical, 10)

            ScrollView {
                LazyVStack(spacing: 10) {
                    ForEach(approvals) { approval in
                        NavigationLink { ApprovalDetailView(approval: approval) } label: {
                            VStack(alignment: .leading, spacing: 6) {
                                HStack {
                                    Text(approval.title).font(.subheadline.weight(.semibold)).lineLimit(2)
                                    Spacer()
                                    Text(StatusText.approval(approval.status))
                                        .font(.caption2).padding(.horizontal, 7).padding(.vertical, 3)
                                        .background(WTheme.acid.opacity(0.5), in: Capsule())
                                }
                                Text("\(approval.type ?? "通用") · \(approval.amount.map { String(format: "%.2f", $0) } ?? "—")")
                                    .font(.caption).foregroundStyle(WTheme.muted)
                                Text(approval.reason ?? "").font(.caption2).foregroundStyle(WTheme.faint).lineLimit(2)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(14).background(WTheme.panel, in: RoundedRectangle(cornerRadius: 14))
                            .padding(.horizontal, 18)
                        }
                        .buttonStyle(.plain)
                    }
                    if approvals.isEmpty { EmptyStateView(title: "暂无审批", detail: "新的审批会出现在这里") }
                }
                .padding(.vertical, 10)
            }
        }
        .background(WTheme.paper)
        .navigationTitle("审批中心")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .topBarTrailing) { Button { showCreate = true } label: { Image(systemName: "plus") } } }
        .sheet(isPresented: $showCreate) { ApprovalCreateView() }
        .refreshable { await state.refresh(silent: true) }
        .navigationDestination(item: $deepLinkApproval) { ApprovalDetailView(approval: $0) }
        .task { await consumeInitialApproval() }
    }

    private func consumeInitialApproval() async {
        guard let initialApprovalId, handledInitialApprovalId != initialApprovalId else { return }
        handledInitialApprovalId = initialApprovalId
        if let approval = state.bootstrap?.approvals?.first(where: { $0.id == initialApprovalId }) {
            deepLinkApproval = approval
            return
        }
        await state.refresh(silent: true)
        if let approval = state.bootstrap?.approvals?.first(where: { $0.id == initialApprovalId }) {
            deepLinkApproval = approval
        } else {
            state.toast = ToastMessage(text: "审批不存在、已删除或当前无权查看", kind: .error)
        }
    }
}

struct ApprovalDetailView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    let approval: Approval
    @State private var comment = ""
    @State private var busy = false
    @State private var showMemberPicker = false
    @State private var showSignerPicker = false

    private var currentIndex: Int? {
        approval.steps?.firstIndex { ["current", "pending"].contains($0.status) }
    }
    private var canAct: Bool {
        guard approval.status == "pending" else { return false }
        if state.me?.role == "admin" { return true }
        guard let index = currentIndex else { return false }
        return approval.steps?[index].approverId == state.me?.id
    }
    private var isApplicant: Bool { approval.applicantId == state.me?.id }
    private var canWithdraw: Bool { isApplicant && approval.status == "pending" }
    private var canResubmit: Bool { isApplicant && ["rejected", "withdrawn"].contains(approval.status) }

    var body: some View {
        List {
            Section("申请信息") {
                LabeledContent("标题", value: approval.title)
                LabeledContent("类型", value: approval.type ?? "通用")
                if let amount = approval.amount { LabeledContent("金额", value: String(format: "%.2f", amount)) }
                LabeledContent("状态", value: StatusText.approval(approval.status))
                if let reason = approval.reason { Text(reason).font(.footnote) }
            }
            Section("流程") {
                ForEach(Array((approval.steps ?? []).enumerated()), id: \.offset) { _, step in
                    VStack(alignment: .leading, spacing: 3) {
                        HStack {
                            Text(step.name ?? "节点").font(.subheadline.bold())
                            Spacer()
                            Text(StatusText.step(step.status)).font(.caption2).foregroundStyle(WTheme.muted)
                        }
                        Text(userName(step.approverId)).font(.caption).foregroundStyle(WTheme.muted)
                        if let c = step.comment, !c.isEmpty { Text(c).font(.caption2) }
                    }
                }
            }
            if canAct {
                Section("审批意见") {
                    TextField("填写意见（可选）", text: $comment, axis: .vertical).lineLimit(2...4)
                }
                Section {
                    Button("通过") { act("approve") }.disabled(busy)
                    Button("驳回", role: .destructive) { act("reject") }.disabled(busy)
                    if currentIndex != nil {
                        Button("转交他人") { showMemberPicker = true }
                        Button("加签") { showSignerPicker = true }
                    }
                }
            }
            if canWithdraw || canResubmit {
                Section {
                    if canWithdraw {
                        Button("撤回审批", role: .destructive) { Task { await workflow("withdraw") } }
                    }
                    if canResubmit {
                        Button("重新提交") { Task { await workflow("resubmit") } }
                    }
                }
            }
        }
        .navigationTitle("审批详情")
        .navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $showMemberPicker) {
            ApprovalMemberPicker(title: "转交给", exclude: [state.me?.id ?? ""]) { user in
                Task { await workflow("transfer", target: user.id) }
            }
        }
        .sheet(isPresented: $showSignerPicker) {
            ApprovalMemberPicker(title: "选择加签人", exclude: []) { user in
                Task { await workflow("add-signer", target: user.id) }
            }
        }
    }

    private func userName(_ id: String?) -> String {
        guard let id else { return "" }
        return state.bootstrap?.users.first { $0.id == id }?.name ?? id
    }

    private func act(_ action: String) {
        busy = true
        Task {
            defer { busy = false }
            do {
                var body: [String: Any] = ["action": action, "comment": comment]
                body["revision"] = approval.revision ?? 0
                if let index = currentIndex { body["stepIndex"] = index }
                _ = try await OAService.json("POST", "/api/approvals/\(approval.id)/action", body: body)
                state.toast = ToastMessage(text: action == "approve" ? "已通过" : "已驳回", kind: .success)
                await state.refresh(silent: true)
                dismiss()
            } catch { state.report(error) }
        }
    }

    private func workflow(_ action: String, target: String? = nil) async {
        busy = true
        defer { busy = false }
        do {
            var body: [String: Any] = ["comment": comment]
            body["revision"] = approval.revision ?? 0
            if let index = currentIndex { body["stepIndex"] = index }
            if let target {
                body[action == "transfer" ? "to" : "userId"] = target
            }
            _ = try await OAService.json("POST", "/api/approvals/\(approval.id)/\(action)", body: body)
            state.toast = ToastMessage(text: "操作已提交", kind: .success)
            await state.refresh(silent: true)
            dismiss()
        } catch { state.report(error) }
    }
}

struct ApprovalMemberPicker: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    let title: String
    let exclude: [String]
    let onPick: (User) -> Void
    @State private var query = ""

    private var users: [User] {
        let list = (state.bootstrap?.users ?? []).filter { $0.role != "bot" && !exclude.contains($0.id) }
        guard !query.isEmpty else { return list }
        return list.filter { $0.name.localizedCaseInsensitiveContains(query) }
    }

    var body: some View {
        NavigationStack {
            List(users) { user in
                Button {
                    onPick(user)
                    dismiss()
                } label: {
                    HStack(spacing: 12) {
                        AvatarView(name: user.name, url: APIClient.shared.fileURL(user.avatarUrl), size: 36)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(user.name).font(.subheadline.weight(.semibold))
                            Text(user.title ?? "成员").font(.caption).foregroundStyle(WTheme.muted)
                        }
                    }
                }
            }
            .searchable(text: $query, prompt: "搜索成员")
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } } }
        }
    }
}

struct ApprovalCreateView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    @State private var title = ""
    @State private var type = "请假"
    @State private var amount = ""
    @State private var reason = ""
    @State private var approverIds: [String] = []
    @State private var showApproverPicker = false
    @State private var previewSteps: [ApprovalTemplateStep] = []
    @State private var loadingPreview = false
    @State private var busy = false
    @State private var validationError: String?
    private let types = ["请假", "报销", "采购", "出差", "付款", "通用"]

    private var amountValue: Double? {
        let raw = amount.trimmingCharacters(in: .whitespacesAndNewlines)
        return raw.isEmpty ? nil : Double(raw)
    }

    private var amountIsValid: Bool {
        let raw = amount.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !raw.isEmpty else { return true }
        guard let value = amountValue, value.isFinite, value >= 0 else { return false }
        return true
    }

    private var canSubmit: Bool {
        !busy && !title.trimmingCharacters(in: .whitespaces).isEmpty && amountIsValid
    }

    private var approverNames: String {
        let users = state.bootstrap?.users ?? []
        let names = approverIds.compactMap { id in users.first(where: { $0.id == id })?.name }
        return names.isEmpty ? "不指定时由直属主管审批" : names.joined(separator: " → ")
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("申请内容") {
                    TextField("审批标题", text: $title)
                    Picker("类型", selection: $type) { ForEach(types, id: \.self) { Text($0) } }
                    TextField("金额（可选）", text: $amount).keyboardType(.decimalPad)
                    TextField("事由", text: $reason, axis: .vertical).lineLimit(3...6)
                }
                if type == "通用" {
                    Section("指定审批人") {
                        Button("选择审批人") { showApproverPicker = true }
                        Text(approverNames).font(.caption).foregroundStyle(WTheme.muted)
                    }
                }
                Section("审批流程") {
                    if loadingPreview {
                        ProgressView()
                    } else if type == "通用" && !approverIds.isEmpty {
                        Text(approverNames).font(.caption).foregroundStyle(WTheme.muted)
                    } else if previewSteps.isEmpty {
                        Text("提交后由服务端按组织架构与金额生成审批链").font(.caption).foregroundStyle(WTheme.muted)
                    } else {
                        ForEach(previewSteps) { step in
                            LabeledContent(step.name ?? "节点", value: step.approverName ?? "—")
                        }
                    }
                }
                if let validationError {
                    Text(validationError).font(.caption).foregroundStyle(WTheme.danger)
                }
                Section {
                    Button(busy ? "提交中…" : "提交审批") { submit() }
                        .disabled(!canSubmit)
                }
            }
            .navigationTitle("发起审批")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } } }
            .sheet(isPresented: $showApproverPicker) {
                ApprovalMultiMemberPicker(selectedIds: $approverIds)
            }
            .task(id: "\(type)|\(amount)|\(approverIds.joined(separator: ","))") {
                try? await Task.sleep(nanoseconds: 350_000_000)
                guard !Task.isCancelled else { return }
                await loadPreview()
            }
        }
    }

    private func loadPreview() async {
        if type == "通用" && !approverIds.isEmpty {
            previewSteps = []
            loadingPreview = false
            return
        }
        loadingPreview = true
        defer { loadingPreview = false }
        var path = "/api/approvals/template?type=\(type.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? type)"
        if let value = Double(amount) { path += "&amount=\(value)" }
        do {
            let response: ApprovalTemplateResponse = try await APIClient.shared.get(path)
            previewSteps = response.steps
        } catch {
            previewSteps = []
        }
    }

    private func submit() {
        let rawAmount = amount.trimmingCharacters(in: .whitespacesAndNewlines)
        let amountValue = rawAmount.isEmpty ? nil : Double(rawAmount)
        if !rawAmount.isEmpty && (amountValue == nil || !(amountValue?.isFinite ?? false) || (amountValue ?? 0) < 0) {
            validationError = "请输入有效的非负金额"
            return
        }
        validationError = nil
        busy = true
        Task {
            defer { busy = false }
            var body: [String: Any] = [
                "title": title.trimmingCharacters(in: .whitespacesAndNewlines),
                "type": type,
                "reason": reason,
                "form": [:],
                "approverIds": type == "通用" ? approverIds : []
            ]
            if let amountValue { body["amount"] = amountValue }
            do {
                _ = try await OAService.json("POST", "/api/approvals", body: body)
                state.toast = ToastMessage(text: "审批已提交", kind: .success)
                await state.refresh(silent: true)
                dismiss()
            } catch { state.report(error) }
        }
    }
}

private struct ApprovalTemplateStep: Codable, Identifiable {
    var id: String { (name ?? "") + (approverId ?? "") }
    var name: String?
    var approverId: String?
    var approverName: String?
}
private struct ApprovalTemplateResponse: Codable { var steps: [ApprovalTemplateStep] = [] }

private struct ApprovalMultiMemberPicker: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    @Binding var selectedIds: [String]
    @State private var query = ""

    private var users: [User] {
        let list = (state.bootstrap?.users ?? []).filter { $0.role != "bot" && $0.id != state.me?.id }
        guard !query.isEmpty else { return list }
        return list.filter { $0.name.localizedCaseInsensitiveContains(query) }
    }

    var body: some View {
        NavigationStack {
            List(users) { user in
                Button {
                    if let index = selectedIds.firstIndex(of: user.id) { selectedIds.remove(at: index) }
                    else { selectedIds.append(user.id) }
                } label: {
                    HStack {
                        AvatarView(name: user.name, url: APIClient.shared.fileURL(user.avatarUrl), size: 36)
                        Text(user.name).foregroundStyle(WTheme.ink)
                        Spacer()
                        Image(systemName: selectedIds.contains(user.id) ? "checkmark.circle.fill" : "circle")
                    }
                }
                .buttonStyle(.plain)
            }
            .searchable(text: $query, prompt: "搜索成员")
            .navigationTitle("选择审批人")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("完成") { dismiss() } } }
        }
    }
}
