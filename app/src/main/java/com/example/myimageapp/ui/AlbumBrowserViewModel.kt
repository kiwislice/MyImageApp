package com.example.myimageapp.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.myimageapp.data.AndroidStorageRootProvider
import com.example.myimageapp.data.BrowserPreferences
import com.example.myimageapp.data.FastScrollPreferences
import com.example.myimageapp.data.FolderCoverCache
import com.example.myimageapp.data.FolderTagPreferences
import com.example.myimageapp.data.ImageAspectRatioCache
import com.example.myimageapp.data.StorageRootProvider
import com.example.myimageapp.domain.BrowserItem
import com.example.myimageapp.domain.DirectoryLayoutMode
import com.example.myimageapp.domain.DirectoryScanResult
import com.example.myimageapp.domain.DirectoryScanner
import com.example.myimageapp.domain.FolderTag
import com.example.myimageapp.domain.FolderTagLogic
import com.example.myimageapp.domain.GridSortMode
import com.example.myimageapp.domain.MediaEntryType
import com.example.myimageapp.domain.SingleColumnBrowserItemComparator
import com.example.myimageapp.domain.StorageRoot
import com.example.myimageapp.domain.shuffleImagesPreservingGroups
import com.example.myimageapp.domain.sortGridItems
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * 管理儲存權限狀態、儲存根目錄偵測、階層式資料夾導覽、動態版面切換、
 * 目錄捲動位置記憶、圖片長寬比預熱快取與全螢幕圖片檢視的 ViewModel。
 */
class AlbumBrowserViewModel(application: Application) : AndroidViewModel(application) {
    private val directoryScanner = DirectoryScanner()
    private val storageRootProvider: StorageRootProvider = AndroidStorageRootProvider(application)
    private val browserPreferences = BrowserPreferences(application)
    private val fastScrollPreferences = FastScrollPreferences(application)
    private val folderTagPreferences = FolderTagPreferences(application)
    val imageAspectRatioCache = ImageAspectRatioCache()
    val folderCoverCache = FolderCoverCache(application, directoryScanner)

    /** 以正規化資料夾路徑為 key，保存各層目錄的捲動位置。 */
    private val scrollPositions = mutableMapOf<String, DirectoryScrollPosition>()

    private val _uiState = MutableStateFlow(
        AlbumBrowserUiState(
            gridSortMode = browserPreferences.getGridSortMode(),
            fastScrollFlingThresholdDpPerSec = fastScrollPreferences.getFlingThresholdDpPerSec(),
            folderTags = folderTagPreferences.getAllTags()
        )
    )
    val uiState: StateFlow<AlbumBrowserUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null
    private var prefetchRatioJob: Job? = null
    private var loadRootsJob: Job? = null
    private var cleanupTagsJob: Job? = null

    /**
     * 當 App 回到前景或使用者重新檢查權限時呼叫，更新權限狀態並視情況載入或重設資料。
     */
    fun onPermissionStateChanged(granted: Boolean) {
        val currentState = _uiState.value
        if (!granted) {
            scanJob?.cancel()
            prefetchRatioJob?.cancel()
            loadRootsJob?.cancel()
            cleanupTagsJob?.cancel()
            scrollPositions.clear()
            _uiState.value = AlbumBrowserUiState(
                hasStoragePermission = false,
                gridSortMode = browserPreferences.getGridSortMode(),
                fastScrollFlingThresholdDpPerSec = fastScrollPreferences.getFlingThresholdDpPerSec(),
                folderTags = folderTagPreferences.getAllTags()
            )
            return
        }

        val shouldLoadRoots = !currentState.hasStoragePermission ||
            (currentState.storageRoots.isEmpty() && !currentState.isLoadingRoots)
        _uiState.update { it.copy(hasStoragePermission = true) }

        if (shouldLoadRoots) {
            loadStorageRoots()
        }
    }

    /**
     * 重新偵測可用的內部儲存空間與外接 SD 卡掛載路徑。
     */
    fun loadStorageRoots() {
        loadRootsJob?.cancel()
        _uiState.update { it.copy(isLoadingRoots = true) }
        loadRootsJob = viewModelScope.launch {
            val roots = storageRootProvider.getStorageRoots()
            _uiState.update { state ->
                state.copy(
                    isLoadingRoots = false,
                    storageRoots = roots
                )
            }
        }
    }

