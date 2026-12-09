import SwiftUI
import AVFoundation
import CoreImage
import UIKit

struct ToolsView: View {
    @EnvironmentObject private var state: AppState

    private let columns = [GridItem(.adaptive(minimum: 145), spacing: 11)]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 15) {
                BusinessPageHeader(
                    eyebrow: "15 / TOOLS",
                    title: "工具箱",
                    detail: "扫码、名片、收藏笔记、跨端传输与本地缓存，全部使用原生页面。",
                    trailing: "6 个工具"
                )
                LazyVGrid(columns: columns, spacing: 11) {
                    NavigationLink { BusinessScannerView() } label: {
                        ToolCard(icon: "qrcode.viewfinder", title: "扫一扫", detail: "识别名片、会议、公文与考勤二维码")
                    }
                    NavigationLink { MyBusinessCardQRView() } label: {
                        ToolCard(icon: "person.crop.square.qr", title: "我的二维码", detail: "出示名片，快速打开个人资料")
                    }
                    NavigationLink { BusinessFavoritesNotesView() } label: {
                        ToolCard(icon: "star.fill", title: "收藏与笔记", detail: "消息收藏、公告收藏与本地笔记")
                    }
                    NavigationLink { BusinessTransferView() } label: {
                        ToolCard(icon: "arrow.up.and.down", title: "文件传输助手", detail: "上传文件，跨设备登录同一账号下载")
                    }
                    NavigationLink { BusinessCacheView() } label: {
                        ToolCard(icon: "internaldrive", title: "缓存管理", detail: "清理临时下载，不删除云端文件")
                    }
                    NavigationLink { BusinessPrivacyToolsView() } label: {
                        ToolCard(icon: "hand.raised.fill", title: "隐私与权限", detail: "查看可见范围、设备与系统权限")
                    }
                }
                .padding(.horizontal, WTheme.horizontal)
            }
            .padding(.bottom, 28)
        }
        .background(WTheme.paper)
        .navigationTitle("工具箱")
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct ToolCard: View {
    let icon: String
    let title: String
    let detail: String

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Image(systemName: icon)
                .font(.system(size: 20, weight: .semibold))
                .frame(width: 42, height: 42)
                .background(WTheme.acid.opacity(0.55), in: RoundedRectangle(cornerRadius: 13))
            Text(title.localized).font(.system(size: 14, weight: .bold)).lineLimit(1)
            Text(detail.localized).font(.system(size: 10)).foregroundStyle(WTheme.muted).lineLimit(3)
            Spacer(minLength: 0)
        }
        .frame(maxWidth: .infinity, minHeight: 140, alignment: .leading)
        .padding(13)
        .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 17))
        .foregroundStyle(WTheme.ink)
    }
}

// MARK: - 我的二维码与名片

private struct MyBusinessCardQRView: View {
    @EnvironmentObject private var state: AppState
    @State private var qrImage: UIImage?
    @State private var shareItem: ShareItem?

    var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                if let qrImage {
                    Image(uiImage: qrImage)
                        .interpolation(.none)
                        .resizable()
                        .scaledToFit()
                        .frame(width: 260, height: 260)
                        .padding(14)
                        .background(Color(red: 0.96, green: 0.95, blue: 0.92), in: RoundedRectangle(cornerRadius: 18))
                } else {
                    ProgressView().frame(width: 260, height: 260)
                }
                VStack(spacing: 5) {
                    Text(state.me?.name ?? "").font(.title2.bold())
                    Text("\(state.me?.title ?? "") · \(state.me?.employeeNo ?? "")")
                        .font(.caption).foregroundStyle(WTheme.muted)
                    Text("wepo://contact/\(state.me?.id ?? "")")
                        .font(.system(size: 9, design: .monospaced)).foregroundStyle(WTheme.faint)
                }
                if let qrImage, let png = qrImage.pngData() {
                    WButton(title: "分享二维码", icon: "square.and.arrow.up", kind: .secondary) {
                        let url = FileManager.default.temporaryDirectory
                            .appendingPathComponent("wepo-contact-qr.png")
                        try? png.write(to: url, options: .atomic)
                        shareItem = ShareItem(url: url)
                    }
                    .padding(.horizontal, 28)
                }
                Text("同事使用 WEPO 扫一扫即可打开你的资料。二维码仅包含用户 ID，不包含手机号等隐私信息。")
                    .font(.caption).foregroundStyle(WTheme.muted).multilineTextAlignment(.center)
                    .padding(.horizontal, 28)
            }
            .padding(.vertical, 24)
        }
        .background(WTheme.paper)
        .navigationTitle("我的二维码")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear {
            if qrImage == nil { qrImage = QRCodeGenerator.make("wepo://contact/\(state.me?.id ?? "")") }
        }
        .sheet(item: $shareItem) { item in ShareSheet(items: [item.url]) }
    }
}

