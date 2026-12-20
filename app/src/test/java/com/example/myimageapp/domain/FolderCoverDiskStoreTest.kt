package com.example.myimageapp.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * [FolderCoverDiskStore] 純 JVM 單元測試，驗證雜湊檔名、原子寫入、型態辨識、快取失效與容量上限清理。
 */
class FolderCoverDiskStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `computePathHash 應產生穩定一致的 64 字元小寫十六進位 SHA-256`() {
        val store = FolderCoverDiskStore(tempFolder.newFolder("cache_hash"))
        val pathA = "/storage/emulated/0/TestAlbum/FolderA"
        val pathB = "/storage/emulated/0/TestAlbum/FolderB"

        val hashA1 = store.computePathHash(pathA)
        val hashA2 = store.computePathHash(pathA)
        val hashB = store.computePathHash(pathB)

        assertEquals(64, hashA1.length)
        assertTrue(hashA1.matches(Regex("^[0-9a-f]{64}$")))
        assertEquals(hashA1, hashA2)
        assertNotEquals(hashA1, hashB)
    }

    @Test
    fun `writeAtomically 與 findCachedEntry 應正確區分 single 與 quad 型態`() {
        val store = FolderCoverDiskStore(tempFolder.newFolder("cache_types"))
        val singleFolder = "/storage/0000-0000/Photos/Single"
        val quadFolder = "/storage/0000-0000/Photos/Quad"

        val savedSingle = store.writeAtomically(singleFolder, isQuadGrid = false) { tmp ->
            tmp.writeBytes(ByteArray(128) { 1 })
            true
        }
        val savedQuad = store.writeAtomically(quadFolder, isQuadGrid = true) { tmp ->
            tmp.writeBytes(ByteArray(256) { 2 })
            true
        }

        assertNotNull(savedSingle)
        assertNotNull(savedQuad)
        assertTrue(savedSingle!!.file.name.endsWith(FolderCoverDiskStore.SINGLE_SUFFIX))
        assertTrue(savedQuad!!.file.name.endsWith(FolderCoverDiskStore.QUAD_SUFFIX))

        val loadedSingle = store.findCachedEntry(singleFolder)
        val loadedQuad = store.findCachedEntry(quadFolder)

        assertNotNull(loadedSingle)
        assertFalse(loadedSingle!!.isQuadGrid)
        assertEquals(savedSingle.file.absolutePath, loadedSingle.file.absolutePath)

        assertNotNull(loadedQuad)
        assertTrue(loadedQuad!!.isQuadGrid)
        assertEquals(savedQuad.file.absolutePath, loadedQuad.file.absolutePath)
    }

    @Test
    fun `寫入失敗或 0 byte 檔案不應視為有效快取且應清除暫存檔`() {
        val cacheDir = tempFolder.newFolder("cache_invalid")
        val store = FolderCoverDiskStore(cacheDir)
        val folderPath = "/storage/emulated/0/Broken"

        val failedResult = store.writeAtomically(folderPath, isQuadGrid = true) { tmp ->
            tmp.writeBytes(ByteArray(64) { 9 })
            false
        }
        assertNull(failedResult)
        assertNull(store.findCachedEntry(folderPath))
        assertTrue(cacheDir.listFiles().orEmpty().isEmpty())

        // 模擬 0 byte 破損正式檔
        val emptyFile = store.targetFileFor(folderPath, isQuadGrid = false)
        emptyFile.writeBytes(ByteArray(0))
        assertNull(store.findCachedEntry(folderPath))
    }

    @Test
    fun `同一資料夾由 quad 改寫為 single 時應移除舊的 quad 檔案`() {
        val store = FolderCoverDiskStore(tempFolder.newFolder("cache_switch"))
        val folderPath = "/storage/emulated/0/DynamicFolder"

        val quadFile = store.writeAtomically(folderPath, isQuadGrid = true) { tmp ->
            tmp.writeBytes(ByteArray(200) { 3 })
            true
        }!!.file
        assertTrue(quadFile.exists())

        val singleFile = store.writeAtomically(folderPath, isQuadGrid = false) { tmp ->
            tmp.writeBytes(ByteArray(150) { 4 })
            true
        }!!.file

        assertFalse(quadFile.exists())
        assertTrue(singleFile.exists())
        val found = store.findCachedEntry(folderPath)
        assertNotNull(found)
        assertFalse(found!!.isQuadGrid)
    }

    @Test
    fun `invalidateFolders 應僅刪除指定資料夾縮圖而 clearAll 應清空全部`() {
        val cacheDir = tempFolder.newFolder("cache_clear")
        val store = FolderCoverDiskStore(cacheDir)
        val folder1 = "/storage/emulated/0/F1"
        val folder2 = "/storage/emulated/0/F2"
        val folder3 = "/storage/emulated/0/F3"

        store.writeAtomically(folder1, isQuadGrid = false) { it.writeBytes(ByteArray(64)); true }
        store.writeAtomically(folder2, isQuadGrid = true) { it.writeBytes(ByteArray(64)); true }
        store.writeAtomically(folder3, isQuadGrid = false) { it.writeBytes(ByteArray(64)); true }

        store.invalidateFolders(listOf(folder1, folder2))
        assertNull(store.findCachedEntry(folder1))
        assertNull(store.findCachedEntry(folder2))
        assertNotNull(store.findCachedEntry(folder3))

        store.clearAll()
        assertNull(store.findCachedEntry(folder3))
        assertTrue(cacheDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `trimToMaxBytes 應依最後修改時間由舊到新刪除並清理過期暫存檔`() {
        val cacheDir = tempFolder.newFolder("cache_trim")
        val store = FolderCoverDiskStore(cacheDir)
        val now = 1_000_000_000L

        val oldFile = store.writeAtomically("/F/old", isQuadGrid = false) {
            it.writeBytes(ByteArray(100))
            true
        }!!.file
        oldFile.setLastModified(now - 30_000L)

        val midFile = store.writeAtomically("/F/mid", isQuadGrid = true) {
            it.writeBytes(ByteArray(100))
            true
        }!!.file
        midFile.setLastModified(now - 20_000L)

        val newFile = store.writeAtomically("/F/new", isQuadGrid = false) {
            it.writeBytes(ByteArray(100))
            true
        }!!.file
        newFile.setLastModified(now - 10_000L)

        val staleTmp = File(cacheDir, "stale_leftover.tmp").apply {
            writeBytes(ByteArray(50))
            setLastModified(now - 120_000L)
        }
        val freshTmp = File(cacheDir, "active_writing.tmp").apply {
            writeBytes(ByteArray(50))
            setLastModified(now - 5_000L)
        }

        // 上限 200 bytes -> 應刪除 oldFile，保留 midFile 與 newFile；並清理過期的 staleTmp
        store.trimToMaxBytes(maxBytes = 200L, nowMillis = now)

        assertFalse(oldFile.exists())
        assertTrue(midFile.exists())
        assertTrue(newFile.exists())
        assertFalse(staleTmp.exists())
        assertTrue(freshTmp.exists())
    }
}
