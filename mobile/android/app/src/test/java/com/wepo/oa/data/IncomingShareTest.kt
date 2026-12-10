package com.wepo.oa.data

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IncomingShareTest {
    @Test
    fun parsesAnyMimeAndDeduplicatesUris() {
        val files = IncomingShare.parseUris(
            Intent.ACTION_SEND_MULTIPLE,
            "application/octet-stream",
            listOf(
                "content://files/document.unknown",
                "content://files/no_extension",
                "content://files/image.png",
                "content://files/image.png"
            )
        )
        assertEquals(3, files.size)
        assertEquals("application/octet-stream", files[0].mimeType)
        // content URI 的编号不能当作文件名，实际上传前由 ContentResolver 查询 DISPLAY_NAME。
        assertEquals("", files[0].name)
        assertTrue(files.all { it.uri.startsWith("content://") })
    }

    @Test
    fun serializesPendingShareForProcessRecovery() {
        val files = listOf(
            SharedFile("content://provider/42", "报告.xyz", "*/*"),
            SharedFile("file:///data/local/tmp/no_extension", "no_extension", "application/octet-stream")
        )
        val restored = IncomingShare.restore(IncomingShare.serialize(files))
        assertEquals(files, restored)
        assertTrue(IncomingShare.restore("https://example.com/a\tbad\t*/*").isEmpty())
    }

    @Test
    fun ignoresUnrelatedActionsAndNonFileUris() {
        assertTrue(
            IncomingShare.parseUris(
                Intent.ACTION_MAIN,
                "*/*",
                listOf("content://files/document")
            ).isEmpty()
        )
        assertTrue(
            IncomingShare.parseUris(
                Intent.ACTION_SEND,
                "*/*",
                listOf("https://example.com/a")
            ).isEmpty()
        )
    }
}
