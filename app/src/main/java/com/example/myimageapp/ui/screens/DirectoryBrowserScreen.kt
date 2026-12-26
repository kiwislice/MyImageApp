package com.example.myimageapp.ui.screens

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.decode.BitmapFactoryDecoder
import coil.request.ImageRequest
import coil.size.Dimension
import coil.size.Precision
import coil.size.Size
import com.example.myimageapp.data.FolderCoverCache
import com.example.myimageapp.data.ImageAspectRatioCache
import com.example.myimageapp.data.RenderedFolderCover
import com.example.myimageapp.domain.BrowserItem
import com.example.myimageapp.domain.DirectoryLayoutMode
import com.example.myimageapp.domain.FastScrollCalculator
import com.example.myimageapp.domain.FolderTag
import com.example.myimageapp.domain.FolderTagLogic
import com.example.myimageapp.domain.GridSortMode
import com.example.myimageapp.domain.MediaEntryType
import com.example.myimageapp.domain.TaggedFolderEntry
import com.example.myimageapp.ui.DirectoryScrollPosition
import com.example.myimageapp.ui.ImageSortMode
import com.example.myimageapp.ui.components.OverlayFastScroller
import com.example.myimageapp.ui.components.rememberFastScrollNestedScrollConnection
import com.example.myimageapp.ui.components.rememberOverlayFastScrollerController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/** 尚無快取長寬比時的暫時預設比例，讀取檔頭後即刻切換為實際長寬比。 */
private const val FALLBACK_IMAGE_ASPECT_RATIO = 4f / 3f

/** 區隔列表靜態第一幀預覽與全螢幕動圖解碼的快取參數鍵值。 */
private const val STATIC_FRAME_PARAM_KEY = "static_frame"

/** 快速滑動防抖延遲：項目停留未滿 100ms 即滑出可視區時，自動取消磁碟掃描與縮圖合成。 */
private const val SCROLL_DEBOUNCE_MS = 100L

/**
 * 核心資料夾與檔案瀏覽畫面，支援依目前目錄第一層是否含圖片動態切換版面，並記憶／還原各目錄捲動位置：
 * - 移除頂部 TopAppBar，改由緊貼狀態列下方的 [PathBanner] 點擊展開精簡功能列，最大化看圖空間。
 * - [DirectoryLayoutMode.GRID]：無圖片時採 3 欄格狀排版（橫向 5 欄），資料夾封面透過 [FolderCoverCache]
 *   的三層快取合成為單張 `320x320` 縮圖後以單一 [AsyncImage] 呈現。
 * - [DirectoryLayoutMode.SINGLE_COLUMN_STREAM]：含圖片時切換為單欄垂直瀏覽（LazyColumn），
 *   資料夾與非圖片檔採精簡橫條，圖片採滿版寬度並維持原始長寬比、不顯示檔名，並提供隨機洗牌／名稱排序雙按鈕。
 * - 列表與格狀縮圖皆明確使用 [BitmapFactoryDecoder] 僅解碼靜態第一幀，避免多張動圖影響滑動效能。
 */
