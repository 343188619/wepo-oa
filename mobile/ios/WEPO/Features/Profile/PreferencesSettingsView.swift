import SwiftUI

struct PreferencesSettingsView: View {
    @EnvironmentObject var state: AppState
    @State private var saveGenerations: [String: Int] = [:]

    private var settings: UserSettings { state.me?.settings ?? UserSettings() }

    var body: some View {
        List {
            Section("隐私") {
                toggle("允许被搜索", key: "searchable", value: settings.searchable ?? true)
                toggle("向同事展示手机号", key: "phoneVisible", value: settings.phoneVisible ?? false)
                toggle("展示在线状态", key: "onlineStatus", value: settings.onlineStatus ?? true)
                toggle("发送已读回执", key: "readReceipt", value: settings.readReceipt ?? true)
                toggle("新动态默认公开", key: "momentsScope", value: settings.momentsScope ?? true)
            }
            Section("通知") {
                toggle("消息与 @ 提醒", key: "noticeMessage", value: settings.noticeMessage ?? true)
                toggle("审批与公文提醒", key: "noticeApproval", value: settings.noticeApproval ?? true)
                toggle("公告与 DING 提醒", key: "noticeAnnouncement", value: settings.noticeAnnouncement ?? true)
                toggle("夜间免打扰（22:00-08:00）", key: "noticeDnd", value: settings.noticeDnd ?? false)
            }
            Section("外观与体验") {
                toggle("减少动态效果", key: "reduceMotion", value: settings.reduceMotion ?? false)
                toggle("降低透明效果", key: "reduceTransparency", value: settings.reduceTransparency ?? false)
                Button { UIApplication.shared.open(URL(string: UIApplication.openSettingsURLString)!) } label: {
                    Label("系统权限设置", systemImage: "gear")
                }
            }
            Section {
                Text("通知类别开关会同步到服务端并作用于 Web、Android 与 iOS；夜间免打扰不会拦截 DING、通话和会议。")
                    .font(.caption).foregroundStyle(WTheme.muted)
            }
        }
        .navigationTitle("偏好设置")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func toggle(_ title: String, key: String, value: Bool) -> some View {
        Toggle(isOn: Binding(
            get: {
                switch key {
                case "searchable": return state.me?.settings?.searchable ?? true
                case "phoneVisible": return state.me?.settings?.phoneVisible ?? false
                case "onlineStatus": return state.me?.settings?.onlineStatus ?? true
                case "readReceipt": return state.me?.settings?.readReceipt ?? true
                case "momentsScope": return state.me?.settings?.momentsScope ?? true
                case "noticeMessage": return state.me?.settings?.noticeMessage ?? true
                case "noticeApproval": return state.me?.settings?.noticeApproval ?? true
                case "noticeAnnouncement": return state.me?.settings?.noticeAnnouncement ?? true
                case "noticeDnd": return state.me?.settings?.noticeDnd ?? false
                case "reduceMotion": return state.me?.settings?.reduceMotion ?? false
                case "reduceTransparency": return state.me?.settings?.reduceTransparency ?? false
                default: return value
                }
            },
            set: { newValue in Task { await save(key, newValue) } }
        )) {
            Text(title)
        }
        .tint(WTheme.ink)
    }

    private func save(_ key: String, _ value: Bool) async {
        let generation = (saveGenerations[key] ?? 0) + 1
        saveGenerations[key] = generation
        var current = state.me?.settings ?? UserSettings()
        apply(key, value, to: &current)
        // 先更新唯一数据源，连续切换不会被旧的渲染快照弹回；失败时重新拉取服务端值。
        state.bootstrap?.me.settings = current
        if key == "reduceMotion" { AppearanceManager.shared.cacheReduceMotion(value) }
        if key == "reduceTransparency" { AppearanceManager.shared.cacheReduceTransparency(value) }
        do {
            let response: MeEnvelope = try await APIClient.shared.patch(
                "/api/me",
                body: ["settings": [key: value]]
            )
            // 只合并本次保存的字段：旧响应不能回滚同一开关，也不能覆盖其他开关的新值。
            guard generation == saveGenerations[key] else { return }
            var merged = state.me?.settings ?? response.user.settings ?? UserSettings()
            apply(key, response.user.settings.flatMap { readSetting(key, from: $0) } ?? value, to: &merged)
            state.bootstrap?.me.settings = merged
        } catch {
            guard generation == saveGenerations[key] else { return }
            await state.refresh(silent: true)
            state.report(error)
        }
    }

    private func readSetting(_ key: String, from settings: UserSettings) -> Bool? {
        switch key {
        case "searchable": return settings.searchable
        case "phoneVisible": return settings.phoneVisible
        case "onlineStatus": return settings.onlineStatus
        case "readReceipt": return settings.readReceipt
        case "momentsScope": return settings.momentsScope
        case "noticeMessage": return settings.noticeMessage
        case "noticeApproval": return settings.noticeApproval
        case "noticeAnnouncement": return settings.noticeAnnouncement
        case "noticeDnd": return settings.noticeDnd
        case "reduceMotion": return settings.reduceMotion
        case "reduceTransparency": return settings.reduceTransparency
        default: return nil
        }
    }

    private func apply(_ key: String, _ value: Bool, to current: inout UserSettings) {
        switch key {
        case "searchable": current.searchable = value
        case "phoneVisible": current.phoneVisible = value
        case "onlineStatus": current.onlineStatus = value
        case "readReceipt": current.readReceipt = value
        case "momentsScope": current.momentsScope = value
        case "noticeMessage": current.noticeMessage = value
        case "noticeApproval": current.noticeApproval = value
        case "noticeAnnouncement": current.noticeAnnouncement = value
        case "noticeDnd": current.noticeDnd = value
        case "reduceMotion": current.reduceMotion = value
        case "reduceTransparency": current.reduceTransparency = value
        default: break
        }
    }
}

struct AppearanceCacheView: View {
    @EnvironmentObject var state: AppState
    @State private var cacheBytes: Int64 = 0
    @State private var followSystem = AppearanceManager.shared.followSystem
    @State private var theme = AppearanceManager.shared.theme

