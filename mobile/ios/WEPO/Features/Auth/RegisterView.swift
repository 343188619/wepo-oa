import SwiftUI

/// 公开注册链接的原生表单。注册所需字段与 Web 保持一致，不通过 WKWebView 承载。
struct RegisterView: View {
    @EnvironmentObject var state: AppState
    let token: String

    @State private var info: RegisterLinkInfo?
    @State private var loading = true
    @State private var loadError = ""

    @State private var name = ""
    @State private var username = ""
    @State private var password = ""
    @State private var confirmPassword = ""
    @State private var title = ""
    @State private var deptId = ""
    @State private var gender = ""
    @State private var birthDate = Calendar.current.date(byAdding: .year, value: -25, to: Date()) ?? Date()
    @State private var phone = ""
    @State private var smsCode = ""

    @State private var avatarUrl = ""
    @State private var coverUrl = ""
    @State private var pickingImage: ProfileImageAsset?
    @State private var processingImage: ProfileImageAsset?

    @State private var fieldErrors: [String: String] = [:]
    @State private var errorText = ""
    @State private var sendingSms = false
    @State private var countdown = 0
    @State private var countdownTask: Task<Void, Never>?
    @State private var submitting = false
    @State private var didRegister = false

    private let genders = ["男", "女", "其他"]

