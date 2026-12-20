package com.example.myimageapp.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.media.ExifInterface
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.example.myimageapp.domain.DirectoryScanner
import com.example.myimageapp.domain.FolderCover
import com.example.myimageapp.domain.FolderCoverDiskStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * 資料夾封面渲染結果模型：
 * - [None]：無可用封面圖。
 * - [Ready]：已合成並落盤於手機內部 `cacheDir` 的單張實體縮圖檔。
 */
@Immutable
sealed interface RenderedFolderCover {
    @Immutable
    data object None : RenderedFolderCover

    @Immutable
    data class Ready(
        val thumbnailFile: File,
        val isQuadGrid: Boolean,
        val lastModifiedMillis: Long
    ) : RenderedFolderCover
}

/**
 * 資料夾封面三層快取與背景合成載入器（記憶體 → 內部磁碟 → SD 卡掃描與合成）：
 * 1. 記憶體快取（`LruCache`）：主執行緒零 I/O 即時命中。
 * 2. 內部磁碟快取（`cacheDir/folder_cover_thumbs`）：命中時完全跳過 SD 卡 `listFiles()` 與原圖解碼。
 * 3. 背景合成（`Semaphore(3)` 限流）：僅前兩層未命中時才掃描 SD 卡並合成單張 `320x320` JPEG（品質 80），
 *    採暫存檔原子寫入並於繪製後立即 `recycle()` 釋放暫時 Bitmap 記憶體。
 */
