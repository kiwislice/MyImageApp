package com.example.myimageapp.domain

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.random.Random

/**
 * 格狀模式檔案排序規則：
 * 1. 資料夾優先排在檔案前面。
 * 2. 資料夾與檔案各自皆依檔名升冪排序（忽略大小寫）。
 * 3. 若忽略大小寫後相同，再以原始字元序作為穩定次排序。
 */
object BrowserFileComparator : Comparator<File> {
    private val comparator = compareBy<File>(
        { !it.isDirectory },
        { it.name.lowercase(Locale.ROOT) },
        { it.name }
    )

    override fun compare(first: File, second: File): Int {
        return comparator.compare(first, second)
    }
}

/**
 * 格狀模式 [BrowserItem] 排序規則：資料夾優先於檔案，各自依檔名升冪（忽略大小寫）。
 */
object GridBrowserItemComparator : Comparator<BrowserItem> {
    private val comparator = compareBy<BrowserItem>(
        { if (it.type == MediaEntryType.FOLDER) 0 else 1 },
        { it.name.lowercase(Locale.ROOT) },
        { it.name }
    )

    override fun compare(first: BrowserItem, second: BrowserItem): Int {
        return comparator.compare(first, second)
    }
}

/**
 * 單欄垂直瀏覽模式 [BrowserItem] 排序規則：
 * 1. 資料夾（最上方）
 * 2. 非圖片檔案（中間）
 * 3. 圖片檔案（下方）
 * 各分組內部皆依檔名升冪排序（忽略大小寫），相同時以原始字元序作為穩定次排序。
 */
object SingleColumnBrowserItemComparator : Comparator<BrowserItem> {
    private val comparator = compareBy<BrowserItem>(
        { groupOrder(it.type) },
        { it.name.lowercase(Locale.ROOT) },
        { it.name }
    )

    private fun groupOrder(type: MediaEntryType): Int = when (type) {
        MediaEntryType.FOLDER -> 0
        MediaEntryType.OTHER_FILE -> 1
        MediaEntryType.IMAGE -> 2
    }

    override fun compare(first: BrowserItem, second: BrowserItem): Int {
        return comparator.compare(first, second)
    }
}

/**
 * 單欄圖片模式隨機洗牌：
 * - 僅隨機打亂 [MediaEntryType.IMAGE] 群組。
 * - [MediaEntryType.FOLDER] 與 [MediaEntryType.OTHER_FILE] 維持固定於最上方，
 *   並保持 [SingleColumnBrowserItemComparator] 的名稱升冪排序，絕不穿插進圖片流中。
 */
fun shuffleImagesPreservingGroups(
    items: List<BrowserItem>,
    random: Random = Random.Default
): List<BrowserItem> {
    val nonImages = items
        .filter { it.type != MediaEntryType.IMAGE }
        .sortedWith(SingleColumnBrowserItemComparator)
    val shuffledImages = items
        .filter { it.type == MediaEntryType.IMAGE }
        .shuffled(random)
    return nonImages + shuffledImages
}

/**
 * 純 Kotlin 目錄掃描、版面模式判斷、分組排序與資料夾封面解析器。
 * 預設於 [Dispatchers.IO] 執行所有磁碟 I/O，禁止阻塞主執行緒。
 */
