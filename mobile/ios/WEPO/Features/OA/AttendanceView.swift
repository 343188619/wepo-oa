import SwiftUI

struct AttendanceView: View {
    @EnvironmentObject var state: AppState
    @StateObject private var location = LocationFetcher()
    @State private var working = false
    @State private var field = false
    @State private var records: [AttendanceRecord] = []

    private var today: AttendanceRecord? {
        records.first { $0.date == DateKey.today }
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                VStack(alignment: .leading, spacing: 6) {
                    Text("今日考勤").font(.caption.bold()).foregroundStyle(WTheme.muted)
                    Text(today?.date ?? DateKey.today).font(.system(size: 28, weight: .black, design: .rounded))
                    HStack(spacing: 24) {
                        timeBlock("上班", today?.clockIn)
                        timeBlock("下班", today?.clockOut)
                    }
                    if let status = today?.status {
                        Text(StatusText.attendance(status)).font(.caption).foregroundStyle(WTheme.muted)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(18).background(WTheme.panel, in: RoundedRectangle(cornerRadius: 20))

                Toggle("外勤打卡", isOn: $field).tint(WTheme.ink)
                if location.denied {
                    Text("定位权限未开启。请到系统设置允许定位；若确在客户现场，可开启外勤打卡后重试。")
                        .font(.caption).foregroundStyle(WTheme.danger)
                    Button("打开系统设置") {
                        UIApplication.shared.open(URL(string: UIApplication.openSettingsURLString)!)
                    }
                    .font(.caption)
                }

                HStack(spacing: 10) {
                    WButton(title: today?.clockIn == nil ? "上班打卡" : "已打上班卡",
                            icon: "arrow.down.circle",
                            enabled: !working && today?.clockIn == nil) { clock("in") }
                    WButton(title: today?.clockOut == nil ? "下班打卡" : "已打下班卡",
                            icon: "arrow.up.circle", kind: .secondary,
                            enabled: !working && today?.clockIn != nil && today?.clockOut == nil) { clock("out") }
                }
                if today?.clockIn != nil && today?.clockOut == nil {
                    Text("下班打卡后今日记录将提交，重复点击不会覆盖打卡时间。")
                        .font(.caption2).foregroundStyle(WTheme.muted)
                }

                SectionHeading(title: "打卡记录", detail: "\(records.count) 条")
                ForEach(Array(records.enumerated()), id: \.offset) { _, record in
                    HStack {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(record.date ?? "").font(.subheadline.bold())
                            Text("上班 \(record.clockIn ?? "--:--") · 下班 \(record.clockOut ?? "--:--")")
                                .font(.caption).foregroundStyle(WTheme.muted)
                        }
                        Spacer()
                        Text(StatusText.attendance(record.status)).font(.caption2).foregroundStyle(WTheme.faint)
                    }
                    .padding(14).background(WTheme.panel, in: RoundedRectangle(cornerRadius: 14))
                    .padding(.horizontal, 18)
                }
            }
            .padding(.vertical, 14)
        }
        .background(WTheme.paper)
        .navigationTitle("考勤打卡")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            location.request()
            await load()
        }
    }

    private func timeBlock(_ title: String, _ value: String?) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title).font(.caption2).foregroundStyle(WTheme.faint)
            Text(value ?? "--:--").font(.system(size: 24, weight: .black, design: .rounded))
        }
    }

    private func load() async {
        do {
            let data = try await OAService.json("GET", "/api/attendance")
            let payload = try JSONSerialization.data(withJSONObject: data)
            let decoded = try JSONDecoder().decode(AttendanceList.self, from: payload)
            records = decoded.records.sorted { ($0.date ?? "") > ($1.date ?? "") }
        } catch { state.report(error) }
    }

    private func clock(_ kind: String) {
        guard !working else { return }
        if kind == "in" {
            guard today?.clockIn == nil else { return }
        } else {
            guard today?.clockIn != nil, today?.clockOut == nil else { return }
        }
        if !field && location.coordinate == nil {
            if location.denied {
                state.toast = ToastMessage(text: "未获得定位权限，请在系统设置中允许，或开启外勤打卡", kind: .error)
                return
            }
            location.request()
            state.toast = ToastMessage(text: "正在获取定位，请稍候再打卡", kind: .info)
            return
        }
        working = true
        Task {
            defer { working = false }
            var body: [String: Any] = ["type": kind, "field": field]
            if let coordinate = location.coordinate {
                body["latitude"] = coordinate.latitude
                body["longitude"] = coordinate.longitude
                body["accuracy"] = location.horizontalAccuracy ?? 100
            }
            do {
                _ = try await OAService.json("POST", "/api/attendance/clock", body: body)
                state.toast = ToastMessage(text: kind == "in" ? "上班打卡成功" : "下班打卡成功", kind: .success)
                await load()
                await state.refresh(silent: true)
            } catch { state.report(error) }
        }
    }
}

struct AttendanceList: Decodable { let records: [AttendanceRecord] }

enum DateKey {
    static var today: String {
        // 服务端按中国时区的工作日生成考勤日期，客户端必须使用同一日历日。
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = TimeZone(identifier: "Asia/Shanghai")
        f.dateFormat = "yyyy-MM-dd"
        return f.string(from: Date())
    }
}

enum StatusText {
    static func attendance(_ raw: String?) -> String {
        switch raw {
        case "normal": return "正常".localized
        case "late": return "迟到".localized
        case "early": return "早退".localized
        case "absent": return "缺勤".localized
        case "field": return "外勤".localized
        default: return (raw ?? "未打卡").localized
        }
    }
    static func approval(_ raw: String?) -> String {
        switch raw {
        case "pending": return "待审批".localized
        case "approved": return "已通过".localized
        case "rejected": return "已驳回".localized
        case "withdrawn": return "已撤回".localized
        case "draft": return "草稿".localized
        default: return (raw ?? "").localized
        }
    }
    static func document(_ raw: String?) -> String {
        switch raw {
        case "draft": return "拟稿".localized
        case "processing": return "流转中".localized
        case "completed": return "已完成".localized
        case "archived": return "已归档".localized
        case "rejected": return "已退回".localized
        default: return (raw ?? "").localized
        }
    }
    static func step(_ raw: String?) -> String {
        switch raw {
        case "pending": return "待处理".localized
        case "waiting": return "等待中".localized
        case "current": return "办理中".localized
        case "done", "approved": return "已完成".localized
        case "rejected": return "已驳回".localized
        case "skipped": return "已跳过".localized
        default: return (raw ?? "").localized
        }
    }
}
