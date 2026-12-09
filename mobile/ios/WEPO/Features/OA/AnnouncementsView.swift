import SwiftUI

struct AnnouncementsView: View {
    @EnvironmentObject var state: AppState
    var initialAnnouncementId: String? = nil
    @State private var handledInitialAnnouncementId: String?
    @State private var deepLinkAnnouncement: Announcement?
    @State private var onlyUnread = false
    @State private var showCreate = false

    private var items: [Announcement] {
        let me = state.me?.id
        let all = state.bootstrap?.announcements ?? []
        let filtered = onlyUnread ? all.filter { !($0.readBy ?? []).contains(me ?? "") } : all
        return filtered.sorted { left, right in
            if (left.pinned == true) != (right.pinned == true) { return left.pinned == true }
            return (left.createdAt ?? "") > (right.createdAt ?? "")
        }
    }

    private var canPublish: Bool {
        ["admin", "exec", "manager"].contains(state.me?.role)
    }

    var body: some View {
        VStack(spacing: 0) {
            Toggle("只看未读", isOn: $onlyUnread)
                .padding(.horizontal, 18).padding(.vertical, 10)

            ScrollView {
                LazyVStack(spacing: 10) {
                    ForEach(items) { item in
                        NavigationLink { AnnouncementDetailView(announcement: item) } label: {
                            VStack(alignment: .leading, spacing: 6) {
                                HStack {
                                    Text(item.title).font(.subheadline.weight(.semibold)).lineLimit(2)
                                    Spacer()
                                    if !(item.readBy ?? []).contains(state.me?.id ?? "") {
                                        Circle().fill(WTheme.danger).frame(width: 7, height: 7)
                                    }
                                }
                                Text("\(item.pinned == true ? "置顶 · " : "")\(item.category ?? "公司通知") · \(item.scope ?? "全员") · \(item.createdAt?.prefix(10) ?? "")")
                                    .font(.caption).foregroundStyle(WTheme.muted)
                                if let content = item.content {
                                    Text(content).font(.caption2).foregroundStyle(WTheme.faint).lineLimit(2)
                                }
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(14).background(WTheme.panel, in: RoundedRectangle(cornerRadius: 14))
                            .padding(.horizontal, 18)
                        }
                        .buttonStyle(.plain)
                    }
                    if items.isEmpty { EmptyStateView(title: "暂无公告", detail: "重要通知会在这里展示") }
                }
                .padding(.vertical, 10)
            }
        }
        .background(WTheme.paper)
        .navigationTitle("公告系统")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if canPublish {
                ToolbarItem(placement: .topBarTrailing) { Button { showCreate = true } label: { Image(systemName: "plus") } }
            }
        }
        .sheet(isPresented: $showCreate) { AnnouncementCreateView() }
        .refreshable { await state.refresh(silent: true) }
        .navigationDestination(item: $deepLinkAnnouncement) { AnnouncementDetailView(announcement: $0) }
        .task { await consumeInitialAnnouncement() }
    }

    private func consumeInitialAnnouncement() async {
        guard let initialAnnouncementId, handledInitialAnnouncementId != initialAnnouncementId else { return }
        handledInitialAnnouncementId = initialAnnouncementId
        if let announcement = state.bootstrap?.announcements?.first(where: { $0.id == initialAnnouncementId }) {
            deepLinkAnnouncement = announcement
            return
        }
        await state.refresh(silent: true)
        if let announcement = state.bootstrap?.announcements?.first(where: { $0.id == initialAnnouncementId }) {
            deepLinkAnnouncement = announcement
        } else {
            state.toast = ToastMessage(text: "公告不存在、已删除或当前无权查看", kind: .error)
        }
    }
}

struct AnnouncementDetailView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    let announcement: Announcement
    @State private var busy = false

    private var canManage: Bool {
        ["admin", "exec"].contains(state.me?.role) || announcement.authorId == state.me?.id
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text(announcement.title).font(.title2.bold())
                Text("\(announcement.scope ?? "全员") · \(announcement.createdAt?.prefix(10) ?? "")")
                    .font(.caption).foregroundStyle(WTheme.muted)
                Text(announcement.content ?? "").font(.body).textSelection(.enabled)
                Divider()
                Text("已读 \((announcement.readBy ?? []).count) 人")
                    .font(.caption).foregroundStyle(WTheme.muted)
                if canManage {
                    HStack(spacing: 10) {
                        WButton(title: busy ? "处理中…" : "DING 催读", icon: "bell.badge", kind: .secondary) { ding() }
                            .disabled(busy)
                        WButton(title: "删除", icon: "trash", kind: .danger) { remove() }
                            .disabled(busy)
                    }
                }
            }
            .padding(20)
        }
        .background(WTheme.paper)
        .navigationTitle("公告详情")
        .navigationBarTitleDisplayMode(.inline)
        .task { await markRead() }
    }

    private func markRead() async {
        _ = try? await OAService.json("POST", "/api/announcements/\(announcement.id)/read")
        _ = try? await OAService.json("POST", "/api/announcements/\(announcement.id)/shown")
        await state.refresh(silent: true)
    }

    private func ding() {
        busy = true
        Task {
            defer { busy = false }
            do {
                _ = try await OAService.json("POST", "/api/announcements/\(announcement.id)/ding")
                state.toast = ToastMessage(text: "已发送催读", kind: .success)
            } catch { state.report(error) }
        }
    }

    private func remove() {
        busy = true
        Task {
            defer { busy = false }
            do {
                _ = try await OAService.json("DELETE", "/api/announcements/\(announcement.id)")
                await state.refresh(silent: true)
                dismiss()
            } catch { state.report(error) }
        }
    }
}

struct AnnouncementCreateView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    @State private var title = ""
    @State private var content = ""
    @State private var scope = "全员"
    @State private var category = "公司通知"
    @State private var pinned = false
    @State private var showOnEntry = true
    @State private var showOnce = true
    @State private var busy = false

    private var scopes: [String] {
        Array(Set(["全员"] + (state.bootstrap?.departments ?? []).map(\.name))).sorted()
    }
    private let categories = ["公司通知", "制度规范", "活动通知", "紧急通知"]

    var body: some View {
        NavigationStack {
            Form {
                TextField("公告标题", text: $title)
                Picker("发布范围", selection: $scope) { ForEach(scopes, id: \.self) { Text($0) } }
                Picker("公告分类", selection: $category) { ForEach(categories, id: \.self) { Text($0) } }
                Toggle("置顶公告", isOn: $pinned)
                Toggle("进入工作台时弹窗", isOn: $showOnEntry)
                if showOnEntry {
                    Toggle("每位成员仅自动弹窗一次", isOn: $showOnce)
                }
                TextField("公告内容", text: $content, axis: .vertical).lineLimit(6...14)
                Button("发布公告") { submit() }
                    .disabled(busy || title.isEmpty || content.isEmpty)
            }
            .navigationTitle("发布公告")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } } }
        }
    }

    private func submit() {
        busy = true
        Task {
            defer { busy = false }
            do {
                _ = try await OAService.json("POST", "/api/announcements", body: [
                    "title": title, "content": content, "scope": scope,
                    "category": category, "pinned": pinned,
                    "showOnEntry": showOnEntry, "showOnce": showOnce
                ])
                state.toast = ToastMessage(text: "公告已发布", kind: .success)
                await self.state.refresh(silent: true)
                dismiss()
            } catch { state.report(error) }
        }
    }
}
