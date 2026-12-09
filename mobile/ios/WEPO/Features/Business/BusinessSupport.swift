import SwiftUI
import Foundation

// MARK: - 业务响应模型

/// bootstrap 中与人事/管理相关的字段。现有 User 未包含 joinDate、contractEnd 等，
/// 因此在业务模块内单独解码，避免修改共享模型。
struct BusinessMember: Codable, Identifiable, Hashable {
    let id: String
    var name: String
    var username: String?
    var title: String?
    var deptId: String?
    var role: String?
    var employeeNo: String?
    var email: String?
    var phone: String?
    var avatarUrl: String?
    var online: Bool?
    var status: String?
    var freezeReason: String?
    var frozenAt: String?
    var joinDate: String?
    var contractEnd: String?
    var employmentType: String?
    var probationPassedAt: String?
    var leftAt: String?
    var storageQuota: Int64?
    var storageUsed: Int64?

    init(user: User) {
        id = user.id
        name = user.name
        username = user.username
        title = user.title
        deptId = user.deptId
        role = user.role
        employeeNo = user.employeeNo
        email = user.email
        phone = user.phone
        avatarUrl = user.avatarUrl
        online = user.online
        status = user.status
        freezeReason = user.freezeReason
        frozenAt = user.frozenAt
        storageQuota = user.storageQuota
        storageUsed = user.storageUsed
    }
}

struct BusinessBootstrap: Decodable {
    var me: BusinessMember?
    var users: [BusinessMember] = []
    var departments: [Department] = []
    var conversations: [Conversation]?
    var approvals: [Approval]?
    var documents: [Document]?
    var drive: [DriveItem]?
    var auditLogs: [AuditLog]?
    var meetings: [Meeting]?
}

struct AuditLog: Codable, Identifiable, Hashable {
    let id: String
    var userId: String?
    var action: String = ""
    var target: String = ""
    var ip: String?
    var createdAt: String?
}

struct AuditLogResponse: Codable {
    var logs: [AuditLog] = []
    var total: Int = 0
    var limit: Int?
    var offset: Int?
}

struct AdminStats: Codable {
    var users: Int?
    var departments: Int?
    var conversations: Int?
    var groups: Int?
    var messages: Int?
    var pendingApprovals: Int?
    var pendingDocuments: Int?
    var storage: Int64?
    var online: Int?
    var audit: Int?
}

struct RegisterLink: Codable, Identifiable, Hashable {
    let id: String
    var token: String?
    var url: String = ""
    var createdAt: String?
    var expiresAt: String?
    var maxUses: Int = 1
    var usedCount: Int = 0
    var deptId: String?
    var title: String?
    var name: String?
    var status: String = "active"
}

struct RegisterLinksResponse: Codable { var links: [RegisterLink] = [] }
struct RegisterLinkResponse: Codable { var link: RegisterLink }
struct DepartmentResponse: Codable { var department: Department }
struct CreatedUserResponse: Codable {
    var user: BusinessMember
    var initialPassword: String?
}

struct AppRelease: Codable {
    var platform: String?
    var versionCode: Int?
    var versionName: String?
    var apkUrl: String?
    var size: Int64?
    var sha256: String?
    var notes: String?
    var force: Bool?
    var minSupportedVersionCode: Int?
    var publishedAt: String?
    var serverTime: String?
}

struct DingAudioResult: Codable {
    var ok: Bool?
    var item: DriveItem?
}

// MARK: - 日期与数字