private enum QRCodeGenerator {
    static func make(_ value: String, size: CGFloat = 600) -> UIImage? {
        guard let filter = CIFilter(name: "CIQRCodeGenerator") else { return nil }
        filter.setValue(Data(value.utf8), forKey: "inputMessage")
        filter.setValue("M", forKey: "inputCorrectionLevel")
        guard let output = filter.outputImage else { return nil }
        let scale = size / output.extent.width
        let transformed = output.transformed(by: CGAffineTransform(scaleX: scale, y: scale))
        let context = CIContext()
        guard let cgImage = context.createCGImage(transformed, from: transformed.extent) else { return nil }
        return UIImage(cgImage: cgImage)
    }
}

// MARK: - 原生扫一扫

/// 扫码结果的跳转目标；与 `navigationDestination(item:)` 配合使用。
private enum ScannerRoute: Hashable, Identifiable {
    case contact(User)
    case document(String)
    case meeting(String)
    case attendance

    var id: String {
        switch self {
        case .contact(let user): return "contact-\(user.id)"
        case .document(let id): return "doc-\(id)"
        case .meeting(let id): return "meeting-\(id)"
        case .attendance: return "attendance"
        }
    }
}

private struct BusinessScannerView: View {
    @EnvironmentObject private var state: AppState
    @StateObject private var scanner = QRScanner()
    @State private var result: BusinessScanResult?
    @State private var route: ScannerRoute?

    var body: some View {
        VStack(spacing: 16) {
            if scanner.authorizationDenied {
                VStack(spacing: 12) {
                    Image(systemName: "camera.fill").font(.system(size: 38)).foregroundStyle(WTheme.muted)
                    Text("摄像头未授权，无法扫码").font(.headline)
                    Text("请在系统设置中允许 WEPO 使用摄像头；也可以手动输入会议房间号或复制二维码内容。")
                        .font(.caption).foregroundStyle(WTheme.muted).multilineTextAlignment(.center)
                    WButton(title: "打开系统设置", icon: "gear", kind: .secondary) {
                        UIApplication.shared.open(URL(string: UIApplication.openSettingsURLString)!)
                    }
                    .padding(.horizontal, 30)
                }
                .padding(28)
            } else {
                CameraPreview(session: scanner.session)
                    .frame(height: 360)
                    .clipShape(RoundedRectangle(cornerRadius: 22))
                    .overlay {
                        RoundedRectangle(cornerRadius: 22).stroke(WTheme.acid, lineWidth: 2).padding(34)
                    }
                    .padding(.horizontal, 18)
                    .accessibilityLabel("二维码取景框")

                if let result {
                    BusinessCard {
                        VStack(alignment: .leading, spacing: 7) {
                            Text(result.title).font(.headline)
                            Text(result.detail).font(.caption).foregroundStyle(WTheme.muted)
                            Text(result.raw).font(.system(size: 9, design: .monospaced)).foregroundStyle(WTheme.faint).textSelection(.enabled)
                            HStack {
                                Button("复制原始内容") {
                                    UIPasteboard.general.string = result.raw
                                    BusinessFeedback.success(state, "扫码内容已复制")
                                }
                                .font(.caption)
                                Spacer()
                                Button(result.actionTitle) { open(result) }.font(.caption.bold())
                            }
                        }
                    }
                    .padding(.horizontal, 18)
                } else {
                    Text("支持 wepo://contact、meeting、doc、attendance，以及普通文本和链接。")
                        .font(.caption2).foregroundStyle(WTheme.faint)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 28)
                }
                Button("重新扫描") {
                    result = nil
                    scanner.reset()
                    scanner.start()
                }
                .font(.caption)
            }
            Spacer()
        }
        .padding(.top, 12)
        .background(WTheme.paper)
        .navigationTitle("扫一扫")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear {
            scanner.onCode = { raw in
                guard result == nil else { return }
                result = interpret(raw)
                scanner.stop()
                UIImpactFeedbackGenerator(style: .medium).impactOccurred()
            }
            scanner.requestAndStart()
        }
        .onDisappear { scanner.stop() }
        .navigationDestination(item: $route) { route in
            switch route {
            case .contact(let user): ProfileView(user: user)
            case .document(let id): DocumentsView(initialDocumentId: id)
            case .meeting(let id): MeetingsView(initialMeetingId: id)
            case .attendance: AttendanceView()
            }
        }
    }

    private func interpret(_ raw: String) -> BusinessScanResult {
        if let match = raw.range(of: #"^wepo://contact/[\w-]+$"#, options: .regularExpression) {
            let id = String(raw[match.lowerBound...]).replacingOccurrences(of: "wepo://contact/", with: "")
            let user = state.bootstrap?.users.first { $0.id == id }
            return BusinessScanResult(raw: raw, title: user?.name ?? "员工名片", detail: user.map { "\($0.title ?? "") · \($0.employeeNo ?? "")" } ?? "组织通讯录", kind: .contact(id))
        }
        if raw.hasPrefix("wepo://meeting/") {
            let id = raw.replacingOccurrences(of: "wepo://meeting/", with: "")
            let meeting = state.bootstrap?.meetings?.first { $0.id == id }
            return BusinessScanResult(raw: raw, title: meeting?.title ?? "会议签到", detail: meeting?.roomCode ?? "进入会议房间", kind: .meeting(id))
        }
        if raw.hasPrefix("wepo://doc/") {
            let id = raw.replacingOccurrences(of: "wepo://doc/", with: "")
            let doc = state.bootstrap?.documents?.first { $0.id == id }
            return BusinessScanResult(raw: raw, title: doc?.title ?? "公文链接", detail: "打开公文详情", kind: .document(id))
        }
        if raw == "wepo://attendance" {
            return BusinessScanResult(raw: raw, title: "考勤签到", detail: "打开定位考勤", kind: .attendance)
        }
        if let url = URL(string: raw), ["http", "https"].contains(url.scheme?.lowercased() ?? "") {
            return BusinessScanResult(raw: raw, title: "网页链接", detail: "在系统浏览器中打开", kind: .web(url))
        }
        return BusinessScanResult(raw: raw, title: "未识别的二维码内容", detail: "可复制文本后使用", kind: .text)
    }

    private func open(_ result: BusinessScanResult) {
        scanner.stop()
        switch result.kind {
        case .contact(let id):
            guard let user = state.bootstrap?.users.first(where: { $0.id == id }) else {
                state.toast = ToastMessage(text: "未找到该成员，可能已离开组织", kind: .error)
                return
            }
            route = .contact(user)
        case .document(let id):
            route = .document(id)
        case .attendance:
            route = .attendance
        case .meeting(let id):
            route = .meeting(id)
        case .web(let url):
            UIApplication.shared.open(url)
        case .text:
            UIPasteboard.general.string = result.raw
        }
    }

}