    /**
     * 保存指定目錄當前的捲動位置。
     * 若已回到儲存空間首頁（activeRoot == null），則忽略列表卸載時的補寫，避免污染已清空的紀錄。
     */
    fun saveScrollPosition(
        directoryPath: String,
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int
    ) {
        if (_uiState.value.activeRoot == null) return
        val key = canonicalOrAbsolutePath(File(directoryPath))
        scrollPositions[key] = DirectoryScrollPosition(
            firstVisibleItemIndex = firstVisibleItemIndex.coerceAtLeast(0),
            firstVisibleItemScrollOffset = firstVisibleItemScrollOffset.coerceAtLeast(0)
        )
    }

    /**
     * 點擊首頁儲存空間卡片，進入該儲存空間根目錄並重置捲動紀錄。
     */
    fun openStorageRoot(root: StorageRoot) {
        scrollPositions.clear()
        _uiState.update {
            it.copy(
                activeRoot = root,
                currentDirectoryPath = root.path,
                imageSortMode = ImageSortMode.NAME,
                initialScrollPosition = DirectoryScrollPosition(),
                viewingImage = null,
                errorMessage = null
            )
        }
        loadDirectory(root.path)
    }

    /**
     * 點擊資料夾項目進入下一層目錄：
     * - 主動進入子資料夾前清除該子資料夾舊有的捲動紀錄，讓使用者從最頂端開始瀏覽。
     */
    fun openFolder(item: BrowserItem) {
        if (item.type != MediaEntryType.FOLDER) return
        scrollPositions.remove(canonicalOrAbsolutePath(File(item.path)))
        _uiState.update {
            it.copy(
                currentDirectoryPath = item.path,
                imageSortMode = ImageSortMode.NAME,
                initialScrollPosition = DirectoryScrollPosition(),
                viewingImage = null,
                errorMessage = null
            )
        }
        loadDirectory(item.path)
    }

    /**
     * 返回上一層邏輯：
     * - 全螢幕檢視中 -> 關閉檢視回到列表。
     * - 已標記資料夾全螢幕頁開啟中 -> 關閉已標記資料夾頁回到列表。
     * - 子資料夾中 -> 返回上一層父目錄並還原該父目錄先前保存的捲動位置。
     * - 儲存空間根目錄 -> 回到首頁儲存空間列表並清空所有捲動紀錄。
     */
    fun navigateUp() {
        val state = _uiState.value
        if (state.viewingImage != null) {
            closeImageViewer()
            return
        }
        if (state.isShowingTaggedFolders) {
            closeTaggedFolders()
            return
        }

        val activeRoot = state.activeRoot ?: return
        val currentPath = state.currentDirectoryPath ?: return
        val rootDir = File(activeRoot.path)
        val currentDir = File(currentPath)

        val rootCanonical = canonicalOrAbsolutePath(rootDir)
        val currentCanonical = canonicalOrAbsolutePath(currentDir)
        if (currentCanonical == rootCanonical) {
            returnToStorageRoots()
            return
        }

        val parentDir = currentDir.parentFile
        if (parentDir == null || !isWithinOrEqual(parentDir, rootDir)) {
            returnToStorageRoots()
            return
        }

        _uiState.update {
            it.copy(
                currentDirectoryPath = parentDir.absolutePath,
                imageSortMode = ImageSortMode.NAME,
                errorMessage = null
            )
        }
        loadDirectory(parentDir.absolutePath)
    }

    /**
     * 重新整理目前所在位置（儲存空間首頁或資料夾內容）。
     */
    fun refreshCurrentLocation() {
        val state = _uiState.value
        val currentPath = state.currentDirectoryPath
        if (currentPath != null) {
            imageAspectRatioCache.clear()
            val folderPathsToInvalidate = buildList {
                add(currentPath)
                state.items.forEach { item ->
                    if (item.type == MediaEntryType.FOLDER) {
                        add(item.path)
                    }
                }
            }
            viewModelScope.launch {
                folderCoverCache.invalidateFolders(folderPathsToInvalidate)
                loadDirectory(currentPath)
            }
        } else {
            loadStorageRoots()
        }
    }

    /**
     * 開啟全螢幕圖片檢視。
     */
    fun openImage(item: BrowserItem) {
        if (item.type != MediaEntryType.IMAGE) return
        _uiState.update { it.copy(viewingImage = item) }
    }