enum BusinessDate {
    private static let dayFormatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "zh_CN")
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter
    }()

    private static let dateTimeFormatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "zh_CN")
        formatter.dateFormat = "yyyy-MM-dd HH:mm"
        return formatter
    }()

    static func parse(_ raw: String?) -> Date? {
        guard let raw, !raw.isEmpty else { return nil }
        if raw.count == 10 {
            return dayFormatter.date(from: raw)
        }
        let fractional = ISO8601DateFormatter()
        fractional.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let date = fractional.date(from: raw) { return date }
        return ISO8601DateFormatter().date(from: raw)
    }

    static func day(_ raw: String?) -> String {
        guard let date = parse(raw) else { return "—" }
        return dayFormatter.string(from: date)
    }

    static func dateTime(_ raw: String?) -> String {
        guard let date = parse(raw) else { return "—" }
        return dateTimeFormatter.string(from: date)
    }

    static func dayString(_ date: Date) -> String { dayFormatter.string(from: date) }

    static func defaultContractDate(joinDate: String?) -> String {
        let start = parse(joinDate) ?? Date()
        let end = Calendar.current.date(byAdding: .year, value: 3, to: start) ?? Date()
        return dayString(end)
    }

    static func days(from now: Date = Date(), to raw: String?) -> Int? {
        guard let date = parse(raw) else { return nil }
        return Calendar.current.dateComponents([.day], from: Calendar.current.startOfDay(for: now), to: Calendar.current.startOfDay(for: date)).day
    }

    static func years(from raw: String?) -> String {
        guard let date = parse(raw) else { return "—" }
        let days = max(0, Calendar.current.dateComponents([.day], from: date, to: Date()).day ?? 0)
        return String(format: "%.1f", Double(days) / 365.0)
    }
}

enum BusinessFormat {
    static func bytes(_ value: Int64?) -> String {
        guard let value else { return "—" }
        return ByteCountFormatter.string(fromByteCount: value, countStyle: .file)
    }

    static func gib(_ value: Int64?) -> String {
        String(format: "%.2f", Double(value ?? 0) / 1024.0 / 1024.0 / 1024.0)
    }

    static func role(_ role: String?) -> String {
        switch role {
        case "admin": return "管理员"
        case "exec": return "高管"
        case "manager": return "管理者"
        case "employee": return "员工"
        case "bot": return "机器人"
        default: return role?.isEmpty == false ? role! : "成员"
        }
    }

    static func approvalStatus(_ status: String?) -> String {
        switch status {
        case "approved": return "已通过"
        case "rejected": return "已驳回"
        case "withdrawn": return "已撤回"
        case "pending": return "审批中"
        default: return status ?? "未知"
        }
    }

    static func linkStatus(_ status: String?) -> String {
        switch status {
        case "active": return "可用"
        case "expired": return "已过期"
        case "used": return "已用完"
        case "revoked": return "已撤销"
        default: return "已失效"
        }
    }
}

// MARK: - 通用视图

struct BusinessPageHeader: View {
    let eyebrow: String
    let title: String
    let detail: String
    var trailing: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .firstTextBaseline) {
                Text(eyebrow.localized)
                    .font(.system(size: 9, weight: .bold, design: .monospaced))
                    .foregroundStyle(WTheme.muted)
                    .tracking(1.2)
                Spacer()
                if let trailing {
                    Text(trailing.localized).font(.caption2).foregroundStyle(WTheme.faint)
                }
            }
            Text(title.localized).font(.system(size: 29, weight: .black, design: .rounded))
            Text(detail.localized).font(.system(size: 12)).foregroundStyle(WTheme.muted).fixedSize(horizontal: false, vertical: true)
        }
        .padding(.horizontal, WTheme.horizontal)
        .padding(.top, 10)
    }
}

struct BusinessSearchField: View {
    @Binding var text: String
    let placeholder: String

    var body: some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass").font(.caption).foregroundStyle(WTheme.faint)
            TextField(placeholder.localized, text: $text)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
            if !text.isEmpty {
                Button { text = "" } label: { Image(systemName: "xmark.circle.fill") }
                    .foregroundStyle(WTheme.faint)
                    .buttonStyle(.plain)
            }
        }
        .padding(.horizontal, 12)
        .frame(minHeight: 42)
        .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 13, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 13).stroke(WTheme.line))
    }
}

struct BusinessMetric: View {
    let value: String
    let label: String

    var body: some View {
        VStack(alignment: .leading, spacing: 5) {
            Text(value).font(.system(size: 22, weight: .black, design: .rounded)).lineLimit(1)
            Text(label.localized).font(.system(size: 10)).foregroundStyle(WTheme.muted)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(13)
        .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 15, style: .continuous))
    }
}