private struct BusinessScanResult: Identifiable {
    let id = UUID()
    let raw: String
    let title: String
    let detail: String
    let kind: Kind
    var actionTitle: String {
        switch kind {
        case .web: return "打开链接"
        case .text: return "复制内容"
        default: return "打开"
        }
    }

    enum Kind {
        case contact(String), meeting(String), document(String), attendance, web(URL), text
    }
}

private struct CameraPreview: UIViewRepresentable {
    let session: AVCaptureSession

    func makeUIView(context: Context) -> CameraPreviewUIView {
        let view = CameraPreviewUIView()
        view.videoPreviewLayer.session = session
        view.videoPreviewLayer.videoGravity = .resizeAspectFill
        return view
    }

    func updateUIView(_ uiView: CameraPreviewUIView, context: Context) {
        uiView.videoPreviewLayer.session = session
    }
}

private final class CameraPreviewUIView: UIView {
    override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }
    var videoPreviewLayer: AVCaptureVideoPreviewLayer { layer as! AVCaptureVideoPreviewLayer }
}

@MainActor
private final class QRScanner: NSObject, ObservableObject, AVCaptureMetadataOutputObjectsDelegate {
    @Published var authorizationDenied = false
    let session = AVCaptureSession()
    var onCode: ((String) -> Void)?
    private var configured = false
    private var stopped = false
    private let queue = DispatchQueue(label: "org.wepo.qrscanner")