    /**
     * 關閉全螢幕圖片檢視並保留原本列表捲動位置。
     */
    fun closeImageViewer() {
        _uiState.update { it.copy(viewingImage = null) }
    }

    /**
     * 格狀模式下於記憶體內依異動時間逆排（最新優先，不重新掃描磁碟），並觸發列表回到頂部。
     */
    fun sortGridByTimeDescending() {
        applyGridSortMode(GridSortMode.TIME_DESC)
    }

    /**
     * 格狀模式下於記憶體內依異動時間順排（最舊優先，不重新掃描磁碟），並觸發列表回到頂部。
     */
    fun sortGridByTimeAscending() {
        applyGridSortMode(GridSortMode.TIME_ASC)
    }

    /**
     * 格狀模式下於記憶體內恢復名稱升冪排序（不重新掃描磁碟），並觸發列表回到頂部。
     */
    fun restoreGridNameSort() {
        applyGridSortMode(GridSortMode.NAME)
    }

    private fun applyGridSortMode(sortMode: GridSortMode) {
        browserPreferences.setGridSortMode(sortMode)
        _uiState.update { state ->
            if (state.layoutMode != DirectoryLayoutMode.GRID || state.items.isEmpty()) {
                return@update state.copy(gridSortMode = sortMode)
            }
            val sorted = sortGridItems(state.items, sortMode)
            state.copy(
                items = sorted,
                gridSortMode = sortMode,
                sortTriggerId = state.sortTriggerId + 1
            )
        }
    }

    /**
     * 設定或移除指定資料夾的互斥標籤，立即同步寫入 App 私有 SharedPreferences 與畫面狀態。
     * 鍵值與 `BrowserItem.path` 保持一致。
     */
    fun setFolderTag(folderPath: String, tag: FolderTag?) {
        folderTagPreferences.setTag(folderPath, tag)
        _uiState.update { state ->
            val updated = state.folderTags.toMutableMap()
            if (tag == null) {
                updated.remove(folderPath)
            } else {
                updated[folderPath] = tag
            }
            state.copy(folderTags = updated.toMap())
        }
    }

    /**
     * 開啟全螢幕「已標記資料夾清單」覆蓋頁。
     */
    fun openTaggedFolders() {
        _uiState.update { it.copy(isShowingTaggedFolders = true) }
    }

    /**
     * 關閉全螢幕「已標記資料夾清單」覆蓋頁並保留底層列表捲動位置。
     */
    fun closeTaggedFolders() {
        _uiState.update {
            it.copy(
                isShowingTaggedFolders = false,
                tagCleanupMessage = null
            )
        }
    }

    /**
     * 消耗單次顯示的失效標籤清理回饋訊息。
     */
    fun consumeTagCleanupMessage() {
        _uiState.update { it.copy(tagCleanupMessage = null) }
    }

