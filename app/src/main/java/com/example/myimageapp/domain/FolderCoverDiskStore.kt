package com.example.myimageapp.domain

import java.io.File
import java.security.MessageDigest

/**
 * 已落盤於內部快取目錄的資料夾縮圖資訊。
 *
 * @property file 實體 JPEG 縮圖檔案。
 * @property isQuadGrid 是否為 2x2 四宮格合成縮圖（`false` 表示第一層單張封面）。
 * @property lastModifiedMillis 檔案最後修改時間（於背景 I/O 讀取，供 UI 快取鍵使用）。
 */
data class CachedCoverFile(
    val file: File,
    val isQuadGrid: Boolean,
    val lastModifiedMillis: Long
)

/**
 * 純 Kotlin 資料夾封面內部磁碟快取管理類別（不依賴 Android API，方便撰寫 JVM 單元測試）。
 * - 檔名格式：`<SHA-256>_single.jpg` 或 `<SHA-256>_quad.jpg`。
 * - 寫檔採 `.tmp` 暫存檔原子 `renameTo`，避免協程取消或異常中斷留下破損半成品。
 */
class FolderCoverDiskStore(
    val cacheDir: File
) {
    /**
     * 以 SHA-256 計算資料夾路徑的 64 字元小寫十六進位雜湊值。
     */
    fun computePathHash(folderPath: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(folderPath.toByteArray(Charsets.UTF_8))
        val hex = CharArray(digest.size * 2)
        for (index in digest.indices) {
            val value = digest[index].toInt() and 0xFF
            hex[index * 2] = HEX_CHARS[value ushr 4]
            hex[index * 2 + 1] = HEX_CHARS[value and 0x0F]
        }
        return String(hex)
    }

    /**
     * 取得指定資料夾與封面型態對應的正式快取檔路徑。
     */
    fun targetFileFor(folderPath: String, isQuadGrid: Boolean): File {
        val hash = computePathHash(folderPath)
        val suffix = if (isQuadGrid) QUAD_SUFFIX else SINGLE_SUFFIX
        return File(cacheDir, "${hash}${suffix}")
    }

    /**
     * 查詢內部磁碟快取是否已存在有效的縮圖檔（檔案大小須大於 0）。
     */
    fun findCachedEntry(folderPath: String): CachedCoverFile? {
        val singleFile = targetFileFor(folderPath, isQuadGrid = false)
        if (singleFile.isFile && singleFile.length() > 0L) {
            return CachedCoverFile(
                file = singleFile,
                isQuadGrid = false,
                lastModifiedMillis = singleFile.lastModified()
            )
        }

        val quadFile = targetFileFor(folderPath, isQuadGrid = true)
        if (quadFile.isFile && quadFile.length() > 0L) {
            return CachedCoverFile(
                file = quadFile,
                isQuadGrid = true,
                lastModifiedMillis = quadFile.lastModified()
            )
        }

        return null
    }

    /**
     * 以暫存檔原子寫入縮圖內容，成功後自動移除另一種型態的舊快取檔。
     *
     * @param folderPath 目標資料夾路徑。
     * @param isQuadGrid 是否為四宮格縮圖。
     * @param writeContent 將 JPEG 內容寫入暫存檔的回呼；回傳 `true` 代表寫入成功。
     */
    fun writeAtomically(
        folderPath: String,
        isQuadGrid: Boolean,
        writeContent: (File) -> Boolean
    ): CachedCoverFile? {
        if (!cacheDir.exists() && !cacheDir.mkdirs()) {
            return null
        }

        val hash = computePathHash(folderPath)
        val suffix = if (isQuadGrid) QUAD_SUFFIX else SINGLE_SUFFIX
        val targetFile = File(cacheDir, "${hash}${suffix}")
        val oppositeFile = targetFileFor(folderPath, isQuadGrid = !isQuadGrid)
        val tmpFile = File(cacheDir, "${hash}_${System.nanoTime()}${TMP_SUFFIX}")

        return try {
            val wrote = writeContent(tmpFile)
            if (!wrote || !tmpFile.isFile || tmpFile.length() <= 0L) {
                return null
            }

            if (oppositeFile.exists()) {
                oppositeFile.delete()
            }

            var renamed = tmpFile.renameTo(targetFile)
            if (!renamed) {
                // Windows 等非 POSIX 平台覆寫已存在檔案時需先刪除目標檔
                if (targetFile.exists()) {
                    targetFile.delete()
                }
                renamed = tmpFile.renameTo(targetFile)
            }
            if (!renamed) {
                return null
            }

            CachedCoverFile(
                file = targetFile,
                isQuadGrid = isQuadGrid,
                lastModifiedMillis = targetFile.lastModified()
            )
        } finally {
            if (tmpFile.exists()) {
                tmpFile.delete()
            }
        }
    }

    /**
     * 刪除指定資料夾清單對應的 `_single.jpg` 與 `_quad.jpg` 快取檔。
     */
    fun invalidateFolders(folderPaths: Collection<String>) {
        for (path in folderPaths) {
            targetFileFor(path, isQuadGrid = false).takeIf { it.exists() }?.delete()
            targetFileFor(path, isQuadGrid = true).takeIf { it.exists() }?.delete()
        }
    }

    /**
     * 清空快取目錄內所有檔案。
     */
    fun clearAll() {
        val files = cacheDir.listFiles() ?: return
        for (file in files) {
            if (file.isFile) {
                file.delete()
            }
        }
    }

    /**
     * 控制磁碟快取容量上限：
     * 1. 清除超過 60 秒的殘留 `.tmp` 暫存檔。
     * 2. 若 `.jpg` 總容量超過 [maxBytes]，依最後修改時間由舊到新刪除至上限內。
     */
    fun trimToMaxBytes(maxBytes: Long, nowMillis: Long = System.currentTimeMillis()) {
        val files = cacheDir.listFiles() ?: return

        val jpgFiles = ArrayList<File>()
        var totalBytes = 0L

        for (file in files) {
            if (!file.isFile) continue
            when {
                file.name.endsWith(TMP_SUFFIX) -> {
                    if (nowMillis - file.lastModified() > STALE_TMP_AGE_MS) {
                        file.delete()
                    }
                }

                file.name.endsWith(JPG_SUFFIX) -> {
                    jpgFiles.add(file)
                    totalBytes += file.length()
                }
            }
        }

        if (totalBytes <= maxBytes) return

        jpgFiles.sortBy { it.lastModified() }
        for (file in jpgFiles) {
            if (totalBytes <= maxBytes) break
            val fileSize = file.length()
            if (file.delete()) {
                totalBytes -= fileSize
            }
        }
    }

    companion object {
        const val CACHE_DIR_NAME = "folder_cover_thumbs"
        const val SINGLE_SUFFIX = "_single.jpg"
        const val QUAD_SUFFIX = "_quad.jpg"
        private const val JPG_SUFFIX = ".jpg"
        private const val TMP_SUFFIX = ".tmp"
        private const val STALE_TMP_AGE_MS = 60_000L
        private val HEX_CHARS = "0123456789abcdef".toCharArray()
    }
}