    func requestAndStart() {
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized: start()
        case .notDetermined:
            AVCaptureDevice.requestAccess(for: .video) { [weak self] granted in
                Task { @MainActor in
                    self?.authorizationDenied = !granted
                    if granted { self?.start() }
                }
            }
        default:
            authorizationDenied = true
        }
    }

    private func configureIfNeeded() {
        guard !configured else { return }
        configured = true
        session.beginConfiguration()
        session.sessionPreset = .high
        guard let device = AVCaptureDevice.default(for: .video),
              let input = try? AVCaptureDeviceInput(device: device),
              session.canAddInput(input) else {
            session.commitConfiguration()
            authorizationDenied = true
            return
        }
        session.addInput(input)
        let output = AVCaptureMetadataOutput()
        guard session.canAddOutput(output) else {
            session.commitConfiguration()
            return
        }
        session.addOutput(output)
        output.setMetadataObjectsDelegate(self, queue: .main)
        if output.availableMetadataObjectTypes.contains(.qr) { output.metadataObjectTypes = [.qr] }
        session.commitConfiguration()
    }

    func start() {
        stopped = false
        configureIfNeeded()
        guard !session.isRunning else { return }
        queue.async { [session] in session.startRunning() }
    }

    func stop() {
        stopped = true
        // 即使 isRunning 仍为 false，也可能已有 startRunning 排在队列中；
        // 停止任务必须入队，保证页面消失后不会继续占用摄像头。
        guard configured else { return }
        queue.async { [session] in
            if session.isRunning { session.stopRunning() }
        }
    }

    func reset() { stopped = false }

    nonisolated func metadataOutput(_ output: AVCaptureMetadataOutput, didOutput metadataObjects: [AVMetadataObject], from connection: AVCaptureConnection) {
        guard let code = metadataObjects.first(where: { ($0 as? AVMetadataMachineReadableCodeObject)?.type == .qr }) as? AVMetadataMachineReadableCodeObject,
              let value = code.stringValue else { return }
        Task { @MainActor [weak self] in
            guard let self, !self.stopped else { return }
            self.stopped = true
            self.onCode?(value)
        }
    }
}

// MARK: - 收藏、公告收藏与本地笔记

private struct BusinessFavoritesNotesView: View {
    @EnvironmentObject private var state: AppState
    @State private var messages: [Message] = []
    @State private var favoriteDates: [String: String] = [:]
    @State private var announcements: [BusinessLocalFavorite] = []
    @State private var notes: [BusinessNote] = []
    @State private var noteDraft = ""
    @State private var loading = true
    @State private var confirmation: BusinessConfirmation?
    @State private var selectedMessage: Message?
    @State private var selectedAnnouncement: Announcement?

    private var combined: [BusinessFavoriteItem] {
        let messageItems = messages.map { message in
            BusinessFavoriteItem(
                id: message.id,
                title: favoriteText(message),
                subtitle: "消息 · \(DateFormat.relative(favoriteDates[message.id] ?? message.createdAt))",
                at: favoriteDates[message.id] ?? message.createdAt,
                kind: .message(message)
            )
        }
        let announcementItems = announcements.map { item in
            BusinessFavoriteItem(id: item.id, title: item.title, subtitle: "公告 · \(DateFormat.relative(item.at))", at: item.at, kind: .announcement(item))
        }
        return (messageItems + announcementItems).sorted {
            (BusinessDate.parse($0.at) ?? .distantPast) > (BusinessDate.parse($1.at) ?? .distantPast)
        }
    }

