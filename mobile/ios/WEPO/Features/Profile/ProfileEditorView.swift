import SwiftUI

struct ProfileEditorView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss

    @State private var name = ""
    @State private var title = ""
    @State private var email = ""
    @State private var phone = ""
    @State private var smsCode = ""
    @State private var loaded = false

    @State private var saving = false
    @State private var sendingSms = false
    @State private var countdown = 0
    @State private var countdownTask: Task<Void, Never>?
    @State private var uploading: ProfileImageAsset?
    @State private var picking: ProfileImageAsset?
    @State private var removing: ProfileImageAsset?
    @State private var showRemoveAvatar = false
    @State private var showRemoveCover = false
    @State private var errorText = ""

    private var phoneChanged: Bool {
        phone.trimmingCharacters(in: .whitespacesAndNewlines) != (state.me?.phone ?? "")
    }

    private var canSave: Bool {
        !saving && uploading == nil && !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                coverEditor
                avatarEditor
                basicInfo
                phoneEditor

                if !errorText.isEmpty {
                    Text(errorText).font(.caption).foregroundStyle(WTheme.danger)
                }

                WButton(title: saving ? "保存中…" : "保存资料", icon: "checkmark", enabled: canSave) {
                    Task { await saveProfile() }
                }

                Text("姓名、职位、邮箱与手机号会展示在通讯录、会话和审批流中；手机号是否公开由隐私设置控制。")
                    .font(.caption2)
                    .foregroundStyle(WTheme.muted)
                    .padding(.bottom, 18)
            }
            .padding(18)
        }
        .background(WTheme.paper)
        .navigationTitle("编辑资料")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .confirmationAction) {
                Button(saving ? "保存中…" : "保存") { Task { await saveProfile() } }
                    .disabled(!canSave)
            }
        }
        .sheet(item: $picking) { asset in
            ProfileImagePicker { result in handleImage(result, asset: asset) }
        }
        .confirmationDialog("移除当前头像？", isPresented: $showRemoveAvatar, titleVisibility: .visible) {
            Button("移除头像", role: .destructive) { Task { await removeImage(.avatar) } }
            Button("取消", role: .cancel) {}
        } message: {
            Text("移除后将恢复为姓名首字头像，可随时重新上传。")
        }
        .confirmationDialog("移除朋友圈封面？", isPresented: $showRemoveCover, titleVisibility: .visible) {
            Button("移除封面", role: .destructive) { Task { await removeImage(.cover) } }
            Button("取消", role: .cancel) {}
        } message: {
            Text("移除后恢复默认背景，可重新选择图片上传。")
        }
        .task {
            guard !loaded else { return }
            syncFields()
            loaded = true
        }
        .onDisappear { countdownTask?.cancel() }
    }

    private var coverEditor: some View {
        VStack(alignment: .leading, spacing: 9) {
            Text("个人封面").font(.caption.bold()).foregroundStyle(WTheme.muted)
            Button {
                picking = .cover
            } label: {
                ZStack {
                    ProfileCoverView(imageURL: state.me?.coverUrl, height: 158)
                    if uploading == .cover {
                        RoundedRectangle(cornerRadius: 18).fill(.black.opacity(0.35))
                        ProgressView().tint(.white)
                    } else {
                        VStack {
                            Spacer()
                            HStack {
                                Label(state.me?.coverUrl?.isEmpty == false ? "更换封面" : "设置封面", systemImage: "camera")
                                    .font(.caption.weight(.semibold))
                                    .padding(.horizontal, 11)
                                    .padding(.vertical, 7)
                                    .background(.ultraThinMaterial, in: Capsule())
                                Spacer()
                            }
                            .padding(12)
                        }
                    }
                }
            }
            .buttonStyle(.plain)
            .disabled(uploading != nil || saving)

            if state.me?.coverUrl?.isEmpty == false {
                Button("移除封面", role: .destructive) { showRemoveCover = true }
                    .font(.caption)
                    .disabled(uploading != nil || removing != nil)
            }
        }
    }

    private var avatarEditor: some View {
        HStack(spacing: 15) {
            Button {
                picking = .avatar
            } label: {
                ZStack {
                    WEPOAvatarView(name: state.me?.name ?? name, imageURL: state.me?.avatarUrl, size: 76)
                    if uploading == .avatar {
                        RoundedRectangle(cornerRadius: 23).fill(.black.opacity(0.35))
                        ProgressView().tint(.white)
                    } else {
                        Image(systemName: "camera.fill")
                            .font(.system(size: 11, weight: .bold))
                            .foregroundStyle(WTheme.onAcid)
                            .frame(width: 25, height: 25)
                            .background(WTheme.acid, in: Circle())
                            .overlay(Circle().stroke(WTheme.panel, lineWidth: 2))
                            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                    }
                }
                .frame(width: 76, height: 76)
            }
            .buttonStyle(.plain)
            .disabled(uploading != nil || saving)

            VStack(alignment: .leading, spacing: 7) {
                Text(state.me?.name ?? name).font(.headline)
                Text(state.me?.employeeNo ?? "").font(.caption).foregroundStyle(WTheme.muted)
                HStack(spacing: 12) {
                    Button("更换头像") { picking = .avatar }
                        .font(.caption.weight(.semibold))
                        .disabled(uploading != nil || saving)
                    if state.me?.avatarUrl?.isEmpty == false {
                        Button("移除头像", role: .destructive) { showRemoveAvatar = true }
                            .font(.caption)
                            .disabled(uploading != nil || removing != nil)
                    }
                }
            }
            Spacer()
        }
        .padding(15)
        .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 18))
    }

    private var basicInfo: some View {
        VStack(spacing: 14) {
            WField(label: "姓名", text: $name, placeholder: "请输入真实姓名")
            WField(label: "职位", text: $title, placeholder: "例如 产品经理")
            WField(label: "邮箱", text: $email, placeholder: "name@company.com", keyboard: .emailAddress)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
        }
        .padding(16)
        .background(WTheme.panel.opacity(0.55), in: RoundedRectangle(cornerRadius: 18))
    }

    private var phoneEditor: some View {
        VStack(spacing: 14) {
            WField(label: "手机号", text: $phone, placeholder: "11 位手机号", keyboard: .phonePad)
                .onChange(of: phone) { _, value in phone = String(value.filter(\.isNumber).prefix(11)) }

            if phoneChanged {
                VStack(alignment: .leading, spacing: 7) {
                    Text("新手机号验证码")
                        .font(.system(size: 10, weight: .bold))
                        .foregroundStyle(WTheme.muted)
                        .tracking(1.1)
                    HStack(spacing: 10) {
                        TextField("6 位验证码", text: $smsCode)
                            .keyboardType(.numberPad)
                            .padding(.horizontal, 14)
                            .frame(minHeight: 48)
                            .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 14))
                            .overlay(RoundedRectangle(cornerRadius: 14).stroke(WTheme.line))
                        Button {
                            Task { await sendPhoneCode() }
                        } label: {
                            Text(sendingSms ? "发送中…" : countdown > 0 ? "\(countdown)s" : "获取验证码")
                                .font(.system(size: 12, weight: .semibold))
                                .frame(minWidth: 104, minHeight: 48)
                                .padding(.horizontal, 10)
                                .foregroundStyle(WTheme.ink)
                                .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 14))
                                .overlay(RoundedRectangle(cornerRadius: 14).stroke(WTheme.line))
                        }
                        .disabled(sendingSms || countdown > 0 || saving)
                    }
                }
                .onChange(of: smsCode) { _, value in smsCode = String(value.filter(\.isNumber).prefix(6)) }

                Text("更换为新手机号时，必须先完成短信验证；保存后可使用新手机号登录。")
                    .font(.caption2)
                    .foregroundStyle(WTheme.muted)
            }
        }
        .padding(16)
        .background(WTheme.panel.opacity(0.55), in: RoundedRectangle(cornerRadius: 18))
    }

    private func syncFields() {
        name = state.me?.name ?? ""
        title = state.me?.title ?? ""
        email = state.me?.email ?? ""
        phone = state.me?.phone ?? ""
    }

    private func saveProfile() async {
        guard canSave else { return }
        let nextName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !nextName.isEmpty else {
            errorText = "请填写姓名"
            return
        }
        if phoneChanged {
            guard Self.isValidPhone(phone) else {
                errorText = "请填写有效的 11 位手机号"
                return
            }
            guard smsCode.range(of: #"^\d{6}$"#, options: .regularExpression) != nil else {
                errorText = "请先填写新手机号的 6 位短信验证码"
                return
            }
        }
        if !email.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
           !Self.isValidEmail(email.trimmingCharacters(in: .whitespacesAndNewlines)) {
            errorText = "请填写有效的邮箱地址"
            return
        }

        saving = true
        errorText = ""
        defer { saving = false }
        var body: [String: Any] = [
            "name": nextName,
            "title": title.trimmingCharacters(in: .whitespacesAndNewlines),
            "email": email.trimmingCharacters(in: .whitespacesAndNewlines)
        ]
        if phoneChanged {
            body["phone"] = phone
            body["smsCode"] = smsCode
        }
        do {
            _ = try await OAService.json("PATCH", "/api/me", body: body)
            smsCode = ""
            countdownTask?.cancel()
            countdown = 0
            state.toast = ToastMessage(text: "资料已更新", kind: .success)
            await state.refresh(silent: true)
            if let me = state.me {
                name = me.name
                title = me.title ?? ""
                email = me.email ?? ""
                phone = me.phone ?? phone
            }
        } catch {
            show(error)
        }
    }

    private func sendPhoneCode() async {
        guard !sendingSms, countdown == 0 else { return }
        guard Self.isValidPhone(phone) else {
            errorText = "请填写有效的 11 位手机号"
            return
        }
        guard phoneChanged else {
            errorText = "新手机号与当前手机号相同"
            return
        }
        sendingSms = true
        errorText = ""
        defer { sendingSms = false }
        do {
            _ = try await OAService.json("POST", "/api/me/phone/sms", body: ["phone": phone])
            state.toast = ToastMessage(text: "验证码已发送，请留意短信", kind: .success)
            countdown = 60
            countdownTask?.cancel()
            countdownTask = Task {
                while countdown > 0 && !Task.isCancelled {
                    try? await Task.sleep(nanoseconds: 1_000_000_000)
                    guard !Task.isCancelled else { return }
                    countdown -= 1
                }
            }
        } catch { show(error) }
    }

    private func handleImage(_ result: Result<Data, Error>, asset: ProfileImageAsset) {
        switch result {
        case .failure(let error):
            errorText = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
        case .success(let data):
            uploading = asset
            errorText = ""
            let kind: ProfileImageKind = asset == .avatar ? .avatar : .cover
            Task {
                do {
                    let dataURL = try ProfileImageProcessor.dataURL(from: data, kind: kind)
                    try await uploadImageField(asset.serverField, value: dataURL)
                } catch {
                    show(error)
                }
                uploading = nil
            }
        }
    }

    private func removeImage(_ asset: ProfileImageAsset) async {
        removing = asset
        errorText = ""
        defer { removing = nil }
        do {
            try await uploadImageField(asset.serverField, value: "")
        } catch { show(error) }
    }

    private func uploadImageField(_ field: String, value: String) async throws {
        uploading = field == "avatarUrl" ? .avatar : .cover
        defer { uploading = nil }
        _ = try await OAService.json("PATCH", "/api/me", body: [field: value])
        state.toast = ToastMessage(
            text: value.isEmpty ? (field == "avatarUrl" ? "头像已移除" : "封面已移除") : (field == "avatarUrl" ? "头像已更新" : "封面已更新"),
            kind: .success
        )
        await state.refresh(silent: true)
    }

    private func show(_ error: Error) {
        let message = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
        errorText = message
        state.report(error)
    }

    private static func isValidPhone(_ value: String) -> Bool {
        value.range(of: #"^1[3-9]\d{9}$"#, options: .regularExpression) != nil
    }

    private static func isValidEmail(_ value: String) -> Bool {
        value.range(of: #"^[^\s@]+@[^\s@]+\.[^\s@]+$"#, options: .regularExpression) != nil
    }
}