    private var lockedName: Bool { !(info?.name ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
    private var lockedTitle: Bool { !(info?.title ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
    private var lockedDept: Bool { !(info?.deptId ?? "").isEmpty }
    private var busy: Bool { submitting || processingImage != nil || loading }

    var body: some View {
        NavigationStack {
            Group {
                if didRegister {
                    successView
                } else {
                    formView
                }
            }
            .background(WTheme.paper)
            .navigationTitle("注册账号")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("返回登录") { state.registerToken = nil }
                }
            }
            .sheet(item: $pickingImage) { asset in
                ProfileImagePicker { result in handlePickedImage(result, asset: asset) }
            }
            .task(id: token) { await loadLink() }
            .onDisappear { countdownTask?.cancel() }
        }
    }

    private var formView: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                VStack(alignment: .leading, spacing: 7) {
                    Text("创建账号")
                        .font(.system(size: 29, weight: .black, design: .rounded))
                    Text(info?.tenant.map { "\($0) · 通过管理员邀请链接加入" } ?? "使用管理员提供的专属链接注册企业账号。")
                        .font(.subheadline)
                        .foregroundStyle(WTheme.muted)
                    if let info, info.valid, let remaining = info.remainingUses {
                        Text("剩余可用次数 \(remaining)")
                            .font(.caption2)
                            .foregroundStyle(WTheme.faint)
                    }
                }

                if loading {
                    HStack(spacing: 10) {
                        ProgressView()
                        Text("正在验证注册链接…").font(.caption).foregroundStyle(WTheme.muted)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(16)
                    .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 16))
                }

                if !loadError.isEmpty || (info != nil && info?.valid != true) {
                    VStack(alignment: .leading, spacing: 12) {
                        Text(loadError.isEmpty ? invalidStatusText : loadError)
                            .font(.callout)
                            .foregroundStyle(WTheme.danger)
                        WButton(title: "重新验证", kind: .secondary) { Task { await loadLink() } }
                    }
                    .padding(16)
                    .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 16))
                }

                if info?.valid == true {
                    imagesSection
                    accountSection
                    organizationSection
                    securitySection

                    if !errorText.isEmpty {
                        Text(errorText)
                            .font(.caption)
                            .foregroundStyle(WTheme.danger)
                            .padding(.horizontal, 4)
                    }

                    WButton(
                        title: submitting ? "正在创建…" : processingImage != nil ? "正在处理图片…" : "创建账号",
                        icon: submitting ? "arrow.triangle.2.circlepath" : "arrow.right",
                        enabled: !busy
                    ) {
                        Task { await submit() }
                    }
                    .disabled(sendingSms)

                    Button {
                        state.registerToken = nil
                    } label: {
                        Label("已有账号？返回登录", systemImage: "lock.shield")
                            .font(.footnote)
                            .frame(maxWidth: .infinity)
                    }
                    .foregroundStyle(WTheme.muted)
                    .padding(.bottom, 20)
                }
            }
            .padding(18)
        }
    }

    private var imagesSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("头像与封面").font(.caption.bold()).foregroundStyle(WTheme.muted)
            HStack(alignment: .top, spacing: 14) {
                imageButton(asset: .avatar, dataURL: avatarUrl, width: 104, height: 104)
                imageButton(asset: .cover, dataURL: coverUrl, width: nil, height: 104)
            }
            if let error = fieldErrors["avatarUrl"] { fieldError(error) }
            if let error = fieldErrors["coverUrl"] { fieldError(error) }
        }
    }

    @ViewBuilder
    private func imageButton(asset: ProfileImageAsset, dataURL: String, width: CGFloat?, height: CGFloat) -> some View {
        Button {
            pickingImage = asset
        } label: {
            ZStack {
                if dataURL.isEmpty {
                    RoundedRectangle(cornerRadius: 16)
                        .fill(WTheme.panel)
                        .overlay {
                            RoundedRectangle(cornerRadius: 16).stroke(WTheme.line, style: StrokeStyle(lineWidth: 1, dash: [5]))
                        }
                    VStack(spacing: 7) {
                        Image(systemName: "photo.badge.plus").font(.system(size: 21))
                        Text(asset == .avatar ? "选择头像" : "选择封面")
                            .font(.caption2)
                        Text(asset == .avatar ? "≤ 3MB" : "≤ 5MB")
                            .font(.system(size: 9))
                            .foregroundStyle(WTheme.faint)
                    }
                    .foregroundStyle(WTheme.muted)
                } else if asset == .avatar {
                    WEPOAvatarView(name: name.isEmpty ? "头像" : name, imageURL: dataURL, size: height)
                } else {
                    ProfileCoverView(imageURL: dataURL, height: height)
                }

                if processingImage == asset {
                    RoundedRectangle(cornerRadius: 16).fill(.black.opacity(0.42))
                    ProgressView().tint(.white)
                }
            }
            .frame(maxWidth: width == nil ? .infinity : nil)
            .frame(width: width, height: height)
            .clipped()
        }
        .buttonStyle(.plain)
        .disabled(processingImage != nil || submitting)
        .accessibilityLabel(Text(asset == .avatar ? "选择或更换头像" : "选择或更换封面"))
    }

    private var accountSection: some View {
        VStack(spacing: 14) {
            WField(label: "姓名", text: $name, placeholder: "请输入真实姓名")
                .disabled(lockedName)
            fieldError(fieldErrors["name"])

            HStack(alignment: .top, spacing: 12) {
                VStack(alignment: .leading, spacing: 7) {
                    Text("性别").font(.system(size: 10, weight: .bold)).foregroundStyle(WTheme.muted).tracking(1.1)
                    Picker("性别", selection: $gender) {
                        Text("请选择").tag("")
                        ForEach(genders, id: \.self) { Text($0).tag($0) }
                    }
                    .pickerStyle(.menu)
                    .frame(maxWidth: .infinity, minHeight: 48)
                    .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 14))
                    .overlay(RoundedRectangle(cornerRadius: 14).stroke(WTheme.line))
                }

                VStack(alignment: .leading, spacing: 7) {
                    Text("出生日期").font(.system(size: 10, weight: .bold)).foregroundStyle(WTheme.muted).tracking(1.1)
                    DatePicker("", selection: $birthDate, in: ...Date(), displayedComponents: .date)
                        .labelsHidden()
                        .environment(\.locale, Locale(identifier: "zh_CN"))
                        .frame(maxWidth: .infinity, minHeight: 48)
                        .padding(.horizontal, 8)
                        .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 14))
                        .overlay(RoundedRectangle(cornerRadius: 14).stroke(WTheme.line))
                }
            }
            if let error = fieldErrors["gender"] { fieldError(error) }
            if let error = fieldErrors["birthDate"] { fieldError(error) }

            WField(label: "手机号", text: $phone, placeholder: "11 位手机号", keyboard: .phonePad)
                .onChange(of: phone) { _, value in phone = String(value.filter(\.isNumber).prefix(11)) }
            fieldError(fieldErrors["phone"])

            VStack(alignment: .leading, spacing: 7) {
                Text("短信验证码").font(.system(size: 10, weight: .bold)).foregroundStyle(WTheme.muted).tracking(1.1)
                HStack(spacing: 10) {
                    TextField("6 位验证码", text: $smsCode)
                        .keyboardType(.numberPad)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .padding(.horizontal, 14)
                        .frame(minHeight: 48)
                        .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 14))
                        .overlay(RoundedRectangle(cornerRadius: 14).stroke(WTheme.line))
                    Button {
                        Task { await sendSms() }
                    } label: {
                        Text(sendingSms ? "发送中…" : countdown > 0 ? "\(countdown)s" : "获取验证码")
                            .font(.system(size: 12, weight: .semibold))
                            .frame(minWidth: 104, minHeight: 48)
                            .padding(.horizontal, 10)
                            .foregroundStyle(WTheme.ink)
                            .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 14))
                            .overlay(RoundedRectangle(cornerRadius: 14).stroke(WTheme.line))
                    }
                    .disabled(sendingSms || countdown > 0 || submitting)
                }
            }
            .onChange(of: smsCode) { _, value in smsCode = String(value.filter(\.isNumber).prefix(6)) }
            fieldError(fieldErrors["smsCode"])

            WField(label: "用户名", text: $username, placeholder: "3-24 位，字母开头", keyboard: .asciiCapable)
                .textInputAutocapitalization(.never)
                .onChange(of: username) { _, value in
                    username = value.trimmingCharacters(in: .whitespacesAndNewlines)
                }
            fieldError(fieldErrors["username"])
        }
        .padding(16)
        .background(WTheme.panel.opacity(0.55), in: RoundedRectangle(cornerRadius: 18))
    }

    private var organizationSection: some View {
        VStack(spacing: 14) {
            if lockedDept {
                lockedRow(label: "所属部门", value: departmentName(deptId))
            } else {
                VStack(alignment: .leading, spacing: 7) {
                    Text("所属部门").font(.system(size: 10, weight: .bold)).foregroundStyle(WTheme.muted).tracking(1.1)
                    Picker("请选择部门", selection: $deptId) {
                        Text("请选择部门").tag("")
                        ForEach(info?.departments ?? []) { department in
                            Text(department.name).tag(department.id)
                        }
                    }
                    .pickerStyle(.menu)
                    .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
                    .padding(.horizontal, 12)
                    .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 14))
                    .overlay(RoundedRectangle(cornerRadius: 14).stroke(WTheme.line))
                }
            }
            fieldError(fieldErrors["deptId"])

            WField(label: "职位", text: $title, placeholder: "例如 产品经理")
                .disabled(lockedTitle)
            fieldError(fieldErrors["title"])
        }
        .padding(16)
        .background(WTheme.panel.opacity(0.55), in: RoundedRectangle(cornerRadius: 18))
    }

    private var securitySection: some View {
        VStack(spacing: 14) {
            WField(label: "设置密码", text: $password, placeholder: "8-64 位", secure: true)
            fieldError(fieldErrors["password"])
            WField(label: "确认密码", text: $confirmPassword, placeholder: "再次输入密码", secure: true)
            fieldError(fieldErrors["confirm"])
            Text("出生日期须年满 18 周岁；头像和封面仅支持真实图片，将在本机压缩后上传。")
                .font(.caption2)
                .foregroundStyle(WTheme.muted)
        }
        .padding(16)
        .background(WTheme.panel.opacity(0.55), in: RoundedRectangle(cornerRadius: 18))
    }

    private var successView: some View {
        VStack(spacing: 18) {
            Image(systemName: "checkmark.circle.fill")
                .font(.system(size: 70))
                .foregroundStyle(WTheme.acid)
            Text("注册成功").font(.largeTitle.bold())
            Text("账号已创建，请使用刚才设置的用户名和密码登录。")
                .font(.subheadline)
                .foregroundStyle(WTheme.muted)
                .multilineTextAlignment(.center)
            WButton(title: "返回登录", icon: "arrow.right") { state.registerToken = nil }
                .padding(.top, 10)
        }
        .padding(28)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func lockedRow(label: String, value: String) -> some View {
        VStack(alignment: .leading, spacing: 7) {
            Text(label).font(.system(size: 10, weight: .bold)).foregroundStyle(WTheme.muted).tracking(1.1)
            HStack {
                Text(value.isEmpty ? "已由邀请链接指定" : value)
                    .foregroundStyle(WTheme.muted)
                Spacer()
                Image(systemName: "lock.fill").font(.caption2).foregroundStyle(WTheme.faint)
            }
            .padding(.horizontal, 14)
            .frame(minHeight: 48)
            .background(WTheme.raised, in: RoundedRectangle(cornerRadius: 14))
            .overlay(RoundedRectangle(cornerRadius: 14).stroke(WTheme.line))
        }
    }

    @ViewBuilder
    private func fieldError(_ message: String?) -> some View {
        if let message, !message.isEmpty {
            Text(message).font(.caption2).foregroundStyle(WTheme.danger)
        }
    }

    private var invalidStatusText: String {
        switch info?.status {
        case "expired": return "该注册链接已过期，请联系管理员重新生成。"
        case "used": return "该注册链接使用次数已用完，请联系管理员重新生成。"
        case "revoked": return "该注册链接已被管理员撤销。"
        default: return "注册链接无效，请联系管理员。"
        }
    }

    private func departmentName(_ id: String) -> String {
        info?.departments.first(where: { $0.id == id })?.name ?? ""
    }

    private func loadLink() async {
        loading = true
        loadError = ""
        defer { loading = false }
        do {
            let result: RegisterLinkInfo = try await APIClient.shared.get(
                "/api/register/\(token)",
                as: RegisterLinkInfo.self
            )
            info = result
            guard result.valid else { return }
            name = result.name ?? ""
            title = result.title ?? ""
            deptId = result.deptId ?? ""
        } catch {
            loadError = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
        }
    }

    private func handlePickedImage(_ result: Result<Data, Error>, asset: ProfileImageAsset) {
        switch result {
        case .failure(let error):
            fieldErrors[asset.serverField] = error.localizedDescription
        case .success(let data):
            processingImage = asset
            fieldErrors[asset.serverField] = nil
            let kind: ProfileImageKind = asset == .avatar ? .registrationAvatar : .registrationCover
            Task {
                try? await Task.sleep(nanoseconds: 30_000_000)
                do {
                    let dataURL = try ProfileImageProcessor.dataURL(from: data, kind: kind)
                    if asset == .avatar { avatarUrl = dataURL } else { coverUrl = dataURL }
                } catch {
                    fieldErrors[asset.serverField] = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
                }
                processingImage = nil
            }
        }
    }

    private func sendSms() async {
        guard !sendingSms, countdown == 0 else { return }
        guard Self.matches(#"^1[3-9]\d{9}$"#, phone) else {
            errorText = "请填写有效的 11 位手机号"
            fieldErrors["phone"] = errorText
            return
        }
        sendingSms = true
        errorText = ""
        defer { sendingSms = false }
        do {
            let _: SimpleResult = try await APIClient.shared.post(
                "/api/register/\(token)/sms",
                body: RegisterPhoneRequest(phone: phone),
                authenticated: false
            )
            startCountdown()
        } catch {
            show(error)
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

    private func submit() async {
        guard !busy else { return }
        errorText = ""
        fieldErrors.removeAll()

        let finalName = lockedName ? (info?.name ?? "") : name.trimmingCharacters(in: .whitespacesAndNewlines)
        let finalTitle = lockedTitle ? (info?.title ?? "") : title.trimmingCharacters(in: .whitespacesAndNewlines)
        let finalDept = lockedDept ? (info?.deptId ?? "") : deptId
        let birth = Self.birthDateString(birthDate)

        if finalName.isEmpty { fail("name", "请填写真实姓名") }
        if !Self.matches(#"^1[3-9]\d{9}$"#, phone) { fail("phone", "请填写有效的 11 位手机号") }
        if !Self.matches(#"^\d{6}$"#, smsCode) { fail("smsCode", "请填写手机短信验证码") }
        if !Self.matches(#"^[a-z][a-z0-9._-]{2,23}$"#, username) {
            fail("username", "3-24 位，字母开头，可含数字、点、下划线或短横线")
        }
        if finalDept.isEmpty { fail("deptId", "请选择所属部门") }
        if finalTitle.isEmpty { fail("title", "请填写职位") }
        if password.count < 8 || password.count > 64 { fail("password", "密码长度需为 8-64 位") }
        if password != confirmPassword { fail("confirm", "两次输入的密码不一致") }
        if avatarUrl.isEmpty { fail("avatarUrl", "请上传头像") }
        if coverUrl.isEmpty { fail("coverUrl", "请上传封面") }
        if gender.isEmpty { fail("gender", "请选择性别") }
        validateBirthDate(birth)

        guard fieldErrors.isEmpty else {
            errorText = fieldErrors.values.first ?? "请完善注册信息"
            return
        }

        submitting = true
        defer { submitting = false }
        let payload = RegisterPayload(
            username: username,
            password: password,
            name: finalName,
            title: finalTitle,
            phone: phone,
            smsCode: smsCode,
            deptId: finalDept,
            gender: gender,
            birthDate: birth,
            avatarUrl: avatarUrl,
            coverUrl: coverUrl
        )
        do {
            let _: SimpleResult = try await APIClient.shared.post(
                "/api/register/\(token)",
                body: payload,
                authenticated: false
            )
            countdownTask?.cancel()
            didRegister = true
        } catch {
            show(error)
        }
    }

    private func validateBirthDate(_ value: String) {
        guard let birth = Self.utcDate(value) else {
            fail("birthDate", "请填写有效的出生日期")
            return
        }
        let now = Date()
        guard birth <= now else {
            fail("birthDate", "出生日期不能晚于今天")
            return
        }
        let age = Self.ageOnUTC(birth, now: now)
        if age < 18 { fail("birthDate", "企业成员需年满 18 周岁") }
        else if age > 100 { fail("birthDate", "出生日期超出有效范围") }
    }

    private func fail(_ field: String, _ message: String) {
        if fieldErrors[field] == nil { fieldErrors[field] = message }
    }

    private func show(_ error: Error) {
        let message = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
        errorText = message
        let field: String?
        if message.contains("头像") { field = "avatarUrl" }
        else if message.contains("封面") { field = "coverUrl" }
        else if message.contains("性别") { field = "gender" }
        else if message.contains("出生") || message.contains("年满") || message.contains("年龄") { field = "birthDate" }
        else if message.contains("姓名") { field = "name" }
        else if message.contains("验证码") { field = "smsCode" }
        else if message.contains("手机") { field = "phone" }
        else if message.contains("用户名") { field = "username" }
        else if message.contains("部门") { field = "deptId" }
        else if message.contains("职位") { field = "title" }
        else if message.contains("密码") { field = "password" }
        else { field = nil }
        if let field { fieldErrors[field] = message }
    }

    private static func matches(_ pattern: String, _ value: String) -> Bool {
        value.range(of: pattern, options: .regularExpression) != nil
    }

    private static func birthDateString(_ date: Date) -> String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.string(from: date)
    }

    private static func utcDate(_ value: String) -> Date? {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.timeZone = TimeZone(secondsFromGMT: 0)
        formatter.dateFormat = "yyyy-MM-dd"
        formatter.isLenient = false
        guard let date = formatter.date(from: value), formatter.string(from: date) == value else { return nil }
        return date
    }

    private static func ageOnUTC(_ birth: Date, now: Date) -> Int {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(secondsFromGMT: 0)!
        let birthParts = calendar.dateComponents([.year, .month, .day], from: birth)
        let nowParts = calendar.dateComponents([.year, .month, .day], from: now)
        var age = (nowParts.year ?? 0) - (birthParts.year ?? 0)
        let monthDiff = (nowParts.month ?? 0) - (birthParts.month ?? 0)
        if monthDiff < 0 || (monthDiff == 0 && (nowParts.day ?? 0) < (birthParts.day ?? 0)) {
            age -= 1
        }
        return age
    }
}

private struct RegisterLinkInfo: Decodable {
    let valid: Bool
    var status: String?
    var expiresAt: String?
    var remainingUses: Int?
    var tenant: String?
    var deptId: String?
    var title: String?
    var name: String?
    var departments: [RegisterDepartment] = []
}

struct RegisterDepartment: Codable, Identifiable, Hashable {
    let id: String
    var name: String = ""
}

private struct RegisterPhoneRequest: Encodable { let phone: String }

private struct RegisterPayload: Encodable {
    let username: String
    let password: String
    let name: String
    let title: String
    let phone: String
    let smsCode: String
    let deptId: String
    let gender: String
    let birthDate: String
    let avatarUrl: String
    let coverUrl: String
}

struct RegisterLinkEntryView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    @State private var input = ""

    private var token: String? {
        let value = input.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty else { return nil }
        if let range = value.range(of: "/register/") {
            let suffix = value[range.upperBound...]
            guard let first = suffix.split(whereSeparator: { $0 == "/" || $0 == "?" || $0 == "#" }).first else { return nil }
            return String(first)
        }
        return value.contains("/") ? nil : value
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("粘贴注册链接或邀请码", text: $input, axis: .vertical)
                        .lineLimit(2...4)
                        .textInputAutocapitalization(.never)
                }
                Section {
                    Text("注册链接由管理员生成，包含有效期和使用次数限制。")
                        .font(.caption).foregroundStyle(WTheme.muted)
                }
            }
            .navigationTitle("注册账号")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("继续") {
                        guard let token else { return }
                        state.registerToken = token
                        dismiss()
                    }
                    .disabled(token == nil)
                }
            }
        }
    }
}
