import SwiftUI
import UIKit
import PhotosUI
import ImageIO
import UniformTypeIdentifiers

enum ProfileImageAsset: String, Identifiable {
    case avatar
    case cover

    var id: String { rawValue }

    var serverField: String {
        switch self {
        case .avatar: return "avatarUrl"
        case .cover: return "coverUrl"
        }
    }

    var title: String {
        switch self {
        case .avatar: return "头像"
        case .cover: return "封面"
        }
    }
}

enum ProfileImageKind {
    case registrationAvatar
    case registrationCover
    case avatar
    case cover

    var maxBytes: Int {
        switch self {
        case .registrationAvatar, .avatar: return 3 * 1024 * 1024
        case .registrationCover, .cover: return 5 * 1024 * 1024
        }
    }

    var maxEdge: CGFloat {
        switch self {
        case .registrationAvatar: return 480
        case .registrationCover: return 1600
        case .avatar: return 256
        case .cover: return 1600
        }
    }

    var squareCropped: Bool { self == .avatar }

    var label: String {
        switch self {
        case .registrationAvatar, .avatar: return "头像"
        case .registrationCover, .cover: return "封面"
        }
    }

    var megabytes: Int { maxBytes / 1024 / 1024 }
}

enum ProfileImageError: LocalizedError {
    case readFailed
    case invalid
    case tooLarge(String, Int)

    var errorDescription: String? {
        switch self {
        case .readFailed:
            return "无法读取所选图片，请重新选择"
        case .invalid:
            return "图片文件无效，请选择真实图片"
        case .tooLarge(let label, let megabytes):
            return "\(label)压缩后仍超过 \(megabytes)MB，请换一张图片"
        }
    }
}

/// 将相册图片解码、校正方向、缩放并压缩为服务端接受的 JPEG data URL。
/// 注册与资料编辑都直接提交 data URL，不需要先调用文件上传接口。
enum ProfileImageProcessor {
    static func dataURL(from data: Data, kind: ProfileImageKind) throws -> String {
        guard let source = CGImageSourceCreateWithData(data as CFData, nil) else {
            throw ProfileImageError.invalid
        }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceShouldCacheImmediately: true,
            kCGImageSourceThumbnailMaxPixelSize: Int(kind.maxEdge)
        ]
        guard let cgImage = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else {
            throw ProfileImageError.invalid
        }

        let image = UIImage(cgImage: cgImage)
        let sourceSize = image.size
        guard sourceSize.width > 0, sourceSize.height > 0 else {
            throw ProfileImageError.invalid
        }

        let targetSize: CGSize
        if kind.squareCropped {
            targetSize = CGSize(width: kind.maxEdge, height: kind.maxEdge)
        } else {
            let scale = min(1, kind.maxEdge / max(sourceSize.width, sourceSize.height))
            targetSize = CGSize(
                width: max(1, floor(sourceSize.width * scale)),
                height: max(1, floor(sourceSize.height * scale))
            )
        }

        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        let renderer = UIGraphicsImageRenderer(size: targetSize, format: format)
        let rendered = renderer.image { context in
            UIColor.white.setFill()
            context.fill(CGRect(origin: .zero, size: targetSize))

            if kind.squareCropped {
                let scale = max(targetSize.width / sourceSize.width, targetSize.height / sourceSize.height)
                let drawSize = CGSize(width: sourceSize.width * scale, height: sourceSize.height * scale)
                image.draw(in: CGRect(
                    x: (targetSize.width - drawSize.width) / 2,
                    y: (targetSize.height - drawSize.height) / 2,
                    width: drawSize.width,
                    height: drawSize.height
                ))
            } else {
                image.draw(in: CGRect(origin: .zero, size: targetSize))
            }
        }

        guard var jpeg = rendered.jpegData(compressionQuality: 0.88) else {
            throw ProfileImageError.invalid
        }
        var quality: CGFloat = 0.88
        while jpeg.count > kind.maxBytes && quality > 0.5 {
            quality = max(0.5, quality - 0.08)
            guard let next = rendered.jpegData(compressionQuality: quality) else { break }
            jpeg = next
        }
        guard jpeg.count <= kind.maxBytes else {
            throw ProfileImageError.tooLarge(kind.label, kind.megabytes)
        }
        return "data:image/jpeg;base64,\(jpeg.base64EncodedString())"
    }
}

