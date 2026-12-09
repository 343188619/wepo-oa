import SwiftUI
import UIKit

enum WTheme {
    private static func dynamic(_ light: UIColor, _ dark: UIColor) -> Color {
        Color(uiColor: UIColor { traits in
            traits.userInterfaceStyle == .dark ? dark : light
        })
    }

    static let paper = dynamic(
        UIColor(red: 0.965, green: 0.965, blue: 0.945, alpha: 1),
        UIColor(red: 0.043, green: 0.059, blue: 0.051, alpha: 1)
    )
    static let panel = dynamic(
        UIColor.white,
        UIColor(red: 0.086, green: 0.110, blue: 0.098, alpha: 1)
    )
    static let raised = dynamic(
        UIColor(red: 0.985, green: 0.985, blue: 0.970, alpha: 1),
        UIColor(red: 0.125, green: 0.157, blue: 0.141, alpha: 1)
    )
    static let ink = dynamic(
        UIColor(red: 0.055, green: 0.075, blue: 0.065, alpha: 1),
        UIColor(red: 0.937, green: 0.961, blue: 0.941, alpha: 1)
    )
    static let muted = dynamic(
        UIColor(red: 0.39, green: 0.43, blue: 0.40, alpha: 1),
        UIColor(red: 0.65, green: 0.71, blue: 0.67, alpha: 1)
    )
    static let faint = dynamic(
        UIColor(red: 0.43, green: 0.46, blue: 0.43, alpha: 1),
        UIColor(red: 0.60, green: 0.67, blue: 0.62, alpha: 1)
    )
    static let line = dynamic(
        UIColor.black.withAlphaComponent(0.09),
        UIColor.white.withAlphaComponent(0.10)
    )
    static let acid = dynamic(
        UIColor(red: 0.78, green: 0.94, blue: 0.36, alpha: 1),
        UIColor(red: 0.72, green: 0.88, blue: 0.32, alpha: 1)
    )
    static let onAcid = Color(red: 0.055, green: 0.075, blue: 0.065)
    static let danger = dynamic(
        UIColor(red: 0.82, green: 0.20, blue: 0.18, alpha: 1),
        UIColor(red: 0.94, green: 0.36, blue: 0.32, alpha: 1)
    )
    static let onDanger = dynamic(.white, UIColor(red: 0.12, green: 0.03, blue: 0.02, alpha: 1))
    static let corner: CGFloat = 18
    static let horizontal: CGFloat = 18
}

struct GlassSurface: ViewModifier {
    @Environment(\.accessibilityReduceTransparency) private var accessibilityReduceTransparency
    var corner: CGFloat = 22
    var interactive = false

    private var solid: Bool {
        accessibilityReduceTransparency || AppearanceManager.shared.reduceTransparency
    }

    func body(content: Content) -> some View {
        if solid {
            content
                .background(WTheme.panel, in: RoundedRectangle(cornerRadius: corner, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: corner, style: .continuous).stroke(WTheme.line, lineWidth: 0.8))
        } else {
            glass(content)
        }
    }

    @ViewBuilder
    private func glass(_ content: Content) -> some View {
        #if compiler(>=6.2)
        if #available(iOS 26.0, *) {
            content.glassEffect(.regular.interactive(interactive), in: .rect(cornerRadius: corner))
        } else {
            fallback(content)
        }
        #else
        fallback(content)
        #endif
    }

    @ViewBuilder
    private func fallback(_ content: Content) -> some View {
        content
            .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: corner, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: corner, style: .continuous).stroke(Color.white.opacity(0.35), lineWidth: 0.8))
            .shadow(color: .black.opacity(0.08), radius: 14, y: 6)
    }
}

extension View {
    func wepoGlass(corner: CGFloat = 22, interactive: Bool = false) -> some View {
        modifier(GlassSurface(corner: corner, interactive: interactive))
    }
}

struct WButton: View {
    let title: String
    var icon: String?
    var kind: Kind = .primary
    var enabled = true
    let action: () -> Void
    enum Kind { case primary, secondary, danger, ghost }

    var body: some View {
        Button(action: action) {
            HStack(spacing: 8) {
                if let icon { Image(systemName: icon) }
                Text(title.localized).fontWeight(.bold)
            }
            .font(.system(size: 15, weight: .semibold, design: .rounded))
            .frame(maxWidth: .infinity)
            .frame(minHeight: 50)
            .foregroundStyle(foreground)
            .background(background, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 16).stroke(WTheme.line, lineWidth: kind == .secondary ? 1 : 0))
            .opacity(enabled ? 1 : 0.45)
        }
        .disabled(!enabled)
        .buttonStyle(.plain)
    }

    private var foreground: Color {
        switch kind { case .primary: return WTheme.onAcid; case .danger: return WTheme.onDanger; default: return WTheme.ink }
    }
    private var background: Color {
        switch kind { case .primary: return WTheme.acid; case .danger: return WTheme.danger; case .secondary: return WTheme.panel; case .ghost: return .clear }
    }
}

struct WField: View {
    let label: String
    @Binding var text: String
    var placeholder: String = ""
    var secure = false
    var keyboard: UIKeyboardType = .default
    var body: some View {
        VStack(alignment: .leading, spacing: 7) {
            Text(label.localized).font(.system(size: 10, weight: .bold)).foregroundStyle(WTheme.muted).tracking(1.1)
            Group {
                if secure { SecureField(placeholder.localized, text: $text) }
                else { TextField(placeholder.localized, text: $text) }
            }
            .textInputAutocapitalization(.never)
            .autocorrectionDisabled()
            .keyboardType(keyboard)
            .padding(.horizontal, 14)
            .frame(minHeight: 48)
            .background(WTheme.panel, in: RoundedRectangle(cornerRadius: 14))
            .overlay(RoundedRectangle(cornerRadius: 14).stroke(WTheme.line))
        }
    }
}

struct SectionHeading: View {
    let title: String
    var detail: String?
    var body: some View {
        HStack(alignment: .firstTextBaseline) {
            Text(title.localized).font(.system(size: 11, weight: .bold)).tracking(1.4).foregroundStyle(WTheme.muted)
            Spacer()
            if let detail { Text(detail.localized).font(.caption2).foregroundStyle(WTheme.faint) }
        }
        .padding(.horizontal, WTheme.horizontal)
        .padding(.top, 16)
        .padding(.bottom, 8)
    }
}

struct EmptyStateView: View {
    let title: String
    var detail: String?
    var body: some View {
        VStack(spacing: 10) {
            Image(systemName: "tray").font(.system(size: 30)).foregroundStyle(WTheme.faint)
            Text(title.localized).font(.headline)
            if let detail { Text(detail.localized).font(.caption).foregroundStyle(WTheme.muted).multilineTextAlignment(.center) }
        }
        .frame(maxWidth: .infinity)
        .padding(40)
    }
}

struct ToastHost: View {
    @ObservedObject var state: AppState
    var body: some View {
        VStack {
            if let toast = state.toast {
                Text(toast.text.localized)
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(toast.kind == .error ? WTheme.onDanger : WTheme.onAcid)
                    .padding(.horizontal, 16).padding(.vertical, 11)
                    .background(toast.kind == .error ? WTheme.danger : WTheme.acid, in: Capsule())
                    .padding(.top, 8)
                    .transition(.move(edge: .top).combined(with: .opacity))
                    .onAppear {
                        Task {
                            try? await Task.sleep(nanoseconds: 3_200_000_000)
                            if state.toast?.id == toast.id { withAnimation { state.toast = nil } }
                        }
                    }
            }
            Spacer()
        }
    }
}
