import Foundation
import SwiftUI
import PhotosUI
import QuickLook
import AVFoundation
import UniformTypeIdentifiers

// MARK: - 选择器

struct PhotoPicker: UIViewControllerRepresentable {
    var selectionLimit = 1
    let onPicked: ([Data], [String]) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(onPicked: onPicked) }

    func makeUIViewController(context: Context) -> PHPickerViewController {
        var config = PHPickerConfiguration(photoLibrary: .shared())
        config.selectionLimit = selectionLimit
        config.filter = .any(of: [.images, .videos])
        let controller = PHPickerViewController(configuration: config)
        controller.delegate = context.coordinator
        return controller
    }

    func updateUIViewController(_ uiViewController: PHPickerViewController, context: Context) {}

    final class Coordinator: NSObject, PHPickerViewControllerDelegate {
        let onPicked: ([Data], [String]) -> Void
        init(onPicked: @escaping ([Data], [String]) -> Void) { self.onPicked = onPicked }

        func picker(_ picker: PHPickerViewController, didFinishPicking results: [PHPickerResult]) {
            picker.dismiss(animated: true)
            guard !results.isEmpty else { return }
            let group = DispatchGroup()
            let lock = NSLock()
            var loaded: [Int: (Data, String)] = [:]
            let stamp = Int(Date().timeIntervalSince1970)
            for (index, result) in results.enumerated() {
                group.enter()
                let provider = result.itemProvider
                if provider.hasItemConformingToTypeIdentifier(UTType.image.identifier) {
                    provider.loadDataRepresentation(forTypeIdentifier: UTType.image.identifier) { data, _ in
                        defer { group.leave() }
                        // 统一转 JPEG，避免 HEIC 数据与 .jpg 文件名/服务端校验不一致。
                        guard let data, let image = UIImage(data: data),
                              let jpeg = image.jpegData(compressionQuality: 0.86) else { return }
                        lock.lock()
                        loaded[index] = (jpeg, "ios-\(stamp)-\(index).jpg")
                        lock.unlock()
                    }
                } else if provider.hasItemConformingToTypeIdentifier(UTType.movie.identifier) {
                    provider.loadFileRepresentation(forTypeIdentifier: UTType.movie.identifier) { url, _ in
                        defer { group.leave() }
                        guard let url, let data = try? Data(contentsOf: url) else { return }
                        // 保留相册原始容器扩展名；把 MOV 命名为 MP4 会导致部分播放器无法识别。
                        let rawExtension = url.pathExtension.lowercased()
                        let extensionName = ["mp4", "mov", "m4v"].contains(rawExtension) ? rawExtension : "mov"
                        lock.lock()
                        loaded[index] = (data, "ios-\(stamp)-\(index).\(extensionName)")
                        lock.unlock()
                    }
                } else {
                    group.leave()
                }
            }
            group.notify(queue: .main) {
                let sorted = loaded.sorted { $0.key < $1.key }.map(\.value)
                self.onPicked(sorted.map(\.0), sorted.map(\.1))
            }
        }
    }
}

struct DocumentPicker: UIViewControllerRepresentable {
    let onPicked: (URL) -> Void
    func makeCoordinator() -> Coordinator { Coordinator(onPicked: onPicked) }
    func makeUIViewController(context: Context) -> UIDocumentPickerViewController {
        let controller = UIDocumentPickerViewController(forOpeningContentTypes: [.data, .item], asCopy: true)
        controller.delegate = context.coordinator
        controller.allowsMultipleSelection = false
        return controller
    }
    func updateUIViewController(_ uiViewController: UIDocumentPickerViewController, context: Context) {}
    final class Coordinator: NSObject, UIDocumentPickerDelegate {
        let onPicked: (URL) -> Void
        init(onPicked: @escaping (URL) -> Void) { self.onPicked = onPicked }
        func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
            if let url = urls.first { onPicked(url) }
        }
    }
}

// MARK: - 分片上传

@MainActor
final class FileTransferManager: ObservableObject {
    @Published var progress: Double = 0
    @Published var uploading = false
    @Published var lastError: String?
    private var activeUploadId: String?
    private var uploadGeneration = 0
    private var uploadTask: Task<Uploaded, Error>?

    struct Uploaded {
        let fileId: String
        let name: String
        let size: Int64
        var url: String { "/api/files/\(fileId)" }
    }