@Stable
class FolderCoverCache(
    context: Context,
    private val directoryScanner: DirectoryScanner,
    maxMemoryEntries: Int = DEFAULT_MAX_MEMORY_ENTRIES,
    maxConcurrentScans: Int = DEFAULT_MAX_CONCURRENT_SCANS,
    private val maxDiskCacheBytes: Long = DEFAULT_MAX_DISK_CACHE_BYTES,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val memoryCache = LruCache<String, RenderedFolderCover>(maxMemoryEntries)
    private val diskStore = FolderCoverDiskStore(
        cacheDir = File(context.applicationContext.cacheDir, FolderCoverDiskStore.CACHE_DIR_NAME)
    )
    private val scanSemaphore = Semaphore(permits = maxConcurrentScans)
    private val diskWriteCounter = AtomicInteger(0)

    /**
     * 立即從記憶體快取查詢資料夾封面；未命中時回傳 `null`（絕不阻塞主執行緒）。
     */
    fun getCachedCover(folderPath: String): RenderedFolderCover? = memoryCache.get(folderPath)

    /**
     * 依三層快取順序取得資料夾縮圖。
     */
    suspend fun getOrLoadCover(folderPath: String): RenderedFolderCover {
        // 第一層：記憶體快取即時命中
        memoryCache.get(folderPath)?.let { return it }

        return withContext(ioDispatcher) {
            memoryCache.get(folderPath)?.let { return@withContext it }

            // 第二層：內部磁碟快取（不須排入 SD 卡併發限流 Semaphore）
            diskStore.findCachedEntry(folderPath)?.let { entry ->
                val ready = RenderedFolderCover.Ready(
                    thumbnailFile = entry.file,
                    isQuadGrid = entry.isQuadGrid,
                    lastModifiedMillis = entry.lastModifiedMillis
                )
                memoryCache.put(folderPath, ready)
                return@withContext ready
            }

            // 第三層：限流掃描 SD 卡並合成單張 320x320 縮圖寫入內部磁碟快取
            scanSemaphore.withPermit {
                ensureActive()
                memoryCache.get(folderPath)?.let { return@withPermit it }
                diskStore.findCachedEntry(folderPath)?.let { entry ->
                    val ready = RenderedFolderCover.Ready(
                        thumbnailFile = entry.file,
                        isQuadGrid = entry.isQuadGrid,
                        lastModifiedMillis = entry.lastModifiedMillis
                    )
                    memoryCache.put(folderPath, ready)
                    return@withPermit ready
                }

                val resolvedCover = directoryScanner.resolveFolderCover(File(folderPath))
                ensureActive()

                val rendered = when (resolvedCover) {
                    FolderCover.None -> RenderedFolderCover.None
                    is FolderCover.Single -> synthesizeAndStoreSingle(folderPath, resolvedCover.imagePath)
                    is FolderCover.QuadGrid -> synthesizeAndStoreQuad(folderPath, resolvedCover.slots)
                }

                memoryCache.put(folderPath, rendered)
                rendered
            }
        }
    }

    /**
     * 清除指定資料夾的記憶體與內部磁碟縮圖（供使用者按下重新整理時重建最新封面）。
     */
    suspend fun invalidateFolders(folderPaths: Collection<String>) {
        if (folderPaths.isEmpty()) return
        for (path in folderPaths) {
            memoryCache.remove(path)
        }
        withContext(ioDispatcher) {
            diskStore.invalidateFolders(folderPaths)
        }
    }

    /**
     * 清空全部記憶體與內部磁碟縮圖快取。
     */
    suspend fun clearAll() {
        memoryCache.evictAll()
        withContext(ioDispatcher) {
            diskStore.clearAll()
        }
    }

    private fun synthesizeAndStoreSingle(folderPath: String, imagePath: String): RenderedFolderCover {
        val bitmap = renderSingleCoverBitmap(imagePath) ?: return RenderedFolderCover.None
        return try {
            val saved = diskStore.writeAtomically(folderPath, isQuadGrid = false) { tmpFile ->
                compressBitmapToJpeg(bitmap, tmpFile)
            } ?: return RenderedFolderCover.None
            maybeTrimDiskCache()
            RenderedFolderCover.Ready(
                thumbnailFile = saved.file,
                isQuadGrid = false,
                lastModifiedMillis = saved.lastModifiedMillis
            )
        } finally {
            bitmap.recycle()
        }
    }

    private fun synthesizeAndStoreQuad(folderPath: String, slots: List<String?>): RenderedFolderCover {
        val canvasBitmap = Bitmap.createBitmap(
            THUMB_SIZE_PX,
            THUMB_SIZE_PX,
            Bitmap.Config.RGB_565
        )
        return try {
            val canvas = Canvas(canvasBitmap)
            // 以白色作為四宮格分隔線底色（區塊間保留 4px 間距）
            canvas.drawColor(QUAD_DIVIDER_COLOR)

            val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
            val placeholderBgPaint = Paint().apply {
                color = QUAD_EMPTY_BG_COLOR
                style = Paint.Style.FILL
            }
            val folderIconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = QUAD_EMPTY_ICON_COLOR
                style = Paint.Style.FILL
            }

            for (index in 0 until QUAD_SLOT_COUNT) {
                val rect = QUAD_SLOT_RECTS[index]
                val imagePath = slots.getOrNull(index)
                val drewImage = imagePath != null && drawSingleTile(canvas, rect, imagePath, imagePaint)
                if (!drewImage) {
                    drawEmptyFolderTile(canvas, rect, placeholderBgPaint, folderIconPaint)
                }
            }

            val saved = diskStore.writeAtomically(folderPath, isQuadGrid = true) { tmpFile ->
                compressBitmapToJpeg(canvasBitmap, tmpFile)
            } ?: return RenderedFolderCover.None
            maybeTrimDiskCache()
            RenderedFolderCover.Ready(
                thumbnailFile = saved.file,
                isQuadGrid = true,
                lastModifiedMillis = saved.lastModifiedMillis
            )
        } finally {
            canvasBitmap.recycle()
        }
    }

    private fun renderSingleCoverBitmap(imagePath: String): Bitmap? {
        val targetRect = Rect(0, 0, THUMB_SIZE_PX, THUMB_SIZE_PX)
        val output = Bitmap.createBitmap(
            THUMB_SIZE_PX,
            THUMB_SIZE_PX,
            Bitmap.Config.RGB_565
        )
        val canvas = Canvas(output)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        val ok = drawSingleTile(canvas, targetRect, imagePath, paint)
        if (!ok) {
            output.recycle()
            return null
        }
        return output
    }

    /**
     * 以 `RGB_565` 與降採樣解碼單張圖片，套用 EXIF 旋轉與翻轉校正後，
     * 透過單次 [Matrix] 置中裁切（CenterCrop）繪入 [destRect]，並在完成後立即 `recycle()` 來源 Bitmap。
     */
    private fun drawSingleTile(
        canvas: Canvas,
        destRect: Rect,
        imagePath: String,
        paint: Paint
    ): Boolean {
        val decoded = decodeSampledBitmap(
            imagePath = imagePath,
            targetWidth = destRect.width(),
            targetHeight = destRect.height()
        ) ?: return false

        return try {
            val orientation = readExifOrientation(imagePath)
            val matrix = buildCenterCropExifMatrix(
                srcWidth = decoded.width,
                srcHeight = decoded.height,
                destRect = destRect,
                exifOrientation = orientation
            )
            canvas.save()
            canvas.clipRect(destRect)
            canvas.drawBitmap(decoded, matrix, paint)
            canvas.restore()
            true
        } catch (_: Exception) {
            false
        } finally {
            decoded.recycle()
        }
    }

    private fun drawEmptyFolderTile(
        canvas: Canvas,
        destRect: Rect,
        bgPaint: Paint,
        iconPaint: Paint
    ) {
        canvas.drawRect(destRect, bgPaint)

        val cx = destRect.exactCenterX()
        val cy = destRect.exactCenterY()
        val iconW = destRect.width() * 0.42f
        val iconH = iconW * 0.80f
        val left = cx - iconW / 2f
        val top = cy - iconH / 2f
        val right = cx + iconW / 2f
        val bottom = cy + iconH / 2f
        val cornerRadius = iconW * 0.10f
        val tabWidth = iconW * 0.42f
        val tabHeight = iconH * 0.18f

        // 上方資料夾標籤頁
        val tabRect = RectF(left, top, left + tabWidth, top + tabHeight + cornerRadius)
        val tabPath = Path().apply {
            addRoundRect(tabRect, cornerRadius, cornerRadius, Path.Direction.CW)
        }
        canvas.drawPath(tabPath, iconPaint)

        // 下方主體圓角矩形
        val bodyRect = RectF(left, top + tabHeight, right, bottom)
        val bodyPath = Path().apply {
            addRoundRect(bodyRect, cornerRadius, cornerRadius, Path.Direction.CW)
        }
        canvas.drawPath(bodyPath, iconPaint)
    }

    private fun decodeSampledBitmap(
        imagePath: String,
        targetWidth: Int,
        targetHeight: Int
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        try {
            BitmapFactory.decodeFile(imagePath, bounds)
        } catch (_: Exception) {
            return null
        }

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(
                rawWidth = bounds.outWidth,
                rawHeight = bounds.outHeight,
                reqWidth = targetWidth,
                reqHeight = targetHeight
            )
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return try {
            BitmapFactory.decodeFile(imagePath, decodeOptions)
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun calculateInSampleSize(
        rawWidth: Int,
        rawHeight: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        var inSampleSize = 1
        if (rawHeight > reqHeight || rawWidth > reqWidth) {
            val halfHeight = rawHeight / 2
            val halfWidth = rawWidth / 2
            while ((halfHeight / inSampleSize) >= reqHeight &&
                (halfWidth / inSampleSize) >= reqWidth
            ) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun readExifOrientation(imagePath: String): Int {
        val extension = File(imagePath).extension.lowercase(Locale.ROOT)
        // GIF 不含 EXIF 方向標籤，直接跳過避免多餘的檔案解析
        if (extension !in EXIF_SUPPORTED_EXTENSIONS) {
            return ExifInterface.ORIENTATION_NORMAL
        }
        return runCatching {
            ExifInterface(imagePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    }

    private fun buildCenterCropExifMatrix(
        srcWidth: Int,
        srcHeight: Int,
        destRect: Rect,
        exifOrientation: Int
    ): Matrix {
        val matrix = Matrix()
        matrix.postTranslate(-srcWidth / 2f, -srcHeight / 2f)

        val swapsDimensions = when (exifOrientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> {
                matrix.postScale(-1f, 1f)
                false
            }

            ExifInterface.ORIENTATION_ROTATE_180 -> {
                matrix.postRotate(180f)
                false
            }

            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.postScale(1f, -1f)
                false
            }

            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
                true
            }

            ExifInterface.ORIENTATION_ROTATE_90 -> {
                matrix.postRotate(90f)
                true
            }

            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
                true
            }

            ExifInterface.ORIENTATION_ROTATE_270 -> {
                matrix.postRotate(270f)
                true
            }

            else -> false
        }

        val effWidth = if (swapsDimensions) srcHeight else srcWidth
        val effHeight = if (swapsDimensions) srcWidth else srcHeight
        val scale = maxOf(
            destRect.width().toFloat() / effWidth.toFloat(),
            destRect.height().toFloat() / effHeight.toFloat()
        )
        matrix.postScale(scale, scale)
        matrix.postTranslate(destRect.exactCenterX(), destRect.exactCenterY())
        return matrix
    }

    private fun compressBitmapToJpeg(bitmap: Bitmap, outputFile: File): Boolean {
        return try {
            FileOutputStream(outputFile).use { stream ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, stream)
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun maybeTrimDiskCache() {
        val count = diskWriteCounter.incrementAndGet()
        if (count % TRIM_EVERY_N_WRITES == 0) {
            diskStore.trimToMaxBytes(maxDiskCacheBytes)
        }
    }

    private companion object {
        const val DEFAULT_MAX_MEMORY_ENTRIES = 2000
        const val DEFAULT_MAX_CONCURRENT_SCANS = 3
        const val DEFAULT_MAX_DISK_CACHE_BYTES = 80L * 1024L * 1024L
        const val TRIM_EVERY_N_WRITES = 20

        const val THUMB_SIZE_PX = 320
        const val QUAD_DIVIDER_PX = 4
        const val QUAD_TILE_SIZE_PX = (THUMB_SIZE_PX - QUAD_DIVIDER_PX) / 2 // 158px
        const val QUAD_SLOT_COUNT = 4
        const val JPEG_QUALITY = 80

        const val QUAD_DIVIDER_COLOR = 0xFFFFFFFF.toInt()
        const val QUAD_EMPTY_BG_COLOR = 0xFFDDE3F4.toInt()
        const val QUAD_EMPTY_ICON_COLOR = 0xFF1D2433.toInt()

        val QUAD_SLOT_RECTS = arrayOf(
            Rect(0, 0, QUAD_TILE_SIZE_PX, QUAD_TILE_SIZE_PX),
            Rect(QUAD_TILE_SIZE_PX + QUAD_DIVIDER_PX, 0, THUMB_SIZE_PX, QUAD_TILE_SIZE_PX),
            Rect(0, QUAD_TILE_SIZE_PX + QUAD_DIVIDER_PX, QUAD_TILE_SIZE_PX, THUMB_SIZE_PX),
            Rect(
                QUAD_TILE_SIZE_PX + QUAD_DIVIDER_PX,
                QUAD_TILE_SIZE_PX + QUAD_DIVIDER_PX,
                THUMB_SIZE_PX,
                THUMB_SIZE_PX
            )
        )

        val EXIF_SUPPORTED_EXTENSIONS = setOf("jpg", "jpeg", "jfif", "webp", "png")
    }
}