    var body: some View {
        List {
            Section("快捷笔记") {
                HStack {
                    TextField("快速记一条笔记…", text: $noteDraft)
                        .textInputAutocapitalization(.sentences)
                    Button("保存") { addNote() }
                        .disabled(noteDraft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
                ForEach(notes) { note in
                    VStack(alignment: .leading, spacing: 4) {
                        Text(note.text).font(.system(size: 14))
                        Text(BusinessDate.dateTime(note.at)).font(.caption2).foregroundStyle(WTheme.faint)
                    }
                    .swipeActions {
                        Button("删除", role: .destructive) { deleteNote(note) }
                    }
                }
                if notes.isEmpty { Text("笔记仅保存在当前设备，不上传服务器。").font(.caption).foregroundStyle(WTheme.muted) }
            }

            Section {
                if loading && messages.isEmpty { BusinessLoadingRow() }
                if combined.isEmpty && !loading { EmptyStateView(title: "还没有收藏", detail: "在消息菜单中收藏，或收藏公告后在这里查看") }
                ForEach(combined) { item in
                    Button { open(item) } label: {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(item.title.isEmpty ? "（无文本内容）" : item.title)
                                .font(.system(size: 14)).lineLimit(3)
                            Text(item.subtitle).font(.caption2).foregroundStyle(WTheme.muted)
                        }
                    }
                    .swipeActions(edge: .trailing) {
                        Button("取消收藏", role: .destructive) { requestRemove(item) }
                    }
                }
            } header: {
                HStack {
                    Text("全部收藏 · \(combined.count)")
                    Spacer()
                    if !combined.isEmpty { Button("清空") { requestClear() }.font(.caption) }
                }
            }
        }
        .listStyle(.insetGrouped)
        .navigationTitle("收藏与笔记")
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .refreshable { await load() }
        .sheet(item: $selectedMessage) { message in
            BusinessFavoriteMessageDetail(message: message, favoriteAt: favoriteDates[message.id])
                .environmentObject(state)
        }
        .navigationDestination(item: $selectedAnnouncement) { announcement in
            AnnouncementDetailView(announcement: announcement)
        }
        .businessConfirmation($confirmation)
    }

    private func favoriteText(_ message: Message) -> String {
        if message.recalled == true { return "该消息已撤回" }
        if let text = state.decryptedMessages[message.id], !text.isEmpty { return text }
        switch message.type {
        case "image": return "[图片] \(message.meta?.name ?? "")"
        case "file": return "[文件] \(message.meta?.name ?? "")"
        case "voice": return "[语音] \(Int(message.meta?.duration ?? 0))″"
        case "video": return "[视频] \(message.meta?.name ?? "")"
        default: return message.content
        }
    }

    private func load() async {
        loading = true
        defer { loading = false }
        notes = BusinessNoteStore.load()
        announcements = BusinessAnnouncementFavoriteStore.load()
        do {
            let response: BusinessFavoritesResponse = try await APIClient.shared.get("/api/me/favorites")
            messages = response.records.map(\.message)
            let userId = state.me?.id ?? ""
            favoriteDates = Dictionary(uniqueKeysWithValues: response.records.map { record in
                (record.message.id, record.favoriteAt?[userId] ?? record.message.createdAt)
            })
            state.decryptMessages(messages)
        } catch { state.report(error) }
    }

    private func addNote() {
        let text = noteDraft.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return }
        notes.insert(BusinessNote(id: UUID().uuidString, text: text, at: ISO8601DateFormatter().string(from: Date())), at: 0)
        BusinessNoteStore.save(notes)
        noteDraft = ""
        BusinessFeedback.success(state, "笔记已保存到本机")
    }

    private func deleteNote(_ note: BusinessNote) {
        notes.removeAll { $0.id == note.id }
        BusinessNoteStore.save(notes)
    }

    private func open(_ item: BusinessFavoriteItem) {
        switch item.kind {
        case .message(let message): selectedMessage = message
        case .announcement(let local):
            guard let announcement = state.bootstrap?.announcements?.first(where: { $0.id == local.announcementId }) else {
                state.toast = ToastMessage(text: "公告不存在或当前无权查看", kind: .error)
                return
            }
            selectedAnnouncement = announcement
        }
    }

    private func requestRemove(_ item: BusinessFavoriteItem) {
        confirmation = BusinessConfirmation(
            title: "取消这条收藏？",
            message: "取消后可重新在消息或公告中收藏。",
            confirmTitle: "取消收藏",
            destructive: true,
            action: { Task { await remove([item]) } }
        )
    }

    private func requestClear() {
        let snapshot = combined
        confirmation = BusinessConfirmation(
            title: "清空全部收藏？",
            message: "将移除当前 \(snapshot.count) 条消息与公告收藏；本地笔记不受影响。",
            confirmTitle: "清空收藏",
            destructive: true,
            action: { Task { await remove(snapshot) } }
        )
    }

    private func remove(_ items: [BusinessFavoriteItem]) async {
        var failed = 0
        for item in items {
            switch item.kind {
            case .message(let message):
                do {
                    _ = try await OAService.json("POST", "/api/messages/\(message.id)/favorite", body: ["favorite": false])
                    messages.removeAll { $0.id == message.id }
                } catch { failed += 1 }
            case .announcement(let local):
                announcements.removeAll { $0.id == local.id }
                BusinessAnnouncementFavoriteStore.save(announcements)
            }
        }
        if failed > 0 {
            state.toast = ToastMessage(text: "有 \(failed) 条消息收藏移除失败，请稍后重试", kind: .error)
        } else {
            BusinessFeedback.success(state, "已移除收藏")
        }
    }
}

private struct BusinessFavoriteItem: Identifiable {
    let id: String
    let title: String
    let subtitle: String
    let at: String
    let kind: Kind
    enum Kind { case message(Message), announcement(BusinessLocalFavorite) }
}

