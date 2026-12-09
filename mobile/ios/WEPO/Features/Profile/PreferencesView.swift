import SwiftUI
import UIKit

/// 主题与减弱动效的本机缓存；账号级偏好统一由 PreferencesSettingsView 编辑。
@MainActor
final class AppearanceManager {
    static let shared = AppearanceManager()

    private let defaults = UserDefaults.standard
    private let themeKey = "wepo.theme"
    private let followSystemKey = "wepo.followSystem"
    private let reduceMotionKey = "wepo.reduceMotion"
    private let reduceTransparencyKey = "wepo.reduceTransparency"

    var reduceTransparency: Bool { defaults.bool(forKey: reduceTransparencyKey) }

    var theme: String { defaults.string(forKey: themeKey) == "dark" ? "dark" : "light" }
    var followSystem: Bool {
        if let value = defaults.object(forKey: followSystemKey) as? String { return value == "1" }
        return defaults.bool(forKey: followSystemKey)
    }

    func applySaved() {
        apply(followSystem: followSystem, theme: theme)
        UIView.setAnimationsEnabled(!defaults.bool(forKey: reduceMotionKey))
    }

    func selectTheme(_ theme: String) {
        defaults.set(theme, forKey: themeKey)
        defaults.set("0", forKey: followSystemKey)
        apply(followSystem: false, theme: theme)
    }

    func setFollowSystem(_ enabled: Bool) {
        defaults.set(enabled ? "1" : "0", forKey: followSystemKey)
        apply(followSystem: enabled, theme: theme)
    }

    func cacheReduceMotion(_ enabled: Bool) {
        defaults.set(enabled, forKey: reduceMotionKey)
        UIView.setAnimationsEnabled(!enabled)
    }

    func cacheReduceTransparency(_ enabled: Bool) {
        defaults.set(enabled, forKey: reduceTransparencyKey)
    }

    /// 登录恢复后把账号级偏好同步到本机（主题仍以用户本机选择为准）。
    func syncAccountPreferences(_ settings: UserSettings?) {
        guard let settings else { return }
        if let reduceMotion = settings.reduceMotion {
            defaults.set(reduceMotion, forKey: reduceMotionKey)
            UIView.setAnimationsEnabled(!reduceMotion)
        }
        if let reduceTransparency = settings.reduceTransparency {
            defaults.set(reduceTransparency, forKey: reduceTransparencyKey)
        }
    }

    private func apply(followSystem: Bool, theme: String) {
        let style: UIUserInterfaceStyle = followSystem ? .unspecified : (theme == "dark" ? .dark : .light)
        for scene in UIApplication.shared.connectedScenes {
            guard let windowScene = scene as? UIWindowScene else { continue }
            for window in windowScene.windows {
                window.overrideUserInterfaceStyle = style
            }
        }
    }
}
