package com.example.myimageapp.ui

import com.example.myimageapp.domain.BrowserItem
import com.example.myimageapp.domain.DirectoryLayoutMode
import com.example.myimageapp.domain.StorageRoot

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
    val initialScrollPosition: DirectoryScrollPosition = DirectoryScrollPosition(),
    val errorMessage: String? = null,
    val viewingImage: BrowserItem? = null
) {
    /** 判斷目前是否可攔截系統返回鍵（全螢幕檢視或已進入任一儲存空間時為 true）。 */
    val canNavigateBack: Boolean
        get() = viewingImage != null || activeRoot != null
}
