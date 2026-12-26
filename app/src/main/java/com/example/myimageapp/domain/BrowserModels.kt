package com.example.myimageapp.domain

/**
 * 瀏覽項目類型。
 */
enum class MediaEntryType {
    /** 資料夾 */
    FOLDER,

    /** 支援預覽與檢視的圖片檔案 */
    IMAGE,

    /** 非圖片的一般檔案 */
    OTHER_FILE
}

/**
 * 目錄瀏覽畫面的動態版面模式。
 */
enum class DirectoryLayoutMode {
    /** 目前資料夾第一層沒有任何圖片檔：使用 3 欄格狀排版（橫向為 5 欄） */
    GRID,

    /** 目前資料夾第一層至少含 1 張圖片檔：切換為單欄垂直瀏覽模式 */
    SINGLE_COLUMN_STREAM
}

/**
 * 格狀模式（3 欄）的項目排序方式。
 */
enum class GridSortMode {
    /** 依檔名升冪排序（忽略大小寫）。 */
    NAME,

    /** 依異動時間逆排（最新優先，時間相同時以名稱升冪為穩定次排序）。 */
    TIME_DESC,

    /** 依異動時間順排（最舊優先，時間相同時以名稱升冪為穩定次排序）。 */
    TIME_ASC
}

/**
 * 資料夾 4 狀態互斥標籤（未標記以 `null` 表示）。
 */
enum class FolderTag {
    /** 可刪除 */
    DELETABLE,

    /** 普通 */
    NORMAL,

    /** 好 */
    GOOD,

    /** 優良 */
    EXCELLENT
}

/**
 * 格狀模式下的資料夾封面呈現型態。
 */
sealed interface FolderCover {
    /** 無任何可用封面圖（第一層與第二層前 4 個子資料夾皆無圖片），顯示單一大資料夾圖示。 */
    data object None : FolderCover

    /** 資料夾第一層直接包含圖片，顯示單張滿版封面。 */
    data class Single(val imagePath: String) : FolderCover

    /**
     * 資料夾第一層無圖片，改往第二層前 4 個子資料夾抓取封面組成 2x2 四宮格。
     * [slots] 固定長度為 4，順序為左上、右上、左下、右下；無圖片或子資料夾數量不足的槽位為 `null`。
     */
    data class QuadGrid(val slots: List<String?>) : FolderCover
}

/**
 * 可用儲存空間根目錄資訊。
 *
 * @property name 顯示於首頁的名稱（例如「內部儲存空間」或「SD 卡」／磁區描述名稱）。
 * @property path 儲存空間於檔案系統中的掛載路徑。
 * @property isPrimary 是否為主要內部共用儲存空間。
 * @property isRemovable 是否為可移除式儲存裝置（例如外接 SD 卡）。
 */
data class StorageRoot(
    val name: String,
    val path: String,
    val isPrimary: Boolean,
    val isRemovable: Boolean
)

/**
 * 目錄瀏覽列表中的單一項目。
 * 資料夾封面已改為可視區非同步懶載入與快取，避免掃描大目錄時阻塞畫面開啟。
 *
 * @property name 顯示於介面的資料夾名稱或完整檔名。
 * @property path 檔案或資料夾的絕對路徑。
 * @property type 項目類型（資料夾、圖片、其他檔案）。
 * @property displayExtension 非圖片檔案的顯示用副檔名（大寫，例如 "TXT"、"PDF" 或 "FILE"）。
 * @property lastModifiedMillis 檔案或資料夾最後異動時間（Unix 毫秒時間戳，直接來自 `File.lastModified()`）。
 */
data class BrowserItem(
    val name: String,
    val path: String,
    val type: MediaEntryType,
    val displayExtension: String = "",
    val lastModifiedMillis: Long = 0L
)

/**
 * 目錄掃描結果。
 */
sealed interface DirectoryScanResult {
    /**
     * 掃描成功，回傳已依版面模式分組排序的項目清單與對應版面模式。
     */
    data class Success(
        val items: List<BrowserItem>,
        val layoutMode: DirectoryLayoutMode = DirectoryLayoutMode.GRID
    ) : DirectoryScanResult

    /** 掃描失敗，附帶可直接顯示於介面的錯誤訊息。 */
    data class Error(val message: String) : DirectoryScanResult
}