private struct BusinessFavoritesResponse: Decodable {
    var records: [BusinessFavoriteRecord]

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        records = try container.decode([BusinessFavoriteRecord].self, forKey: .messages)
    }

    private enum CodingKeys: String, CodingKey { case messages }
}

private struct BusinessFavoriteRecord: Decodable {
    let message: Message
    var favoriteAt: [String: String]?

    init(from decoder: Decoder) throws {
        message = try Message(from: decoder)
        let container = try decoder.container(keyedBy: CodingKeys.self)
        favoriteAt = try container.decodeIfPresent([String: String].self, forKey: .favoriteAt)
    }

    private enum CodingKeys: String, CodingKey { case favoriteAt }
}

struct BusinessNote: Codable, Identifiable {
    let id: String
    let text: String
    let at: String
}

private enum BusinessNoteStore {
    static let key = "wepo.business.notes"
    static func load() -> [BusinessNote] {
        guard let data = UserDefaults.standard.data(forKey: key), let notes = try? JSONDecoder().decode([BusinessNote].self, from: data) else { return [] }
        return notes
    }
    static func save(_ notes: [BusinessNote]) {
        UserDefaults.standard.set(try? JSONEncoder().encode(notes), forKey: key)
    }
}

struct BusinessLocalFavorite: Codable, Identifiable {
    let id: String
    var announcementId: String { id.hasPrefix("an-") ? String(id.dropFirst(3)) : id }
    let title: String
    let at: String
}

private enum BusinessAnnouncementFavoriteStore {
    static let key = "wepo.favorites"
    static func load() -> [BusinessLocalFavorite] {
        guard let data = UserDefaults.standard.data(forKey: key),
              let raw = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] else { return [] }
        return raw.compactMap { object in
            let kind = object["kind"] as? String
            let announcementId = object["announcementId"] as? String
            let id = object["id"] as? String ?? ""
            guard kind == "announcement" || announcementId != nil || id.hasPrefix("an-") else { return nil }
            let text = object["text"] as? String ?? object["title"] as? String ?? ""
            let at = object["at"] as? String ?? ""
            return BusinessLocalFavorite(id: id, title: text, at: at)
        }
    }

    static func save(_ items: [BusinessLocalFavorite]) {
        // 保留 Web 版同一键中的其他非公告收藏，避免覆盖未知数据。
        var others: [[String: Any]] = []
        if let data = UserDefaults.standard.data(forKey: key),
           let raw = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] {
            others = raw.filter { object in
                let kind = object["kind"] as? String
                let announcementId = object["announcementId"] as? String
                let id = object["id"] as? String ?? ""
                return !(kind == "announcement" || announcementId != nil || id.hasPrefix("an-"))
            }
        }
        let announcements = items.map { ["id": $0.id, "kind": "announcement", "text": $0.title, "at": $0.at] as [String: Any] }
        UserDefaults.standard.set(try? JSONSerialization.data(withJSONObject: others + announcements), forKey: key)
    }
}

private struct BusinessFavoriteMessageDetail: View {
    @EnvironmentObject private var state: AppState
    @Environment(\.dismiss) private var dismiss
    let message: Message
    let favoriteAt: String?
    @State private var shareItem: ShareItem?
    @State private var preview: PreviewItem?
    @State private var working = false