@Composable
fun DirectoryBrowserScreen(
    currentPath: String,
    layoutMode: DirectoryLayoutMode,
    items: List<BrowserItem>,
    gridSortMode: GridSortMode,
    imageSortMode: ImageSortMode,
    sortTriggerId: Int,
    initialScrollPosition: DirectoryScrollPosition,
    fastScrollFlingThresholdDpPerSec: Float,
    lastScrollVelocityDpPerSec: Int?,
    folderTags: Map<String, FolderTag>,
    isLoading: Boolean,
    errorMessage: String?,
    aspectRatioCache: ImageAspectRatioCache,
    folderCoverCache: FolderCoverCache,
    onSaveScrollPosition: (directoryPath: String, firstVisibleItemIndex: Int, firstVisibleItemScrollOffset: Int) -> Unit,
    onNavigateUp: () -> Unit,
    onRefresh: () -> Unit,
    onFolderClick: (BrowserItem) -> Unit,
    onImageClick: (BrowserItem) -> Unit,
    onSortGridTimeDesc: () -> Unit,
    onSortGridTimeAsc: () -> Unit,
    onRestoreGridNameSort: () -> Unit,
    onShuffleImages: () -> Unit,
    onRestoreNameSort: () -> Unit,
    onUpdateFastScrollThreshold: (Float) -> Unit,
    onResetFastScrollThreshold: () -> Unit,
    onRecordScrollPeakVelocity: (Int) -> Unit,
    onSetFolderTag: (folderPath: String, tag: FolderTag?) -> Unit,
    modifier: Modifier = Modifier
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val configuration = LocalConfiguration.current
    val columnCount = if (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) 5 else 3
    val screenWidthPx = LocalWindowInfo.current.containerSize.width.coerceAtLeast(1)

    var isActionBarExpanded by remember { mutableStateOf(false) }
    var showSensitivityDialog by remember { mutableStateOf(false) }
    var showTaggedFoldersDialog by remember { mutableStateOf(false) }
    var tagPickerTargetFolder by remember { mutableStateOf<BrowserItem?>(null) }

    // 切換目錄時自動收合功能列
    LaunchedEffect(currentPath) {
        isActionBarExpanded = false
    }

    val onOtherFileClick = remember(coroutineScope, snackbarHostState) {
        { _: BrowserItem ->
            coroutineScope.launch {
                snackbarHostState.showSnackbar("此檔案非圖片格式，目前暫不支援開啟")
            }
            Unit
        }
    }

    val onScrollStarted = remember {
        { isActionBarExpanded = false }
    }

    // 排除頂部系統列 inset，交由 PathBanner 自行加上 statusBarsPadding()，讓底色無縫延伸至狀態列後方
    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
        )
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            PathBanner(
                currentPath = currentPath,
                isActionBarExpanded = isActionBarExpanded,
                onToggleActionBar = { isActionBarExpanded = !isActionBarExpanded }
            )

            DirectoryActionBar(
                visible = isActionBarExpanded,
                layoutMode = layoutMode,
                gridSortMode = gridSortMode,
                imageSortMode = imageSortMode,
                onNavigateUp = onNavigateUp,
                onRefresh = {
                    isActionBarExpanded = false
                    onRefresh()
                },
                onSortGridTimeDesc = {
                    isActionBarExpanded = false
                    onSortGridTimeDesc()
                },
                onSortGridTimeAsc = {
                    isActionBarExpanded = false
                    onSortGridTimeAsc()
                },
                onRestoreGridNameSort = {
                    isActionBarExpanded = false
                    onRestoreGridNameSort()
                },
                onShuffleImages = {
                    isActionBarExpanded = false
                    onShuffleImages()
                },
                onRestoreNameSort = {
                    isActionBarExpanded = false
                    onRestoreNameSort()
                },
                onOpenTaggedFolders = {
                    isActionBarExpanded = false
                    showTaggedFoldersDialog = true
                },
                onOpenSensitivitySettings = {
                    isActionBarExpanded = false
                    showSensitivityDialog = true
                }
            )

            Box(modifier = Modifier.fillMaxSize()) {
                when {
                    isLoading -> {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator()
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "正在掃描資料夾…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    errorMessage != null -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(onClick = onRefresh) {
                                Text(text = "重試")
                            }
                        }
                    }

                    items.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(56.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "此資料夾內沒有檔案",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    layoutMode == DirectoryLayoutMode.SINGLE_COLUMN_STREAM -> {
                        // 僅在清單載入完成後，以 key(currentPath, layoutMode) 建置 LazyListState 並帶入保存的捲動位置
                        key(currentPath, layoutMode) {
                            SingleColumnStreamList(
                                currentPath = currentPath,
                                items = items,
                                sortTriggerId = sortTriggerId,
                                initialScrollPosition = initialScrollPosition,
                                screenWidthPx = screenWidthPx,
                                aspectRatioCache = aspectRatioCache,
                                fastScrollFlingThresholdDpPerSec = fastScrollFlingThresholdDpPerSec,
                                onSaveScrollPosition = onSaveScrollPosition,
                                onScrollStarted = onScrollStarted,
                                onRecordScrollPeakVelocity = onRecordScrollPeakVelocity,
                                onFolderClick = onFolderClick,
                                onImageClick = onImageClick
                            )
                        }
                    }

                    else -> {
                        val thumbnailSizePx = (screenWidthPx / columnCount).coerceAtLeast(1)
                        val onFolderLongClick = remember {
                            { item: BrowserItem ->
                                if (item.type == MediaEntryType.FOLDER) {
                                    tagPickerTargetFolder = item
                                }
                            }
                        }
                        // 僅在清單載入完成後，以 key(currentPath, layoutMode) 建置 LazyGridState 並帶入保存的捲動位置
                        key(currentPath, layoutMode) {
                            GridDirectoryList(
                                currentPath = currentPath,
                                items = items,
                                sortTriggerId = sortTriggerId,
                                initialScrollPosition = initialScrollPosition,
                                columnCount = columnCount,
                                thumbnailSizePx = thumbnailSizePx,
                                folderCoverCache = folderCoverCache,
                                folderTags = folderTags,
                                fastScrollFlingThresholdDpPerSec = fastScrollFlingThresholdDpPerSec,
                                onSaveScrollPosition = onSaveScrollPosition,
                                onScrollStarted = onScrollStarted,
                                onRecordScrollPeakVelocity = onRecordScrollPeakVelocity,
                                onFolderClick = onFolderClick,
                                onFolderLongClick = onFolderLongClick,
                                onImageClick = onImageClick,
                                onOtherFileClick = onOtherFileClick
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSensitivityDialog) {
        FastScrollSensitivityDialog(
            flingThresholdDpPerSec = fastScrollFlingThresholdDpPerSec,
            lastScrollVelocityDpPerSec = lastScrollVelocityDpPerSec,
            onThresholdChange = onUpdateFastScrollThreshold,
            onResetDefault = onResetFastScrollThreshold,
            onDismiss = { showSensitivityDialog = false }
        )
    }

    tagPickerTargetFolder?.let { targetFolder ->
        FolderTagPickerDialog(
            folderName = targetFolder.name,
            currentTag = folderTags[targetFolder.path],
            onSelectTag = { selectedTag ->
                onSetFolderTag(targetFolder.path, selectedTag)
                tagPickerTargetFolder = null
            },
            onDismiss = { tagPickerTargetFolder = null }
        )
    }

    if (showTaggedFoldersDialog) {
        TaggedFoldersDialog(
            folderTags = folderTags,
            onRemoveTag = { path -> onSetFolderTag(path, null) },
            onDismiss = { showTaggedFoldersDialog = false }
        )
    }
}

/**
 * 情況 A：資料夾第一層沒有圖片時的 3 欄格狀列表。
 */
@Composable
private fun GridDirectoryList(
    currentPath: String,
    items: List<BrowserItem>,
    sortTriggerId: Int,
    initialScrollPosition: DirectoryScrollPosition,
    columnCount: Int,
    thumbnailSizePx: Int,
    folderCoverCache: FolderCoverCache,
    folderTags: Map<String, FolderTag>,
    fastScrollFlingThresholdDpPerSec: Float,
    onSaveScrollPosition: (directoryPath: String, firstVisibleItemIndex: Int, firstVisibleItemScrollOffset: Int) -> Unit,
    onScrollStarted: () -> Unit,
    onRecordScrollPeakVelocity: (Int) -> Unit,
    onFolderClick: (BrowserItem) -> Unit,
    onFolderLongClick: (BrowserItem) -> Unit,
    onImageClick: (BrowserItem) -> Unit,
    onOtherFileClick: (BrowserItem) -> Unit
) {
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = initialScrollPosition.firstVisibleItemIndex,
        initialFirstVisibleItemScrollOffset = initialScrollPosition.firstVisibleItemScrollOffset
    )
    val fastScrollController = rememberOverlayFastScrollerController()
    val nestedScrollConnection = rememberFastScrollNestedScrollConnection(
        controller = fastScrollController,
        flingThresholdDpPerSec = fastScrollFlingThresholdDpPerSec,
        onPeakVelocityRecorded = onRecordScrollPeakVelocity
    )
    val latestOnScrollStarted by rememberUpdatedState(onScrollStarted)
    var handledSortTriggerId by remember(currentPath) { mutableIntStateOf(sortTriggerId) }

    // 僅在使用者於目前目錄點擊格狀排序按鈕時跳回頂部，避免覆寫返回上一層還原的捲動位置
    LaunchedEffect(sortTriggerId) {
        if (sortTriggerId != handledSortTriggerId) {
            handledSortTriggerId = sortTriggerId
            gridState.scrollToItem(0)
        }
    }

    // 使用者開始捲動列表時自動收合頂部展開的功能列
    LaunchedEffect(gridState) {
        snapshotFlow { gridState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling ->
                if (scrolling) {
                    latestOnScrollStarted()
                }
            }
    }

    // 穩定項目點擊回呼，避免大量資料夾快速捲動時重複建立閉包觸發重組
    val handleItemClick = remember(
        currentPath,
        gridState,
        onSaveScrollPosition,
        onFolderClick,
        onImageClick,
        onOtherFileClick
    ) {
        { item: BrowserItem ->
            when (item.type) {
                MediaEntryType.FOLDER -> {
                    onSaveScrollPosition(
                        currentPath,
                        gridState.firstVisibleItemIndex,
                        gridState.firstVisibleItemScrollOffset
                    )
                    onFolderClick(item)
                }

                MediaEntryType.IMAGE -> onImageClick(item)
                MediaEntryType.OTHER_FILE -> onOtherFileClick(item)
            }
        }
    }

    // 當目前目錄列表離開畫面（例如切換目錄或重新整理）時，自動保存當前捲動位置
    DisposableEffect(currentPath) {
        onDispose {
            onSaveScrollPosition(
                currentPath,
                gridState.firstVisibleItemIndex,
                gridState.firstVisibleItemScrollOffset
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(nestedScrollConnection)
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columnCount),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(
                items = items,
                key = { it.path },
                contentType = { it.type }
            ) { item ->
                BrowserGridItemCard(
                    item = item,
                    thumbnailSizePx = thumbnailSizePx,
                    folderCoverCache = folderCoverCache,
                    folderTag = if (item.type == MediaEntryType.FOLDER) folderTags[item.path] else null,
                    onItemClick = handleItemClick,
                    onItemLongClick = onFolderLongClick
                )
            }
        }

        // 懸浮快速捲軸疊加於列表上方，僅在高速滑動時浮現，不壓縮格狀清單左右寬度
        OverlayFastScroller(
            gridState = gridState,
            controller = fastScrollController,
            items = items,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * 情況 B：資料夾第一層含至少 1 張圖片時的單欄垂直瀏覽列表。
 * 指定穩定 key 與 contentType 減少大量圖片捲動時的重複重組。
 */
@Composable
private fun SingleColumnStreamList(
    currentPath: String,
    items: List<BrowserItem>,
    sortTriggerId: Int,
    initialScrollPosition: DirectoryScrollPosition,
    screenWidthPx: Int,
    aspectRatioCache: ImageAspectRatioCache,
    fastScrollFlingThresholdDpPerSec: Float,
    onSaveScrollPosition: (directoryPath: String, firstVisibleItemIndex: Int, firstVisibleItemScrollOffset: Int) -> Unit,
    onScrollStarted: () -> Unit,
    onRecordScrollPeakVelocity: (Int) -> Unit,
    onFolderClick: (BrowserItem) -> Unit,
    onImageClick: (BrowserItem) -> Unit
) {
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialScrollPosition.firstVisibleItemIndex,
        initialFirstVisibleItemScrollOffset = initialScrollPosition.firstVisibleItemScrollOffset
    )
    val fastScrollController = rememberOverlayFastScrollerController()
    val nestedScrollConnection = rememberFastScrollNestedScrollConnection(
        controller = fastScrollController,
        flingThresholdDpPerSec = fastScrollFlingThresholdDpPerSec,
        onPeakVelocityRecorded = onRecordScrollPeakVelocity
    )
    val latestOnScrollStarted by rememberUpdatedState(onScrollStarted)
    var handledSortTriggerId by remember(currentPath) { mutableIntStateOf(sortTriggerId) }

    // 僅在使用者於目前目錄點擊「隨機洗牌」或「名稱排序」時跳回頂部，避免覆寫返回上一層還原的捲動位置
    LaunchedEffect(sortTriggerId) {
        if (sortTriggerId != handledSortTriggerId) {
            handledSortTriggerId = sortTriggerId
            listState.scrollToItem(0)
        }
    }

    // 使用者開始捲動列表時自動收合頂部展開的功能列
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling ->
                if (scrolling) {
                    latestOnScrollStarted()
                }
            }
    }

    // 當目前目錄列表離開畫面（例如進入子資料夾或重新整理）時，自動保存當前捲動位置
    DisposableEffect(currentPath) {
        onDispose {
            onSaveScrollPosition(
                currentPath,
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(nestedScrollConnection)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(
                items = items,
                key = { it.path },
                contentType = { it.type }
            ) { item ->
                when (item.type) {
                    MediaEntryType.FOLDER -> CompactFolderRow(
                        item = item,
                        onClick = {
                            onSaveScrollPosition(
                                currentPath,
                                listState.firstVisibleItemIndex,
                                listState.firstVisibleItemScrollOffset
                            )
                            onFolderClick(item)
                        }
                    )

                    MediaEntryType.OTHER_FILE -> CompactOtherFileRow(item = item)

                    MediaEntryType.IMAGE -> StreamImageItem(
                        item = item,
                        screenWidthPx = screenWidthPx,
                        aspectRatioCache = aspectRatioCache,
                        onClick = { onImageClick(item) }
                    )
                }
            }
        }

        // 懸浮快速捲軸疊加於單欄列表上方，僅在高速滑動時浮現，維持圖片滿版寬度 0dp 邊距
        OverlayFastScroller(
            listState = listState,
            controller = fastScrollController,
            items = items,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * 單欄模式中的資料夾精簡橫條（高度 46.dp，可點擊進入）。
 */
@Composable
private fun CompactFolderRow(
    item: BrowserItem,
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .height(46.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Folder,
                contentDescription = "資料夾",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * 單欄模式中的非圖片檔案精簡橫條（高度 46.dp，不綁定點擊事件亦無水波紋回饋）。
 */
@Composable
private fun CompactOtherFileRow(item: BrowserItem) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .height(46.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.InsertDriveFile,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = item.displayExtension,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

/**
 * 單欄模式中的滿版寬度圖片項目：
 * - 不顯示檔名，維持原始長寬比並依螢幕寬度像素降採樣（高度為 Dimension.Undefined）。
 * - 指定 [BitmapFactoryDecoder] 僅解碼靜態第一幀，避免大量動圖拖慢捲動或耗盡記憶體。
 * - 透過 [ImageAspectRatioCache] 預先鎖定長寬比高度，大幅降低快速捲動時的版面跳動。
 * - 點擊後開啟全螢幕檢視（全螢幕模式下才會自動播放動圖）。
 */
@Composable
private fun StreamImageItem(
    item: BrowserItem,
    screenWidthPx: Int,
    aspectRatioCache: ImageAspectRatioCache,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var loadFailed by remember(item.path) { mutableStateOf(false) }

    val cachedOrLoadedRatio by produceState(
        initialValue = aspectRatioCache.getCachedAspectRatio(item.path),
        key1 = item.path
    ) {
        if (value == null) {
            value = aspectRatioCache.getOrLoadAspectRatio(item.path)
        }
    }

    val effectiveRatio = cachedOrLoadedRatio ?: FALLBACK_IMAGE_ASPECT_RATIO

    val request = remember(item.path, screenWidthPx) {
        ImageRequest.Builder(context)
            .data(File(item.path))
            .decoderFactory(BitmapFactoryDecoder.Factory())
            .setParameter(STATIC_FRAME_PARAM_KEY, true, memoryCacheKey = STATIC_FRAME_PARAM_KEY)
            .size(Size(Dimension.Pixels(screenWidthPx), Dimension.Undefined))
            .precision(Precision.INEXACT)
            .crossfade(true)
            .build()
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(effectiveRatio)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (loadFailed) {
            Icon(
                imageVector = Icons.Rounded.BrokenImage,
                contentDescription = "無法載入圖片",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(40.dp)
            )
        } else {
            AsyncImage(
                model = request,
                contentDescription = item.name,
                contentScale = ContentScale.FillWidth,
                onError = { loadFailed = true },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun PathBanner(
    currentPath: String,
    isActionBarExpanded: Boolean,
    onToggleActionBar: () -> Unit
) {
    val scrollState = rememberScrollState()
    LaunchedEffect(currentPath) {
        scrollState.scrollTo(scrollState.maxValue)
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .clickable(onClick = onToggleActionBar)
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(scrollState),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = currentPath,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = if (isActionBarExpanded) {
                    Icons.Rounded.ExpandLess
                } else {
                    Icons.Rounded.ExpandMore
                },
                contentDescription = if (isActionBarExpanded) "收合功能列" else "展開功能列",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .size(20.dp)
            )
        }
    }
}

/**
 * 點擊 [PathBanner] 後滑出的單行精簡功能列：
 * - 共用：返回上一層、重新整理、檢視已標記資料夾、捲軸靈敏度設定。
 * - 格狀模式顯示：新→舊、舊→新、名稱排序。
 * - 單欄圖片模式顯示：隨機洗牌、名稱排序。
 */
@Composable
private fun DirectoryActionBar(
    visible: Boolean,
    layoutMode: DirectoryLayoutMode,
    gridSortMode: GridSortMode,
    imageSortMode: ImageSortMode,
    onNavigateUp: () -> Unit,
    onRefresh: () -> Unit,
    onSortGridTimeDesc: () -> Unit,
    onSortGridTimeAsc: () -> Unit,
    onRestoreGridNameSort: () -> Unit,
    onShuffleImages: () -> Unit,
    onRestoreNameSort: () -> Unit,
    onOpenTaggedFolders: () -> Unit,
    onOpenSensitivitySettings: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(animationSpec = tween(durationMillis = 180)) +
            fadeIn(animationSpec = tween(durationMillis = 150)),
        exit = shrinkVertically(animationSpec = tween(durationMillis = 150)) +
            fadeOut(animationSpec = tween(durationMillis = 120))
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onNavigateUp,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回上一層"
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "重新整理資料夾"
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    if (layoutMode == DirectoryLayoutMode.GRID) {
                        SortModeTextButton(
                            label = "新→舊",
                            selected = gridSortMode == GridSortMode.TIME_DESC,
                            contentDescription = "依異動時間由新到舊排序",
                            onClick = onSortGridTimeDesc
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        SortModeTextButton(
                            label = "舊→新",
                            selected = gridSortMode == GridSortMode.TIME_ASC,
                            contentDescription = "依異動時間由舊到新排序",
                            onClick = onSortGridTimeAsc
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        SortModeIconButton(
                            selected = gridSortMode == GridSortMode.NAME,
                            contentDescription = "名稱排序",
                            onClick = onRestoreGridNameSort
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SortByAlpha,
                                contentDescription = null
                            )
                        }
                        Spacer(modifier = Modifier.width(2.dp))
                    } else if (layoutMode == DirectoryLayoutMode.SINGLE_COLUMN_STREAM) {
                        SortModeIconButton(
                            selected = imageSortMode == ImageSortMode.RANDOM,
                            contentDescription = "隨機洗牌",
                            onClick = onShuffleImages
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = null
                            )
                        }
                        Spacer(modifier = Modifier.width(2.dp))
                        SortModeIconButton(
                            selected = imageSortMode == ImageSortMode.NAME,
                            contentDescription = "名稱排序",
                            onClick = onRestoreNameSort
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SortByAlpha,
                                contentDescription = null
                            )
                        }
                        Spacer(modifier = Modifier.width(2.dp))
                    }

                    IconButton(
                        onClick = onOpenTaggedFolders,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bookmarks,
                            contentDescription = "檢視已標記資料夾"
                        )
                    }
                    Spacer(modifier = Modifier.width(2.dp))
                    IconButton(
                        onClick = onOpenSensitivitySettings,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "捲軸靈敏度設定"
                        )
                    }
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun SortModeTextButton(
    label: String,
    selected: Boolean,
    contentDescription: String,
    onClick: () -> Unit
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        Color.Transparent
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(18.dp))
            .semantics {
                this.selected = selected
                this.contentDescription = contentDescription
            }
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SortModeIconButton(
    selected: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    if (selected) {
        FilledTonalIconButton(
            onClick = onClick,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ),
            modifier = Modifier
                .size(40.dp)
                .semantics {
                    this.selected = true
                    this.contentDescription = contentDescription
                },
            content = icon
        )
    } else {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(40.dp)
                .semantics {
                    this.selected = false
                    this.contentDescription = contentDescription
                },
            content = icon
        )
    }
}

/**
 * 捲軸靈敏度設定彈窗：顯示上次滑動速度參考值、門檻調整滑桿與重設預設值。
 */
@Composable
private fun FastScrollSensitivityDialog(
    flingThresholdDpPerSec: Float,
    lastScrollVelocityDpPerSec: Int?,
    onThresholdChange: (Float) -> Unit,
    onResetDefault: () -> Unit,
    onDismiss: () -> Unit
) {
    val step = FastScrollCalculator.FLING_THRESHOLD_STEP_DP_PER_SEC
    val dragThreshold = FastScrollCalculator.calculateDragThresholdDpPerSec(flingThresholdDpPerSec)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = "捲軸靈敏度設定")
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val lastVelocityText = if (lastScrollVelocityDpPerSec != null) {
                            "上次滑動速度：${formatDpPerSec(lastScrollVelocityDpPerSec)} dp/s"
                        } else {
                            "上次滑動速度：尚未偵測到滑動"
                        }
                        Text(
                            text = lastVelocityText,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "甩動門檻：${formatDpPerSec(flingThresholdDpPerSec.roundToInt())} dp/s",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "連續拖曳：${formatDpPerSec(dragThreshold.roundToInt())} dp/s",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "觸發門檻",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${formatDpPerSec(flingThresholdDpPerSec.roundToInt())} dp/s",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    // 上限擴展至 10,000 dp/s，將 steps 設為 0 避免過多刻度點重疊，改於 onValueChange 吸附至 100 倍數
                    Slider(
                        value = flingThresholdDpPerSec,
                        onValueChange = { rawValue ->
                            val snapped = (rawValue / step).roundToInt() * step
                            onThresholdChange(FastScrollCalculator.clampThresholdDpPerSec(snapped))
                        },
                        valueRange = FastScrollCalculator.MIN_FLING_THRESHOLD_DP_PER_SEC..
                            FastScrollCalculator.MAX_FLING_THRESHOLD_DP_PER_SEC,
                        steps = 0
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "較靈敏（輕滑出現）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "較嚴格（快甩才出現）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onResetDefault) {
                Text(text = "重設預設值")
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "關閉")
            }
        }
    )
}

private fun formatDpPerSec(value: Int): String {
    return String.format(Locale.US, "%,d", value)
}

/**
 * 樣式 A 高對比資料夾右上角角標（亦重用於標記選單與已標記清單列）。
 */
@Composable
private fun FolderTagBadge(
    tag: FolderTag,
    modifier: Modifier = Modifier
) {
    val bgColor = when (tag) {
        FolderTag.DELETABLE -> Color(0xFFD32F2F)
        FolderTag.NORMAL -> Color(0xFF546E7A)
        FolderTag.GOOD -> Color(0xFF00897B)
        FolderTag.EXCELLENT -> Color(0xFFF57C00)
    }
    val accessibilityLabel = when (tag) {
        FolderTag.DELETABLE -> "標籤：可刪除"
        FolderTag.NORMAL -> "標籤：普通"
        FolderTag.GOOD -> "標籤：好"
        FolderTag.EXCELLENT -> "標籤：優良"
    }

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.85f)),
        shadowElevation = 2.dp,
        modifier = modifier
            .size(24.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = accessibilityLabel
            }
    ) {
        Box(contentAlignment = Alignment.Center) {
            when (tag) {
                FolderTag.DELETABLE -> Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )

                FolderTag.NORMAL -> Text(
                    text = "普",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1
                )

                FolderTag.GOOD -> Text(
                    text = "好",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1
                )

                FolderTag.EXCELLENT -> Text(
                    text = "優",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * 長按資料夾時彈出的 4 狀態互斥標記選單：點擊任一狀態或「移除標籤」立即套用並自動關閉。
 */
@Composable
private fun FolderTagPickerDialog(
    folderName: String,
    currentTag: FolderTag?,
    onSelectTag: (FolderTag?) -> Unit,
    onDismiss: () -> Unit
) {
    val options = remember {
        listOf(
            FolderTag.DELETABLE to "可刪除",
            FolderTag.NORMAL to "普通（普）",
            FolderTag.GOOD to "好",
            FolderTag.EXCELLENT to "優良（優）"
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = folderName,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                options.forEach { (tag, label) ->
                    val isSelected = currentTag == tag
                    val containerColor = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                    val contentColor = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }

                    Surface(
                        color = containerColor,
                        contentColor = contentColor,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .semantics { selected = isSelected }
                            .clickable { onSelectTag(tag) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FolderTagBadge(tag = tag)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.weight(1f)
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                TextButton(
                    onClick = { onSelectTag(null) },
                    enabled = currentTag != null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = "移除標籤")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "取消")
            }
        }
    )
}

/**
 * 已標記資料夾清單彈窗（支援分類篩選與單筆移除，不提供複製功能）。
 */
@Composable
private fun TaggedFoldersDialog(
    folderTags: Map<String, FolderTag>,
    onRemoveTag: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedFilter by remember { mutableStateOf<FolderTag?>(null) }
    val filteredEntries = remember(folderTags, selectedFilter) {
        FolderTagLogic.buildTaggedEntries(folderTags, selectedFilter)
    }

    val filterOptions = remember {
        listOf<Pair<FolderTag?, String>>(
            null to "全部",
            FolderTag.DELETABLE to "可刪除",
            FolderTag.NORMAL to "普通",
            FolderTag.GOOD to "好",
            FolderTag.EXCELLENT to "優良"
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = "已標記資料夾（${folderTags.size}）")
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    filterOptions.forEach { (filterTag, label) ->
                        val isSelected = selectedFilter == filterTag
                        Surface(
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            contentColor = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .height(32.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .semantics { selected = isSelected }
                                .clickable { selectedFilter = filterTag }
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                if (filteredEntries.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (folderTags.isEmpty()) {
                                "目前沒有已標記的資料夾"
                            } else {
                                "此分類目前沒有已標記的資料夾"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(
                            items = filteredEntries,
                            key = { it.path }
                        ) { entry ->
                            TaggedFolderEntryRow(
                                entry = entry,
                                onRemoveClick = { onRemoveTag(entry.path) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "關閉")
            }
        }
    )
}

@Composable
private fun TaggedFolderEntryRow(
    entry: TaggedFolderEntry,
    onRemoveClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FolderTagBadge(tag = entry.tag)
            Spacer(modifier = Modifier.width(10.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = entry.folderName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.path,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onRemoveClick,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "移除 ${entry.folderName} 的標籤",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun BrowserGridItemCard(
    item: BrowserItem,
    thumbnailSizePx: Int,
    folderCoverCache: FolderCoverCache,
    folderTag: FolderTag?,
    onItemClick: (BrowserItem) -> Unit,
    onItemLongClick: (BrowserItem) -> Unit
) {
    val onClick = remember(item, onItemClick) {
        { onItemClick(item) }
    }
    val onLongClick = remember(item, onItemLongClick) {
        { onItemLongClick(item) }
    }

    val clickModifier = if (item.type == MediaEntryType.FOLDER) {
        Modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick,
            onLongClickLabel = "標記資料夾"
        )
    } else {
        Modifier.clickable(onClick = onClick)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .then(clickModifier)
            .padding(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when (item.type) {
            MediaEntryType.FOLDER -> FolderThumbnail(
                folderPath = item.path,
                folderCoverCache = folderCoverCache,
                folderTag = folderTag
            )

            MediaEntryType.IMAGE -> ImageThumbnail(
                imagePath = item.path,
                fileName = item.name,
                thumbnailSizePx = thumbnailSizePx
            )

            MediaEntryType.OTHER_FILE -> OtherFilePlaceholder(extension = item.displayExtension)
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = item.name,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp)
        )
    }
}

/**
 * 格狀模式資料夾縮圖（單一固定扁平 `Box` + 最多 1 個 `AsyncImage`）：
 * - 記憶體快取命中時立即呈現，零延遲且不觸發協程延遲。
 * - 記憶體未命中時先 `delay(100L)` 防抖，滑過停留不足 100ms 的項目由 Compose 自動取消，不觸發磁碟掃描與縮圖合成。
 * - 讀取內部 `cacheDir` 已合成好的 `320x320` 縮圖時使用 [Size.ORIGINAL] 與 `crossfade(false)`，避免二次縮放與重繪動畫開銷。
 */
@Composable
private fun FolderThumbnail(
    folderPath: String,
    folderCoverCache: FolderCoverCache,
    folderTag: FolderTag?
) {
    val context = LocalContext.current
    val initialCover = remember(folderPath, folderCoverCache) {
        folderCoverCache.getCachedCover(folderPath)
    }

    val cover by produceState(
        initialValue = initialCover,
        key1 = folderPath,
        key2 = folderCoverCache
    ) {
        if (value == null) {
            delay(SCROLL_DEBOUNCE_MS)
            value = folderCoverCache.getOrLoadCover(folderPath)
        }
    }

    val readyCover = cover as? RenderedFolderCover.Ready
    var loadFailed by remember(
        readyCover?.thumbnailFile?.absolutePath,
        readyCover?.lastModifiedMillis
    ) {
        mutableStateOf(false)
    }

    val accessibilityLabel = when {
        readyCover != null && !loadFailed && readyCover.isQuadGrid -> "四宮格資料夾封面"
        readyCover != null && !loadFailed -> "資料夾封面"
        else -> "資料夾"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .semantics { contentDescription = accessibilityLabel },
        contentAlignment = Alignment.Center
    ) {
        if (readyCover != null && !loadFailed) {
            val request = remember(
                readyCover.thumbnailFile.absolutePath,
                readyCover.lastModifiedMillis
            ) {
                ImageRequest.Builder(context)
                    .data(readyCover.thumbnailFile)
                    .decoderFactory(BitmapFactoryDecoder.Factory())
                    .memoryCacheKey(
                        "${readyCover.thumbnailFile.absolutePath}:${readyCover.lastModifiedMillis}"
                    )
                    // 內部縮圖已預合成為 320x320，直接以 ORIGINAL 載入避免二次縮放重算
                    .size(Size.ORIGINAL)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = accessibilityLabel,
                contentScale = ContentScale.Crop,
                onError = { loadFailed = true },
                modifier = Modifier.fillMaxSize()
            )
            // 僅單張滿版封面疊加右下角小型資料夾角標；四宮格已具明確辨識度故不加角標
            if (!readyCover.isQuadGrid) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = "資料夾",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        } else {
            Icon(
                imageVector = Icons.Rounded.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(48.dp)
            )
        }

        // 右上角高對比樣式 A 角標：位於外層 Box 最上層，不與右下角小型資料夾標記重疊
        if (folderTag != null) {
            FolderTagBadge(
                tag = folderTag,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
            )
        }
    }
}

@Composable
private fun ImageThumbnail(
    imagePath: String,
    fileName: String,
    thumbnailSizePx: Int
) {
    val context = LocalContext.current
    var loadFailed by remember(imagePath) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center
    ) {
        if (loadFailed) {
            Icon(
                imageVector = Icons.Rounded.BrokenImage,
                contentDescription = "無法載入圖片",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp)
            )
        } else {
            val request = remember(imagePath, thumbnailSizePx) {
                ImageRequest.Builder(context)
                    .data(File(imagePath))
                    // 格狀縮圖預覽僅解碼靜態第一幀且關閉淡入動畫，提升快速捲動流暢度
                    .decoderFactory(BitmapFactoryDecoder.Factory())
                    .setParameter(STATIC_FRAME_PARAM_KEY, true, memoryCacheKey = STATIC_FRAME_PARAM_KEY)
                    .size(Size(Dimension.Pixels(thumbnailSizePx), Dimension.Pixels(thumbnailSizePx)))
                    .precision(Precision.INEXACT)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = fileName,
                contentScale = ContentScale.Crop,
                onError = { loadFailed = true },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun OtherFilePlaceholder(extension: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(8.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.InsertDriveFile,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = extension,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}
