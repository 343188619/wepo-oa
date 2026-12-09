import SwiftUI

struct DriveItemsResponse: Codable { let items: [DriveItem] }

struct DriveView: View {
    var body: some View {
        NavigationStack {
            DriveBrowserView(folder: nil)
        }
    }
}

struct ShareItem: Identifiable {
    let id = UUID()
    let url: URL
}

struct DriveBrowserView: View {
    @EnvironmentObject var state: AppState
    let folder: DriveItem?
    var initialItemId: String? = nil
    @State private var items: [DriveItem] = []
    @State private var consumedInitialItem = false
    @State private var loading = true
    @State private var query = ""
    @State private var preview: PreviewItem?
    @State private var shareItem: ShareItem?
    @State private var showPhotoPicker = false
    @State private var showDocumentPicker = false
    @State private var showNewFolder = false
    @State private var folderName = ""
    @State private var folderVisibility = "private"
    @State private var renaming: DriveItem?
    @State private var renameName = ""
    @State private var workingId: String?
    @StateObject private var transfer = FileTransferManager()

    private var visibleItems: [DriveItem] {
        let list: [DriveItem]
        if query.trimmingCharacters(in: .whitespaces).isEmpty {
            list = items.filter { $0.parentId == folder?.id }
        } else {
            list = items.filter { $0.name.localizedCaseInsensitiveContains(query) }
        }
        return list.sorted { left, right in
            if (left.type == "folder") != (right.type == "folder") { return left.type == "folder" }
            return left.name.localizedStandardCompare(right.name) == .orderedAscending
        }
    }

    private var canManageAny: Bool {
        state.me?.role == "admin"
    }