    var body: some View {
        NavigationStack {
            List {
                Section("收藏内容") {
                    Text(displayText).font(.system(size: 15))
                    if message.type == "file" || message.type == "image" || message.type == "voice" {
                        Button(working ? "正在下载…" : "下载 / 预览附件") { Task { await openAttachment() } }
                            .disabled(working || message.meta?.url == nil && message.meta?.fileId == nil)
                    }
                }
                Section("信息") {
                    LabeledContent("发送人", value: state.bootstrap?.users.first { $0.id == message.senderId }?.name ?? message.senderId)
                    LabeledContent("消息时间", value: BusinessDate.dateTime(message.createdAt))
                    LabeledContent("收藏时间", value: BusinessDate.dateTime(favoriteAt))
                    if let conversation = state.bootstrap?.conversations.first(where: { $0.id == message.conversationId }) {
                        LabeledContent("会话", value: conversation.name)
                        NavigationLink("打开会话") { ChatView(conversation: conversation) }
                    }
                }
            }
            .navigationTitle("收藏详情")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("关闭") { dismiss() } } }
            .sheet(item: $shareItem) { ShareSheet(items: [$0.url]) }
            .sheet(item: $preview) { QuickLookView(url: $0.url).ignoresSafeArea() }
        }
    }

    private var displayText: String {
        if message.recalled == true { return "该消息已撤回" }
        if let text = state.decryptedMessages[message.id] { return text }
        return message.content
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

// MARK: - 文件传输助手

private struct BusinessTransferView: View {
    @EnvironmentObject private var state: AppState
    @StateObject private var transfer = FileTransferManager()
    @State private var items: [DriveItem] = []
    @State private var loading = false
    @State private var showPicker = false
    @State private var workingId: String?
    @State private var preview: PreviewItem?
    @State private var shareItem: ShareItem?

    private var transfers: [DriveItem] {
        items.filter { $0.type == "file" && $0.ownerId == state.me?.id }
            .sorted { ($0.createdAt ?? "") > ($1.createdAt ?? "") }
    }

    var body: some View {
        List {
            Section {
                VStack(alignment: .leading, spacing: 10) {
                    Text("跨端文件传输").font(.headline)
                    Text("上传到个人云盘后，可在手机、电脑和 Web 登录同一账号下载。单文件实际上限受服务器配额与网关限制。")
                        .font(.caption).foregroundStyle(WTheme.muted)
                    if transfer.uploading {
                        ProgressView(value: transfer.progress)
                        Text("上传中 \(Int(transfer.progress * 100))%").font(.caption2).foregroundStyle(WTheme.muted)
                    }
                    WButton(title: transfer.uploading ? "上传中…" : "选择文件上传", icon: "arrow.up.doc", enabled: !transfer.uploading) {
                        showPicker = true
                    }
                }
                .padding(.vertical, 4)
            }
            Section("最近传输") {
                if loading && transfers.isEmpty { BusinessLoadingRow() }
                if !loading && transfers.isEmpty { EmptyStateView(title: "还没有传输记录", detail: "上传一个文件即可跨设备访问") }
                ForEach(Array(transfers.prefix(30))) { item in
                    Button { Task { await download(item, share: false) } } label: {
                        HStack(spacing: 11) {
                            Image(systemName: "doc.fill").foregroundStyle(WTheme.muted).frame(width: 28)
                            VStack(alignment: .leading, spacing: 3) {
                                Text(item.name).font(.system(size: 14)).lineLimit(1)
                                Text("\(BusinessFormat.bytes(item.size)) · \(DateFormat.relative(item.createdAt ?? ""))")
                                    .font(.caption2).foregroundStyle(WTheme.muted)
                            }
                            Spacer()
                            if workingId == item.id { ProgressView().controlSize(.small) }
                            else { Image(systemName: "arrow.down.circle").foregroundStyle(WTheme.faint) }
                        }
                    }
                    .contextMenu {
                        Button("下载并分享") { Task { await download(item, share: true) } }
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .navigationTitle("文件传输助手")
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $showPicker) {
            DocumentPicker { url in Task { await upload(url) } }
        }
        .sheet(item: $preview) { QuickLookView(url: $0.url).ignoresSafeArea() }
        .sheet(item: $shareItem) { ShareSheet(items: [$0.url]) }
    }

    private func load() async {
        loading = true
        defer { loading = false }
        do {
            let response: DriveItemsResponse = try await APIClient.shared.get("/api/drive")
            items = response.items
        } catch { state.report(error) }
    }

    private func upload(_ url: URL) async {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        guard let data = try? Data(contentsOf: url), !data.isEmpty else {
            state.toast = ToastMessage(text: "无法读取空文件或所选文件", kind: .error)
            return
        }
        do {
            _ = try await transfer.upload(data: data, name: url.lastPathComponent, source: "drive", parentId: nil, visibility: "private")
            BusinessFeedback.success(state, "传输完成，可在任意设备下载")
            await load()
            await state.refresh(silent: true)
        } catch { state.report(error) }
    }

    private func download(_ item: DriveItem, share: Bool) async {
        workingId = item.id
        defer { workingId = nil }
        do {
            let url = try await transfer.download(path: "/api/drive/\(item.id)/download", preferredName: item.name)
            if share { shareItem = ShareItem(url: url) } else { preview = PreviewItem(url: url) }
        } catch { state.report(error) }
    }
}

// MARK: - 缓存管理

private struct BusinessCacheView: View {
    @EnvironmentObject private var state: AppState
    @State private var temporaryBytes: Int64 = 0
    @State private var urlCacheBytes: Int64 = 0
    @State private var favoritesNoteCount = 0
    @State private var clearing = false
    @State private var confirmation: BusinessConfirmation?

    var body: some View {
        List {
            Section("本机临时数据") {
                LabeledContent("下载预览缓存", value: BusinessFormat.bytes(temporaryBytes))
                LabeledContent("网络图片缓存", value: BusinessFormat.bytes(urlCacheBytes))
                LabeledContent("本机快捷笔记", value: "\(favoritesNoteCount) 条")
                Text("清理下载预览与网络缓存不会删除云端文件、聊天记录、收藏或快捷笔记。")
                    .font(.caption).foregroundStyle(WTheme.muted)
            }
            Section {
                WButton(title: clearing ? "正在清理…" : "清理临时缓存", icon: "trash", kind: .secondary, enabled: !clearing) {
                    confirmation = BusinessConfirmation(
                        title: "清理本机临时缓存？",
                        message: "已下载的临时预览文件会被删除；云端文件、聊天记录、收藏和笔记不受影响。",
                        confirmTitle: "确认清理",
                        destructive: true,
                        action: { Task { await clear() } }
                    )
                }
            }
            Section("空间说明") {
                Text("iOS 可能在存储空间不足时自动回收临时文件。文稿与云盘占用请在云盘或系统设置中查看。")
                    .font(.caption).foregroundStyle(WTheme.muted)
            }
        }
        .navigationTitle("缓存管理")
        .navigationBarTitleDisplayMode(.inline)
        .task { measure() }
        .businessConfirmation($confirmation)
    }

    private func measure() {
        temporaryBytes = BusinessCacheHelpers.directorySize(URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("WEPODownloads", isDirectory: true))
        urlCacheBytes = Int64(URLCache.shared.currentDiskUsage + URLCache.shared.currentMemoryUsage)
        favoritesNoteCount = BusinessNoteStore.load().count
    }

    private func clear() async {
        clearing = true
        defer { clearing = false }
        await Task.yield()
        BusinessCacheHelpers.clearTemporaryDownloads()
        URLCache.shared.removeAllCachedResponses()
        measure()
        BusinessFeedback.success(state, "临时缓存已清理")
    }
}

private enum BusinessCacheHelpers {
    static func directorySize(_ url: URL) -> Int64 {
        let values: [URLResourceKey] = [.isRegularFileKey, .fileSizeKey]
        guard let enumerator = FileManager.default.enumerator(at: url, includingPropertiesForKeys: values) else { return 0 }
        var total: Int64 = 0
        for case let fileURL as URL in enumerator {
            let values = try? fileURL.resourceValues(forKeys: Set(values))
            if values?.isRegularFile == true { total += Int64(values?.fileSize ?? 0) }
        }
        return total
    }

    static func clearTemporaryDownloads() {
        let directory = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("WEPODownloads", isDirectory: true)
        try? FileManager.default.removeItem(at: directory)
        // 清理本模块分享/导出时直接放在 tmp 的审计 CSV。
        if let files = try? FileManager.default.contentsOfDirectory(at: URL(fileURLWithPath: NSTemporaryDirectory()), includingPropertiesForKeys: nil) {
            for file in files where file.lastPathComponent.hasPrefix("wepo-audit-") && file.pathExtension == "csv" {
                try? FileManager.default.removeItem(at: file)
            }
        }
    }
}

// MARK: - 隐私与系统权限（真实入口，无 WebView）

private struct BusinessPrivacyToolsView: View {
    @EnvironmentObject private var state: AppState

    var body: some View {
        List {
            Section("账号安全") {
                NavigationLink { AccountSecurityView() } label: { Label("修改密码、手机号与登录设备", systemImage: "lock.shield") }
                NavigationLink { ProfileView(user: state.me ?? User(id: "")) } label: { Label("个人资料与可见范围", systemImage: "person.crop.circle") }
            }
            Section("系统权限") {
                Button {
                    UIApplication.shared.open(URL(string: UIApplication.openSettingsURLString)!)
                } label: { Label("摄像头、麦克风、相册与定位权限", systemImage: "gear") }
                Text("iOS 的详细权限开关由系统设置管理。WEPO 仅在使用对应功能时申请权限。")
                    .font(.caption).foregroundStyle(WTheme.muted)
            }
            Section("当前账号") {
                LabeledContent("在线状态", value: state.me?.online == true ? "可见" : "不可见")
                LabeledContent("角色", value: BusinessFormat.role(state.me?.role))
                LabeledContent("数据区域", value: APIClient.shared.baseURL.host ?? "企业服务器")
            }
        }
        .navigationTitle("隐私与权限")
        .navigationBarTitleDisplayMode(.inline)
    }
}
