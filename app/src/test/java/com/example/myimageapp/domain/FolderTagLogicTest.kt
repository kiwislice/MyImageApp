package com.example.myimageapp.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [FolderTagLogic] 純 JVM 單元測試，涵蓋標籤解析、路徑名稱擷取、分類篩選與穩定排序規則。
 */
class FolderTagLogicTest {

    @Test
    fun `parseTagOrNull 應正確解析合法值並忽略大小寫與前後空白`() {
        assertEquals(FolderTag.DELETABLE, FolderTagLogic.parseTagOrNull("DELETABLE"))
        assertEquals(FolderTag.NORMAL, FolderTagLogic.parseTagOrNull("  normal "))
        assertEquals(FolderTag.GOOD, FolderTagLogic.parseTagOrNull("Good"))
        assertEquals(FolderTag.EXCELLENT, FolderTagLogic.parseTagOrNull("exCellent\t"))
    }

    @Test
    fun `parseTagOrNull 面對 null、空白或未知字串應安全回傳 null`() {
        assertNull(FolderTagLogic.parseTagOrNull(null))
        assertNull(FolderTagLogic.parseTagOrNull(""))
        assertNull(FolderTagLogic.parseTagOrNull("   "))
        assertNull(FolderTagLogic.parseTagOrNull("UNKNOWN"))
        assertNull(FolderTagLogic.parseTagOrNull("DELETE"))
    }

    @Test
    fun `extractFolderName 應正確處理標準路徑、尾端斜線與根路徑`() {
        assertEquals("01_DirectCover", FolderTagLogic.extractFolderName("/storage/emulated/0/TestAlbum/01_DirectCover"))
        assertEquals("02_Quad", FolderTagLogic.extractFolderName("/storage/emulated/0/02_Quad/"))
        assertEquals("Album", FolderTagLogic.extractFolderName("C:\\Users\\Demo\\Album\\"))
        assertEquals("SingleName", FolderTagLogic.extractFolderName("SingleName"))
        assertEquals("/", FolderTagLogic.extractFolderName("/"))
    }

    @Test
    fun `buildTaggedEntries 全部清單應依標籤優先序與名稱升冪穩定排序`() {
        val tagMap = mapOf(
            "/storage/emulated/0/normal_b" to FolderTag.NORMAL,
            "/storage/emulated/0/good_z" to FolderTag.GOOD,
            "/storage/emulated/0/del_z" to FolderTag.DELETABLE,
            "/storage/emulated/0/Normal_a" to FolderTag.NORMAL,
            "/storage/emulated/0/exc_b" to FolderTag.EXCELLENT,
            "/storage/emulated/0/Del_a" to FolderTag.DELETABLE,
            "/storage/emulated/0/exc_a" to FolderTag.EXCELLENT,
            "/storage/emulated/0/Good_a" to FolderTag.GOOD
        )

        val entries = FolderTagLogic.buildTaggedEntries(tagMap)

        assertEquals(
            listOf(
                TaggedFolderEntry("/storage/emulated/0/Del_a", "Del_a", FolderTag.DELETABLE),
                TaggedFolderEntry("/storage/emulated/0/del_z", "del_z", FolderTag.DELETABLE),
                TaggedFolderEntry("/storage/emulated/0/exc_a", "exc_a", FolderTag.EXCELLENT),
                TaggedFolderEntry("/storage/emulated/0/exc_b", "exc_b", FolderTag.EXCELLENT),
                TaggedFolderEntry("/storage/emulated/0/Good_a", "Good_a", FolderTag.GOOD),
                TaggedFolderEntry("/storage/emulated/0/good_z", "good_z", FolderTag.GOOD),
                TaggedFolderEntry("/storage/emulated/0/Normal_a", "Normal_a", FolderTag.NORMAL),
                TaggedFolderEntry("/storage/emulated/0/normal_b", "normal_b", FolderTag.NORMAL)
            ),
            entries
        )
    }

    @Test
    fun `buildTaggedEntries 篩選單一標籤時應僅回傳符合該分類的項目`() {
        val tagMap = mapOf(
            "/sdcard/a_del" to FolderTag.DELETABLE,
            "/sdcard/b_good" to FolderTag.GOOD,
            "/sdcard/c_normal" to FolderTag.NORMAL,
            "/sdcard/d_exc" to FolderTag.EXCELLENT,
            "/sdcard/a_good" to FolderTag.GOOD
        )

        val deletableOnly = FolderTagLogic.buildTaggedEntries(tagMap, FolderTag.DELETABLE)
        assertEquals(listOf("/sdcard/a_del"), deletableOnly.map { it.path })

        val goodOnly = FolderTagLogic.buildTaggedEntries(tagMap, FolderTag.GOOD)
        assertEquals(listOf("a_good", "b_good"), goodOnly.map { it.folderName })
    }

    @Test
    fun `buildTaggedEntries 面對空對應表或無符合分類應回傳空清單`() {
        assertTrue(FolderTagLogic.buildTaggedEntries(emptyMap()).isEmpty())
        val tagMap = mapOf("/sdcard/only_good" to FolderTag.GOOD)
        assertTrue(FolderTagLogic.buildTaggedEntries(tagMap, FolderTag.DELETABLE).isEmpty())
    }
}
