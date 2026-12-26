package com.example.myimageapp.domain

import java.util.Locale

/**
 * 已標記資料夾清單中的單筆資料項目。
 *
 * @property path 資料夾完整路徑（與 [BrowserItem.path] 格式一致）。
 * @property folderName 由 [path] 擷取的資料夾名稱，用於顯示與移除按鈕提示。
 * @property tag 目前指定的互斥標籤。
 */
data class TaggedFolderEntry(
    val path: String,
    val folderName: String,
    val tag: FolderTag
)

/**
 * 失效標籤偵測結果。
 *
 * @property stalePaths 屬於目前已掛載根目錄且資料夾已不存在的失效標籤路徑（保留原始鍵值）。
 * @property skippedUnmountedCount 因不屬於任何目前已掛載根目錄而跳過未刪的標籤筆數。
 */
data class StaleTagCheckResult(
    val stalePaths: List<String>,
    val skippedUnmountedCount: Int
)

/**
 * 資料夾標籤純 Kotlin 工具邏輯（零 `android.*` 依賴，便於撰寫 JVM 單元測試）。
 */
object FolderTagLogic {
    /**
     * 安全解析已儲存的標籤字串（忽略大小寫與前後空白），無效或空值回傳 `null`。
     */
    fun parseTagOrNull(raw: String?): FolderTag? {
        if (raw.isNullOrBlank()) return null
        val normalized = raw.trim().uppercase(Locale.ROOT)
        return FolderTag.entries.firstOrNull { it.name == normalized }
    }

    /**
     * 自完整路徑擷取最後一段資料夾名稱，相容 POSIX（`/`）與 Windows（`\`）分隔符。
     */
    fun extractFolderName(path: String): String {
        val trimmed = path.trimEnd('/', '\\')
        if (trimmed.isEmpty()) return path
        val lastSeparatorIndex = maxOf(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\'))
        return if (lastSeparatorIndex >= 0 && lastSeparatorIndex < trimmed.lastIndex) {
            trimmed.substring(lastSeparatorIndex + 1)
        } else {
            trimmed
        }
    }

    /**
     * 依據 [filterTag] 篩選已標記資料夾清單（`null` 表示全部），
     * 並依完整路徑升冪（忽略大小寫，相同時以原始路徑字元序）穩定排序，
     * 讓同父目錄底下的資料夾集中並依序排列。
     */
    fun buildTaggedEntries(
        tagMap: Map<String, FolderTag>,
        filterTag: FolderTag? = null
    ): List<TaggedFolderEntry> {
        return tagMap.entries
            .asSequence()
            .filter { filterTag == null || it.value == filterTag }
            .map { (path, tag) ->
                TaggedFolderEntry(
                    path = path,
                    folderName = extractFolderName(path),
                    tag = tag
                )
            }
            .sortedWith(
                compareBy<TaggedFolderEntry>(
                    { it.path.lowercase(Locale.ROOT) },
                    { it.path }
                )
            )
            .toList()
    }

    /**
     * 偵測已不存在的資料夾標籤，並對未掛載磁區進行防呆保護：
     * - 僅當標籤路徑屬於任一已掛載根目錄（含路徑邊界檢查，避免 `/storage/0000` 誤匹配 `/storage/0000-0000/...`）
     *   且 [directoryExists] 回傳 `false` 時，才列入 [StaleTagCheckResult.stalePaths]。
     * - 若標籤路徑不屬於任何目前已掛載根目錄，則跳過不檢查亦不刪除，並累加 [StaleTagCheckResult.skippedUnmountedCount]。
     */
    fun findStaleTagPaths(
        tagPaths: Collection<String>,
        mountedRootPaths: Collection<String>,
        directoryExists: (String) -> Boolean
    ): StaleTagCheckResult {
        val normalizedRoots = mountedRootPaths
            .filter { it.isNotBlank() }
            .map { normalizeTrailingSeparators(it) }

        val stalePaths = mutableListOf<String>()
        var skippedUnmountedCount = 0

        for (rawPath in tagPaths) {
            val isMounted = normalizedRoots.any { root -> isUnderRoot(rawPath, root) }
            if (!isMounted) {
                skippedUnmountedCount++
                continue
            }
            if (!directoryExists(rawPath)) {
                stalePaths.add(rawPath)
            }
        }

        return StaleTagCheckResult(
            stalePaths = stalePaths,
            skippedUnmountedCount = skippedUnmountedCount
        )
    }

    private fun normalizeTrailingSeparators(path: String): String {
        val trimmed = path.trimEnd('/', '\\')
        if (trimmed.isEmpty()) {
            // 若本身為根路徑（例如 "/" 或 "\"），保留單一分隔符
            return if (path.startsWith('\\')) "\\" else "/"
        }
        return trimmed
    }

    private fun isUnderRoot(rawPath: String, normalizedRoot: String): Boolean {
        val normalizedPath = normalizeTrailingSeparators(rawPath)
        if (normalizedRoot == "/" || normalizedRoot == "\\") {
            return normalizedPath.startsWith(normalizedRoot)
        }
        return normalizedPath == normalizedRoot ||
            normalizedPath.startsWith("$normalizedRoot/") ||
            normalizedPath.startsWith("$normalizedRoot\\")
    }
}
