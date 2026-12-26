package com.example.myimageapp.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [FolderTagLogic] 純 JVM 單元測試，涵蓋標籤解析、路徑名稱擷取、
 * 完整路徑升冪排序、分類篩選與失效標籤防呆偵測規則。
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
    fun `buildTaggedEntries 應依完整路徑升冪忽略大小寫排序使同父目錄集中排列`() {
        val tagMap = mapOf(
            "/storage/emulated/0/DirB/sub_1" to FolderTag.NORMAL,
            "/storage/0000-0000/CardAlbum/z_item" to FolderTag.DELETABLE,
            "/storage/emulated/0/DirA/sub_b" to FolderTag.GOOD,
            "/storage/emulated/0/dira/Sub_a" to FolderTag.EXCELLENT,
            "/storage/0000-0000/CardAlbum/A_item" to FolderTag.NORMAL
        )

        val entries = FolderTagLogic.buildTaggedEntries(tagMap)

        assertEquals(
            listOf(
                TaggedFolderEntry("/storage/0000-0000/CardAlbum/A_item", "A_item", FolderTag.NORMAL),
                TaggedFolderEntry("/storage/0000-0000/CardAlbum/z_item", "z_item", FolderTag.DELETABLE),
                TaggedFolderEntry("/storage/emulated/0/dira/Sub_a", "Sub_a", FolderTag.EXCELLENT),
                TaggedFolderEntry("/storage/emulated/0/DirA/sub_b", "sub_b", FolderTag.GOOD),
                TaggedFolderEntry("/storage/emulated/0/DirB/sub_1", "sub_1", FolderTag.NORMAL)
            ),
            entries
        )
    }

    @Test
    fun `buildTaggedEntries 篩選單一標籤時應僅回傳符合該分類且依完整路徑升冪排序`() {
        val tagMap = mapOf(
            "/sdcard/DirB/del_2" to FolderTag.DELETABLE,
            "/sdcard/DirA/good_1" to FolderTag.GOOD,
            "/sdcard/DirA/del_1" to FolderTag.DELETABLE,
            "/sdcard/DirC/good_2" to FolderTag.GOOD,
            "/sdcard/DirA/normal_1" to FolderTag.NORMAL
        )

        val deletableOnly = FolderTagLogic.buildTaggedEntries(tagMap, FolderTag.DELETABLE)
        assertEquals(
            listOf("/sdcard/DirA/del_1", "/sdcard/DirB/del_2"),
            deletableOnly.map { it.path }
        )

        val goodOnly = FolderTagLogic.buildTaggedEntries(tagMap, FolderTag.GOOD)
        assertEquals(
            listOf("/sdcard/DirA/good_1", "/sdcard/DirC/good_2"),
            goodOnly.map { it.path }
        )
    }

    @Test
    fun `buildTaggedEntries 面對空對應表或無符合分類應回傳空清單`() {
        assertTrue(FolderTagLogic.buildTaggedEntries(emptyMap()).isEmpty())
        val tagMap = mapOf("/sdcard/only_good" to FolderTag.GOOD)
        assertTrue(FolderTagLogic.buildTaggedEntries(tagMap, FolderTag.DELETABLE).isEmpty())
    }

    @Test
    fun `findStaleTagPaths 應僅清理已掛載根目錄下不存在的資料夾`() {
        val tagPaths = listOf(
            "/storage/emulated/0/AlbumA",
            "/storage/emulated/0/DeletedAlbum",
            "/storage/0000-0000/CardOk",
            "/storage/0000-0000/CardDeleted"
        )
        val existingSet = setOf(
            "/storage/emulated/0/AlbumA",
            "/storage/0000-0000/CardOk"
        )

        val result = FolderTagLogic.findStaleTagPaths(
            tagPaths = tagPaths,
            mountedRootPaths = listOf("/storage/emulated/0", "/storage/0000-0000")
        ) { path -> path in existingSet }

        assertEquals(
            listOf("/storage/emulated/0/DeletedAlbum", "/storage/0000-0000/CardDeleted"),
            result.stalePaths
        )
        assertEquals(0, result.skippedUnmountedCount)
    }

    @Test
    fun `findStaleTagPaths 面對未掛載磁區應跳過不刪並累計 skippedUnmountedCount`() {
        val tagPaths = listOf(
            "/storage/emulated/0/DeletedInternal",
            "/storage/9999-8888/RemovedCardAlbum1",
            "/storage/9999-8888/RemovedCardAlbum2"
        )
        val checkedPaths = mutableListOf<String>()

        val result = FolderTagLogic.findStaleTagPaths(
            tagPaths = tagPaths,
            mountedRootPaths = listOf("/storage/emulated/0")
        ) { path ->
            checkedPaths.add(path)
            false
        }

        assertEquals(listOf("/storage/emulated/0/DeletedInternal"), result.stalePaths)
        assertEquals(2, result.skippedUnmountedCount)
        // 未掛載磁區不應呼叫 directoryExists
        assertEquals(listOf("/storage/emulated/0/DeletedInternal"), checkedPaths)
    }

    @Test
    fun `findStaleTagPaths 應防止相似前綴根目錄誤匹配並正規化尾端斜線`() {
        val tagPaths = listOf(
            "/storage/0000/ValidDeleted/",
            "/storage/0000-0000/AlbumOnOtherCard",
            "D:\\Photos\\Missing\\"
        )

        val result = FolderTagLogic.findStaleTagPaths(
            tagPaths = tagPaths,
            mountedRootPaths = listOf("/storage/0000/", "D:\\Photos\\")
        ) { false }

        // /storage/0000 不應誤判 /storage/0000-0000/AlbumOnOtherCard 為子路徑
        assertEquals(
            listOf("/storage/0000/ValidDeleted/", "D:\\Photos\\Missing\\"),
            result.stalePaths
        )
        assertEquals(1, result.skippedUnmountedCount)
    }
}
