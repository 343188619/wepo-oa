import Foundation
import CryptoKit

/// 与 Web / Android 一致的端到端加密：
/// - ECDH P-256 身份密钥，公钥注册服务端，私钥仅保存在本机 Keychain；
/// - 单聊：双方协商 AES-256-GCM；
/// - 群聊：随机会话密钥，用成员公钥包装后分发。
struct E2EEncrypted {
    let content: String
    let iv: String
}

enum E2ECrypto {
    private static var cache: [String: SymmetricKey] = [:]
    private static let lock = NSLock()

    static func ensureIdentity(userId: String) -> PublicKeyJWK? {
        if let data = KeychainStore.shared.data(account: "wepo.e2e.pub.\(userId)"),
           let jwk = try? JSONDecoder().decode(PublicKeyJWK.self, from: data),
           jwk.x != nil, jwk.y != nil {
            return jwk
        }
        let privateKey = P256.KeyAgreement.PrivateKey()
        KeychainStore.shared.setData(privateKey.rawRepresentation, account: "wepo.e2e.priv.\(userId)")
        let representation = privateKey.publicKey.x963Representation
        guard representation.count == 65 else { return nil }
        let x = Data(representation[1..<33]).wepoBase64URL
        let y = Data(representation[33..<65]).wepoBase64URL
        let jwk = PublicKeyJWK(kty: "EC", crv: "P-256", x: x, y: y, ext: true)
        if let encoded = try? JSONEncoder().encode(jwk) {
            KeychainStore.shared.setData(encoded, account: "wepo.e2e.pub.\(userId)")
        }
        return jwk
    }

    static func hasIdentity(userId: String) -> Bool {
        KeychainStore.shared.data(account: "wepo.e2e.priv.\(userId)") != nil
    }

    private static func privateKey(userId: String) -> P256.KeyAgreement.PrivateKey? {
        guard let data = KeychainStore.shared.data(account: "wepo.e2e.priv.\(userId)") else { return nil }
        return try? P256.KeyAgreement.PrivateKey(rawRepresentation: data)
    }

    private static func publicKey(_ jwk: PublicKeyJWK?) -> P256.KeyAgreement.PublicKey? {
        guard let jwk, let x = jwk.x, let y = jwk.y,
              let xData = Data(wepoBase64URL: x), let yData = Data(wepoBase64URL: y),
              xData.count == 32, yData.count == 32 else { return nil }
        var representation = Data([0x04])
        representation.append(xData)
        representation.append(yData)
        return try? P256.KeyAgreement.PublicKey(x963Representation: representation)
    }

    static func sharedKey(userId: String, peer: PublicKeyJWK?) -> SymmetricKey? {
        guard let own = privateKey(userId: userId), let peerKey = publicKey(peer) else { return nil }
        guard let secret = try? own.sharedSecretFromKeyAgreement(with: peerKey) else { return nil }
        return secret.withUnsafeBytes { SymmetricKey(data: Data($0)) }
    }

    private static func cached(_ name: String, _ build: () -> SymmetricKey?) -> SymmetricKey? {
        lock.lock()
        if let key = cache[name] { lock.unlock(); return key }
        lock.unlock()
        guard let key = build() else { return nil }
        lock.lock()
        cache[name] = key
        lock.unlock()
        return key
    }

    static func encrypt(_ key: SymmetricKey, _ plain: String) -> E2EEncrypted? {
        guard let data = plain.data(using: .utf8),
              let box = try? AES.GCM.seal(data, using: key) else { return nil }
        return E2EEncrypted(
            content: (box.ciphertext + box.tag).base64EncodedString(),
            iv: Data(box.nonce).base64EncodedString()
        )
    }

    static func decrypt(_ key: SymmetricKey, content: String, iv: String) -> String? {
        guard let cipherData = Data(base64Encoded: content),
              let ivData = Data(base64Encoded: iv), ivData.count == 12,
              let nonce = try? AES.GCM.Nonce(data: ivData),
              cipherData.count >= 16 else { return nil }
        let ciphertext = cipherData.prefix(cipherData.count - 16)
        let tag = cipherData.suffix(16)
        guard let box = try? AES.GCM.SealedBox(nonce: nonce, ciphertext: ciphertext, tag: tag),
              let plain = try? AES.GCM.open(box, using: key) else { return nil }
        return String(data: plain, encoding: .utf8)
    }

