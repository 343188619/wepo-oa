import SwiftUI
import Combine

@main
struct WEPOApp: App {
    @StateObject private var state = AppState()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(state)
                .environment(\.locale, Locale(identifier: state.language == .english ? "en" : "zh-Hans"))
                .tint(WTheme.ink)
                .onChange(of: scenePhase) { _, phase in
                    if phase == .active && state.isLoggedIn {
                        Task { await state.refresh(silent: true) }
                        state.connectSocket()
                    }
                }
        }
    }
}

struct RootView: View {
    @EnvironmentObject var state: AppState
    var body: some View {
        ZStack {
            WTheme.paper.ignoresSafeArea()
            if !state.languageSelected {
                LanguageSelectionView()
            } else if !state.legalConsented {
                LegalGateView()
            } else if !state.isLoggedIn, let token = state.registerToken {
                RegisterView(token: token)
            } else if !state.isLoggedIn {
                LoginView()
            } else if state.frozenUser != nil {
                FrozenAccountView()
            } else if state.bootstrap == nil {
                SessionLoadingView()
            } else {
                MainShellView()
            }
            ToastHost(state: state)
        }
        .animation(.easeInOut(duration: 0.22), value: state.languageSelected)
        .animation(.easeInOut(duration: 0.22), value: state.legalConsented)
        .onAppear {
            AppearanceManager.shared.applySaved()
            NotificationManager.shared.configure()
        }
        .onOpenURL { state.handleLink($0.absoluteString) }
        .onReceive(NotificationCenter.default.publisher(for: .wepoNotificationTapped)) { note in
            if let info = note.object as? [AnyHashable: Any], let link = info["link"] as? String {
                state.handleLink(link)
            }
        }
    }
}

private struct SessionLoadingView: View {
    @EnvironmentObject private var state: AppState

    var body: some View {
        VStack(spacing: 16) {
            ProgressView()
            Text("正在同步工作空间…").font(.subheadline).foregroundStyle(WTheme.muted)
            if let error = state.errorMessage, !error.isEmpty {
                Text(error).font(.caption).foregroundStyle(WTheme.danger).multilineTextAlignment(.center)
                WButton(title: "重试", icon: "arrow.clockwise") {
                    Task { await state.refresh() }
                }
                .frame(maxWidth: 220)
                WButton(title: "退出登录", kind: .ghost) { state.logout() }
                    .frame(maxWidth: 220)
            }
        }
        .padding(28)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(WTheme.paper)
        .task {
            if state.bootstrap == nil { await state.refresh(silent: true) }
        }
    }
}

struct LanguageSelectionView: View {
    @EnvironmentObject var state: AppState
    @State private var selected: LanguageCode?
    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            Spacer()
            Image("BrandLogo")
                .resizable()
                .scaledToFit()
                .frame(width: 104, height: 129)
                .padding(10)
                .background(Color.white, in: RoundedRectangle(cornerRadius: 20))
            Text("选择语言").font(.system(size: 32, weight: .black, design: .rounded))
            Text("Choose your language").font(.subheadline).foregroundStyle(WTheme.muted)
            ForEach(LanguageCode.allCases) { code in
                Button {
                    selected = code
                } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(code.displayName).font(.headline).foregroundStyle(WTheme.ink)
                            Text(code == .chinese ? "Chinese (Simplified)" : "英语").font(.caption).foregroundStyle(WTheme.muted)
                        }
                        Spacer()
                        Image(systemName: selected == code ? "checkmark.circle.fill" : "circle")
                            .foregroundStyle(selected == code ? WTheme.ink : WTheme.faint)
                    }
                    .padding(18)
                    .background(selected == code ? WTheme.panel : WTheme.paper.opacity(0.5), in: RoundedRectangle(cornerRadius: 18))
                    .overlay(RoundedRectangle(cornerRadius: 18).stroke(selected == code ? WTheme.ink : WTheme.line, lineWidth: selected == code ? 2 : 1))
                }
                .buttonStyle(.plain)
            }
            WButton(title: "继续", enabled: selected != nil) {
                if let selected { state.chooseLanguage(selected) }
            }
            .padding(.top, 10)
            Text(state.language == .english ? "You can change this later in Me → Settings → Experience." : "之后可在「我的 → 设置 → 体验」中切换语言。")
                .font(.caption2).foregroundStyle(WTheme.muted).frame(maxWidth: .infinity)
            Spacer()
        }
        .padding(24)
        .onAppear { selected = state.language }
    }
}

struct LegalGateView: View {
    @EnvironmentObject var state: AppState
    @State private var agreed = false
    var body: some View {
        VStack(spacing: 18) {
            Text("欢迎使用维科办公").font(.largeTitle.bold()).frame(maxWidth: .infinity, alignment: .leading)
            Text("开始前，请阅读并同意用户协议、隐私政策和儿童个人信息保护政策。").font(.subheadline).foregroundStyle(WTheme.muted)
            ScrollView {
                Text(LegalDocs.body)
                    .font(.system(size: 13))
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(16)
                    .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 16))
            }
            Toggle("我已阅读并同意以上条款", isOn: $agreed).tint(WTheme.ink)
            WButton(title: "同意并继续", enabled: agreed) { state.acceptLegal() }
        }
        .padding(20)
    }
}

extension LegalDocs {
    static let body = """
    维科办公用户协议与隐私政策摘要

    本应用仅向 WEPO 授权成员提供内部协同办公服务。我们处理账号、组织、消息、文件、日程、考勤、审批、会议和设备日志，用于身份认证、权限控制、消息同步、办公流程、安全审计和故障排查。

    相机用于扫码、拍摄和音视频通话；麦克风用于语音消息和通话；位置仅在考勤打卡时使用；相册用于选择图片和视频；通知用于消息、DING、审批和公告提醒。你可以在系统设置中管理这些权限。

    完整条款请查看网页版登录页的用户协议、隐私政策和儿童政策。继续使用即表示你同意当前版本的完整条款。
    """
}
