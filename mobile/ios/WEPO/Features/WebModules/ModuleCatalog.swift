import Foundation
import SwiftUI

enum ModuleCatalog: String, CaseIterable, Identifiable {
    case chat, contacts, moments, drive, meetings, calendar
    case attendance, approvals, documents, announcements
    case hr, tools, videos, admin, settings, search, notifications, profile

    var id: String { rawValue }
    var title: String {
        switch self {
        case .chat: return "消息中心"
        case .contacts: return "组织通讯录"
        case .moments: return "企业朋友圈"
        case .drive: return "云端存储"
        case .meetings: return "视频会议"
        case .calendar: return "日程待办"
        case .attendance: return "考勤打卡"
        case .approvals: return "审批中心"
        case .documents: return "公文流转"
        case .announcements: return "公告系统"
        case .hr: return "人事管理"
        case .tools: return "工具箱"
        case .videos: return "视频号"
        case .admin: return "管理后台"
        case .settings: return "个人设置"
        case .search: return "全局搜索"
        case .notifications: return "通知中心"
        case .profile: return "成员资料"
        }
    }
    var icon: String {
        switch self {
        case .chat: return "bubble.left.and.bubble.right"
        case .contacts: return "person.2"
        case .moments: return "circle.grid.3x3"
        case .drive: return "externaldrive"
        case .meetings: return "video"
        case .calendar: return "calendar"
        case .attendance: return "clock"
        case .approvals: return "checklist"
        case .documents: return "doc.text"
        case .announcements: return "megaphone"
        case .hr: return "person.text.rectangle"
        case .tools: return "wrench.and.screwdriver"
        case .videos: return "play.rectangle"
        case .admin: return "shield.checkered"
        case .settings: return "gearshape"
        case .search: return "magnifyingglass"
        case .notifications: return "bell"
        case .profile: return "person.circle"
        }
    }
    var webPath: String {
        switch self {
        case .chat: return "/chat"
        case .contacts: return "/contacts"
        case .moments: return "/moments"
        case .drive: return "/drive"
        case .meetings: return "/meetings"
        case .calendar: return "/calendar"
        case .attendance: return "/attendance"
        case .approvals: return "/approvals"
        case .documents: return "/documents"
        case .announcements: return "/announcements"
        case .hr: return "/hr"
        case .tools: return "/tools"
        case .videos: return "/videos"
        case .admin: return "/admin"
        case .settings: return "/settings"
        case .search: return "/search"
        case .notifications: return "/notifications"
        case .profile: return "/contacts"
        }
    }
    var native: Bool {
        switch self { case .chat, .contacts, .settings: return true; default: return false }
    }
}

struct ModuleDestinationView: View {
    @EnvironmentObject var state: AppState
    let module: ModuleCatalog
    var detailId: String? = nil
    var body: some View {
        switch module {
        case .chat: ConversationListView()
        case .contacts: ContactsView()
        case .settings: SettingsView()
        case .attendance: AttendanceView()
        case .calendar: CalendarTodosView()
        case .approvals:
            if let approval = approvalDetail { ApprovalDetailView(approval: approval) }
            else { ApprovalsView(initialApprovalId: detailId) }
        case .documents:
            if let document = documentDetail { DocumentDetailView(document: document) }
            else { DocumentsView(initialDocumentId: detailId) }
        case .announcements:
            if let announcement = announcementDetail { AnnouncementDetailView(announcement: announcement) }
            else { AnnouncementsView(initialAnnouncementId: detailId) }
        case .notifications: NotificationsView()
        case .drive: DriveBrowserView(folder: nil)
        case .search: GlobalSearchView()
        case .moments: MomentsView()
        case .videos: VideosView()
        case .hr: HRManagementView()
        case .tools: ToolsView()
        case .admin: AdminConsoleView()
        case .profile: ContactsView()
        case .meetings:
            MeetingsView(initialMeetingId: detailId)
        }
    }

    private var approvalDetail: Approval? {
        guard let detailId else { return nil }
        return state.bootstrap?.approvals?.first(where: { $0.id == detailId })
    }

    private var documentDetail: Document? {
        guard let detailId else { return nil }
        return state.bootstrap?.documents?.first(where: { $0.id == detailId })
    }

    private var announcementDetail: Announcement? {
        guard let detailId else { return nil }
        return state.bootstrap?.announcements?.first(where: { $0.id == detailId })
    }
}
