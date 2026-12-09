import SwiftUI

struct SessionInfo: Codable, Identifiable {
    let id: String
    var createdAt: String?
    var expiresAt: Int64?
    var userAgent: String?
    var ip: String?
    var current: Bool?
}

struct SessionsResponse: Codable { let sessions: [SessionInfo] }

struct AccountSecurityView: View {
    @EnvironmentObject var state: AppState
    @State private var showPassword = false

    private var phone: String {
        let raw = state.me?.phone ?? ""
        guard raw.count >= 7 else { return raw.isEmpty ? "未绑定" : raw }
        return raw.prefix(3) + "****" + raw.suffix(4)
    }

    var body: some View {
        List {
            Section("密码") {
                Button {
                    showPassword = true
                } label: {
                    Label("修改登录密码", systemImage: "key")
                }
            }
            Section("登录设备") {
                NavigationLink { SessionsView() } label: {
                    Label("管理登录设备", systemImage: "ipad.and.iphone")
                }
            }
            Section("手机号") {
                NavigationLink { PhoneChangeView() } label: {
                    HStack {
                        Label("更换手机号", systemImage: "phone")
                        Spacer()
                        Text(phone).foregroundStyle(WTheme.muted)
                    }
                }
            }
            Section {
                Text("修改密码后，其他设备上的登录会话会被自动注销。")
                    .font(.caption).foregroundStyle(WTheme.muted)
            }
        }
        .navigationTitle("账号与安全")
        .navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $showPassword) { PasswordChangeView() }
    }
}

struct PasswordChangeView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    @State private var current = ""
    @State private var next = ""
    @State private var confirm = ""
    @State private var busy = false

    private var valid: Bool {
        !current.isEmpty && next.count >= 8 && next == confirm && next != current
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("当前密码") {
                    SecureField("请输入当前密码", text: $current)
                }
                Section("新密码") {
                    SecureField("至少 8 位", text: $next)
                    SecureField("再次输入新密码", text: $confirm)
                }
                Section {
                    Text("新密码不能与当前密码相同。修改成功后其他设备会被下线。")
                        .font(.caption).foregroundStyle(WTheme.muted)
                }
            }
            .navigationTitle("修改密码")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(busy ? "提交中…" : "确认修改") { Task { await submit() } }
                        .disabled(!valid || busy)
                }
            }
        }
    }

    private func submit() async {
        busy = true
        defer { busy = false }
        do {
            _ = try await OAService.json("POST", "/api/me/password", body: [
                "currentPassword": current,
                "newPassword": next
            ])
            state.toast = ToastMessage(text: "密码已修改，其他设备已下线", kind: .success)
            dismiss()
        } catch { state.report(error) }
    }
}

struct SessionsView: View {
    @EnvironmentObject var state: AppState
    @State private var sessions: [SessionInfo] = []
    @State private var loading = true

    var body: some View {
        List {
            if loading && sessions.isEmpty {
                ProgressView().frame(maxWidth: .infinity)
            } else {
                ForEach(sessions) { session in
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Image(systemName: icon(session.userAgent))
                            Text(deviceName(session.userAgent)).font(.system(size: 14, weight: .semibold))
                            if session.current == true {
                                Text("当前设备").font(.system(size: 9, weight: .bold))
                                    .padding(.horizontal, 6).padding(.vertical, 2)
                                    .background(WTheme.acid, in: Capsule())
                            }
                            Spacer()
                        }
                        if let created = session.createdAt {
                            Text("登录时间 \(formatted(created))").font(.caption2).foregroundStyle(WTheme.muted)
                        }
                        if let ip = session.ip, !ip.isEmpty {
                            Text("IP \(ip)").font(.caption2).foregroundStyle(WTheme.faint)
                        }
                    }
                    .padding(.vertical, 3)
                    .swipeActions(edge: .trailing) {
                        if session.current != true {
                            Button("下线", role: .destructive) { Task { await remove(session) } }
                        }
                    }
                }
            }
        }
        .navigationTitle("登录设备")
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .refreshable { await load() }
    }

    private func icon(_ agent: String?) -> String {
        let text = (agent ?? "").lowercased()
        if text.contains("iphone") || text.contains("android") { return "iphone" }
        if text.contains("ipad") { return "ipad" }
        if text.contains("mac") { return "laptopcomputer" }
        return "desktopcomputer"
    }

    private func deviceName(_ agent: String?) -> String {
        let text = agent ?? "未知设备"
        if text.count > 42 { return String(text.prefix(42)) + "…" }
        return text
    }

    private func formatted(_ raw: String) -> String {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let date = formatter.date(from: raw) ?? ISO8601DateFormatter().date(from: raw)
        guard let date else { return raw }
        let output = DateFormatter()
        output.dateFormat = "yyyy-MM-dd HH:mm"
        return output.string(from: date)
    }

    private func load() async {
        loading = true
        defer { loading = false }
        do {
            let response: SessionsResponse = try await APIClient.shared.get("/api/me/sessions")
            sessions = response.sessions
        } catch { state.report(error) }
    }

    private func remove(_ session: SessionInfo) async {
        do {
            _ = try await OAService.json("DELETE", "/api/me/sessions/\(session.id)")
            state.toast = ToastMessage(text: "设备已下线", kind: .success)
            await load()
        } catch { state.report(error) }
    }
}

