import SwiftUI
import AVKit
import AVFoundation
import UIKit

struct VideoItem: Codable, Identifiable, Hashable {
    let id: String
    var video: String = ""
    var videoh: String?
    var desc: String = ""
    var nickname: String = ""
    var type: String?
    var size: Int64?
    var likes: Int = 0
    var favorites: Int = 0
    var comments: Int = 0
    var liked: Bool?
    var favorited: Bool?
    var views: Int?
}

struct VideoFeedResponse: Codable { let videos: [VideoItem]; var poolSize: Int? }
struct VideoCommentsResponse: Codable { let comments: [VideoComment]; var count: Int? }
struct VideoComment: Codable, Identifiable {
    let id: String
    var userId: String?
    var name: String?
    var content: String?
    var parentId: String?
    var createdAt: String?
}

struct VideosView: View {
    @EnvironmentObject var state: AppState
    @State private var mode = 0
    @State private var videos: [VideoItem] = []
    @State private var selectedId: String?
    @State private var loading = false
    @State private var loadingMore = false
    @State private var exclude: Set<String> = []
    @State private var sharedVideo: SharedVideoLink?
    @State private var isVisible = true
    @State private var reloadGeneration = 0
    @State private var moreGeneration = 0
    @State private var videoInteractions: [String: VideoInteraction] = [:]

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                Picker("视频分类", selection: $mode) {
                    Text("推荐").tag(0)
                    Text("喜欢").tag(1)
                    Text("收藏").tag(2)
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, 18).padding(.vertical, 8)

                if videos.isEmpty && loading {
                    ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
                } else if videos.isEmpty {
                    EmptyStateView(title: "暂无视频", detail: "稍后再来看看，或下拉刷新")
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    TabView(selection: $selectedId) {
                        ForEach(videos) { video in
                            VideoCardView(
                                video: video,
                                active: isVisible && selectedId == video.id,
                                interaction: videoInteractions[video.id] ?? VideoInteraction(video: video),
                                onMore: { Task { await loadMoreIfNeeded(video) } },
                                onInteractionChange: { update in
                                    var next = videoInteractions[video.id] ?? VideoInteraction(video: video)
                                    switch update {
                                    case .liked(let liked, let count):
                                        next.liked = liked
                                        if let count { next.likeCount = count }
                                    case .favorited(let favorited, let count):
                                        next.favorited = favorited
                                        if let count { next.favoriteCount = count }
                                    case .commentCount(let count):
                                        next.commentCount = count
                                    }
                                    videoInteractions[video.id] = next
                                }
                            )
                            .tag(Optional(video.id))
                        }
                    }
                    .tabViewStyle(.page(indexDisplayMode: .never))
                }
            }
            .background(WTheme.paper)
            .navigationTitle("视频号")
            .navigationBarTitleDisplayMode(.inline)
            .task { await reload() }
            .onChange(of: mode) { _, _ in Task { await reload() } }
            .onAppear {
                isVisible = true
                consumeSharedVideo()
            }
            .onDisappear { isVisible = false }
            .onChange(of: state.pendingVideoId) { _, _ in consumeSharedVideo() }
            .sheet(item: $sharedVideo) { link in
                SharedVideoView(videoId: link.id)
            }
        }
    }

    private func consumeSharedVideo() {
        guard let id = state.pendingVideoId, !id.isEmpty else { return }
        state.pendingVideoId = nil
        sharedVideo = SharedVideoLink(id: id)
    }

    private func reload() async {
        reloadGeneration &+= 1
        moreGeneration &+= 1
        let generation = reloadGeneration
        let requestedMode = mode
        loading = true
        loadingMore = false
        defer { if generation == reloadGeneration { loading = false } }
        do {
            let nextVideos: [VideoItem]
            if requestedMode == 0 {
                let response: VideoFeedResponse = try await APIClient.shared.get("/api/videos/feed?limit=10")
                nextVideos = response.videos
            } else {
                let kind = requestedMode == 1 ? "like" : "favorite"
                let response: VideoFeedResponse = try await APIClient.shared.get("/api/videos/mine?kind=\(kind)")
                nextVideos = response.videos
            }
            // 快速切换分类时，旧请求不得覆盖当前分类；加载更多也必须随刷新失效。
            guard generation == reloadGeneration, requestedMode == mode, !Task.isCancelled else { return }
            videos = nextVideos
            videoInteractions = Dictionary(uniqueKeysWithValues: nextVideos.map {
                ($0.id, VideoInteraction(video: $0))
            })
            exclude = requestedMode == 0 ? Set(nextVideos.map(\.id)) : []
            selectedId = nextVideos.first?.id
        } catch {
            guard generation == reloadGeneration, requestedMode == mode, !Task.isCancelled else { return }
            state.report(error)
        }
    }

    private func loadMoreIfNeeded(_ video: VideoItem) async {
        guard mode == 0, video.id == videos.last?.id, !loading, !loadingMore else { return }
        moreGeneration &+= 1
        let generation = moreGeneration
        let reloadAtStart = reloadGeneration
        let requestedExclude = exclude
        loadingMore = true
        defer { if generation == moreGeneration { loadingMore = false } }
        do {
            let excluded = requestedExclude.joined(separator: ",")
            let encoded = excluded.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? excluded
            let response: VideoFeedResponse = try await APIClient.shared.get("/api/videos/feed?limit=10&exclude=\(encoded)")
            guard generation == moreGeneration, reloadAtStart == reloadGeneration, mode == 0,
                  video.id == videos.last?.id, !Task.isCancelled else { return }
            let existing = Set(videos.map(\.id))
            let appended = response.videos.filter { !existing.contains($0.id) }
            videos.append(contentsOf: appended)
            for video in appended where videoInteractions[video.id] == nil {
                videoInteractions[video.id] = VideoInteraction(video: video)
            }
            exclude.formUnion(response.videos.map(\.id))
        } catch {
            guard generation == moreGeneration, reloadAtStart == reloadGeneration, mode == 0, !Task.isCancelled else { return }
            state.report(error)
        }
    }
}

