import Foundation
import Combine

@MainActor
final class I18n: ObservableObject {
    static let shared = I18n()
    @Published var language: LanguageCode = .chinese {
        didSet {
            UserDefaults.standard.set(language.rawValue, forKey: "wepo.language")
            objectWillChange.send()
        }
    }
    private init() {
        let saved = UserDefaults.standard.string(forKey: "wepo.language") ?? "zh"
        language = LanguageCode(rawValue: saved) ?? .chinese
    }

    func tr(_ source: String?) -> String {
        guard let source, !source.isEmpty else { return source ?? "" }
        guard language == .english else { return source }
        return I18nDictionary.translate(source)
    }
}

extension String {
    /// 线程安全：直接读取持久化语言，避免在非主线程访问 @MainActor 状态。
    var localized: String {
        let code = UserDefaults.standard.string(forKey: "wepo.language") ?? "zh"
        guard code == LanguageCode.english.rawValue else { return self }
        return I18nDictionary.translate(self)
    }
}
