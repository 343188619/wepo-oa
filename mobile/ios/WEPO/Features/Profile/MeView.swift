import SwiftUI

struct MeView: View {
    @EnvironmentObject var state: AppState
    var body: some View {
        NavigationStack {
            List {
                Section {
                    HStack(spacing: 14) {
                        WEPOAvatarView(name: state.me?.name ?? "我", imageURL: state.me?.avatarUrl, size: 62)
                        VStack(alignment: .leading, spacing: 4) {
                            Text(state.me?.name ?? "").font(.title3.bold())
                            Text("\(state.me?.title ?? "") · \(departmentName)").font(.caption).foregroundStyle(WTheme.muted)
                            Text(state.me?.employeeNo ?? "").font(.caption2).foregroundStyle(WTheme.faint)
                        }
                    }
                    .padding(.vertical, 6)
                }
                Section {
                    NavigationLink { NotificationsView() } label: { Label("通知中心", systemImage: "bell") }
                    NavigationLink { ProfileEditorView() } label: { Label("编辑资料与头像", systemImage: "person") }
                    NavigationLink { FavoritesView() } label: { Label("我的收藏", systemImage: "star") }
                    NavigationLink { SettingsView() } label: { Label("个人设置", systemImage: "gearshape") }
                    if ["admin", "exec"].contains(state.me?.role) {
                        NavigationLink { AdminConsoleView() } label: { Label("管理后台", systemImage: "shield") }
                    }
                    NavigationLink { ToolsView() } label: { Label("工具箱", systemImage: "wrench.and.screwdriver") }
                    NavigationLink { HRManagementView() } label: { Label("人事管理", systemImage: "person.text.rectangle") }
                }
                Section {
                    Button(role: .destructive) { state.logout() } label: { Label("退出登录", systemImage: "rectangle.portrait.and.arrow.right") }
                }
                Section {
                    Text("WEPO Office · iOS").font(.caption).foregroundStyle(WTheme.faint)
                }
            }
            .navigationTitle("我的")
            .refreshable { await state.refresh(silent: true) }
        }
    }
    private var departmentName: String {
        state.bootstrap?.departments.first(where: { $0.id == state.me?.deptId })?.name ?? ""
    }
}

struct SettingsView: View {
    @EnvironmentObject var state: AppState
    @State private var showPassword = false
    var body: some View {
        List {
            Section("语言 / Language") {
                Picker("语言", selection: Binding(get: { state.language }, set: { state.chooseLanguage($0) })) {
                    ForEach(LanguageCode.allCases) { code in Text(code.displayName).tag(code) }
                }
                .pickerStyle(.segmented)
            }
            Section("账号与安全") {
                NavigationLink { AccountSecurityView() } label: { Label("修改密码与登录设备", systemImage: "lock") }
                NavigationLink { PreferencesSettingsView() } label: { Label("隐私与通知偏好", systemImage: "hand.raised") }
            }
            Section("隐私与加密") {
                Toggle(isOn: Binding(get: { state.e2eEnabled }, set: { state.e2eEnabled = $0 })) {
                    VStack(alignment: .leading, spacing: 3) {
                        Text("端到端加密")
                        Text("单聊与群聊文本仅收发双方可读，与 Web / Android 互通")
                            .font(.caption).foregroundStyle(WTheme.muted)
                    }
                }
            }
            Section("体验") {
                NavigationLink { AppearanceCacheView() } label: { Label("外观、缓存与版本", systemImage: "paintbrush") }
                Button { UIApplication.shared.open(URL(string: UIApplication.openSettingsURLString)!) } label: { Label("系统权限设置", systemImage: "gear") }
            }
            Section("关于") {
                LabeledContent("版本", value: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0.0")
                NavigationLink { LegalGateView() } label: { Label("用户协议与隐私政策", systemImage: "doc.text") }
            }
        }
        .navigationTitle("设置")
    }
}

struct FrozenAccountView: View {
    @EnvironmentObject var state: AppState
    var body: some View {
        VStack(spacing: 18) {
            Image(systemName: "lock.octagon.fill").font(.system(size: 64)).foregroundStyle(WTheme.danger)
            Text("账号已被冻结").font(.largeTitle.bold())
            if let dept = state.frozenUser?.freezeDept, !dept.isEmpty {
                Text("处理部门 · \(dept)")
                    .font(.subheadline.bold())
                    .padding(.horizontal, 14)
                    .padding(.vertical, 6)
                    .background(WTheme.danger.opacity(0.12))
                    .clipShape(RoundedRectangle(cornerRadius: 8))
            }
            Text(state.frozenUser?.freezeReason ?? "违反平台使用规范").multilineTextAlignment(.center)
            if let until = state.frozenUser?.frozenUntil, !until.isEmpty {
                Text("解封时间：\(String(until.prefix(10)))").font(.caption).foregroundStyle(WTheme.muted)
            }
            if let at = state.frozenUser?.frozenAt { Text("冻结时间：\(at)").font(.caption).foregroundStyle(WTheme.muted) }
            WButton(title: "退出登录", kind: .danger) { state.logout() }
        }
        .padding(28)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(WTheme.paper)
    }
}