private enum VideoCardSheet: Identifiable {
    case comments
    case share

    var id: String {
        switch self {
        case .comments: return "comments"
        case .share: return "share"
        }
    }
}

struct VideoInteraction: Equatable {
    var liked: Bool
    var favorited: Bool
    var likeCount: Int
    var favoriteCount: Int
    var commentCount: Int

    init(video: VideoItem) {
        liked = video.liked == true
        favorited = video.favorited == true
        likeCount = video.likes
        favoriteCount = video.favorites
        commentCount = video.comments
    }
}

enum VideoInteractionUpdate {
    case liked(Bool, Int?)
    case favorited(Bool, Int?)
    case commentCount(Int)
}

struct VideoCardView: View {
    @EnvironmentObject var state: AppState
    let video: VideoItem
    let active: Bool
    let interaction: VideoInteraction
    let onMore: () -> Void
    let onInteractionChange: (VideoInteractionUpdate) -> Void
    @State private var activeSheet: VideoCardSheet?
    @State private var liking = false
    @State private var favoriting = false

    private var liked: Bool { interaction.liked }
    private var favorited: Bool { interaction.favorited }
    private var likeCount: Int { interaction.likeCount }
    private var favoriteCount: Int { interaction.favoriteCount }
    private var commentCount: Int { interaction.commentCount }

