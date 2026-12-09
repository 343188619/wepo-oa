import SwiftUI

struct FavoritesResponse: Codable { let messages: [Message] }

struct FavoritesView: View {
    @EnvironmentObject var state: AppState
    @State private var messages: [Message] = []
    @State private var loading = true
    @State private var selectedMessage: Message?

    var body: some View {
        List {
            if loading && messages.isEmpty {
                ProgressView().frame(maxWidth: .infinity)
            } else if messages.isEmpty {
                EmptyStateView(title: "暂无收藏", detail: "长按消息即可收藏，方便稍后查看")
            } else {
                ForEach(messages) { message in
                    Button { selectedMessage = message } label: {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(conversationName(message)).font(.caption).foregroundStyle(WTheme.muted)
                            Text(DateFormat.relative(message.createdAt)).font(.caption2).foregroundStyle(WTheme.faint)
                            Text(preview(message)).font(.system(size: 14)).lineLimit(3)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.vertical, 3)
                    }
                    .buttonStyle(.plain)
                    .swipeActions(edge: .trailing) {
                        Button("取消收藏", role: .destructive) { Task { await remove(message) } }
                    }
                }
            }
        }
        .navigationTitle("我的收藏")
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .refreshable { await load() }
        .sheet(item: $selectedMessage) { message in
            FavoriteMessageDetailView(message: message)
                .environmentObject(state)
        }
    }

    private func conversationName(_ message: Message) -> String {
        state.bootstrap?.conversations.first(where: { $0.id == message.conversationId })?.name ?? "历史会话"
    }

    private func preview(_ message: Message) -> String {
        if let text = state.decryptedMessages[message.id] { return text }
        if message.encrypted == true { return "🔒 加密消息".localized }
        switch message.type {
        case "image": return "[图片]".localized
        case "video": return "[视频]".localized
        case "voice": return "[语音] \(Int(message.meta?.duration ?? 0))s".localized
        case "file": return "[文件] \(message.meta?.name ?? "")".localized
        default: return message.content
        }
    }

    private func load() async {
        loading = true
        defer { loading = false }
        do {
            let response: FavoritesResponse = try await APIClient.shared.get("/api/me/favorites")
            messages = response.messages
            state.decryptMessages(response.messages)
        } catch { state.report(error) }
    }

    private func remove(_ message: Message) async {
        do {
            _ = try await OAService.json("POST", "/api/messages/\(message.id)/favorite", body: ["favorite": false])
            messages.removeAll { $0.id == message.id }
            state.toast = ToastMessage(text: "已取消收藏", kind: .success)
        } catch { state.report(error) }
    }
}
