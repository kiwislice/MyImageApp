package com.example.myimageapp.data

import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.util.LruCache
import androidx.compose.runtime.Stable
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * 圖片原始長寬比（width / height）記憶體快取。
 * - 使用 [BitmapFactory.Options.inJustDecodeBounds] 僅讀取檔頭尺寸，支援 JPG、JPEG、JFIF、PNG、WebP 與 GIF，
 *   不解碼像素以節省記憶體與時間。
 * - 針對可能包含 EXIF 方向標籤的格式（JPG、JPEG、JFIF、WebP、PNG）結合 [ExifInterface] 校正 90°／270° 旋轉方向；
 *   GIF 本身無 EXIF 資訊，直接跳過 EXIF 讀取以避免無謂例外與系統警告。
 * - [getCachedAspectRatio] 為純記憶體查詢，可在主執行緒安全呼叫且不觸發任何磁碟 I/O。
 */
@Stable
class ImageAspectRatioCache(
    maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val cache = LruCache<String, Float>(maxEntries)

    /**
     * 立即從記憶體快取查詢圖片長寬比；未命中時回傳 `null`（絕不阻塞主執行緒）。
     */
    fun getCachedAspectRatio(imagePath: String): Float? = cache.get(imagePath)

    /**
     * 取得圖片長寬比；若快取未命中則於 [ioDispatcher] 背景讀取檔頭並寫入快取。
     */
    suspend fun getOrLoadAspectRatio(imagePath: String): Float? {
        cache.get(imagePath)?.let { return it }
        return withContext(ioDispatcher) {
            cache.get(imagePath)?.let { return@withContext it }
            val computed = readAspectRatioFromDisk(imagePath)
            if (computed != null) {
                cache.put(imagePath, computed)
            }
            computed
        }
    }

    /**
     * 於背景執行緒批次預熱圖片長寬比快取，支援協程取消。
     */
    suspend fun prewarm(imagePaths: List<String>) = withContext(ioDispatcher) {
        for (path in imagePaths) {
            ensureActive()
            if (cache.get(path) != null) continue
            val computed = readAspectRatioFromDisk(path)
            if (computed != null) {
                cache.put(path, computed)
            }
        }
    }

    /**
     * 清空快取（例如使用者主動重新整理目錄時）。
     */
    fun clear() {
        cache.evictAll()
    }

    private fun readAspectRatioFromDisk(imagePath: String): Float? {
        val options = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        try {
            BitmapFactory.decodeFile(imagePath, options)
        } catch (_: Exception) {
            return null
        }

        val rawWidth = options.outWidth
        val rawHeight = options.outHeight
        if (rawWidth <= 0 || rawHeight <= 0) return null

        val isRotated = isExifRotated90Or270(imagePath)
        val effectiveWidth = if (isRotated) rawHeight else rawWidth
        val effectiveHeight = if (isRotated) rawWidth else rawHeight

        return (effectiveWidth.toFloat() / effectiveHeight.toFloat())
            .coerceIn(MIN_ASPECT_RATIO, MAX_ASPECT_RATIO)
    }

    private fun isExifRotated90Or270(imagePath: String): Boolean {
        val extension = File(imagePath).extension.lowercase(Locale.ROOT)
        // GIF 不含 EXIF 方向標籤，直接跳過避免多餘的檔案解析與錯誤紀錄
        if (extension !in EXIF_SUPPORTED_EXTENSIONS) return false

        val orientation = runCatching {
            ExifInterface(imagePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        return orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            orientation == ExifInterface.ORIENTATION_TRANSVERSE
    }

    private companion object {
        const val DEFAULT_MAX_ENTRIES = 2000
        const val MIN_ASPECT_RATIO = 0.2f
        const val MAX_ASPECT_RATIO = 5.0f
        val EXIF_SUPPORTED_EXTENSIONS = setOf("jpg", "jpeg", "jfif", "webp", "png")
    }
}
