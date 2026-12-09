import Foundation

enum APIError: LocalizedError, Equatable {
    case invalidURL
    case unauthorized
    case forbidden
    case notFound
    case payloadTooLarge
    case rateLimited
    case server(Int)
    case network(String)
    case decoding(String)
    case message(String)

    var errorDescription: String? {
        switch self {
        case .invalidURL: return "服务器地址无效"
        case .unauthorized: return "登录已失效，请重新登录"
        case .forbidden: return "没有权限执行此操作"
        case .notFound: return "请求的内容不存在"
        case .payloadTooLarge: return "内容或文件超过允许的大小"
        case .rateLimited: return "操作过于频繁，请稍后再试"
        case .server: return "服务器暂时不可用，请稍后重试"
        case .network: return "网络连接失败，请检查网络后重试"
        case .decoding: return "服务器返回格式无法解析"
        case .message(let text): return text
        }
    }

    static func status(_ code: Int, serverMessage: String?) -> APIError {
        switch code {
        case 401: return .unauthorized
        case 403: return .forbidden
        case 404: return .notFound
        case 413: return .payloadTooLarge
        case 429: return .rateLimited
        case 500...599: return .server(code)
        default: return .message(serverMessage?.isEmpty == false ? serverMessage! : "请求失败 (\(code))")
        }
    }
}

actor APIClient {
    static let shared = APIClient()
    nonisolated let baseURL: URL
    private let session: URLSession
    private let decoder: JSONDecoder
    private let encoder: JSONEncoder

    init(baseURL: URL = URL(string: "https://oa.wepo2021.org")!, session: URLSession? = nil) {
        self.baseURL = baseURL
        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = 45
        config.timeoutIntervalForResource = 300
        config.waitsForConnectivity = true
        self.session = session ?? URLSession(configuration: config)
        self.decoder = JSONDecoder()
        self.decoder.dateDecodingStrategy = .custom { decoder in
            let container = try decoder.singleValueContainer()
            let raw = try container.decode(String.self)
            let formatter = ISO8601DateFormatter()
            formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
            if let date = formatter.date(from: raw) { return date }
            formatter.formatOptions = [.withInternetDateTime]
            if let date = formatter.date(from: raw) { return date }
            throw DecodingError.dataCorruptedError(in: container, debugDescription: "Invalid ISO date")
        }
        self.encoder = JSONEncoder()
    }

    func raw(_ method: String, _ path: String, body: Encodable? = nil, authenticated: Bool = true) async throws -> Data {
        guard let url = URL(string: path, relativeTo: baseURL) else { throw APIError.invalidURL }
        var request = URLRequest(url: url)
        request.httpMethod = method
        request.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        if authenticated, let token = KeychainStore.shared.token, !token.isEmpty {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        if let body { request.httpBody = try encoder.encode(AnyEncodable(body)) }
        do {
            let (data, response) = try await session.data(for: request)
            guard let http = response as? HTTPURLResponse else { throw APIError.network("无效响应") }
            if !(200...299).contains(http.statusCode) {
                let serverMessage = try? decoder.decode(APIErrorEnvelope.self, from: data).error
                // 登录/注册等匿名接口的 401 表示凭据或验证码错误，不是现有会话失效。
                if http.statusCode == 401 && !authenticated {
                    throw APIError.message(serverMessage?.isEmpty == false ? serverMessage! : "登录失败，请检查凭据")
                }
                throw APIError.status(http.statusCode, serverMessage: serverMessage)
            }
            return data
        } catch let error as APIError {
            throw error
        } catch {
            if error is CancellationError { throw error }
            throw APIError.network(error.localizedDescription)
        }
    }

    func request<T: Decodable>(_ method: String, _ path: String, body: Encodable? = nil, as type: T.Type = T.self, authenticated: Bool = true) async throws -> T {
        let data = try await raw(method, path, body: body, authenticated: authenticated)
        do { return try decoder.decode(T.self, from: data) }
        catch {
            throw APIError.decoding(String(describing: error))
        }
    }

    func get<T: Decodable>(_ path: String, as type: T.Type = T.self) async throws -> T {
        try request("GET", path, as: type)
    }

    func post<T: Decodable>(_ path: String, body: Encodable? = EmptyBody(), as type: T.Type = T.self, authenticated: Bool = true) async throws -> T {
        try request("POST", path, body: body, as: type, authenticated: authenticated)
    }

    func patch<T: Decodable>(_ path: String, body: Encodable, as type: T.Type = T.self) async throws -> T {
        try request("PATCH", path, body: body, as: type)
    }

    func delete<T: Decodable>(_ path: String, as type: T.Type = T.self) async throws -> T {
        try request("DELETE", path, as: type)
    }

    func translate(messageId: String, text: String, target: LanguageCode) async throws -> TranslationResult {
        try await post("/api/translate", body: TranslationRequest(messageId: messageId, text: text, target: target.rawValue))
    }

    nonisolated func fileURL(_ path: String?) -> URL? {
        guard let path, !path.isEmpty else { return nil }
        let absolute = path.hasPrefix("http://") || path.hasPrefix("https://")
        let resolved: URL?
        if absolute {
            resolved = URL(string: path)
        } else {
            // 字符串拼接保留查询串，避免 appendingPathComponent 将 "?" 转义成 "%3F"。
            let root = baseURL.absoluteString.hasSuffix("/") ? String(baseURL.absoluteString.dropLast()) : baseURL.absoluteString
            let relative = path.hasPrefix("/") ? path : "/" + path
            resolved = URL(string: root + relative)
        }
        guard let url = resolved, var components = URLComponents(url: url, resolvingAgainstBaseURL: false) else { return nil }
        let sameWorkspace = !absolute ||
            (components.scheme?.lowercased() == baseURL.scheme?.lowercased() &&
             components.host?.lowercased() == baseURL.host?.lowercased() &&
             components.port == baseURL.port)
        if sameWorkspace, components.path.hasPrefix("/api/"),
           let token = KeychainStore.shared.token, !token.isEmpty {
            var items = components.queryItems ?? []
            if !items.contains(where: { $0.name == "token" }) {
                items.append(URLQueryItem(name: "token", value: token))
            }
            components.queryItems = items
        }
        return components.url
    }
}

private struct APIErrorEnvelope: Decodable { let error: String? }
struct EmptyBody: Encodable {}
struct AnyEncodable: Encodable {
    private let encodeValue: (Encoder) throws -> Void
    init(_ value: Encodable) { self.encodeValue = value.encode }
    func encode(to encoder: Encoder) throws { try encodeValue(encoder) }
}

extension JSONDecoder {
    static let wepo: JSONDecoder = {
        let decoder = JSONDecoder()
        decoder.keyDecodingStrategy = .useDefaultKeys
        return decoder
    }()
}
