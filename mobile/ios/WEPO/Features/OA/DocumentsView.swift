import SwiftUI
import UIKit

struct DocumentsView: View {
    @EnvironmentObject var state: AppState
    var initialDocumentId: String? = nil
    @State private var handledInitialDocumentId: String?
    @State private var deepLinkDocument: Document?
    @State private var filter = 0
    @State private var showCreate = false

    private var documents: [Document] {
        let all = state.bootstrap?.documents ?? []
        if filter == 1 {
            return all.filter { doc in
                if doc.authorId == state.me?.id { return true }
                return (doc.steps ?? []).contains {
                    $0.userId == state.me?.id || $0.approverId == state.me?.id
                }
            }
        }
        return all
    }

    var body: some View {
        VStack(spacing: 0) {
            Picker("筛选", selection: $filter) {
                Text("全部").tag(0)
                Text("与我相关").tag(1)
            }
            .pickerStyle(.segmented)
            .padding(.horizontal, 18).padding(.vertical, 10)

            ScrollView {
                LazyVStack(spacing: 10) {
                    ForEach(documents) { doc in
                        NavigationLink { DocumentDetailView(document: doc) } label: {
                            VStack(alignment: .leading, spacing: 6) {
                                HStack {
                                    Text(doc.title).font(.subheadline.weight(.semibold)).lineLimit(2)
                                    Spacer()
                                    Text(StatusText.document(doc.status))
                                        .font(.caption2).padding(.horizontal, 7).padding(.vertical, 3)
                                        .background(WTheme.panel, in: Capsule())
                                }
                                Text("\(doc.type ?? "发文") · \(doc.secrecy ?? "公开")")
                                    .font(.caption).foregroundStyle(WTheme.muted)
                                if let content = doc.content {
                                    Text(content).font(.caption2).foregroundStyle(WTheme.faint).lineLimit(2)
                                }
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(14).background(WTheme.panel, in: RoundedRectangle(cornerRadius: 14))
                            .padding(.horizontal, 18)
                        }
                        .buttonStyle(.plain)
                    }
                    if documents.isEmpty { EmptyStateView(title: "暂无公文", detail: "拟稿后可在这里查看流转状态") }
                }
                .padding(.vertical, 10)
            }
        }
        .background(WTheme.paper)
        .navigationTitle("公文流转")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .topBarTrailing) { Button { showCreate = true } label: { Image(systemName: "square.and.pencil") } } }
        .sheet(isPresented: $showCreate) { DocumentCreateView() }
        .refreshable { await state.refresh(silent: true) }
        .navigationDestination(item: $deepLinkDocument) { DocumentDetailView(document: $0) }
        .task { await consumeInitialDocument() }
    }

    private func consumeInitialDocument() async {
        guard let initialDocumentId, handledInitialDocumentId != initialDocumentId else { return }
        handledInitialDocumentId = initialDocumentId
        if let document = state.bootstrap?.documents?.first(where: { $0.id == initialDocumentId }) {
            deepLinkDocument = document
            return
        }
        await state.refresh(silent: true)
        if let document = state.bootstrap?.documents?.first(where: { $0.id == initialDocumentId }) {
            deepLinkDocument = document
        } else {
            state.toast = ToastMessage(text: "公文不存在、已删除或当前无权查看", kind: .error)
        }
    }
}

struct DocumentDetailView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    let document: Document
    @State private var comment = ""
    @State private var busy = false
    @State private var showSignature = false

    private var isOpen: Bool {
        !["已退回", "已归档", "completed", "archived", "rejected"].contains(document.status ?? "")
    }
    private var currentStep: ApprovalStep? {
        // 正常流程中 current 一定先于后续 waiting；兼容历史数据没有 current 时的首个 waiting。
        guard isOpen else { return nil }
        return (document.steps ?? []).first { $0.status == "current" || $0.status == "waiting" }
    }
    private var canAct: Bool {
        guard isOpen, let currentStep else { return false }
        return currentStep.userId == state.me?.id || currentStep.approverId == state.me?.id || state.me?.role == "admin"
    }
    private var needsSignature: Bool { currentStep?.name == "签发" && canAct }

    var body: some View {
        List {
            Section("公文信息") {
                LabeledContent("标题", value: document.title)
                LabeledContent("类型", value: document.type ?? "发文")
                LabeledContent("密级", value: document.secrecy ?? "公开")
                LabeledContent("状态", value: StatusText.document(document.status))
            }
            if let content = document.content {
                Section("正文") { Text(content).font(.footnote).textSelection(.enabled) }
            }
            Section("流程") {
                ForEach(Array((document.steps ?? []).enumerated()), id: \.offset) { _, step in
                    HStack {
                        Text(step.name ?? "节点").font(.subheadline.bold())
                        Spacer()
                        Text(StatusText.step(step.status)).font(.caption2).foregroundStyle(WTheme.muted)
                    }
                }
            }
            Section("处理意见") {
                if needsSignature {
                    Text("当前为签发节点，请使用手指或 Apple Pencil 写下真实签名。")
                        .font(.caption).foregroundStyle(WTheme.muted)
                    Button { showSignature = true } label: {
                        Label("手写签名并签发", systemImage: "signature")
                    }
                } else if canAct {
                    TextField("填写意见（可选）", text: $comment, axis: .vertical).lineLimit(2...4)
                    Button("通过并流转") { Task { await act("approve") } }.disabled(busy)
                    Button("退回", role: .destructive) { Task { await act("reject") } }.disabled(busy)
                } else if !isOpen {
                    Text("公文已退回或归档，不能继续办理；如需修改，请由拟稿人重新提交。")
                        .font(.caption).foregroundStyle(WTheme.muted)
                } else {
                    Text("当前节点不属于你，或流程已结束。").font(.caption).foregroundStyle(WTheme.muted)
                }
            }
            if document.status == "已退回" && document.authorId == state.me?.id {
                Section {
                    Button("重新提交公文") { Task { await resubmit() } }
                }
            }
        }
        .navigationTitle("公文详情")
        .navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $showSignature) {
            SignaturePadView { dataUrl in
                showSignature = false
                Task { await act("approve", signature: dataUrl) }
            }
        }
    }

    private func act(_ action: String, signature: String? = nil) async {
        busy = true
        defer { busy = false }
        do {
            var body: [String: Any] = ["action": action, "comment": comment]
            if let signature { body["signature"] = signature }
            _ = try await OAService.json("POST", "/api/documents/\(document.id)/action", body: body)
            state.toast = ToastMessage(text: "已提交处理", kind: .success)
            await state.refresh(silent: true)
            dismiss()
        } catch { state.report(error) }
    }

    private func resubmit() async {
        busy = true
        defer { busy = false }
        do {
            _ = try await OAService.json("POST", "/api/documents/\(document.id)/resubmit")
            await state.refresh(silent: true)
            dismiss()
        } catch { state.report(error) }
    }
}

