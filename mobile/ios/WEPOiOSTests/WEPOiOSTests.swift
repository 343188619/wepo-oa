import XCTest
import CryptoKit
@testable import WEPO

final class WEPOiOSTests: XCTestCase {
    func testLanguageCodes() {
        XCTAssertEqual(LanguageCode(rawValue: "zh"), .chinese)
        XCTAssertEqual(LanguageCode(rawValue: "en"), .english)
        XCTAssertNil(LanguageCode(rawValue: "fr"))
    }

    func testConversationOrganizationFlags() {
        let allHands = Conversation(id: "a", allHands: true)
        let department = Conversation(id: "b", departmentId: "d1")
        let normal = Conversation(id: "c")
        XCTAssertTrue(allHands.organizationGroup)
        XCTAssertTrue(department.organizationGroup)
        XCTAssertFalse(normal.organizationGroup)
    }

    func testMessageDecoding() throws {
        let json = #"{"id":"m1","conversationId":"c1","senderId":"u1","type":"text","content":"hello","createdAt":"2026-12-07T10:00:00.000Z"}"#.data(using: .utf8)!
        let message = try JSONDecoder().decode(Message.self, from: json)
        XCTAssertEqual(message.type, "text")
        XCTAssertEqual(message.conversationId, "c1")
        XCTAssertEqual(message.content, "hello")
    }

    func testBootstrapDecodesObjectPublicKeys() throws {
        let json = #"""
        {"me":{"id":"u1","name":"我"},"users":[{"id":"u1","name":"我"}],"departments":[],"conversations":[],"messages":[],
         "publicKeys":{"u2":{"kty":"EC","crv":"P-256","x":"abc","y":"def","ext":true}}}
        """#.data(using: .utf8)!
        let bootstrap = try JSONDecoder().decode(Bootstrap.self, from: json)
        XCTAssertEqual(bootstrap.publicKeys?["u2"]?.x, "abc")
        XCTAssertEqual(bootstrap.publicKeys?["u2"]?.crv, "P-256")
    }

    func testMeetingDecodesStringParticipants() throws {
        let json = #"{"id":"mt1","title":"通话","participants":["u1","u2"],"duration":60,"status":"upcoming","hasPassword":true,"visibility":"private","roomCode":"WEPO-1234"}"#.data(using: .utf8)!
        let meeting = try JSONDecoder().decode(Meeting.self, from: json)
        XCTAssertEqual(meeting.participants, ["u1", "u2"])
        XCTAssertEqual(meeting.duration, 60)
        XCTAssertEqual(meeting.hasPassword, true)
        XCTAssertEqual(meeting.visibility, "private")
        XCTAssertEqual(meeting.roomCode, "WEPO-1234")
    }

    func testE2EEncryptDecryptRoundTrip() {
        let key = SymmetricKey(size: .bits256)
        guard let encrypted = E2ECrypto.encrypt(key, "hello 世界") else {
            XCTFail("encrypt failed")
            return
        }
        XCTAssertEqual(E2ECrypto.decrypt(key, content: encrypted.content, iv: encrypted.iv), "hello 世界")
        XCTAssertNil(E2ECrypto.decrypt(key, content: encrypted.content, iv: "invalid"))
    }

    func testTranslationDecoding() throws {
        let json = #"{"translatedText":"你好","target":"zh"}"#.data(using: .utf8)!
        let result = try JSONDecoder().decode(TranslationResult.self, from: json)
        XCTAssertEqual(result.translatedText, "你好")
        XCTAssertEqual(result.target, "zh")
    }

    func testAPIErrorMapping() {
        XCTAssertEqual(APIError.status(401, serverMessage: nil), .unauthorized)
        XCTAssertEqual(APIError.status(403, serverMessage: nil), .forbidden)
        XCTAssertEqual(APIError.status(404, serverMessage: nil), .notFound)
        XCTAssertEqual(APIError.status(429, serverMessage: nil), .rateLimited)
        if case .server(503) = APIError.status(503, serverMessage: nil) {} else { XCTFail("503 should map to server") }
    }
}
