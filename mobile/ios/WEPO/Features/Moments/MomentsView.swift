import SwiftUI

struct MomentsView: View {
    @EnvironmentObject var state: AppState
    var authorId: String? = nil
    @State private var tab = 0
    @State private var query = ""
    @State private var showComposer = false
    @State private var coverItem: PreviewItem?
    @State private var pickingCover = false
    @State private var uploadingCover = false
    @State private var removeCoverConfirmation = false

    private var departmentName: String {
        state.bootstrap?.departments.first(where: { $0.id == state.me?.deptId })?.name ?? ""
    }
    private var departmentMemberIds: Set<String> {
        Set((state.bootstrap?.users ?? []).filter { $0.deptId == state.me?.deptId }.map(\.id))
    }
    private var isOwnTimeline: Bool {
        authorId == nil || authorId == state.me?.id
    }
    private var profileUser: User? {
        guard let authorId else { return state.me }
        return state.bootstrap?.users.first(where: { $0.id == authorId })
    }
    private var moments: [Moment] {
        var list = (state.bootstrap?.moments ?? []).sorted { ($0.createdAt ?? "") > ($1.createdAt ?? "") }
        if let authorId { list = list.filter { $0.authorId == authorId } }
        let filtered: [Moment]
        switch tab {
        case 1:
            filtered = list.filter { $0.visibility == departmentName || departmentMemberIds.contains($0.authorId ?? "") }
        case 2:
            filtered = list.filter { $0.authorId == state.me?.id }
        default:
            filtered = list
        }
        guard !query.isEmpty else { return filtered }
        return filtered.filter { item in
            let author = name(item.authorId)
            return (item.content ?? "").localizedCaseInsensitiveContains(query) || author.localizedCaseInsensitiveContains(query)
        }
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                cover
                if authorId == nil {
                    Picker("动态范围", selection: $tab) {
                        Text("全部").tag(0)
                        Text("本部门").tag(1)
                        Text("我的").tag(2)
                    }
                    .pickerStyle(.segmented)
                    .padding(.horizontal, 18)
                }

                LazyVStack(spacing: 12) {
                    ForEach(moments) { moment in
                        MomentCard(moment: moment, onDelete: { Task { await delete(moment) } })
                    }
                }
                if moments.isEmpty {
                    EmptyStateView(title: "暂无动态", detail: "分享工作与生活中的新鲜事")
                }
            }
            .padding(.bottom, 24)
        }
        .background(WTheme.paper)
        .navigationTitle(authorId == nil ? "企业朋友圈" : "TA 的朋友圈")
        .navigationBarTitleDisplayMode(.inline)
        .searchable(text: $query, prompt: "搜索动态或成员")
        .toolbar {
            if isOwnTimeline {
                ToolbarItem(placement: .topBarTrailing) {
                    Button { showComposer = true } label: { Image(systemName: "camera") }
                }
            }
        }
        .sheet(isPresented: $showComposer) { MomentComposerView() }
        .sheet(isPresented: $pickingCover) {
            PhotoPicker(selectionLimit: 1) { datas, _ in
                guard let data = datas.first else { return }
                Task { await changeCover(data) }
            }
        }
        .confirmationDialog("移除朋友圈封面？", isPresented: $removeCoverConfirmation, titleVisibility: .visible) {
            Button("移除封面", role: .destructive) { Task { await removeCover() } }
            Button("取消", role: .cancel) {}
        }
        .sheet(item: $coverItem) { item in QuickLookView(url: item.url) }
        .refreshable { await state.refresh(silent: true) }
    }

    private var cover: some View {
        ZStack(alignment: .bottomTrailing) {
            ProfileCoverView(imageURL: profileUser?.coverUrl, height: 190)
            LinearGradient(colors: [.clear, .black.opacity(0.62)], startPoint: .top, endPoint: .bottom)
                .allowsHitTesting(false)
            HStack(spacing: 10) {
                Text(profileUser?.name ?? "").font(.headline).foregroundStyle(.white)
                AvatarView(name: profileUser?.name ?? "我", url: APIClient.shared.fileURL(profileUser?.avatarUrl), size: 54)
            }
            .padding(16)
            if isOwnTimeline {
                Menu {
                    Button("更换封面") { pickingCover = true }
                    if profileUser?.coverUrl?.isEmpty == false {
                        Button("移除封面", role: .destructive) { removeCoverConfirmation = true }
                    }
                } label: {
                    Image(systemName: "camera.fill")
                        .font(.system(size: 13, weight: .bold))
                        .foregroundStyle(.white)
                        .frame(width: 34, height: 34)
                        .background(.black.opacity(0.32), in: Circle())
                }
                .padding(12)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                .disabled(uploadingCover)
                if uploadingCover { ProgressView().tint(.white).frame(maxWidth: .infinity, maxHeight: .infinity) }
            }
        }
        .frame(height: 190)
        .clipShape(RoundedRectangle(cornerRadius: 20))
        .padding(.horizontal, 18)
    }

    private func changeCover(_ data: Data) async {
        uploadingCover = true
        defer { uploadingCover = false }
        do {
            let dataURL = try ProfileImageProcessor.dataURL(from: data, kind: .cover)
            let response: MeEnvelope = try await APIClient.shared.patch("/api/me", body: ["coverUrl": dataURL])
            state.bootstrap?.me = response.user
            state.toast = ToastMessage(text: "封面已更新", kind: .success)
        } catch { state.report(error) }
    }

    private func removeCover() async {
        uploadingCover = true
        defer { uploadingCover = false }
        do {
            let response: MeEnvelope = try await APIClient.shared.patch("/api/me", body: ["coverUrl": ""])
            state.bootstrap?.me = response.user
            state.toast = ToastMessage(text: "封面已移除", kind: .success)
        } catch { state.report(error) }
    }

    private func name(_ id: String?) -> String {
        guard let id else { return "" }
        return state.bootstrap?.users.first(where: { $0.id == id })?.name ?? id
    }

    private func delete(_ moment: Moment) async {
        do {
            _ = try await OAService.json("DELETE", "/api/moments/\(moment.id)")
            state.toast = ToastMessage(text: "动态已删除", kind: .success)
            await state.refresh(silent: true)
        } catch { state.report(error) }
    }
}