    func upload(data: Data, name: String, source: String = "message", parentId: String? = nil, visibility: String = "enterprise") async throws -> Uploaded {
        let task = Task<Uploaded, Error> { [weak self] in
            guard let self else { throw CancellationError() }
            return try await self.performUpload(data: data, name: name, source: source, parentId: parentId, visibility: visibility)
        }
        uploadTask = task
        defer { uploadTask = nil }
        return try await withTaskCancellationHandler {
            try await task.value
        } onCancel: {
            task.cancel()
        }
    }

    private func performUpload(data: Data, name: String, source: String, parentId: String?, visibility: String) async throws -> Uploaded {
        uploadGeneration &+= 1
        let generation = uploadGeneration
        uploading = true
        progress = 0
        lastError = nil
        activeUploadId = nil
        defer {
            if generation == uploadGeneration {
                uploading = false
                activeUploadId = nil
            }
        }
        do {
            let chunkSize = 4 * 1024 * 1024
            var initBody: [String: Any] = ["name": name, "size": data.count, "chunkSize": chunkSize, "source": source]
            if let parentId { initBody["parentId"] = parentId }
            if source == "drive" { initBody["visibility"] = visibility }
            let initResult = try await OAService.json("POST", "/api/drive/uploads/init", body: initBody)
            try Task.checkCancellation()
            guard generation == uploadGeneration else { throw CancellationError() }
            let upload = initResult["upload"] as? [String: Any]
            guard let uploadId = (upload?["id"] as? String) ?? (initResult["id"] as? String) else {
                throw APIError.message("上传初始化失败")
            }
            activeUploadId = uploadId
            var offset = 0
            while offset < data.count {
                try Task.checkCancellation()
                guard generation == uploadGeneration, activeUploadId == uploadId else { throw CancellationError() }
                let end = min(offset + chunkSize, data.count)
                let chunk = data.subdata(in: offset..<end)
                try await putChunk(uploadId: uploadId, offset: offset, chunk: chunk)
                try Task.checkCancellation()
                guard generation == uploadGeneration, activeUploadId == uploadId else { throw CancellationError() }
                offset = end
                progress = Double(offset) / Double(max(data.count, 1))
            }
            try Task.checkCancellation()
            guard generation == uploadGeneration, activeUploadId == uploadId else { throw CancellationError() }
            let complete = try await OAService.json("POST", "/api/drive/uploads/\(uploadId)/complete", body: [:])
            try Task.checkCancellation()
            guard generation == uploadGeneration, activeUploadId == uploadId else { throw CancellationError() }
            let item = complete["item"] as? [String: Any]
            guard let fileId = (item?["fileId"] as? String) ?? (item?["id"] as? String) ?? (complete["fileId"] as? String) else {
                throw APIError.message("上传完成但未返回文件标识")
            }
            return Uploaded(fileId: fileId, name: name, size: Int64(data.count))
        } catch is CancellationError {
            throw CancellationError()
        } catch {
            if generation == uploadGeneration {
                lastError = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
            }
            throw error
        }
    }

    func cancelUpload() async {
        guard let uploadId = activeUploadId else {
            uploadGeneration &+= 1
            uploadTask?.cancel()
            uploadTask = nil
            uploading = false
            progress = 0
            return
        }
        activeUploadId = nil
        uploadGeneration &+= 1
        uploadTask?.cancel()
        uploadTask = nil
        uploading = false
        progress = 0
        // 已完成的上传不能再取消；服务端会返回 409，此时保留云盘文件即可。
        _ = try? await OAService.json("DELETE", "/api/drive/uploads/\(uploadId)", body: [:])
    }

    private func putChunk(uploadId: String, offset: Int, chunk: Data) async throws {
        let root = APIClient.shared.baseURL.absoluteString.hasSuffix("/")
            ? String(APIClient.shared.baseURL.absoluteString.dropLast())
            : APIClient.shared.baseURL.absoluteString
        guard var components = URLComponents(string: root + "/api/drive/uploads/\(uploadId)") else {
            throw APIError.invalidURL
        }
        components.queryItems = [URLQueryItem(name: "offset", value: String(offset))]
        guard let url = components.url else { throw APIError.invalidURL }
        var request = URLRequest(url: url)
        request.httpMethod = "PUT"
        request.setValue("application/octet-stream", forHTTPHeaderField: "Content-Type")
        if let token = KeychainStore.shared.token {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        let (data, response) = try await URLSession.shared.upload(for: request, from: chunk)
        guard let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
            var message: String?
            if let object = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] {
                message = object["error"] as? String
            }
            throw APIError.status((response as? HTTPURLResponse)?.statusCode ?? 500, serverMessage: message)
        }
    }

    func download(path: String, preferredName: String? = nil) async throws -> URL {
        guard let url = APIClient.shared.fileURL(path) else { throw APIError.invalidURL }
        let (temporary, response) = try await URLSession.shared.download(from: url)
        guard let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
            throw APIError.status((response as? HTTPURLResponse)?.statusCode ?? 500, serverMessage: nil)
        }
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent("WEPODownloads", isDirectory: true)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let suggested = http.suggestedFilename
        let rawName = preferredName?.isEmpty == false ? preferredName! : suggested
        // 去掉路径分隔符，避免服务端文件名或中文/特殊字符越出缓存目录。
        let invalid = CharacterSet(charactersIn: "/\\\0")
        let cleaned = rawName.components(separatedBy: invalid).joined(separator: "-")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let name = cleaned.isEmpty || cleaned == "download" ? "file" : cleaned
        let target = directory.appendingPathComponent(UUID().uuidString + "-" + name)
        try? FileManager.default.removeItem(at: target)
        try FileManager.default.moveItem(at: temporary, to: target)
        return target
    }
}

