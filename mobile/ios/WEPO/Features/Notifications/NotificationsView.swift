import SwiftUI
import AVFoundation

final class DingAudioPlayer: ObservableObject {
    private var player: AVPlayer?

    func play(url: URL) {
        player?.pause()
        // DING 属于强提醒：即使用户开启侧边静音，也应尽量播放。
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .default)
        try? AVAudioSession.sharedInstance().setActive(true)
        let item = AVPlayerItem(url: url)
        player = AVPlayer(playerItem: item)
        player?.play()
    }

    func stop() {
        player?.pause()
        player = nil
    }
}

struct NotificationsView: View {
    @EnvironmentObject var state: AppState
    @StateObject private var audio = DingAudioPlayer()
    @State private var items: [AppNotification] = []
    @State private var loading = true

    private var unread: Int { items.filter { !($0.read ?? false) }.count }

    var body: some View {
        List {
            if loading && items.isEmpty {
                ProgressView().frame(maxWidth: .infinity)
            } else if items.isEmpty {
                EmptyStateView(title: "暂无通知", detail: "消息、审批、DING 与公告提醒会出现在这里")
            } else {
                ForEach(items) { item in
                    Button {
                        Task { await open(item) }
                    } label: {
                        HStack(alignment: .top, spacing: 10) {
                            Image(systemName: icon(item.type))
                                .font(.system(size: 15))
                                .frame(width: 30, height: 30)
                                .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 9))
                            VStack(alignment: .leading, spacing: 4) {
                                HStack {
                                    Text(item.title).font(.system(size: 14, weight: .semibold)).lineLimit(1)
                                    Spacer()
                                    if !(item.read ?? false) {
                                        Circle().fill(WTheme.danger).frame(width: 7, height: 7)
                                    }
                                }
                                if let body = item.body, !body.isEmpty {
                                    Text(body).font(.caption).foregroundStyle(WTheme.muted).lineLimit(2)
                                }
                                HStack(spacing: 6) {
                                    if let name = item.senderName, !name.isEmpty {
                                        Text(name).font(.caption2).foregroundStyle(WTheme.faint)
                                    }
                                    Text(DateFormat.relative(item.createdAt ?? "")).font(.caption2).foregroundStyle(WTheme.faint)
                                    if item.audioUrl != nil {
                                        Label("语音", systemImage: "speaker.wave.2").font(.caption2).foregroundStyle(WTheme.muted)
                                    }
                                }
                            }
                        }
                        .padding(.vertical, 4)
                    }
                    .buttonStyle(.plain)
                    .swipeActions(edge: .trailing) {
                        Button("删除", role: .destructive) { Task { await remove(item) } }
                    }
                }
            }
        }
        .navigationTitle("通知中心")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if unread > 0 {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("全部已读") { Task { await readAll() } }
                }
            }
        }
        .task { await load() }
        .refreshable { await load() }
        .onDisappear { audio.stop() }
    }

    private func icon(_ type: String?) -> String {
        switch type {
        case "ding": return "bell.badge.fill"
        case "message", "mention": return "message.fill"
        case "approval", "document": return "checklist"
        case "announcement": return "megaphone.fill"
        case "call", "meeting": return "video.fill"
        case "friend": return "person.badge.plus"
        case "moment": return "circle.grid.3x3.fill"
        default: return "bell"
        }
    }

    private func load() async {
        loading = true
        defer { loading = false }
        do {
            let response: NotificationsResponse = try await APIClient.shared.get("/api/notifications?limit=100")
            items = response.notifications.sorted { ($0.createdAt ?? "") > ($1.createdAt ?? "") }
        } catch { state.report(error) }
    }

    private func open(_ item: AppNotification) async {
        if !(item.read ?? false) {
            _ = try? await OAService.json("POST", "/api/notifications/\(item.id)/read")
            items = items.map { entry in
                guard entry.id == item.id else { return entry }
                var copy = entry
                copy.read = true
                return copy
            }
        }
        if let audioUrl = item.audioUrl, let url = APIClient.shared.fileURL(audioUrl) {
            audio.play(url: url)
        }
        if let link = item.link, !link.isEmpty {
            state.handleLink(link)
            await state.refresh(silent: true)
        }
    }

    private func remove(_ item: AppNotification) async {
        do {
            _ = try await OAService.json("DELETE", "/api/notifications/\(item.id)")
            items.removeAll { $0.id == item.id }
            await state.refresh(silent: true)
        } catch { state.report(error) }
    }

    private func readAll() async {
        do {
            _ = try await OAService.json("POST", "/api/notifications/read-all")
            items = items.map { entry in
                var copy = entry
                copy.read = true
                return copy
            }
            await state.refresh(silent: true)
        } catch { state.report(error) }
    }
}

struct NotificationsResponse: Codable { let notifications: [AppNotification] }
