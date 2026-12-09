import SwiftUI

struct LoginView: View {
    @EnvironmentObject var state: AppState
    @State private var mode = 0
    @State private var username = ""
    @State private var password = ""
    @State private var phone = ""
    @State private var code = ""
    @State private var countdown = 0
    @State private var sendingCode = false
    @State private var countdownTask: Task<Void, Never>?
    @State private var showRegisterEntry = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    VStack(alignment: .leading, spacing: 8) {
                        Image("BrandLogo")
                            .resizable()
                            .scaledToFit()
                            .frame(width: 80, height: 100)
                            .padding(8)
                            .background(Color.white, in: RoundedRectangle(cornerRadius: 16))
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.bottom, 6)
                        Text("WEPO OFFICE").font(.caption.bold()).tracking(2).foregroundStyle(WTheme.muted)
                        Text("登录到工作空间").font(.system(size: 30, weight: .black, design: .rounded))
                        Text("使用账号密码或手机验证码继续").font(.subheadline).foregroundStyle(WTheme.muted)
                    }
                    .padding(.top, 36)

                    Picker("登录方式", selection: $mode) {
                        Text("密码登录").tag(0)
                        Text("验证码登录").tag(1)
                    }
                    .pickerStyle(.segmented)

                    if mode == 0 {
                        WField(label: "手机号 / 用户名", text: $username, placeholder: "请输入手机号或用户名")
                        WField(label: "密码", text: $password, placeholder: "请输入密码", secure: true)
                    } else {
                        WField(label: "手机号", text: $phone, placeholder: "11 位手机号", keyboard: .phonePad)
                            .onChange(of: phone) { _, value in phone = String(value.filter(\.isNumber).prefix(11)) }
                        HStack(alignment: .bottom, spacing: 10) {
                            WField(label: "短信验证码", text: $code, placeholder: "6 位验证码", keyboard: .numberPad)
                                .onChange(of: code) { _, value in code = String(value.filter(\.isNumber).prefix(6)) }
                            WButton(title: sendingCode ? "发送中…" : (countdown > 0 ? "\(countdown)s" : "获取验证码"),
                                    kind: .secondary,
                                    enabled: countdown == 0 && !sendingCode && !state.isLoading) {
                                sendingCode = true
                                Task {
                                    let sent = await state.sendLoginSms(phone: phone)
                                    sendingCode = false
                                    if sent { startCountdown() }
                                }
                            }
                            .frame(width: 128)
                        }
                    }

                    WButton(title: "登录", enabled: !state.isLoading) {
                        Task {
                            if mode == 0 { await state.login(username: username, password: password) }
                            else { await state.loginSms(phone: phone, code: code) }
                        }
                    }
                    .padding(.top, 8)

                    if let error = state.errorMessage {
                        Text(error).font(.caption).foregroundStyle(WTheme.danger)
                    }
                    Button {
                        showRegisterEntry = true
                    } label: {
                        Label("有注册链接？使用邀请码注册", systemImage: "person.badge.plus")
                            .font(.footnote)
                    }
                    .padding(.top, 4)
                    Text("官方工作空间 · https://oa.wepo2021.org")
                        .font(.caption2).foregroundStyle(WTheme.faint)
                        .frame(maxWidth: .infinity).padding(.top, 20)
                }
                .padding(22)
            }
            .background(WTheme.paper)
            .navigationBarHidden(true)
            .sheet(isPresented: $showRegisterEntry) { RegisterLinkEntryView() }
            .onDisappear { countdownTask?.cancel() }
        }
    }

    private func startCountdown() {
        countdownTask?.cancel()
        countdown = 60
        countdownTask = Task {
            while countdown > 0 && !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 1_000_000_000)
                guard !Task.isCancelled else { return }
                countdown -= 1
            }
        }
    }
}