    var body: some View {
        ZStack(alignment: .bottom) {
            VideoPlayerRepresentable(url: APIClient.shared.fileURL(video.video), active: active)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(Color.black)

            LinearGradient(colors: [.clear, .black.opacity(0.72)], startPoint: .center, endPoint: .bottom)
                .allowsHitTesting(false)

            HStack(alignment: .bottom, spacing: 16) {
                VStack(alignment: .leading, spacing: 7) {
                    Text("@\(video.nickname.isEmpty ? "WEPO" : video.nickname)")
                        .font(.subheadline.weight(.bold))
                    Text(video.desc).font(.caption).lineLimit(3)
                    if let views = video.views {
                        Text("\(views) 次播放").font(.caption2).foregroundStyle(.white.opacity(0.7))
                    }
                }
                .foregroundStyle(.white)
                Spacer()
                VStack(spacing: 18) {
                    Button { Task { await like() } } label: {
                        VStack(spacing: 4) {
                            Image(systemName: liked ? "heart.fill" : "heart")
                                .font(.system(size: 27))
                                .foregroundStyle(liked ? .red : .white)
                            Text("\(likeCount)").font(.caption2)
                        }
                    }
                    Button { Task { await favorite() } } label: {
                        VStack(spacing: 4) {
                            Image(systemName: favorited ? "star.fill" : "star")
                                .font(.system(size: 26))
                                .foregroundStyle(favorited ? .yellow : .white)
                            Text("\(favoriteCount)").font(.caption2)
                        }
                    }
                    Button { activeSheet = .comments } label: {
                        VStack(spacing: 4) {
                            Image(systemName: "bubble.right.fill").font(.system(size: 25)).foregroundStyle(.white)
                            Text("\(commentCount)").font(.caption2)
                        }
                    }
                    Button { activeSheet = .share } label: {
                        VStack(spacing: 4) {
                            Image(systemName: "arrowshape.turn.up.right.fill").font(.system(size: 24)).foregroundStyle(.white)
                            Text("分享").font(.caption2)
                        }
                    }
                }
                .foregroundStyle(.white)
            }
            .padding(.horizontal, 18)
            .padding(.bottom, 22)
        }
        .sheet(item: $activeSheet) { sheet in
            switch sheet {
            case .comments:
                VideoCommentsView(video: video) { count in
                    onInteractionChange(.commentCount(count))
                }
                .presentationDetents([.medium, .large])
            case .share:
                VideoShareView(video: video)
                    .presentationDetents([.medium, .large])
            }
        }
        .onChange(of: active) { _, value in
            if value { onMore() }
        }
    }

    private func like() async {
        guard !liking else { return }
        liking = true
        defer { liking = false }
        let previous = interaction
        let shouldLike = !previous.liked
        onInteractionChange(.liked(shouldLike, max(0, previous.likeCount + (shouldLike ? 1 : -1))))
        do {
            let result = try await OAService.json("POST", "/api/videos/\(video.id)/like")
            let liked = result["liked"] as? Bool ?? shouldLike
            let count = result["likes"] as? Int
            onInteractionChange(.liked(liked, count))
        } catch {
            onInteractionChange(.liked(previous.liked, previous.likeCount))
            state.report(error)
        }
    }

    private func favorite() async {
        guard !favoriting else { return }
        favoriting = true
        defer { favoriting = false }
        let previous = interaction
        let shouldFavorite = !previous.favorited
        onInteractionChange(.favorited(shouldFavorite, max(0, previous.favoriteCount + (shouldFavorite ? 1 : -1))))
        do {
            let result = try await OAService.json("POST", "/api/videos/\(video.id)/favorite")
            let favorited = result["favorited"] as? Bool ?? shouldFavorite
            let count = result["favorites"] as? Int
            onInteractionChange(.favorited(favorited, count))
        } catch {
            onInteractionChange(.favorited(previous.favorited, previous.favoriteCount))
            state.report(error)
        }
    }
}

struct VideoPlayerRepresentable: UIViewControllerRepresentable {
    let url: URL?
    let active: Bool

    func makeCoordinator() -> Coordinator { Coordinator(active: active) }

    func makeUIViewController(context: Context) -> AVPlayerViewController {
        let controller = AVPlayerViewController()
        let player = url.map { AVPlayer(url: $0) }
        controller.player = player
        controller.showsPlaybackControls = false
        controller.videoGravity = .resizeAspect
        controller.view.backgroundColor = .black
        context.coordinator.player = player
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
        try? AVAudioSession.sharedInstance().setActive(true)
        return controller
    }

    func updateUIViewController(_ controller: AVPlayerViewController, context: Context) {
        context.coordinator.active = active
        guard let player = controller.player else { return }
        if active { player.play() } else { player.pause() }
    }

    static func dismantleUIViewController(_ controller: AVPlayerViewController, coordinator: Coordinator) {
        controller.player?.pause()
        coordinator.player = nil
        controller.player = nil
    }

    final class Coordinator: NSObject {
        var active: Bool
        var player: AVPlayer?
        private var observers: [NSObjectProtocol] = []