    /**
     * 手動清理不存在的資料夾標籤（僅由使用者點擊按鈕觸發，絕不在啟動或重新整理時自動執行）。
     * - 僅針對目前已掛載且可讀取的儲存根目錄底下路徑檢查是否存在，未掛載磁區一律跳過不刪。
     */
    fun cleanupStaleFolderTags() {
        val currentState = _uiState.value
        if (currentState.isCleaningStaleTags || currentState.folderTags.isEmpty()) return

        val snapshotTags = currentState.folderTags
        _uiState.update { it.copy(isCleaningStaleTags = true) }

        cleanupTagsJob?.cancel()
        cleanupTagsJob = viewModelScope.launch {
            try {
                val (checkResult, removedCount) = withContext(Dispatchers.IO) {
                    val mountedRootPaths = storageRootProvider.getStorageRoots()
                        .asSequence()
                        .map { File(it.path) }
                        .filter { rootDir ->
                            try {
                                rootDir.exists() && rootDir.isDirectory && rootDir.listFiles() != null
                            } catch (_: SecurityException) {
                                false
                            }
                        }
                        .map { it.absolutePath }
                        .toList()

                    val result = FolderTagLogic.findStaleTagPaths(
                        tagPaths = snapshotTags.keys,
                        mountedRootPaths = mountedRootPaths,
                        directoryExists = { path ->
                            val dir = File(path)
                            dir.exists() && dir.isDirectory
                        }
                    )

                    if (result.stalePaths.isNotEmpty()) {
                        folderTagPreferences.removeTags(result.stalePaths)
                    }
                    result to result.stalePaths.size
                }

                val staleSet = checkResult.stalePaths.toSet()
                val skippedSuffix = if (checkResult.skippedUnmountedCount > 0) {
                    "（略過 ${checkResult.skippedUnmountedCount} 筆未掛載磁區）"
                } else {
                    ""
                }
                val message = if (removedCount > 0) {
                    "已清理 $removedCount 筆不存在的資料夾標籤$skippedSuffix"
                } else {
                    "所有已標記資料夾皆存在，無需清理$skippedSuffix"
                }

                _uiState.update { state ->
                    val updatedTags = if (staleSet.isEmpty()) {
                        state.folderTags
                    } else {
                        state.folderTags.filterKeys { it !in staleSet }
                    }
                    state.copy(
                        folderTags = updatedTags,
                        isCleaningStaleTags = false,
                        tagCleanupMessage = message
                    )
                }
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isCleaningStaleTags = false,
                        tagCleanupMessage = "清理失敗，請稍後再試"
                    )
                }
            }
        }
    }

    /**
     * 單欄模式下於記憶體內隨機洗牌圖片（不重新掃描磁碟）：
     * - 資料夾與非圖片檔案固定維持在最上方且保持名稱升冪排序。
     * - 即使目前已在隨機模式，再次點擊仍會立即重新洗牌並遞增 [AlbumBrowserUiState.sortTriggerId] 回到頂部。
     */
    fun shuffleSingleColumnImages() {
        _uiState.update { state ->
            if (state.layoutMode != DirectoryLayoutMode.SINGLE_COLUMN_STREAM || state.items.isEmpty()) {
                return@update state
            }
            val shuffled = shuffleImagesPreservingGroups(state.items)
            state.copy(
                items = shuffled,
                imageSortMode = ImageSortMode.RANDOM,
                sortTriggerId = state.sortTriggerId + 1
            )
        }
    }

    /**
     * 單欄模式下於記憶體內恢復名稱升冪排序（不重新掃描磁碟），並觸發列表回到頂部。
     */
    fun restoreNameSort() {
        _uiState.update { state ->
            if (state.layoutMode != DirectoryLayoutMode.SINGLE_COLUMN_STREAM || state.items.isEmpty()) {
                return@update state
            }
            val sorted = state.items.sortedWith(SingleColumnBrowserItemComparator)
            state.copy(
                items = sorted,
                imageSortMode = ImageSortMode.NAME,
                sortTriggerId = state.sortTriggerId + 1
            )
        }
    }

    /**
     * 更新快速捲軸甩動門檻（dp/sec），即時寫入 SharedPreferences 並同步至畫面狀態。
     */
    fun updateFastScrollThreshold(thresholdDpPerSec: Float) {
        val saved = fastScrollPreferences.setFlingThresholdDpPerSec(thresholdDpPerSec)
        _uiState.update { it.copy(fastScrollFlingThresholdDpPerSec = saved) }
    }

    /**
     * 將快速捲軸甩動門檻重設為預設值（2,000 dp/s）。
     */
    fun resetFastScrollThreshold() {
        val saved = fastScrollPreferences.resetFlingThresholdDpPerSec()
        _uiState.update { it.copy(fastScrollFlingThresholdDpPerSec = saved) }
    }

    /**
     * 記錄最近一次在目錄列表偵測到的滑動峰值速度（dp/sec），供靈敏度設定視窗參考。
     */
    fun recordScrollPeakVelocity(velocityDpPerSec: Int) {
        val safeVelocity = velocityDpPerSec.coerceAtLeast(0)
        _uiState.update { state ->
            if (state.lastScrollVelocityDpPerSec == safeVelocity) {
                state
            } else {
                state.copy(lastScrollVelocityDpPerSec = safeVelocity)
            }
        }
    }

    private fun returnToStorageRoots() {
        scanJob?.cancel()
        prefetchRatioJob?.cancel()
        scrollPositions.clear()
        _uiState.update {
            it.copy(
                activeRoot = null,
                currentDirectoryPath = null,
                isLoadingDirectory = false,
                layoutMode = DirectoryLayoutMode.GRID,
                items = emptyList(),
                imageSortMode = ImageSortMode.NAME,
                initialScrollPosition = DirectoryScrollPosition(),
                isShowingTaggedFolders = false,
                tagCleanupMessage = null,
                errorMessage = null,
                viewingImage = null
            )
        }
    }

    private fun loadDirectory(path: String) {
        scanJob?.cancel()
        prefetchRatioJob?.cancel()
        _uiState.update {
            it.copy(
                isLoadingDirectory = true,
                items = emptyList(),
                errorMessage = null
            )
        }
        scanJob = viewModelScope.launch {
            when (val result = directoryScanner.scanDirectory(File(path))) {
                is DirectoryScanResult.Success -> {
                    val pathKey = canonicalOrAbsolutePath(File(path))
                    val rawSavedPosition = scrollPositions[pathKey] ?: DirectoryScrollPosition()
                    val clampedPosition = clampScrollPosition(rawSavedPosition, result.items.size)

                    // 若為單欄圖片模式，依還原目標位置決定預熱張數，確保還原捲動位置時不會跳動
                    val imagePaths = if (result.layoutMode == DirectoryLayoutMode.SINGLE_COLUMN_STREAM) {
                        result.items.asSequence()
                            .filter { it.type == MediaEntryType.IMAGE }
                            .map { it.path }
                            .toList()
                    } else {
                        emptyList()
                    }

                    val prewarmCount = maxOf(
                        INITIAL_PREWARM_IMAGE_COUNT,
                        clampedPosition.firstVisibleItemIndex + INITIAL_PREWARM_IMAGE_COUNT
                    )
                    if (imagePaths.isNotEmpty()) {
                        imageAspectRatioCache.prewarm(imagePaths.take(prewarmCount))
                    }

                    _uiState.update { state ->
                        if (state.currentDirectoryPath != path) return@update state
                        val resolvedItems = if (result.layoutMode == DirectoryLayoutMode.GRID) {
                            sortGridItems(result.items, state.gridSortMode)
                        } else {
                            result.items
                        }
                        state.copy(
                            isLoadingDirectory = false,
                            layoutMode = result.layoutMode,
                            items = resolvedItems,
                            imageSortMode = ImageSortMode.NAME,
                            initialScrollPosition = clampedPosition,
                            errorMessage = null
                        )
                    }

                    // 剩餘圖片於背景持續預熱長寬比，避免使用者快速捲動時發生版面跳動
                    if (imagePaths.size > prewarmCount) {
                        val remaining = imagePaths.drop(prewarmCount)
                        prefetchRatioJob = viewModelScope.launch {
                            imageAspectRatioCache.prewarm(remaining)
                        }
                    }
                }

                is DirectoryScanResult.Error -> {
                    _uiState.update { state ->
                        if (state.currentDirectoryPath != path) return@update state
                        state.copy(
                            isLoadingDirectory = false,
                            layoutMode = DirectoryLayoutMode.GRID,
                            items = emptyList(),
                            imageSortMode = ImageSortMode.NAME,
                            initialScrollPosition = DirectoryScrollPosition(),
                            errorMessage = result.message
                        )
                    }
                }
            }
        }
    }

    private fun clampScrollPosition(
        position: DirectoryScrollPosition,
        itemCount: Int
    ): DirectoryScrollPosition {
        if (itemCount <= 0) return DirectoryScrollPosition()
        val maxIndex = itemCount - 1
        val safeIndex = position.firstVisibleItemIndex.coerceIn(0, maxIndex)
        val safeOffset = if (safeIndex == position.firstVisibleItemIndex) {
            position.firstVisibleItemScrollOffset.coerceAtLeast(0)
        } else {
            0
        }
        return DirectoryScrollPosition(
            firstVisibleItemIndex = safeIndex,
            firstVisibleItemScrollOffset = safeOffset
        )
    }

    private fun isWithinOrEqual(candidate: File, root: File): Boolean {
        val candidatePath = canonicalOrAbsolutePath(candidate)
        val rootPath = canonicalOrAbsolutePath(root)
        return candidatePath == rootPath ||
            candidatePath.startsWith(rootPath + File.separator)
    }

    private fun canonicalOrAbsolutePath(file: File): String {
        return try {
            file.canonicalPath
        } catch (_: IOException) {
            file.absolutePath
        }
    }

    private companion object {
        const val INITIAL_PREWARM_IMAGE_COUNT = 12
    }
}
