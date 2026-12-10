package com.wepo.oa.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AttachmentUrlsTest {
    private val server = "https://oa.wepo2021.org"

    @Test
    fun acceptsRelativeAndSameOriginApiUrls() {
        assertEquals(
            "$server/api/files/f123",
            AttachmentUrls.resolve("/api/files/f123", server)
        )
        assertEquals(
            "$server/api/files/f123?download=1",
            AttachmentUrls.resolve("$server/api/files/f123?download=1", server)
        )
        assertEquals(
            "http://10.0.2.2:8787/api/files/f123",
            AttachmentUrls.resolve("/api/files/f123", "http://10.0.2.2:8787")
        )
    }

    @Test
    fun rejectsExternalLookalikesAndCredentialConfusion() {
        val rejected = listOf(
            "https://attacker.example/api/collect",
            "https://oa.wepo2021.org.attacker.example/api/files/f123",
            "https://oa.wepo2021.org@attacker.example/api/files/f123",
            "https://attacker.example/?next=oa.wepo2021.org/api/files/f123",
            "http://oa.wepo2021.org/api/files/f123",
            "https://oa.wepo2021.org:8443/api/files/f123",
            "https://oa.wepo2021.org/assets/../api/files/f123",
            "javascript:alert(1)",
            "file:///data/local/tmp/token",
            "/downloads/wepo-android.apk"
        )
        for (raw in rejected) {
            assertNull("should reject $raw", AttachmentUrls.resolve(raw, server))
        }
    }

    @Test
    fun rejectsMalformedOrMissingServer() {
        assertNull(AttachmentUrls.resolve("/api/files/f123", null))
        assertNull(AttachmentUrls.resolve("/api/files/f123", "not-a-server"))
        assertNull(AttachmentUrls.resolve(null, server))
    }
}