    var body: some View {
        List {
            Section("主题") {
                HStack(spacing: 12) {
                    themeCard(
                        title: "纸白",
                        detail: "暖纸底 · 墨黑文字",
                        systemImage: "sun.max",
                        dark: false,
                        selected: !followSystem && theme != "dark"
                    ) {
                        AppearanceManager.shared.selectTheme("light")
                        theme = "light"
                        followSystem = false
                    }
                    themeCard(
                        title: "墨夜",
                        detail: "深色底 · 暖白文字",
                        systemImage: "moon",
                        dark: true,
                        selected: !followSystem && theme == "dark"
                    ) {
                        AppearanceManager.shared.selectTheme("dark")
                        theme = "dark"
                        followSystem = false
                    }
                }
                .padding(.vertical, 4)
                Toggle("跟随系统外观", isOn: $followSystem)
                    .tint(WTheme.ink)
                    .onChange(of: followSystem) { _, value in
                        AppearanceManager.shared.setFollowSystem(value)
                    }
            }
            Section("显示与语言") {
                NavigationLink { PreferencesSettingsView() } label: { Label("动效、隐私与通知", systemImage: "slider.horizontal.3") }
                LabeledContent("语言", value: state.language.displayName)
            }
            Section("本地缓存") {
                LabeledContent("临时下载与预览", value: ByteCountFormatter.string(fromByteCount: cacheBytes, countStyle: .file))
                Button("清理临时文件", role: .destructive) { clear() }
                Text("清理缓存不会删除云端文件、聊天记录或收藏。")
                    .font(.caption).foregroundStyle(WTheme.muted)
            }
            Section("版本") {
                LabeledContent("当前版本", value: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0.0")
                LabeledContent("构建号", value: Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "1")
            }
        }
        .navigationTitle("外观、缓存与更新")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            AppearanceManager.shared.applySaved()
            followSystem = AppearanceManager.shared.followSystem
            theme = AppearanceManager.shared.theme
            calculate()
        }
    }

    private func themeCard(
        title: String,
        detail: String,
        systemImage: String,
        dark: Bool,
        selected: Bool,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 8) {
                Image(systemName: systemImage).font(.system(size: 19, weight: .semibold))
                Text(title).font(.system(size: 13, weight: .bold))
                Text(detail).font(.system(size: 9)).lineLimit(2)
                if selected {
                    Text("当前")
                        .font(.system(size: 9, weight: .bold))
                        .padding(.horizontal, 7).padding(.vertical, 3)
                        .background(WTheme.acid, in: Capsule())
                        .foregroundStyle(WTheme.onAcid)
                }
            }
            .foregroundStyle(dark ? Color(white: 0.94) : Color(red: 0.08, green: 0.09, blue: 0.08))
            .frame(maxWidth: .infinity, minHeight: 112, alignment: .leading)
            .padding(12)
            .background(
                dark ? Color(red: 0.055, green: 0.071, blue: 0.086) : Color(red: 0.957, green: 0.949, blue: 0.929),
                in: RoundedRectangle(cornerRadius: 15)
            )
            .overlay {
                RoundedRectangle(cornerRadius: 15)
                    .stroke(selected ? WTheme.ink : WTheme.line, lineWidth: selected ? 2 : 1)
            }
        }
        .buttonStyle(.plain)
    }

    private func calculate() {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent("WEPODownloads", isDirectory: true)
        let files = try? FileManager.default.contentsOfDirectory(at: directory, includingPropertiesForKeys: [.fileSizeKey])
        cacheBytes = Int64((files ?? []).reduce(0) { total, url in
            let size = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
            return total + size
        })
    }

    private func clear() {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent("WEPODownloads", isDirectory: true)
        try? FileManager.default.removeItem(at: directory)
        cacheBytes = 0
        state.toast = ToastMessage(text: "临时缓存已清理", kind: .success)
    }
}
