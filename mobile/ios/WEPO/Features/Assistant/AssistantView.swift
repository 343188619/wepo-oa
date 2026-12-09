import SwiftUI

/// 原生 OA 智能助手：回答由服务端基于当前账号可见的业务数据生成。
struct AssistantView: View {
    @EnvironmentObject private var state: AppState
    @State private var messages: [AssistantMessage] = [
        AssistantMessage(role: .assistant, text: "你好，我可以帮你查询待办审批、考勤、未读消息、会议和近期公告。")
    ]
    @State private var draft = ""
    @State private var sending = false
    @State private var failedText: String?

    private let suggestions = ["我有哪些待办？", "今天考勤状态如何？", "下一场会议是什么？", "最近有什么公告？"]

    var body: some View {
        VStack(spacing: 0) {
            ScrollViewReader { proxy in
                ScrollView {
                    LazyVStack(spacing: 12) {
                        ForEach(messages) { message in
                            bubble(message)
                                .id(message.id)
                        }
                        if sending {
                            HStack {
                                ProgressView().controlSize(.small)
                                Text("正在查询业务数据…").font(.caption).foregroundStyle(WTheme.muted)
                                Spacer()
                            }
                            .padding(.horizontal, 18)
                        }
                    }
                    .padding(.vertical, 14)
                }
                .onChange(of: messages.count) { _, count in
                    guard count > 0, let last = messages.last else { return }
                    withAnimation { proxy.scrollTo(last.id, anchor: .bottom) }
                }
            }

            if let failedText {
                HStack(spacing: 8) {
                    Text(failedText).font(.caption2).foregroundStyle(WTheme.danger).lineLimit(2)
                    Spacer()
                    Button("重试") {
                        guard let last = messages.last(where: { $0.role == .user }) else { return }
                        Task { await ask(last.text, retry: true) }
                    }
                    .font(.caption.bold())
                }
                .padding(.horizontal, 14).padding(.vertical, 7)
                .background(WTheme.danger.opacity(0.08))
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(suggestions, id: \.self) { suggestion in
                        Button(suggestion) { Task { await ask(suggestion) } }
                            .font(.caption)
                            .padding(.horizontal, 11).padding(.vertical, 7)
                            .background(WTheme.panel, in: Capsule())
                            .overlay(Capsule().stroke(WTheme.line))
                    }
                }
                .padding(.horizontal, 14).padding(.vertical, 8)
            }

            HStack(alignment: .bottom, spacing: 10) {
                TextField("问问待办、会议、考勤或公告", text: $draft, axis: .vertical)
                    .lineLimit(1...5)
                    .padding(.horizontal, 13).padding(.vertical, 9)
                    .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 18))
                    .overlay(RoundedRectangle(cornerRadius: 18).stroke(WTheme.line))
                Button {
                    let text = draft
                    draft = ""
                    Task { await ask(text) }
                } label: {
                    Image(systemName: "arrow.up.circle.fill").font(.system(size: 32))
                        .foregroundStyle(canSend ? WTheme.ink : WTheme.faint)
                }
                .disabled(!canSend)
            }
            .padding(.horizontal, 12).padding(.vertical, 9)
            .background(.ultraThinMaterial)
        }
        .background(WTheme.paper)
        .navigationTitle("WEPO 助手")
        .navigationBarTitleDisplayMode(.inline)
    }

    private var canSend: Bool {
        !sending && !draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    private func bubble(_ message: AssistantMessage) -> some View {
        HStack {
            if message.role == .user { Spacer(minLength: 42) }
            VStack(alignment: .leading, spacing: 5) {
                Text(message.role == .assistant ? "WEPO 助手" : "我")
                    .font(.system(size: 9)).foregroundStyle(WTheme.faint)
                Text(message.text)
                    .font(.system(size: 14))
                    .textSelection(.enabled)
                    .foregroundStyle(message.role == .user ? WTheme.onAcid : WTheme.ink)
            }
            .padding(.horizontal, 13).padding(.vertical, 10)
            .background(message.role == .user ? WTheme.acid : WTheme.panel, in: RoundedRectangle(cornerRadius: 17))
            .overlay(RoundedRectangle(cornerRadius: 17).stroke(WTheme.line))
            if message.role == .assistant { Spacer(minLength: 42) }
        }
        .padding(.horizontal, 14)
    }

    private func ask(_ raw: String, retry: Bool = false) async {
        let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty, !sending else { return }
        failedText = nil
        if !retry {
            messages.append(AssistantMessage(role: .user, text: text))
        } else if let index = messages.lastIndex(where: { $0.role == .assistant && $0.isError }) {
            messages.remove(at: index)
        }
        sending = true
        defer { sending = false }
        do {
            let response: AssistantResponse = try await APIClient.shared.post(
                "/api/assistant",
                body: AssistantRequest(message: text)
            )
            messages.append(AssistantMessage(role: .assistant, text: response.reply))
        } catch {
            let detail = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
            failedText = detail
            messages.append(AssistantMessage(role: .assistant, text: "暂时无法回答，请稍后重试。", isError: true))
        }
    }
}

private struct AssistantMessage: Identifiable, Equatable {
    enum Role { case user, assistant }
    let id = UUID()
    let role: Role
    let text: String
    var isError = false
}

private struct AssistantRequest: Encodable { let message: String }
private struct AssistantResponse: Decodable { let reply: String }