    var body: some View {
        List {
            if loading && items.isEmpty {
                ProgressView().frame(maxWidth: .infinity)
            } else if visibleItems.isEmpty {
                EmptyStateView(
                    title: query.isEmpty ? "这里还没有文件" : "没有找到文件",
                    detail: query.isEmpty ? "点击右上角新建文件夹或上传文件" : "换个关键词试试"
                )
            } else {
                ForEach(visibleItems) { item in
                    row(item)
                }
            }
        }
        .listStyle(.insetGrouped)
        .searchable(text: $query, prompt: "搜索云盘文件")
        .navigationTitle(folder?.name ?? "云盘")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    Button {
                        folderName = ""
                        folderVisibility = inheritsEnterpriseVisibility ? "enterprise" : "private"
                        showNewFolder = true
                    } label: { Label("新建文件夹", systemImage: "folder.badge.plus") }
                    Button { showPhotoPicker = true } label: { Label("上传图片/视频", systemImage: "photo") }
                    Button { showDocumentPicker = true } label: { Label("上传文件", systemImage: "doc.badge.plus") }
                } label: {
                    Image(systemName: "plus.circle")
                }
            }
        }
        .task { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $showPhotoPicker) {
            PhotoPicker { datas, names in
                Task { await upload(datas: datas, names: names) }
            }
        }
        .sheet(isPresented: $showDocumentPicker) {
            DocumentPicker { url in
                Task { await upload(fileURL: url) }
            }
        }
        .sheet(item: $preview) { item in
            QuickLookView(url: item.url).ignoresSafeArea()
        }
        .sheet(item: $shareItem) { item in
            ShareSheet(items: [item.url])
        }
        .sheet(isPresented: $showNewFolder) {
            NavigationStack {
                Form {
                    TextField("文件夹名称", text: $folderName)
                    Picker("可见范围", selection: $folderVisibility) {
                        Text("企业可见").tag("enterprise")
                        Text("仅自己").tag("private")
                    }
                }
                .navigationTitle("新建文件夹")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("取消") { showNewFolder = false } }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("创建") { Task { await createFolder() } }
                            .disabled(folderName.trimmingCharacters(in: .whitespaces).isEmpty)
                    }
                }
            }
            .presentationDetents([.medium])
        }
        .sheet(item: $renaming) { item in
            NavigationStack {
                Form { TextField("名称", text: $renameName) }
                    .navigationTitle("重命名")
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) { Button("取消") { renaming = nil } }
                        ToolbarItem(placement: .confirmationAction) {
                            Button("保存") { Task { await rename(item) } }
                                .disabled(renameName.trimmingCharacters(in: .whitespaces).isEmpty)
                        }
                    }
            }
            .presentationDetents([.medium])
        }
        .overlay(alignment: .top) {
            if transfer.uploading {
                HStack(spacing: 10) {
                    VStack(spacing: 6) {
                        ProgressView(value: transfer.progress)
                        Text("上传中 \(Int(transfer.progress * 100))%").font(.caption2)
                    }
                    Button("取消") { Task { await transfer.cancelUpload() } }
                        .font(.caption.bold()).foregroundStyle(WTheme.danger)
                }
                .padding(12)
                .wepoGlass(corner: 16)
                .padding(.horizontal, 28)
            }
        }
    }

    @ViewBuilder
    private func row(_ item: DriveItem) -> some View {
        if item.type == "folder" {
            NavigationLink {
                DriveBrowserView(folder: item)
            } label: {
                HStack(spacing: 12) {
                    Image(systemName: "folder.fill").foregroundStyle(WTheme.acid)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(item.name).font(.system(size: 14, weight: .medium))
                        Text(item.visibility == "private" ? "仅自己可见" : "企业可见")
                            .font(.caption2).foregroundStyle(WTheme.muted)
                    }
                }
            }
            .contextMenu { actions(item) }
        } else {
            Button {
                Task { await openFile(item) }
            } label: {
                HStack(spacing: 12) {
                    Image(systemName: icon(item)).foregroundStyle(WTheme.muted)
                        .frame(width: 22)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(item.name).font(.system(size: 14)).lineLimit(1)
                        HStack(spacing: 6) {
                            Text(sizeText(item.size)).font(.caption2).foregroundStyle(WTheme.muted)
                            if let ext = item.ext, !ext.isEmpty {
                                Text(ext.uppercased()).font(.caption2).foregroundStyle(WTheme.faint)
                            }
                        }
                    }
                    Spacer()
                    if workingId == item.id { ProgressView().controlSize(.small) }
                }
            }
            .buttonStyle(.plain)
            .contextMenu { actions(item) }
        }
    }

    @ViewBuilder
    private func actions(_ item: DriveItem) -> some View {
        if item.type != "folder" {
            Button { Task { await openFile(item) } } label: { Label("预览/下载", systemImage: "eye") }
            Button { Task { await share(item) } } label: { Label("分享", systemImage: "square.and.arrow.up") }
        }
        if canEdit(item) {
            Button {
                renameName = item.name
                renaming = item
            } label: { Label("重命名", systemImage: "pencil") }
            Button(role: .destructive) {
                Task { await delete(item) }
            } label: { Label("删除", systemImage: "trash") }
        }
    }

    private func canEdit(_ item: DriveItem) -> Bool {
        item.ownerId == state.me?.id || canManageAny
    }

    private func icon(_ item: DriveItem) -> String {
        let ext = (item.ext ?? "").lowercased()
        if ["jpg", "jpeg", "png", "gif", "webp", "heic"].contains(ext) { return "photo" }
        if ["mp4", "mov", "m4v", "avi"].contains(ext) { return "play.rectangle" }
        if ["mp3", "m4a", "wav", "aac"].contains(ext) { return "waveform" }
        if ["pdf"].contains(ext) { return "doc.richtext" }
        if ["doc", "docx"].contains(ext) { return "doc.text" }
        if ["xls", "xlsx", "csv"].contains(ext) { return "tablecells" }
        if ["ppt", "pptx"].contains(ext) { return "rectangle.on.rectangle" }
        if ["zip", "rar", "7z"].contains(ext) { return "archivebox" }
        return "doc"
    }

    private func sizeText(_ value: Int64?) -> String {
        guard let value, value > 0 else { return "—" }
        return ByteCountFormatter.string(fromByteCount: value, countStyle: .file)
    }

    private func load() async {
        loading = true
        defer { loading = false }
        do {
            let response: DriveItemsResponse = try await APIClient.shared.get("/api/drive")
            items = response.items
            openInitialItemIfNeeded()
        } catch { state.report(error) }
    }

    private func openInitialItemIfNeeded() {
        guard !consumedInitialItem, let initialItemId,
              let item = items.first(where: { $0.id == initialItemId && $0.type != "folder" }) else { return }
        consumedInitialItem = true
        Task { await openFile(item) }
    }

    private func openFile(_ item: DriveItem) async {
        workingId = item.id
        defer { workingId = nil }
        do {
            let url = try await transfer.download(path: "/api/drive/\(item.id)/download", preferredName: item.name)
            preview = PreviewItem(url: url)
        } catch { state.report(error) }
    }

    private func share(_ item: DriveItem) async {
        workingId = item.id
        defer { workingId = nil }
        do {
            let url = try await transfer.download(path: "/api/drive/\(item.id)/download", preferredName: item.name)
            shareItem = ShareItem(url: url)
        } catch { state.report(error) }
    }

    private var inheritsEnterpriseVisibility: Bool {
        // 服务端历史数据中 nil 与 enterprise 都按企业可见处理；只有明确 private/conversation 才收窄。
        guard let visibility = folder?.visibility else { return folder != nil }
        return visibility == "enterprise"
    }

    private var uploadVisibility: String {
        inheritsEnterpriseVisibility ? "enterprise" : "private"
    }

    private func upload(datas: [Data], names: [String]) async {
        for (index, data) in datas.enumerated() {
            let name = index < names.count ? names[index] : "upload-\(index + 1).jpg"
            do {
                _ = try await transfer.upload(data: data, name: name, source: "drive", parentId: folder?.id, visibility: uploadVisibility)
            } catch { state.report(error); return }
        }
        state.toast = ToastMessage(text: "上传完成", kind: .success)
        await load()
        await state.refresh(silent: true)
    }

    private func upload(fileURL: URL) async {
        let scoped = fileURL.startAccessingSecurityScopedResource()
        defer { if scoped { fileURL.stopAccessingSecurityScopedResource() } }
        guard let data = try? Data(contentsOf: fileURL) else {
            state.toast = ToastMessage(text: "无法读取所选文件", kind: .error)
            return
        }
        do {
            _ = try await transfer.upload(data: data, name: fileURL.lastPathComponent, source: "drive", parentId: folder?.id, visibility: uploadVisibility)
            state.toast = ToastMessage(text: "上传完成", kind: .success)
            await load()
            await state.refresh(silent: true)
        } catch { state.report(error) }
    }

    private func createFolder() async {
        let name = folderName.trimmingCharacters(in: .whitespaces)
        guard !name.isEmpty else { return }
        do {
            var body: [String: Any] = ["name": name, "visibility": folderVisibility]
            if let parentId = folder?.id { body["parentId"] = parentId }
            _ = try await OAService.json("POST", "/api/drive/folder", body: body)
            showNewFolder = false
            state.toast = ToastMessage(text: "文件夹已创建", kind: .success)
            await load()
        } catch { state.report(error) }
    }

    private func rename(_ item: DriveItem) async {
        let name = renameName.trimmingCharacters(in: .whitespaces)
        guard !name.isEmpty else { return }
        do {
            _ = try await OAService.json("PATCH", "/api/drive/\(item.id)", body: ["name": name])
            renaming = nil
            await load()
        } catch { state.report(error) }
    }

    private func delete(_ item: DriveItem) async {
        do {
            _ = try await OAService.json("DELETE", "/api/drive/\(item.id)")
            state.toast = ToastMessage(text: "已删除", kind: .success)
            await load()
        } catch { state.report(error) }
    }
}
