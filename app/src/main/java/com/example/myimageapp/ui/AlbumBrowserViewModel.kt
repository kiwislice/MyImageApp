package com.example.myimageapp.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.myimageapp.data.AndroidStorageRootProvider
import com.example.myimageapp.data.FolderCoverCache
import com.example.myimageapp.data.ImageAspectRatioCache
import com.example.myimageapp.data.StorageRootProvider
import com.example.myimageapp.domain.BrowserItem
import com.example.myimageapp.domain.DirectoryLayoutMode
import com.example.myimageapp.domain.DirectoryScanResult
import com.example.myimageapp.domain.DirectoryScanner
import com.example.myimageapp.domain.MediaEntryType
import com.example.myimageapp.domain.StorageRoot
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

/**
 * 管理儲存權限狀態、儲存根目錄偵測、階層式資料夾導覽、動態版面切換、
 * 目錄捲動位置記憶、圖片長寬比預熱快取與全螢幕圖片檢視的 ViewModel。
 */
class AlbumBrowserViewModel(application: Application) : AndroidViewModel(application) {
    private val directoryScanner = DirectoryScanner()
    private val storageRootProvider: StorageRootProvider = AndroidStorageRootProvider(application)
    val imageAspectRatioCache = ImageAspectRatioCache()
    val folderCoverCache = FolderCoverCache(application, directoryScanner)

    /** 以正規化資料夾路徑為 key，保存各層目錄的捲動位置。 */
    private val scrollPositions = mutableMapOf<String, DirectoryScrollPosition>()

    private val _uiState = MutableStateFlow(AlbumBrowserUiState())
    val uiState: StateFlow<AlbumBrowserUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null
    private var prefetchRatioJob: Job? = null
    private var loadRootsJob: Job? = null

    /**
     * 當 App 回到前景或使用者重新檢查權限時呼叫，更新權限狀態並視情況載入或重設資料。
     */
    fun onPermissionStateChanged(granted: Boolean) {
        val currentState = _uiState.value
        if (!granted) {
            scanJob?.cancel()
            prefetchRatioJob?.cancel()
            loadRootsJob?.cancel()
            scrollPositions.clear()
            _uiState.value = AlbumBrowserUiState(hasStoragePermission = false)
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
     * - 子資料夾中 -> 返回上一層父目錄並還原該父目錄先前保存的捲動位置。
     * - 儲存空間根目錄 -> 回到首頁儲存空間列表並清空所有捲動紀錄。
     */
    fun navigateUp() {
        val state = _uiState.value
        if (state.viewingImage != null) {
            closeImageViewer()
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
                initialScrollPosition = DirectoryScrollPosition(),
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
                        state.copy(
                            isLoadingDirectory = false,
                            layoutMode = result.layoutMode,
                            items = result.items,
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
