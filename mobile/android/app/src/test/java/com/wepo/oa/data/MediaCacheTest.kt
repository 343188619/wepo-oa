package com.wepo.oa.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaCacheTest {
    @Test
    fun tokenChangesDoNotInvalidateCacheButContentVersionsDo() {
        val first = "https://oa/api/users/u1/avatar?v=3&token=aaa"
        val second = "https://oa/api/users/u1/avatar?token=bbb&v=3"
        assertEquals(MediaCache.imageKey(first), MediaCache.imageKey(second))
        assertNotEquals(MediaCache.imageKey("$first&x=1"), MediaCache.imageKey("https://oa/api/users/u1/avatar?v=4&token=aaa"))
        assertNotEquals(MediaCache.imageKey(first), MediaCache.imageKey("https://oa/api/users/u1/avatar?v=4&token=aaa"))
        assertFalse(MediaCache.imageKey(first).contains("aaa"))
    }

    @Test
    fun base64UsesHashInsteadOfRawPayload() {
        val key = MediaCache.imageKey("data:image/jpeg;base64," + "A".repeat(10000))
        assertTrue(key.startsWith("media:"))
        assertTrue(key.length < 100)
        assertFalse(key.contains("AAAA"))
    }

    @Test
    fun profileImagesHaveIndependentVersions() {
        assertEquals("/api/users/u1/avatar?v=7", MediaCache.profileImage("/api/users/u1/avatar?v=2", 7))
        assertEquals("/api/users/u1/cover?v=4", MediaCache.profileImage("/api/users/u1/cover", 4))
        assertEquals("data:image/jpeg;base64,abc", MediaCache.profileImage("data:image/jpeg;base64,abc", 9))
    }
}