struct SignaturePadView: View {
    @Environment(\.dismiss) private var dismiss
    let onComplete: (String) -> Void
    @State private var strokes: [[CGPoint]] = []
    @State private var current: [CGPoint] = []

    var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                Text("请在下方空白区域签名").font(.subheadline).foregroundStyle(WTheme.muted)
                Canvas { context, size in
                    var path = Path()
                    for stroke in strokes + (current.isEmpty ? [] : [current]) {
                        guard let first = stroke.first else { continue }
                        path.move(to: first)
                        for point in stroke.dropFirst() { path.addLine(to: point) }
                    }
                    context.stroke(path, with: .color(WTheme.ink), style: StrokeStyle(lineWidth: 3, lineCap: .round, lineJoin: .round))
                }
                .frame(maxWidth: .infinity)
                .frame(height: 280)
                .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 16))
                .overlay(RoundedRectangle(cornerRadius: 16).stroke(WTheme.line))
                .gesture(DragGesture(minimumDistance: 0)
                    .onChanged { value in
                        let point = value.location
                        if current.isEmpty { current = [point] } else { current.append(point) }
                    }
                    .onEnded { _ in
                        if !current.isEmpty { strokes.append(current); current = [] }
                    })
                HStack(spacing: 14) {
                    Button("清除重签") { strokes.removeAll(); current = [] }
                    Spacer()
                    Button("取消") { dismiss() }
                    Button("确认签名") { export() }
                        .disabled(strokes.isEmpty)
                        .buttonStyle(.borderedProminent)
                }
                .font(.subheadline)
            }
            .padding(20)
            .navigationTitle("手写签名")
            .navigationBarTitleDisplayMode(.inline)
        }
    }

    private func export() {
        let renderer = ImageRenderer(content:
            Canvas { context, size in
                var path = Path()
                for stroke in strokes {
                    guard let first = stroke.first else { continue }
                    path.move(to: first)
                    for point in stroke.dropFirst() { path.addLine(to: point) }
                }
                context.stroke(path, with: .color(.black), style: StrokeStyle(lineWidth: 4, lineCap: .round, lineJoin: .round))
            }
            .frame(width: 900, height: 400)
            .background(Color.white)
        )
        renderer.scale = 2
        guard let image = renderer.uiImage,
              let data = image.pngData() else { return }
        onComplete("data:image/png;base64,\(data.base64EncodedString())")
    }
}

struct DocumentCreateView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    @State private var title = ""
    @State private var type = "发文"
    @State private var secrecy = "内部"
    @State private var content = ""
    @State private var busy = false

    var body: some View {
        NavigationStack {
            Form {
                TextField("公文标题", text: $title)
                Picker("类型", selection: $type) { ForEach(["发文", "收文", "签报"], id: \.self) { Text($0) } }
                Picker("密级", selection: $secrecy) { ForEach(["公开", "内部", "秘密"], id: \.self) { Text($0) } }
                if secrecy == "秘密" {
                    Text("秘密公文仅拟稿人、当前流程参与人、管理员和高管可见。")
                        .font(.caption).foregroundStyle(WTheme.muted)
                }
                TextField("正文", text: $content, axis: .vertical).lineLimit(6...12)
                Button("提交拟稿") { submit() }
                    .disabled(busy || title.isEmpty || content.isEmpty)
            }
            .navigationTitle("公文拟稿")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } } }
        }
    }

    private func submit() {
        busy = true
        Task {
            defer { busy = false }
            do {
                _ = try await OAService.json("POST", "/api/documents", body: [
                    "title": title, "type": type, "secrecy": secrecy, "content": content
                ])
                state.toast = ToastMessage(text: "公文已提交", kind: .success)
                await state.refresh(silent: true)
                dismiss()
            } catch { state.report(error) }
        }
    }
}
