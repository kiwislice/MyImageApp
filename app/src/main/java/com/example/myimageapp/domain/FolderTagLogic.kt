package com.example.myimageapp.domain

import java.util.Locale

/**
 * 已標記資料夾清單中的單筆資料項目。
 *
 * @property path 資料夾完整路徑（與 [BrowserItem.path] 格式一致）。
 * @property folderName 由 [path] 擷取的資料夾名稱，用於顯示與次排序。
 * @property tag 目前指定的互斥標籤。
 */
data class TaggedFolderEntry(
    val path: String,
    val folderName: String,
    val tag: FolderTag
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
     * 並依標籤優先序（`DELETABLE → EXCELLENT → GOOD → NORMAL`）、資料夾名稱升冪（忽略大小寫）、
     * 原始名稱字元序與完整路徑穩定排序。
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
                    { tagPriority(it.tag) },
                    { it.folderName.lowercase(Locale.ROOT) },
                    { it.folderName },
                    { it.path }
                )
            )
            .toList()
    }

    private fun tagPriority(tag: FolderTag): Int = when (tag) {
        FolderTag.DELETABLE -> 0
        FolderTag.EXCELLENT -> 1
        FolderTag.GOOD -> 2
        FolderTag.NORMAL -> 3
    }
}