        init(active: Bool) {
            self.active = active
            super.init()
            let center = NotificationCenter.default
            observers.append(center.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { [weak self] note in
                guard let self,
                      let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
                      let type = AVAudioSession.InterruptionType(rawValue: raw) else { return }
                switch type {
                case .began:
                    self.player?.pause()
                case .ended:
                    let optionsRaw = note.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt ?? 0
                    let options = AVAudioSession.InterruptionOptions(rawValue: optionsRaw)
                    if self.active && options.contains(.shouldResume) { self.player?.play() }
                @unknown default:
                    self.player?.pause()
                }
            })
            observers.append(center.addObserver(forName: UIApplication.didEnterBackgroundNotification, object: nil, queue: .main) { [weak self] _ in
                self?.player?.pause()
            })
        }

        deinit {
            for observer in observers { NotificationCenter.default.removeObserver(observer) }
        }
    }
}

private struct VideoActivityItem: Identifiable {
    let id = UUID()
    let items: [Any]
}

struct VideoShareView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    let video: VideoItem
    @State private var query = ""
    @State private var sendingTo: String?
    @State private var activity: VideoActivityItem?
    @State private var preparingFile = false

    private var conversations: [Conversation] {
        let list = (state.bootstrap?.conversations ?? []).filter { $0.type != "system" }
        guard !query.isEmpty else { return list }
        return list.filter { $0.name.localizedCaseInsensitiveContains(query) }
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Button { Task { await shareFile() } } label: {
                        Label(preparingFile ? "正在准备视频文件…" : "分享视频文件到其他应用", systemImage: "square.and.arrow.up")
                    }
                    .disabled(preparingFile)
                }
                Section("分享给 WEPO 会话") {
                    ForEach(conversations) { conversation in
                        Button { Task { await send(to: conversation) } } label: {
                            HStack(spacing: 11) {
                                AvatarView(name: conversation.name, size: 38)
                                Text(conversation.name).foregroundStyle(WTheme.ink)
                                Spacer()
                                if sendingTo == conversation.id { ProgressView().controlSize(.small) }
                            }
                        }
                        .disabled(sendingTo != nil)
                    }
                    if conversations.isEmpty { Text("暂无可分享的会话").foregroundStyle(WTheme.muted) }
                }
            }
            .navigationTitle("分享视频")
            .navigationBarTitleDisplayMode(.inline)
            .searchable(text: $query, prompt: "搜索会话")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("关闭") { dismiss() } } }
            .sheet(item: $activity) { item in ShareSheet(items: item.items) }
        }
    }

    private func send(to conversation: Conversation) async {
        guard sendingTo == nil else { return }
        sendingTo = conversation.id
        defer { sendingTo = nil }
        let meta: [String: Any] = [
            "title": "维科视频 · \(video.nickname.isEmpty ? "推荐" : video.nickname)",
            "desc": String(video.desc.prefix(200)),
            "url": video.video,
            "video": video.video,
            "videoId": video.id,
            "name": video.type?.isEmpty == false ? video.type! : "推荐视频"
        ]
        do {
            _ = try await OAService.json("POST", "/api/conversations/\(conversation.id)/messages", body: [
                "type": "card",
                "content": video.desc.isEmpty ? "分享一个维科视频" : video.desc,
                "meta": meta,
                "clientId": UUID().uuidString
            ])
            state.toast = ToastMessage(text: "已分享到 \(conversation.name)", kind: .success)
            await state.refresh(silent: true)
            dismiss()
        } catch { state.report(error) }
    }

    private func shareFile() async {
        guard !preparingFile, APIClient.shared.fileURL(video.video) != nil else { return }
        preparingFile = true
        defer { preparingFile = false }
        do {
            let local = try await FileTransferManager().download(path: video.video, preferredName: "\(video.id).mp4")
            // 仅分享本地副本；鉴权流地址含临时登录令牌，不能交给其他应用或接收方。
            activity = VideoActivityItem(items: [local])
        } catch { state.report(error) }
    }
}

