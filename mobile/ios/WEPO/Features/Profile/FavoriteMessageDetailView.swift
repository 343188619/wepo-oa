import SwiftUI

/// 收藏详情也适用于已退出或解散的会话：不能因为找不到会话而隐藏整条收藏。
struct FavoriteMessageDetailView: View {
    @EnvironmentObject private var state: AppState
    @Environment(\.dismiss) private var dismiss
    let message: Message
    @State private var preview: PreviewItem?
    @State private var working = false

    private var conversation: Conversation? {
        state.bootstrap?.conversations.first(where: { $0.id == message.conversationId })
    }

    private var displayText: String {
        if message.recalled == true { return "消息已撤回" }
        if let text = state.decryptedMessages[message.id] { return text }
        if message.encrypted == true { return "🔒 加密消息" }
        switch message.type {
        case "image": return "[图片]"
        case "video": return "[视频]"
        case "voice": return "[语音] \(Int(message.meta?.duration ?? 0))″"
        case "file": return "[文件] \(message.meta?.name ?? "")"
        default: return message.content
        }
    }

    var body: some View {
        NavigationStack {
            List {
                Section("收藏内容") {
                    Text(displayText).font(.system(size: 15)).textSelection(.enabled)
                    if message.type != "text", message.recalled != true,
                       message.meta?.url != nil || message.meta?.fileId != nil {
                        Button(working ? "正在下载…" : "下载 / 预览附件") {
                            Task { await openAttachment() }
                        }
                        .disabled(working)
                    }
                }
                Section("信息") {
                    LabeledContent("发送人", value: state.bootstrap?.users.first { $0.id == message.senderId }?.name ?? message.senderId)
                    LabeledContent("会话", value: conversation?.name ?? "历史会话")
                    LabeledContent("消息时间", value: BusinessDate.dateTime(message.createdAt))
                    if let conversation {
                        NavigationLink("打开会话") { ChatView(conversation: conversation) }
                    } else {
                        Text("原会话已退出、解散或当前不可见，仍可查看已保留的收藏内容。")
                            .font(.caption).foregroundStyle(WTheme.muted)
                    }
                }
            }
            .navigationTitle("收藏详情")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("关闭") { dismiss() } } }
            .sheet(item: $preview) { QuickLookView(url: $0.url).ignoresSafeArea() }
        }
    }

    private func openAttachment() async {
        let path = message.meta?.url ?? message.meta?.fileId.map { "/api/files/\($0)" }
        guard let path else { return }
        working = true
        defer { working = false }
        do {
            let url = try await FileTransferManager().download(path: path, preferredName: message.meta?.name)
            preview = PreviewItem(url: url)
        } catch { state.report(error) }
    }
}
