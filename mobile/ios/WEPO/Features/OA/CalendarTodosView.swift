import SwiftUI

struct CalendarTodosView: View {
    @EnvironmentObject var state: AppState
    @State private var segment = 0
    @State private var showCreate = false

    private var events: [CalendarEvent] {
        (state.bootstrap?.events ?? []).sorted { $0.start < $1.start }
    }
    private var todos: [TodoItem] { state.bootstrap?.todos ?? [] }

    var body: some View {
        VStack(spacing: 0) {
            Picker("视图", selection: $segment) {
                Text("日程").tag(0)
                Text("待办").tag(1)
            }
            .pickerStyle(.segmented)
            .padding(.horizontal, 18).padding(.vertical, 10)

            ScrollView {
                LazyVStack(spacing: 10) {
                    if segment == 0 {
                        ForEach(events) { event in
                            NavigationLink { EventEditorView(event: event) } label: { eventRow(event) }
                                .buttonStyle(.plain)
                        }
                        if events.isEmpty { EmptyStateView(title: "暂无日程", detail: "新建日程安排会议或提醒") }
                    } else {
                        ForEach(todos) { todo in
                            HStack(alignment: .top, spacing: 10) {
                                Button {
                                    Task { await toggle(todo) }
                                } label: {
                                    Image(systemName: todo.done == true ? "checkmark.circle.fill" : "circle")
                                        .foregroundStyle(todo.done == true ? WTheme.ink : WTheme.faint)
                                }
                                .buttonStyle(.plain)
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(todo.title).strikethrough(todo.done == true).font(.subheadline.weight(.medium))
                                    Text("截止 \(ISO.displayDateTime(todo.due)) · \(priorityText(todo.priority))")
                                        .font(.caption2).foregroundStyle(WTheme.muted)
                                    if let related = todo.related, !related.isEmpty {
                                        Text(related).font(.caption2).foregroundStyle(WTheme.faint).lineLimit(1)
                                    }
                                }
                                Spacer()
                                NavigationLink { TodoEditorView(todo: todo) } label: {
                                    Image(systemName: "pencil").font(.caption)
                                }
                                .buttonStyle(.plain).foregroundStyle(WTheme.muted)
                                Button(role: .destructive) { Task { await deleteTodo(todo) } } label: {
                                    Image(systemName: "trash").font(.caption)
                                }
                                .buttonStyle(.plain).foregroundStyle(WTheme.danger)
                            }
                            .padding(14).background(WTheme.panel, in: RoundedRectangle(cornerRadius: 14))
                            .padding(.horizontal, 18)
                        }
                        if todos.isEmpty { EmptyStateView(title: "暂无待办", detail: "把要做的事记下来") }
                    }
                }
                .padding(.vertical, 10)
            }
        }
        .background(WTheme.paper)
        .navigationTitle("日程待办")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button { showCreate = true } label: { Image(systemName: "plus") }
            }
        }
        .sheet(isPresented: $showCreate) {
            if segment == 0 { EventEditorView(event: nil) } else { TodoEditorView() }
        }
        .refreshable { await state.refresh(silent: true) }
    }

    private func eventRow(_ event: CalendarEvent) -> some View {
        HStack(spacing: 12) {
            VStack(spacing: 2) {
                Text(shortDate(event.start)).font(.system(size: 12, weight: .black))
                Text(shortTime(event.start)).font(.system(size: 10)).foregroundStyle(WTheme.muted)
            }
            .frame(width: 52)
            VStack(alignment: .leading, spacing: 3) {
                Text(event.title).font(.subheadline.weight(.semibold))
                Text("\(event.location ?? "未设置地点") · \(event.attendees?.count ?? 0) 人")
                    .font(.caption2).foregroundStyle(WTheme.muted)
            }
            Spacer()
            Image(systemName: "chevron.right").font(.caption2).foregroundStyle(WTheme.faint)
        }
        .padding(14).background(WTheme.panel, in: RoundedRectangle(cornerRadius: 14))
        .padding(.horizontal, 18)
    }

    private func toggle(_ todo: TodoItem) async {
        do {
            _ = try await OAService.json("PATCH", "/api/todos/\(todo.id)", body: ["done": todo.done != true])
            await state.refresh(silent: true)
        } catch { state.report(error) }
    }

    private func deleteTodo(_ todo: TodoItem) async {
        do {
            _ = try await OAService.json("DELETE", "/api/todos/\(todo.id)")
            state.toast = ToastMessage(text: "待办已删除", kind: .success)
            await state.refresh(silent: true)
        } catch { state.report(error) }
    }

    private func shortDate(_ raw: String) -> String { ISO.displayDate(raw) }
    private func shortTime(_ raw: String) -> String { ISO.displayTime(raw) }

    private func priorityText(_ raw: String?) -> String {
        switch raw {
        case "low": return "低".localized
        case "high": return "高".localized
        case "urgent": return "紧急".localized
        case "medium": return "普通".localized
        default: return (raw ?? "普通").localized
        }
    }
}