struct PhoneChangeView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    @State private var phone = ""
    @State private var code = ""
    @State private var countdown = 0
    @State private var sendingCode = false
    @State private var busy = false
    @State private var errorText: String?
    @State private var timer: Task<Void, Never>?

    private var validPhone: Bool {
        phone.range(of: #"^1[3-9]\d{9}$"#, options: .regularExpression) != nil
    }

    private var isCurrentPhone: Bool {
        !phone.isEmpty && phone == state.me?.phone
    }

    private var valid: Bool {
        validPhone && !isCurrentPhone && code.range(of: #"^\d{6}$"#, options: .regularExpression) != nil && !busy
    }

    var body: some View {
        Form {
            Section("新手机号") {
                TextField("11 位手机号", text: $phone)
                    .keyboardType(.numberPad)
                    .textInputAutocapitalization(.never)
                    .onChange(of: phone) { _, value in phone = String(value.filter(\.isNumber).prefix(11)) }
                HStack {
                    TextField("6 位验证码", text: $code)
                        .keyboardType(.numberPad)
                        .onChange(of: code) { _, value in code = String(value.filter(\.isNumber).prefix(6)) }
                    Button(sendingCode ? "发送中…" : (countdown > 0 ? "\(countdown)s" : "发送验证码")) {
                        Task { await sendCode() }
                    }
                    .disabled(sendingCode || countdown > 0 || !validPhone || isCurrentPhone || busy)
                }
                if isCurrentPhone {
                    Text("这是当前绑定的手机号，请输入新的手机号。")
                        .font(.caption).foregroundStyle(WTheme.muted)
                }
                if let errorText {
                    Text(errorText).font(.caption).foregroundStyle(WTheme.danger)
                }
            }
            Section {
                Button(busy ? "保存中…" : "确认更换") { Task { await save() } }
                    .disabled(!valid)
                Text("更换后请使用新手机号登录。")
                    .font(.caption).foregroundStyle(WTheme.muted)
            }
        }
        .navigationTitle("更换手机号")
        .navigationBarTitleDisplayMode(.inline)
        .onDisappear { timer?.cancel() }
    }

    private func sendCode() async {
        guard !sendingCode, countdown == 0, validPhone, !isCurrentPhone else {
            errorText = isCurrentPhone ? "新手机号不能与当前手机号相同" : "请填写有效的 11 位手机号"
            return
        }
        sendingCode = true
        errorText = nil
        defer { sendingCode = false }
        do {
            _ = try await OAService.json("POST", "/api/me/phone/sms", body: ["phone": phone])
            state.toast = ToastMessage(text: "验证码已发送", kind: .success)
            countdown = 60
            timer?.cancel()
            timer = Task {
                while countdown > 0 && !Task.isCancelled {
                    try? await Task.sleep(nanoseconds: 1_000_000_000)
                    if Task.isCancelled { break }
                    countdown -= 1
                }
            }
        } catch {
            errorText = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
            state.report(error)
        }
    }

    private func save() async {
        guard valid else {
            if isCurrentPhone { errorText = "新手机号不能与当前手机号相同" }
            else { errorText = validPhone ? "请输入 6 位短信验证码" : "请填写有效的 11 位手机号" }
            return
        }
        busy = true
        errorText = nil
        defer { busy = false }
        do {
            _ = try await OAService.json("PATCH", "/api/me", body: ["phone": phone, "smsCode": code])
            state.toast = ToastMessage(text: "手机号已更新", kind: .success)
            await state.refresh(silent: true)
            dismiss()
        } catch {
            errorText = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
            state.report(error)
        }
    }
}
