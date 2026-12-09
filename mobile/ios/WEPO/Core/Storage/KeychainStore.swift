import Foundation
import Security
import Combine

final class KeychainStore {
    static let shared = KeychainStore()
    private let service = "org.wepo2021.app.session"
    private let account = "auth-token"

    var token: String? {
        get { data(account: account).flatMap { String(data: $0, encoding: .utf8) } }
        set { setData(newValue?.data(using: .utf8), account: account) }
    }

    func data(account name: String) -> Data? {
        var query = baseQuery(account: name)
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var item: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess,
              let data = item as? Data else { return nil }
        return data
    }

    func setData(_ value: Data?, account name: String) {
        var query = baseQuery(account: name)
        if let data = value, !data.isEmpty {
            let attributes = [kSecValueData as String: data]
            let status = SecItemUpdate(query as CFDictionary, attributes as CFDictionary)
            if status == errSecItemNotFound {
                query[kSecValueData as String] = data
                SecItemAdd(query as CFDictionary, nil)
            }
        } else {
            SecItemDelete(query as CFDictionary)
        }
    }

    private func baseQuery(account name: String) -> [String: Any] {
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: service,
         kSecAttrAccount as String: name,
         kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly]
    }
}

final class AppPreferences: ObservableObject {
    enum Keys {
        static let language = "wepo.language"
        static let legalVersion = "wepo.legalVersion"
        static let e2eEnabled = "wepo.e2eEnabled"
    }
    private let defaults = UserDefaults.standard

    var language: LanguageCode {
        get { LanguageCode(rawValue: defaults.string(forKey: Keys.language) ?? "") ?? .chinese }
        set { defaults.set(newValue.rawValue, forKey: Keys.language) }
    }

    var languageSelected: Bool { defaults.object(forKey: Keys.language) != nil }
    var legalConsentVersion: Int {
        get { defaults.integer(forKey: Keys.legalVersion) }
        set { defaults.set(newValue, forKey: Keys.legalVersion) }
    }

    var e2eEnabled: Bool {
        get { defaults.bool(forKey: Keys.e2eEnabled) }
        set { defaults.set(newValue, forKey: Keys.e2eEnabled) }
    }
}