    static func encryptDirect(userId: String, conversationId: String, peer: PublicKeyJWK?, text: String) -> E2EEncrypted? {
        let name = "d:\(userId):\(conversationId)"
        guard let key = cached(name, { sharedKey(userId: userId, peer: peer) }) else { return nil }
        return encrypt(key, text)
    }

    static func decryptDirect(userId: String, conversationId: String, peer: PublicKeyJWK?, content: String, iv: String) -> String? {
        let name = "d:\(userId):\(conversationId)"
        guard let key = cached(name, { sharedKey(userId: userId, peer: peer) }) else { return nil }
        return decrypt(key, content: content, iv: iv)
    }

    /// 创建群会话密钥，返回随机会话密钥与每个成员的密钥信封。
    static func createGroupKey(
        userId: String,
        conversationId: String,
        publicKeys: [String: PublicKeyJWK],
        memberIds: [String]
    ) -> (SymmetricKey, [String: E2EEnvelope])? {
        let raw = SymmetricKey(size: .bits256)
        var envelopes: [String: E2EEnvelope] = [:]
        for memberId in memberIds {
            guard let peer = publicKeys[memberId] else { continue }
            guard let wrapKey = sharedKey(userId: userId, peer: peer) else { continue }
            guard let wrapped = wrap(key: wrapKey, raw: raw) else { continue }
            envelopes[memberId] = E2EEnvelope(iv: wrapped.iv, data: wrapped.content)
        }
        guard !envelopes.isEmpty else { return nil }
        lock.lock()
        cache["g:\(userId):\(conversationId)"] = raw
        lock.unlock()
        return (raw, envelopes)
    }

    private static func wrap(key: SymmetricKey, raw: SymmetricKey) -> E2EEncrypted? {
        let bytes = raw.withUnsafeBytes { Data($0) }
        guard let box = try? AES.GCM.seal(bytes, using: key) else { return nil }
        return E2EEncrypted(
            content: (box.ciphertext + box.tag).base64EncodedString(),
            iv: Data(box.nonce).base64EncodedString()
        )
    }

    private static func groupKey(
        userId: String,
        conversationId: String,
        e2e: E2EState?,
        creator: PublicKeyJWK?
    ) -> SymmetricKey? {
        let name = "g:\(userId):\(conversationId)"
        return cached(name) {
            guard let e2e, let envelope = e2e.envelopes?[userId],
                  let wrapKey = sharedKey(userId: userId, peer: creator),
                  let cipherData = Data(base64Encoded: envelope.data),
                  let ivData = Data(base64Encoded: envelope.iv), ivData.count == 12,
                  let nonce = try? AES.GCM.Nonce(data: ivData),
                  cipherData.count >= 16,
                  let box = try? AES.GCM.SealedBox(
                    nonce: nonce,
                    ciphertext: cipherData.prefix(cipherData.count - 16),
                    tag: cipherData.suffix(16)
                  ),
                  let raw = try? AES.GCM.open(box, using: wrapKey) else { return nil }
            return SymmetricKey(data: raw)
        }
    }

    static func encryptGroup(
        userId: String,
        conversationId: String,
        e2e: E2EState?,
        creator: PublicKeyJWK?,
        text: String
    ) -> E2EEncrypted? {
        guard let key = groupKey(userId: userId, conversationId: conversationId, e2e: e2e, creator: creator) else { return nil }
        return encrypt(key, text)
    }

    static func decryptGroup(
        userId: String,
        conversationId: String,
        e2e: E2EState?,
        creator: PublicKeyJWK?,
        content: String,
        iv: String
    ) -> String? {
        guard let key = groupKey(userId: userId, conversationId: conversationId, e2e: e2e, creator: creator) else { return nil }
        return decrypt(key, content: content, iv: iv)
    }
}

extension Data {
    init?(wepoBase64URL value: String) {
        var text = value.replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        while text.count % 4 != 0 { text += "=" }
        guard let data = Data(base64Encoded: text) else { return nil }
        self = data
    }

    var wepoBase64URL: String {
        base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }
}