struct MomentCard: View {
    @EnvironmentObject var state: AppState
    let moment: Moment
    let onDelete: () -> Void
    @State private var comment = ""
    @State private var showComments = false
    @State private var sendingComment = false
    @State private var liking = false
    @State private var preview: PreviewItem?

    private var author: User? { state.bootstrap?.users.first(where: { $0.id == moment.authorId }) }
    private var liked: Bool { moment.likes?.contains(state.me?.id ?? "") == true }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 10) {
                AvatarView(name: author?.name ?? "成员", url: APIClient.shared.fileURL(author?.avatarUrl), size: 42)
                VStack(alignment: .leading, spacing: 2) {
                    Text(author?.name ?? moment.authorId ?? "成员").font(.subheadline.weight(.semibold))
                    Text(DateFormat.relative(moment.createdAt ?? "")).font(.caption2).foregroundStyle(WTheme.muted)
                }
                Spacer()
                if moment.authorId == state.me?.id || state.me?.role == "admin" {
                    Menu {
                        Button("删除动态", role: .destructive, action: onDelete)
                    } label: {
                        Image(systemName: "ellipsis").foregroundStyle(WTheme.muted)
                    }
                }
            }

            if let content = moment.content, !content.isEmpty {
                Text(content).font(.system(size: 14)).textSelection(.enabled)
            }

            if let images = moment.images, !images.isEmpty {
                let columns = Array(repeating: GridItem(.flexible(), spacing: 5), count: images.count == 1 ? 1 : 3)
                LazyVGrid(columns: columns, spacing: 5) {
                    ForEach(images, id: \.self) { path in
                        Button {
                            Task { await openImage(path) }
                        } label: {
                            AsyncImage(url: APIClient.shared.fileURL(path)) { image in
                                image.resizable().scaledToFill()
                            } placeholder: {
                                WTheme.raised
                            }
                            .frame(height: images.count == 1 ? 190 : 92)
                            .frame(maxWidth: .infinity)
                            .clipped()
                            .clipShape(RoundedRectangle(cornerRadius: 9))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }

            HStack(spacing: 20) {
                Button { Task { await like() } } label: {
                    Label("\(moment.likes?.count ?? 0)", systemImage: liked ? "heart.fill" : "heart")
                        .foregroundStyle(liked ? WTheme.danger : WTheme.muted)
                }
                Button { withAnimation { showComments.toggle() } } label: {
                    Label("\(moment.comments?.count ?? 0)", systemImage: "bubble.left")
                        .foregroundStyle(WTheme.muted)
                }
                if let visibility = moment.visibility {
                    Text(visibility).font(.caption2).foregroundStyle(WTheme.faint)
                    Spacer()
                }
            }
            .font(.caption)

            if showComments || !(moment.comments ?? []).isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    ForEach(moment.comments ?? []) { item in
                        HStack(alignment: .top) {
                            Text(state.bootstrap?.users.first(where: { $0.id == item.userId })?.name ?? item.userId ?? "成员")
                                .font(.caption.weight(.semibold)) +
                            Text("：\(item.content ?? "")").font(.caption)
                            Spacer()
                            if item.userId == state.me?.id || moment.authorId == state.me?.id || state.me?.role == "admin" {
                                Button { Task { await deleteComment(item) } } label: {
                                    Image(systemName: "xmark.circle").font(.caption2).foregroundStyle(WTheme.faint)
                                }
                            }
                        }
                    }
                    HStack {
                        TextField("写评论…", text: $comment)
                            .textFieldStyle(.roundedBorder)
                        Button("发送") { Task { await sendComment() } }
                            .disabled(comment.trimmingCharacters(in: .whitespaces).isEmpty)
                    }
                }
                .padding(10)
                .background(WTheme.raised, in: RoundedRectangle(cornerRadius: 10))
            }
        }
        .padding(14)
        .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 16))
        .padding(.horizontal, 18)
        .sheet(item: $preview) { item in QuickLookView(url: item.url) }
    }

    private func like() async {
        guard !liking else { return }
        liking = true
        defer { liking = false }
        do {
            _ = try await OAService.json("POST", "/api/moments/\(moment.id)/like")
            await state.refresh(silent: true)
        } catch { state.report(error) }
    }

    private func sendComment() async {
        let text = comment.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty, !sendingComment else { return }
        sendingComment = true
        defer { sendingComment = false }
        do {
            _ = try await OAService.json("POST", "/api/moments/\(moment.id)/comments", body: ["content": text])
            comment = ""
            await state.refresh(silent: true)
        } catch { state.report(error) }
    }

    private func deleteComment(_ item: MomentComment) async {
        do {
            _ = try await OAService.json("DELETE", "/api/moments/\(moment.id)/comments/\(item.id)")
            await state.refresh(silent: true)
        } catch { state.report(error) }
    }

    private func openImage(_ path: String) async {
        guard let url = APIClient.shared.fileURL(path) else { return }
        preview = PreviewItem(url: url)
    }
}

