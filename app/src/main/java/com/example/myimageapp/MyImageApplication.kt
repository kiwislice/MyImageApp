package com.example.myimageapp

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.ImageDecoderDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache

/**
 * 應用程式進入點，統一設定 Coil 全域 ImageLoader：
 * - 啟用 ImageDecoderDecoder 完整支援 GIF 與動態 WebP。
 * - 限制記憶體快取為可用記憶體的 25%，搭配 150 MB 磁碟快取與 RGB_565 降記憶體解碼，
 *   避免單一資料夾含數百張高解析度圖片時發生 OOM 或滑動掉幀。
 */
class MyImageApplication : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                // 本專案 minSdk 為 34（Android 14），直接使用 ImageDecoderDecoder 獲得完整動畫圖片支援
                add(ImageDecoderDecoder.Factory())
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(MEMORY_CACHE_PERCENT)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve(DISK_CACHE_DIR_NAME))
                    .maxSizeBytes(DISK_CACHE_MAX_BYTES)
                    .build()
            }
            .allowRgb565(true)
            .respectCacheHeaders(false)
            .crossfade(true)
            .build()
    }

    private companion object {
        const val MEMORY_CACHE_PERCENT = 0.25
        const val DISK_CACHE_DIR_NAME = "coil_image_cache"
        const val DISK_CACHE_MAX_BYTES = 150L * 1024L * 1024L
    }
}
