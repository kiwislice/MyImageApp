package com.example.myimageapp.domain

import java.io.File
import java.util.Locale

/**
 * 純 Kotlin 檔案分類與副檔名處理工具（不依賴 Android API，方便執行 JVM 單元測試）。
 */
object FileClassifier {
    /** 支援的圖片副檔名（小寫，包含 JFIF、WebP 與 GIF）。 */
    val SUPPORTED_IMAGE_EXTENSIONS: Set<String> = setOf("jpg", "jpeg", "jfif", "png", "webp", "gif")

    /**
     * 判斷副檔名是否屬於支援的圖片格式（忽略大小寫）。
     */
    fun isImageExtension(extension: String): Boolean {
        val normalized = extension.trim().trimStart('.').lowercase(Locale.ROOT)
        return normalized in SUPPORTED_IMAGE_EXTENSIONS
    }

    /**
     * 依檔名判斷是否為支援的圖片格式（忽略大小寫）。
     */
    fun isImageFileName(fileName: String): Boolean {
        val rawExtension = extractRawExtension(fileName) ?: return false
        return isImageExtension(rawExtension)
    }

    /**
     * 判斷 [File] 物件是否為真實存在的一般圖片檔。
     */
    fun isImageFile(file: File): Boolean {
        return file.isFile && isImageFileName(file.name)
    }

    /**
     * 擷取用於顯示的大寫副檔名標籤。
     * - 無副檔名（例如 `README`）或純點開頭隱藏檔（例如 `.nomedia`）皆回傳 `"FILE"`。
     * - 結尾為點號且無後續副檔名（例如 `test.`）亦回傳 `"FILE"`。
     * - 其他回傳最後一個 `.` 之後的大寫字串（例如 `report.pdf` -> `"PDF"`、`archive.tar.gz` -> `"GZ"`）。
     */
    fun extractDisplayExtension(fileName: String): String {
        val rawExtension = extractRawExtension(fileName) ?: return "FILE"
        return rawExtension.uppercase(Locale.ROOT)
    }

    /**
     * 將檔案或資料夾分類為 [MediaEntryType]。
     */
    fun classify(file: File): MediaEntryType {
        return when {
            file.isDirectory -> MediaEntryType.FOLDER
            isImageFile(file) -> MediaEntryType.IMAGE
            else -> MediaEntryType.OTHER_FILE
        }
    }

    /**
     * 擷取檔名中的原始副檔名（不含點號）；若無有效副檔名則回傳 `null`。
     */
    private fun extractRawExtension(fileName: String): String? {
        val dotIndex = fileName.lastIndexOf('.')
        // dotIndex <= 0 代表沒有 '.'，或是像 ".nomedia" 這類以 '.' 開頭且無其他副檔名的隱藏檔
        if (dotIndex <= 0 || dotIndex >= fileName.length - 1) {
            return null
        }
        val extension = fileName.substring(dotIndex + 1)
        return extension.takeIf { it.isNotBlank() }
    }
}