struct VideoCommentsView: View {
    @EnvironmentObject var state: AppState
    let video: VideoItem
    var onCount: (Int) -> Void = { _ in }
    @Environment(\.dismiss) private var dismiss
    @State private var comments: [VideoComment] = []
    @State private var text = ""
    @State private var replyTo: VideoComment?
    @State private var loading = true
    @State private var sending = false

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                List {
                    if loading { ProgressView() }
                    ForEach(comments) { comment in
                        VStack(alignment: .leading, spacing: 4) {
                            Text(comment.name ?? comment.userId ?? "成员").font(.caption.weight(.semibold))
                            if let parent = parentName(comment) {
                                Text("回复 @\(parent)").font(.caption2).foregroundStyle(WTheme.faint)
                            }
                            Text(comment.content ?? "").font(.subheadline)
                            HStack(spacing: 14) {
                                Text(DateFormat.relative(comment.createdAt ?? "")).font(.caption2).foregroundStyle(WTheme.muted)
                                Button("回复") { replyTo = comment }.font(.caption2)
                                if comment.userId == state.me?.id || state.me?.role == "admin" {
                                    Button("删除", role: .destructive) { Task { await delete(comment) } }
                                        .font(.caption2)
                                }
                            }
                        }
                        .padding(.leading, comment.parentId == nil ? 0 : 22)
                        .swipeActions(edge: .trailing) {
                            if comment.userId == state.me?.id || state.me?.role == "admin" {
                                Button("删除", role: .destructive) { Task { await delete(comment) } }
                            }
                        }
                    }
                }
                if let replyTo {
                    HStack {
                        Text("回复 @\(replyTo.name ?? "成员")").font(.caption).lineLimit(1)
                        Spacer()
                        Button { self.replyTo = nil } label: { Image(systemName: "xmark.circle.fill") }
                    }
                    .padding(.horizontal, 12).padding(.vertical, 7)
                    .background(WTheme.raised)
                }
                HStack(spacing: 10) {
                    TextField(replyTo == nil ? "写评论…" : "写下回复…", text: $text)
                        .textFieldStyle(.roundedBorder)
                    Button(sending ? "发送中…" : "发送") { Task { await send() } }
                        .disabled(sending || text.trimmingCharacters(in: .whitespaces).isEmpty)
                }
                .padding(12)
                .background(WTheme.panel)
            }
            .navigationTitle("评论 \(comments.count)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("关闭") { dismiss() } } }
            .task { await load() }
        }
    }

    private func parentName(_ comment: VideoComment) -> String? {
        guard let parentId = comment.parentId else { return nil }
        return comments.first(where: { $0.id == parentId })?.name ?? "成员"
    }

    private func load() async {
        loading = true
        defer { loading = false }
        do {
            let response: VideoCommentsResponse = try await APIClient.shared.get("/api/videos/\(video.id)/comments")
            comments = response.comments
            onCount(response.count ?? response.comments.count)
        } catch { state.report(error) }
    }

    private func send() async {
        let content = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !content.isEmpty, !sending else { return }
        sending = true
        defer { sending = false }
        var body: [String: Any] = ["content": content]
        if let parentId = replyTo?.id { body["parentId"] = parentId }
        do {
            _ = try await OAService.json("POST", "/api/videos/\(video.id)/comments", body: body)
            text = ""
            replyTo = nil
            await load()
        } catch { state.report(error) }
    }

    private func delete(_ comment: VideoComment) async {
        do {
            _ = try await OAService.json("DELETE", "/api/videos/\(video.id)/comments/\(comment.id)")
            await load()
        } catch { state.report(error) }
    }
}

struct SharedVideoView: View {
    @EnvironmentObject var state: AppState
    let videoId: String
    @State private var video: VideoItem?
    @State private var failed = false

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            if let video {
                VideoPlayerRepresentable(url: APIClient.shared.fileURL(video.video), active: true)
            } else if failed {
                VStack(spacing: 12) {
                    Text("视频不存在或已被删除").foregroundStyle(.white)
                    Button("关闭") { dismiss() }.foregroundStyle(WTheme.acid)
                }
            } else {
                ProgressView().tint(.white)
            }
        }
        .task { await load() }
    }

    @Environment(\.dismiss) private var dismiss

    private func load() async {
        do {
            let response: VideoDetailResponse = try await APIClient.shared.get("/api/videos/\(videoId)")
            video = response.video
        } catch {
            failed = true
        }
    }
}

private struct VideoDetailResponse: Codable { let video: VideoItem }
private struct SharedVideoLink: Identifiable { let id: String }