struct BusinessBadge: View {
    let text: String
    var tone: Tone = .neutral

    enum Tone { case neutral, accent, danger }

    var body: some View {
        Text(text.localized)
            .font(.system(size: 9, weight: .bold))
            .lineLimit(1)
            .padding(.horizontal, 7)
            .padding(.vertical, 4)
            .foregroundStyle(tone == .danger ? WTheme.danger : WTheme.ink)
            .background(background, in: Capsule())
    }

    private var background: Color {
        switch tone {
        case .neutral: return WTheme.line
        case .accent: return WTheme.acid.opacity(0.65)
        case .danger: return WTheme.danger.opacity(0.12)
        }
    }
}

struct BusinessCard<Content: View>: View {
    @ViewBuilder let content: Content

    var body: some View {
        content
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 17, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 17).stroke(WTheme.line.opacity(0.65)))
    }
}

struct BusinessMemberRow: View {
    let member: BusinessMember
    var department: String?
    var trailing: String?

    var body: some View {
        HStack(spacing: 11) {
            AvatarView(name: member.name, url: APIClient.shared.fileURL(member.avatarUrl), size: 38)
            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 6) {
                    Text(member.name).font(.system(size: 14, weight: .semibold))
                    if member.status == "frozen" {
                        BusinessBadge(text: "冻结", tone: .danger)
                    }
                }
                Text([member.title, department].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · "))
                    .font(.caption2)
                    .foregroundStyle(WTheme.muted)
                    .lineLimit(1)
            }
            Spacer(minLength: 6)
            if let trailing {
                Text(trailing).font(.system(size: 9, design: .monospaced)).foregroundStyle(WTheme.faint)
            }
        }
        .padding(.vertical, 3)
    }
}

struct BusinessLoadingRow: View {
    var body: some View {
        HStack(spacing: 10) {
            ProgressView()
            Text("正在加载…").font(.caption).foregroundStyle(WTheme.muted)
        }
        .frame(maxWidth: .infinity)
        .padding(24)
    }
}

struct BusinessPickerField<Selection: Hashable>: View {
    let label: String
    @Binding var selection: Selection
    let options: [(String, Selection)]

    var body: some View {
        VStack(alignment: .leading, spacing: 7) {
            Text(label.localized).font(.system(size: 10, weight: .bold)).foregroundStyle(WTheme.muted).tracking(1.1)
            Menu {
                ForEach(Array(options.enumerated()), id: \.offset) { _, option in
                    Button(option.0.localized) { selection = option.1 }
                }
            } label: {
                HStack {
                    Text(selectedTitle.localized).font(.system(size: 14)).foregroundStyle(WTheme.ink)
                    Spacer()
                    Image(systemName: "chevron.up.chevron.down").font(.caption2).foregroundStyle(WTheme.faint)
                }
                .padding(.horizontal, 14)
                .frame(minHeight: 48)
                .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 14))
                .overlay(RoundedRectangle(cornerRadius: 14).stroke(WTheme.line))
            }
        }
    }

    private var selectedTitle: String {
        options.first(where: { $0.1 == selection })?.0 ?? "请选择"
    }
}

struct BusinessConfirmation: Identifiable {
    let id = UUID()
    let title: String
    let message: String
    var confirmTitle = "确认"
    var destructive = false
    let action: () -> Void
}

extension View {
    func businessConfirmation(_ confirmation: Binding<BusinessConfirmation?>) -> some View {
        alert(item: confirmation) { item in
            Alert(
                title: Text(item.title.localized),
                message: Text(item.message.localized),
                primaryButton: item.destructive
                    ? .destructive(Text(item.confirmTitle.localized), action: item.action)
                    : .default(Text(item.confirmTitle.localized), action: item.action),
                secondaryButton: .cancel(Text("取消".localized))
            )
        }
    }
}

@MainActor
enum BusinessFeedback {
    static func success(_ state: AppState, _ text: String) {
        state.toast = ToastMessage(text: text, kind: .success)
    }

    static func failure(_ state: AppState, _ error: Error) {
        state.report(error)
    }
}