struct EventEditorView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    let event: CalendarEvent?
    @State private var title = ""
    @State private var start = Date().addingTimeInterval(3600)
    @State private var end = Date().addingTimeInterval(7200)
    @State private var location = ""
    @State private var attendeeIds: [String] = []
    @State private var showAttendeePicker = false
    @State private var busy = false

    private var canEdit: Bool {
        guard let event else { return true }
        return event.ownerId == state.me?.id || ["admin", "exec"].contains(state.me?.role)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("日程标题", text: $title).disabled(!canEdit)
                    DatePicker("开始", selection: $start).disabled(!canEdit)
                    DatePicker("结束", selection: $end, in: start...).disabled(!canEdit)
                    TextField("地点", text: $location).disabled(!canEdit)
                    Button("选择参与人") { showAttendeePicker = true }
                        .disabled(!canEdit)
                    Text(attendeeNames).font(.caption).foregroundStyle(WTheme.muted)
                }
                if !canEdit {
                    Section {
                        Text("这是其他成员创建的日程，你只能查看；如需调整，请联系创建者或管理员。")
                            .font(.caption).foregroundStyle(WTheme.muted)
                    }
                }
                Section {
                    if canEdit {
                        Button(event == nil ? "创建日程" : "保存修改") { save() }
                            .disabled(busy || title.trimmingCharacters(in: .whitespaces).isEmpty || end < start)
                    }
                    if event != nil && canEdit {
                        Button("删除日程", role: .destructive) { delete() }
                    }
                }
            }
            .navigationTitle(event == nil ? "新建日程" : (canEdit ? "编辑日程" : "日程详情"))
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } } }
            .sheet(isPresented: $showAttendeePicker) {
                EventAttendeePicker(selectedIds: $attendeeIds)
            }
            .onAppear {
                if let event {
                    title = event.title
                    location = event.location ?? ""
                    attendeeIds = event.attendees ?? []
                    start = ISO.date(event.start) ?? start
                    end = ISO.date(event.end) ?? end
                    if end < start { end = start.addingTimeInterval(3600) }
                }
            }
        }
    }

    private var attendeeNames: String {
        let users = state.bootstrap?.users ?? []
        let names = attendeeIds.compactMap { id in users.first(where: { $0.id == id })?.name }
        return names.isEmpty ? "暂未选择参与人" : names.joined(separator: "、")
    }

    private func save() {
        busy = true
        Task {
            defer { busy = false }
            let body: [String: Any] = [
                "title": title, "start": ISO.string(start), "end": ISO.string(end),
                "location": location, "attendees": attendeeIds
            ]
            do {
                if let event {
                    _ = try await OAService.json("PATCH", "/api/events/\(event.id)", body: body)
                } else {
                    _ = try await OAService.json("POST", "/api/events", body: body)
                }
                await state.refresh(silent: true)
                dismiss()
            } catch { state.report(error) }
        }
    }

    private func delete() {
        guard let event else { return }
        busy = true
        Task {
            defer { busy = false }
            do {
                _ = try await OAService.json("DELETE", "/api/events/\(event.id)")
                await state.refresh(silent: true)
                dismiss()
            } catch { state.report(error) }
        }
    }
}