struct ProfileImagePicker: UIViewControllerRepresentable {
    let onResult: (Result<Data, Error>) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(onResult: onResult) }

    func makeUIViewController(context: Context) -> PHPickerViewController {
        var configuration = PHPickerConfiguration(photoLibrary: .shared())
        configuration.selectionLimit = 1
        configuration.filter = .images
        let controller = PHPickerViewController(configuration: configuration)
        controller.delegate = context.coordinator
        return controller
    }

    func updateUIViewController(_ uiViewController: PHPickerViewController, context: Context) {}

    final class Coordinator: NSObject, PHPickerViewControllerDelegate {
        let onResult: (Result<Data, Error>) -> Void

        init(onResult: @escaping (Result<Data, Error>) -> Void) {
            self.onResult = onResult
        }

        func picker(_ picker: PHPickerViewController, didFinishPicking results: [PHPickerResult]) {
            picker.dismiss(animated: true)
            guard let provider = results.first?.itemProvider else { return }
            provider.loadFileRepresentation(forTypeIdentifier: UTType.image.identifier) { url, error in
                let result: Result<Data, Error>
                if let url, let data = try? Data(contentsOf: url) {
                    result = .success(data)
                } else {
                    result = .failure(error ?? ProfileImageError.readFailed)
                }
                DispatchQueue.main.async { self.onResult(result) }
            }
        }
    }
}

enum ProfileImageLocator {
    static func url(_ raw: String?) -> URL? {
        guard let raw = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else { return nil }
        if raw.hasPrefix("data:") { return URL(string: raw) }
        return APIClient.shared.fileURL(raw)
    }
}

private final class ProfileDataImageCache {
    static let shared = ProfileDataImageCache()
    private let cache = NSCache<NSString, UIImage>()

    init() { cache.countLimit = 24 }

    func image(for raw: String) -> UIImage? {
        let key = raw as NSString
        if let cached = cache.object(forKey: key) { return cached }
        guard raw.hasPrefix("data:image/"), let comma = raw.firstIndex(of: ",") else { return nil }
        let base64 = String(raw[raw.index(after: comma)...])
            .replacingOccurrences(of: "\n", with: "")
            .replacingOccurrences(of: "\r", with: "")
            .replacingOccurrences(of: " ", with: "")
        guard let data = Data(base64Encoded: base64), let image = UIImage(data: data) else { return nil }
        cache.setObject(image, forKey: key)
        return image
    }
}

struct WEPOAvatarView: View {
    let name: String
    let imageURL: String?
    var size: CGFloat = 42

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: size * 0.3, style: .continuous)
                .fill(WTheme.acid.opacity(0.55))
            if let raw = imageURL, let image = ProfileDataImageCache.shared.image(for: raw) {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFill()
                    .frame(width: size, height: size)
                    .clipShape(RoundedRectangle(cornerRadius: size * 0.3, style: .continuous))
            } else {
                AvatarView(name: name, url: ProfileImageLocator.url(imageURL), size: size)
            }
        }
        .frame(width: size, height: size)
    }
}

struct ProfileCoverView: View {
    let imageURL: String?
    var height: CGFloat = 150

    var body: some View {
        ZStack {
            WTheme.raised
            if let raw = imageURL, let image = ProfileDataImageCache.shared.image(for: raw) {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFill()
                    .frame(maxWidth: .infinity)
                    .frame(height: height)
                    .clipped()
            } else if let url = ProfileImageLocator.url(imageURL) {
                AsyncImage(url: url) { phase in
                    switch phase {
                    case .success(let image):
                        image.resizable().scaledToFill()
                    case .failure:
                        placeholder
                    default:
                        ProgressView()
                    }
                }
                .frame(maxWidth: .infinity)
                .frame(height: height)
                .clipped()
            } else {
                placeholder
            }
        }
        .frame(maxWidth: .infinity)
        .frame(height: height)
        .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay {
            RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(WTheme.line, lineWidth: 1)
        }
    }

    private var placeholder: some View {
        VStack(spacing: 7) {
            Image(systemName: "photo.on.rectangle.angled")
                .font(.system(size: 25))
            Text("个人封面").font(.caption2)
        }
        .foregroundStyle(WTheme.faint)
        .frame(maxWidth: .infinity)
        .frame(height: height)
    }
}