// MARK: - 预览与分享

struct QuickLookView: UIViewControllerRepresentable {
    let url: URL
    func makeUIViewController(context: Context) -> QLPreviewController {
        let controller = QLPreviewController()
        controller.dataSource = context.coordinator
        return controller
    }
    func updateUIViewController(_ uiViewController: QLPreviewController, context: Context) {}
    func makeCoordinator() -> Coordinator { Coordinator(url: url) }
    final class Coordinator: NSObject, QLPreviewControllerDataSource {
        let url: URL
        init(url: URL) { self.url = url }
        func numberOfPreviewItems(in controller: QLPreviewController) -> Int { 1 }
        func previewController(_ controller: QLPreviewController, previewItemAt index: Int) -> QLPreviewItem { url as NSURL }
    }
}

struct ShareSheet: UIViewControllerRepresentable {
    let items: [Any]
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }
    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}

// MARK: - 录音

@MainActor
final class VoiceRecorder: NSObject, ObservableObject {
    @Published var recording = false
    @Published var seconds = 0
    private var recorder: AVAudioRecorder?
    private var timer: Timer?
    private var fileURL: URL?

    func start() async -> Bool {
        let granted = await AVAudioApplication.requestRecordPermission()
        guard granted else { return false }
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playAndRecord, mode: .default, options: [.defaultToSpeaker])
        try? session.setActive(true)
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("wepo-\(UUID().uuidString).m4a")
        let settings: [String: Any] = [
            AVFormatIDKey: Int(kAudioFormatMPEG4AAC),
            AVSampleRateKey: 44100,
            AVNumberOfChannelsKey: 1,
            AVEncoderAudioQualityKey: AVAudioQuality.medium.rawValue
        ]
        recorder = try? AVAudioRecorder(url: url, settings: settings)
        guard recorder?.record() == true else { return false }
        fileURL = url
        recording = true
        seconds = 0
        timer = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in
            Task { @MainActor in self?.seconds += 1 }
        }
        return true
    }

    func stop() -> (Data, Int)? {
        recorder?.stop()
        timer?.invalidate()
        timer = nil
        recording = false
        guard let fileURL, let data = try? Data(contentsOf: fileURL) else { return nil }
        try? FileManager.default.removeItem(at: fileURL)
        return (data, max(seconds, 1))
    }

    func cancel() {
        recorder?.stop()
        timer?.invalidate()
        timer = nil
        recording = false
        if let fileURL { try? FileManager.default.removeItem(at: fileURL) }
    }
}

// MARK: - 语音消息播放

/// 全局唯一的语音播放器：同一时间只播放一条语音，再次点击可停止。
@MainActor
final class VoicePlaybackController: ObservableObject {
    static let shared = VoicePlaybackController()

    @Published private(set) var playingId: String?

    private var player: AVPlayer?
    private var endObserver: NSObjectProtocol?

    func isPlaying(_ messageId: String) -> Bool { playingId == messageId }

    func toggle(messageId: String, url: URL) {
        if playingId == messageId {
            stop()
            return
        }
        stop()
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .spokenAudio)
        try? session.setActive(true)
        let item = AVPlayerItem(url: url)
        let player = AVPlayer(playerItem: item)
        self.player = player
        playingId = messageId
        endObserver = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemDidPlayToEndTime,
            object: item,
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor in self?.stop() }
        }
        player.play()
    }

    func stop() {
        player?.pause()
        player = nil
        if let endObserver {
            NotificationCenter.default.removeObserver(endObserver)
        }
        endObserver = nil
        playingId = nil
    }
}