class DirectoryScanner(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val nameAscendingComparator = compareBy<File>(
        { it.name.lowercase(Locale.ROOT) },
        { it.name }
    )

    /**
     * 依基本瀏覽規則排序檔案與資料夾清單。
     */
    fun sortFiles(files: List<File>): List<File> {
        return files.sortedWith(BrowserFileComparator)
    }

    /**
     * 依據目前資料夾「第一層」的檔案清單判斷應採用的版面模式：
     * - 至少含 1 張支援格式圖片 -> [DirectoryLayoutMode.SINGLE_COLUMN_STREAM]
     * - 完全沒有圖片 -> [DirectoryLayoutMode.GRID]
     */
    fun determineLayoutMode(firstLevelEntries: List<File>): DirectoryLayoutMode {
        val hasDirectImage = firstLevelEntries.any { FileClassifier.isImageFile(it) }
        return if (hasDirectImage) {
            DirectoryLayoutMode.SINGLE_COLUMN_STREAM
        } else {
            DirectoryLayoutMode.GRID
        }
    }

    /**
     * 依據已分類的 [BrowserItem] 清單判斷應採用的版面模式（方便純資料層測試）。
     */
    fun determineLayoutModeFromItems(items: List<BrowserItem>): DirectoryLayoutMode {
        return if (items.any { it.type == MediaEntryType.IMAGE }) {
            DirectoryLayoutMode.SINGLE_COLUMN_STREAM
        } else {
            DirectoryLayoutMode.GRID
        }
    }

    /**
     * 依指定的 [layoutMode] 對 [BrowserItem] 清單進行分組與升冪排序。
     */
    fun sortItemsForLayout(
        items: List<BrowserItem>,
        layoutMode: DirectoryLayoutMode
    ): List<BrowserItem> {
        return when (layoutMode) {
            DirectoryLayoutMode.GRID -> items.sortedWith(GridBrowserItemComparator)
            DirectoryLayoutMode.SINGLE_COLUMN_STREAM -> items.sortedWith(SingleColumnBrowserItemComparator)
        }
    }

    /**
     * 檢查指定資料夾「第一層」內是否包含支援的圖片檔，
     * 若有則依檔名升冪（忽略大小寫）回傳第一張圖片；無圖片或無法存取時回傳 `null`。
     * 注意：此方法不會遞迴搜尋子資料夾。
     */
    fun findFolderCoverImage(directory: File): File? {
        val children = safeListFiles(directory) ?: return null
        return findFirstImageInEntries(children)
    }

    /**
     * 解析資料夾於格狀模式下的封面型態（僅供背景 [Dispatchers.IO] 呼叫）：
     * 1. 先檢查第一層是否直接含支援格式圖片；若有則取檔名升冪第一張回傳 [FolderCover.Single]。
     * 2. 若第一層無圖片，取得第一層所有子資料夾依名稱升冪（忽略大小寫）取前 4 個，
     *    各自呼叫 [findFolderCoverImage] 取得該子資料夾第一層第一張圖片（不往第三層遞迴）。
     * 3. 若 4 個槽位中至少有 1 張圖片，補齊至長度 4 回傳 [FolderCover.QuadGrid]；否則回傳 [FolderCover.None]。
     */
    fun resolveFolderCover(directory: File): FolderCover {
        val children = safeListFiles(directory) ?: return FolderCover.None

        // 1. 優先檢查第一層直接包含的圖片
        val directCover = findFirstImageInEntries(children)
        if (directCover != null) {
            return FolderCover.Single(directCover.absolutePath)
        }

        // 2. 第一層無圖 -> 依名稱升冪取前 4 個第二層子資料夾
        val topSubDirectories = children
            .asSequence()
            .filter { it.isDirectory }
            .sortedWith(nameAscendingComparator)
            .take(QUAD_GRID_SLOT_COUNT)
            .toList()

        if (topSubDirectories.isEmpty()) {
            return FolderCover.None
        }

        // 3. 針對前 4 個子資料夾各自抓取其第一層第一張圖片（不遞迴至第三層）
        val rawSlots = topSubDirectories.map { subDir ->
            findFolderCoverImage(subDir)?.absolutePath
        }
        if (rawSlots.none { it != null }) {
            return FolderCover.None
        }

        val paddedSlots = List(QUAD_GRID_SLOT_COUNT) { index ->
            rawSlots.getOrNull(index)
        }
        return FolderCover.QuadGrid(paddedSlots)
    }

    /**
     * 同步掃描指定目錄第一層清單（僅供背景執行緒或單元測試呼叫）。
     * 為確保大量資料夾目錄能快速開啟，此處不阻塞掃描子資料夾封面，改由可視區快取層非同步懶載入。
     *
     * @param directory 要掃描的目錄。
     * @param onBeforeItem 每個項目轉換前的回呼，可用於協程取消檢查。
     */
    fun scanDirectorySync(
        directory: File,
        onBeforeItem: () -> Unit = {}
    ): DirectoryScanResult {
        if (!directory.exists() || !directory.isDirectory) {
            return DirectoryScanResult.Error("找不到指定資料夾")
        }

        val rawFiles = safeListFiles(directory)
            ?: return DirectoryScanResult.Error("無法讀取此資料夾（可能受系統保護或缺少權限）")

        val entryList = rawFiles.toList()
        val layoutMode = determineLayoutMode(entryList)

        val mappedItems = entryList.map { file ->
            onBeforeItem()
            when (FileClassifier.classify(file)) {
                MediaEntryType.FOLDER -> BrowserItem(
                    name = file.name,
                    path = file.absolutePath,
                    type = MediaEntryType.FOLDER
                )

                MediaEntryType.IMAGE -> BrowserItem(
                    name = file.name,
                    path = file.absolutePath,
                    type = MediaEntryType.IMAGE
                )

                MediaEntryType.OTHER_FILE -> BrowserItem(
                    name = file.name,
                    path = file.absolutePath,
                    type = MediaEntryType.OTHER_FILE,
                    displayExtension = FileClassifier.extractDisplayExtension(file.name)
                )
            }
        }

        val sortedItems = sortItemsForLayout(mappedItems, layoutMode)
        return DirectoryScanResult.Success(
            items = sortedItems,
            layoutMode = layoutMode
        )
    }

    /**
     * 於背景 I/O 執行緒非同步掃描目錄內容。
     */
    suspend fun scanDirectory(directory: File): DirectoryScanResult = withContext(ioDispatcher) {
        scanDirectorySync(directory) {
            ensureActive()
        }
    }

    private fun safeListFiles(directory: File): Array<File>? {
        return try {
            directory.listFiles()
        } catch (_: SecurityException) {
            null
        }
    }

    private fun findFirstImageInEntries(entries: Array<File>): File? {
        return entries
            .asSequence()
            .filter { child -> child.isFile && FileClassifier.isImageFileName(child.name) }
            .minWithOrNull(nameAscendingComparator)
    }

    private companion object {
        const val QUAD_GRID_SLOT_COUNT = 4
    }
}