struct MomentComposerView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    @State private var content = ""
    @State private var visibility = "全员可见"
    @State private var didInitializeVisibility = false
    @State private var images: [String] = []
    @State private var showPicker = false
    @State private var uploading = false
    @State private var busy = false
    @StateObject private var transfer = FileTransferManager()

    private var scopes: [String] {
        let department = state.me?.deptId.flatMap { id in
            state.bootstrap?.departments.first(where: { $0.id == id })?.name
        }
        return ["全员可见", "仅自己"] + [department].compactMap { $0 }
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("这一刻的想法…", text: $content, axis: .vertical).lineLimit(5...12)
                    Picker("可见范围", selection: $visibility) {
                        ForEach(Array(Set(scopes)).sorted(), id: \.self) { Text($0).tag($0) }
                    }
                }
                Section("图片") {
                    if !images.isEmpty {
                        Text("已选择 \(images.count) 张").font(.caption).foregroundStyle(WTheme.muted)
                    }
                    Button { showPicker = true } label: { Label("选择图片（最多 9 张）", systemImage: "photo.on.rectangle") }
                        .disabled(images.count >= 9 || uploading)
                }
            }
            .navigationTitle("发布动态")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(busy ? "发布中…" : "发布") { Task { await publish() } }
                        .disabled(busy || uploading || (content.trimmingCharacters(in: .whitespaces).isEmpty && images.isEmpty))
                }
            }
            .sheet(isPresented: $showPicker) {
                PhotoPicker(selectionLimit: 9) { datas, names in Task { await upload(datas, names: names) } }
            }
            .task {
                guard !didInitializeVisibility else { return }
                didInitializeVisibility = true
                visibility = state.me?.settings?.momentsScope == false ? "仅自己" : "全员可见"
            }
        }
    }

    private func upload(_ datas: [Data], names: [String]) async {
        uploading = true
        defer { uploading = false }
        for (index, data) in datas.prefix(max(0, 9 - images.count)).enumerated() {
            let name = index < names.count ? names[index] : "moment-\(index).jpg"
            do {
                let file = try await transfer.upload(data: data, name: name, source: "message")
                images.append("/api/files/\(file.fileId)")
            } catch is CancellationError {
                return
            } catch { state.report(error); return }
        }
    }

    private func publish() async {
        busy = true
        defer { busy = false }
        do {
            _ = try await OAService.json("POST", "/api/moments", body: [
                "content": content, "images": images, "visibility": visibility
            ])
            await state.refresh(silent: true)
            dismiss()
        } catch { state.report(error) }
    }
}
