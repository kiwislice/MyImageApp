package com.example.myimageapp.ui

import com.example.myimageapp.domain.BrowserItem
import com.example.myimageapp.domain.DirectoryLayoutMode
import com.example.myimageapp.domain.FastScrollCalculator
import com.example.myimageapp.domain.FolderTag
import com.example.myimageapp.domain.GridSortMode
import com.example.myimageapp.domain.StorageRoot

/**
 * 單欄圖片模式的圖片排序方式。
 */
enum class ImageSortMode {
    /** 依檔名升冪排序（忽略大小寫）。 */
    NAME,

    /** 僅隨機洗牌圖片群組，資料夾與非圖片檔案固定維持在上方並依名稱排序。 */
    RANDOM
}

/**
 * 單一目錄列表的捲動位置紀錄（同時適用於格狀模式與單欄模式）。
 */
data class DirectoryScrollPosition(
    val firstVisibleItemIndex: Int = 0,
    val firstVisibleItemScrollOffset: Int = 0
)

/**
 * 相簿瀏覽器的不可變畫面狀態。
 */
data class AlbumBrowserUiState(
    val hasStoragePermission: Boolean = false,
    val isLoadingRoots: Boolean = false,
    val storageRoots: List<StorageRoot> = emptyList(),
    val activeRoot: StorageRoot? = null,
    val currentDirectoryPath: String? = null,
    val isLoadingDirectory: Boolean = false,
    val layoutMode: DirectoryLayoutMode = DirectoryLayoutMode.GRID,
    val items: List<BrowserItem> = emptyList(),
    val gridSortMode: GridSortMode = GridSortMode.NAME,
    val imageSortMode: ImageSortMode = ImageSortMode.NAME,
    val sortTriggerId: Int = 0,
    val initialScrollPosition: DirectoryScrollPosition = DirectoryScrollPosition(),
    val fastScrollFlingThresholdDpPerSec: Float = FastScrollCalculator.DEFAULT_FLING_THRESHOLD_DP_PER_SEC,
    val lastScrollVelocityDpPerSec: Int? = null,
    val folderTags: Map<String, FolderTag> = emptyMap(),
    val isShowingTaggedFolders: Boolean = false,
    val isCleaningStaleTags: Boolean = false,
    val tagCleanupMessage: String? = null,
    val errorMessage: String? = null,
    val viewingImage: BrowserItem? = null
) {
    /** 判斷目前是否可攔截系統返回鍵（全螢幕檢視、已標記資料夾頁或已進入任一儲存空間時為 true）。 */
    val canNavigateBack: Boolean
        get() = viewingImage != null || isShowingTaggedFolders || activeRoot != null
}
