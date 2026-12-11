import Foundation

enum LanguageCode: String, Codable, CaseIterable, Identifiable {
    case chinese = "zh"
    case english = "en"
    var id: String { rawValue }
    var displayName: String { self == .chinese ? "简体中文" : "English" }
}

struct User: Codable, Identifiable, Hashable {
    let id: String
    var name: String = ""
    var username: String?
    var title: String?
    var deptId: String?
    var role: String?
    var employeeNo: String?
    var phone: String?
    var email: String?
    var avatarUrl: String?
    var coverUrl: String?
    var avatarVersion: Int?
    var profileImageVersion: Int?
    var online: Bool?
    var status: String?
    var freezeReason: String?
    var frozenAt: String?
    var frozenUntil: String?
    var freezeDept: String?
    var settings: UserSettings?
    var storageQuota: Int64?
    var storageUsed: Int64?
    var verified: Bool?
    var searchableByViewer: Bool?
}

struct UserSettings: Codable, Hashable {
    var phoneVisible: Bool?
    var searchable: Bool?
    var onlineStatus: Bool?
    var noticeMessage: Bool?
    var noticeApproval: Bool?
    var noticeAnnouncement: Bool?
    var noticeDnd: Bool?
    var momentsScope: Bool?
    var readReceipt: Bool?
    var reduceMotion: Bool?
    var reduceTransparency: Bool?
}

struct Department: Codable, Identifiable, Hashable {
    let id: String
    var name: String = ""
    var parentId: String?
    var leaderId: String?
    var memberCount: Int?
}

struct Conversation: Codable, Identifiable, Hashable {
    let id: String
    var type: String = "group"
    var name: String = ""
    var ownerId: String = ""
    var memberIds: [String] = []
    var memberCount: Int = 0
    var adminIds: [String]?
    var description: String?
    var announcement: String?
    var allHands: Bool?
    var departmentId: String?
    var avatarVersion: Int?
    var pinned: [String]?
    var muted: [String]?
    var createdAt: String?
    var e2e: E2EState?

    var organizationGroup: Bool { allHands == true || departmentId != nil }
}

struct E2EState: Codable, Hashable {
    var createdBy: String?
    var envelopes: [String: E2EEnvelope]?
}
struct E2EEnvelope: Codable, Hashable { var iv: String = ""; var data: String = "" }

/// 服务端公钥可能是 JWK 对象，也可能是旧客户端写入的 JSON 字符串。
struct PublicKeyJWK: Codable, Hashable {
    var kty: String?
    var crv: String?
    var x: String?
    var y: String?
    var ext: Bool?
    var raw: String?

    init(kty: String? = nil, crv: String? = nil, x: String? = nil, y: String? = nil, ext: Bool? = nil, raw: String? = nil) {
        self.kty = kty
        self.crv = crv
        self.x = x
        self.y = y
        self.ext = ext
        self.raw = raw
    }

    enum CodingKeys: String, CodingKey { case kty, crv, x, y, ext }

    init(from decoder: Decoder) throws {
        let single = try decoder.singleValueContainer()
        if let text = try? single.decode(String.self) {
            raw = text
            if let data = text.data(using: .utf8),
               let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
                kty = object["kty"] as? String
                crv = object["crv"] as? String
                x = object["x"] as? String
                y = object["y"] as? String
                ext = object["ext"] as? Bool
            }
            return
        }
        let container = try decoder.container(keyedBy: CodingKeys.self)
        kty = try container.decodeIfPresent(String.self, forKey: .kty)
        crv = try container.decodeIfPresent(String.self, forKey: .crv)
        x = try container.decodeIfPresent(String.self, forKey: .x)
        y = try container.decodeIfPresent(String.self, forKey: .y)
        ext = try container.decodeIfPresent(Bool.self, forKey: .ext)
        raw = nil
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encodeIfPresent(kty, forKey: .kty)
        try container.encodeIfPresent(crv, forKey: .crv)
        try container.encodeIfPresent(x, forKey: .x)
        try container.encodeIfPresent(y, forKey: .y)
        try container.encodeIfPresent(ext, forKey: .ext)
    }

    var dictionary: [String: Any] {
        var result: [String: Any] = [:]
        if let kty { result["kty"] = kty }
        if let crv { result["crv"] = crv }
        if let x { result["x"] = x }
        if let y { result["y"] = y }
        if let ext { result["ext"] = ext }
        return result
    }
}

struct Message: Codable, Identifiable, Hashable {
    let id: String
    var conversationId: String = ""
    var senderId: String = ""
    var type: String = "text"
    var content: String = ""
    var meta: MessageMeta?
    var createdAt: String = ""
    var readBy: [String]?
    var readCount: Int?
    var recipientCount: Int?
    var isRead: Bool?
    var recalled: Bool?
    var replyTo: String?
    var encrypted: Bool?
    var iv: String?
    var e2e: String?
    var favoritedBy: [String]?
    var simulated: Bool?
}

struct MessageMeta: Codable, Hashable {
    var url: String?
    var name: String?
    var size: Int64?
    var duration: Double?
    var width: Int?
    var height: Int?
    var fileId: String?
    var title: String?
    var desc: String?
    var videoId: String?
    var clientId: String?
    var ding: Bool?
}