struct TodoEditorView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    let todo: TodoItem?
    @State private var title = ""
    @State private var due = Date().addingTimeInterval(86400)
    @State private var priority = "medium"
    @State private var related = ""
    @State private var done = false
    @State private var busy = false

    init(todo: TodoItem? = nil) {
        self.todo = todo
        _title = State(initialValue: todo?.title ?? "")
        _due = State(initialValue: ISO.date(todo?.due ?? "") ?? Date().addingTimeInterval(86400))
        _priority = State(initialValue: todo?.priority ?? "medium")
        _related = State(initialValue: todo?.related ?? "")
        _done = State(initialValue: todo?.done ?? false)
    }

    var body: some View {
        NavigationStack {
            Form {
                TextField("待办内容", text: $title)
                DatePicker("截止时间", selection: $due)
                Picker("优先级", selection: $priority) {
                    Text("低").tag("low")
                    Text("普通").tag("medium")
                    Text("高").tag("high")
                    Text("紧急").tag("urgent")
                }
                TextField("关联事项（可选）", text: $related)
                if todo != nil { Toggle("已完成", isOn: $done) }
                Button(todo == nil ? "创建待办" : "保存修改") { save() }.disabled(busy || title.isEmpty)
                if todo != nil {
                    Button("删除待办", role: .destructive) { Task { await delete() } }
                }
            }
            .navigationTitle(todo == nil ? "新建待办" : "编辑待办")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } } }
        }
    }

    private func save() {
        busy = true
        Task {
            defer { busy = false }
            let body: [String: Any] = [
                "title": title.trimmingCharacters(in: .whitespacesAndNewlines),
                "due": ISO.string(due),
                "priority": priority,
                "related": related
            ]
            do {
                if let todo {
                    var update = body
                    update["done"] = done
                    _ = try await OAService.json("PATCH", "/api/todos/\(todo.id)", body: update)
                } else {
                    _ = try await OAService.json("POST", "/api/todos", body: body)
                }
                await state.refresh(silent: true)
                dismiss()
            } catch { state.report(error) }
        }
    }

    private func delete() async {
        guard let todo else { return }
        busy = true
        defer { busy = false }
        do {
            _ = try await OAService.json("DELETE", "/api/todos/\(todo.id)")
            await state.refresh(silent: true)
            dismiss()
        } catch { state.report(error) }
    }
}

private struct EventAttendeePicker: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    @Binding var selectedIds: [String]
    @State private var query = ""

    private var users: [User] {
        let list = (state.bootstrap?.users ?? []).filter { $0.role != "bot" }
        guard !query.isEmpty else { return list }
        return list.filter { $0.name.localizedCaseInsensitiveContains(query) }
    }

    var body: some View {
        NavigationStack {
            List(users) { user in
                Button {
                    if let index = selectedIds.firstIndex(of: user.id) { selectedIds.remove(at: index) }
                    else { selectedIds.append(user.id) }
                } label: {
                    HStack {
                        AvatarView(name: user.name, url: APIClient.shared.fileURL(user.avatarUrl), size: 36)
                        Text(user.name).foregroundStyle(WTheme.ink)
                        Spacer()
                        Image(systemName: selectedIds.contains(user.id) ? "checkmark.circle.fill" : "circle")
                    }
                }
                .buttonStyle(.plain)
            }
            .searchable(text: $query, prompt: "搜索成员")
            .navigationTitle("选择参与人")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("完成") { dismiss() } } }
        }
    }
}

enum ISO {
    static func string(_ date: Date) -> String {
        let f = ISO8601DateFormatter(); f.formatOptions = [.withInternetDateTime]; return f.string(from: date)
    }
    static func cursorString(_ date: Date) -> String {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return f.string(from: date)
    }
    static func date(_ raw: String) -> Date? {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let date = f.date(from: raw) { return date }
        f.formatOptions = [.withInternetDateTime]
        if let date = f.date(from: raw) { return date }
        // 兼容仅日期的历史数据（如 yyyy-MM-dd），按本地时区解析。
        let dateOnly = DateFormatter()
        dateOnly.locale = Locale(identifier: "zh_CN")
        dateOnly.timeZone = .current
        dateOnly.dateFormat = "yyyy-MM-dd"
        return dateOnly.date(from: raw)
    }

    private static let displayFormatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.locale = .current
        formatter.timeZone = .current
        formatter.dateFormat = "MM-dd HH:mm"
        return formatter
    }()

    private static let dateFormatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.locale = .current
        formatter.timeZone = .current
        formatter.dateFormat = "MM-dd"
        return formatter
    }()

    private static let timeFormatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.locale = .current
        formatter.timeZone = .current
        formatter.dateFormat = "HH:mm"
        return formatter
    }()

    static func displayDateTime(_ raw: String?) -> String {
        guard let raw, let date = date(raw) else { return "—" }
        return displayFormatter.string(from: date)
    }

    static func displayDate(_ raw: String) -> String {
        guard let date = date(raw) else { return String(raw.prefix(10)) }
        return dateFormatter.string(from: date)
    }

    static func displayTime(_ raw: String) -> String {
        guard let date = date(raw) else { return "" }
        return timeFormatter.string(from: date)
    }
}