struct Bootstrap: Codable {
    var tenant: Tenant?
    var me: User
    var users: [User] = []
    var departments: [Department] = []
    var conversations: [Conversation] = []
    var messages: [Message] = []
    var unreadCounts: [String: Int]?
    var historyClearedAt: [String: String]?
    var notifications: [AppNotification]?
    var friendRequests: [FriendRequest]?
    var friends: [User]?
    var publicKeys: [String: PublicKeyJWK]?
    var approvals: [Approval]?
    var documents: [Document]?
    var announcements: [Announcement]?
    var drive: [DriveItem]?
    var events: [CalendarEvent]?
    var todos: [TodoItem]?
    var meetings: [Meeting]?
    var attendance: [AttendanceRecord]?
    var moments: [Moment]?
}

struct Tenant: Codable { var name: String?; var domain: String?; var founded: String? }

struct AppNotification: Codable, Identifiable {
    let id: String
    var userId: String?
    var type: String?
    var title: String = ""
    var body: String?
    var link: String?
    var read: Bool?
    var createdAt: String?
    var audioUrl: String?
    var audioName: String?
    var senderId: String?
    var senderName: String?
    var freezeReason: String?
}

struct FriendRequest: Codable, Identifiable {
    let id: String
    var from: String?
    var to: String?
    var direction: String?
    var status: String?
    var message: String?
    var createdAt: String?
    var fromUser: User?
    var toUser: User?
}

struct Approval: Codable, Identifiable, Hashable {
    let id: String
    var title: String = ""
    var type: String?
    var status: String?
    var applicantId: String?
    var amount: Double?
    var reason: String?
    var createdAt: String?
    var steps: [ApprovalStep]?
    var revision: Int?
    var form: [String: JSONValue]?
}
struct ApprovalStep: Codable, Hashable { var name: String?; var approverId: String?; var userId: String?; var status: String?; var comment: String?; var time: String? }

struct Document: Codable, Identifiable, Hashable {
    let id: String
    var title: String = ""
    var type: String?
    var secrecy: String?
    var status: String?
    var content: String?
    var authorId: String?
    var createdAt: String?
    var steps: [ApprovalStep]?
}

struct Announcement: Codable, Identifiable, Hashable {
    let id: String
    var title: String = ""
    var content: String?
    var scope: String?
    var authorId: String?
    var createdAt: String?
    var readBy: [String]?
    var shownBy: [String]?
    var category: String?
    var pinned: Bool?
    var showOnEntry: Bool?
    var showOnce: Bool?
}

struct DriveItem: Codable, Identifiable, Hashable {
    let id: String
    var name: String = ""
    var type: String?
    var parentId: String?
    var ownerId: String?
    var size: Int64?
    var ext: String?
    var url: String?
    var fileId: String?
    var visibility: String?
    var createdAt: String?
    var updatedAt: String?
}

struct CalendarEvent: Codable, Identifiable, Hashable {
    let id: String
    var title: String = ""
    var start: String = ""
    var end: String = ""
    var location: String?
    var attendees: [String]?
    var ownerId: String?
}

struct TodoItem: Codable, Identifiable, Hashable {
    let id: String
    var title: String = ""
    var done: Bool?
    var due: String?
    var priority: String?
    var related: String?
    var ownerId: String?
}

struct Meeting: Codable, Identifiable, Hashable {
    let id: String
    var title: String = ""
    var hostId: String?
    var start: String?
    var end: String?
    var roomCode: String?
    var password: String?
    var hasPassword: Bool?
    var visibility: String?
    var status: String?
    var participants: [String]?
    var notes: String?
    var duration: Int?
    var kind: String?
    var mode: String?
}

struct AttendanceRecord: Codable, Identifiable, Hashable {
    var id: String?
    var userId: String?
    var date: String?
    var clockIn: String?
    var clockOut: String?
    var status: String?
    var location: String?
}

struct Moment: Codable, Identifiable, Hashable {
    let id: String
    var authorId: String?
    var content: String?
    var images: [String]?
    var visibility: String?
    var createdAt: String?
    var likes: [String]?
    var comments: [MomentComment]?
}
struct MomentComment: Codable, Identifiable, Hashable { let id: String; var userId: String?; var content: String?; var parentId: String? }

struct JSONValue: Codable, Hashable {
    let raw: String
    init(from decoder: Decoder) throws {
        let container = try decoder.singleValueContainer()
        if let value = try? container.decode(String.self) { raw = value }
        else if let value = try? container.decode(Double.self) { raw = String(value) }
        else if let value = try? container.decode(Bool.self) { raw = String(value) }
        else { raw = "" }
    }
    func encode(to encoder: Encoder) throws {
        var container = encoder.singleValueContainer()
        try container.encode(raw)
    }
}

struct LoginResponse: Codable { let token: String; let user: User }
struct MeEnvelope: Codable { let user: User }
struct ConversationResponse: Codable { let conversation: Conversation }
struct MessagesResponse: Codable { let messages: [Message]; let hasMore: Bool?; let conversation: Conversation? }
struct MessageResponse: Codable { let message: Message; let deduped: Bool? }
struct TranslationRequest: Encodable { let messageId: String; let text: String; let target: String }
struct TranslationResult: Codable { let translatedText: String; let target: String?; let cached: Bool? }
struct SimpleResult: Codable { let ok: Bool? }
