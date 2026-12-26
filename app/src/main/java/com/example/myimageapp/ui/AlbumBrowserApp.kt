package com.example.myimageapp.ui

import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.myimageapp.ui.screens.DirectoryBrowserScreen
import com.example.myimageapp.ui.screens.ImageViewerScreen
import com.example.myimageapp.ui.screens.PermissionRequiredScreen
import com.example.myimageapp.ui.screens.StorageRootScreen
import com.example.myimageapp.ui.screens.TaggedFoldersScreen

/**
 * 應用程式頂層畫面協調器：
 * - 監聽 ON_RESUME 自動檢查 MANAGE_EXTERNAL_STORAGE 授權狀態。
 * - 攔截系統返回鍵（全螢幕檢視 -> 上一層資料夾 -> 儲存空間首頁 -> 退出 App）。
 */
@Composable
fun AlbumBrowserApp(
    viewModel: AlbumBrowserViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onPermissionStateChanged(Environment.isExternalStorageManager())
    }

    BackHandler(enabled = uiState.hasStoragePermission && uiState.canNavigateBack) {
        viewModel.navigateUp()
    }

    if (!uiState.hasStoragePermission) {
        PermissionRequiredScreen(
            onRecheckPermission = {
                viewModel.onPermissionStateChanged(Environment.isExternalStorageManager())
            }
        )
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val activeRoot = uiState.activeRoot
        val currentPath = uiState.currentDirectoryPath

        if (activeRoot == null || currentPath == null) {
            StorageRootScreen(
                roots = uiState.storageRoots,
                isLoading = uiState.isLoadingRoots,
                onRootClick = viewModel::openStorageRoot,
                onRefresh = viewModel::refreshCurrentLocation
            )
        } else {
            // 全螢幕檢視採覆蓋層方式呈現，避免卸載列表而遺失捲動位置
            DirectoryBrowserScreen(
                currentPath = currentPath,
                layoutMode = uiState.layoutMode,
                items = uiState.items,
                gridSortMode = uiState.gridSortMode,
                imageSortMode = uiState.imageSortMode,
                sortTriggerId = uiState.sortTriggerId,
                initialScrollPosition = uiState.initialScrollPosition,
                fastScrollFlingThresholdDpPerSec = uiState.fastScrollFlingThresholdDpPerSec,
                lastScrollVelocityDpPerSec = uiState.lastScrollVelocityDpPerSec,
                folderTags = uiState.folderTags,
                isLoading = uiState.isLoadingDirectory,
                errorMessage = uiState.errorMessage,
                aspectRatioCache = viewModel.imageAspectRatioCache,
                folderCoverCache = viewModel.folderCoverCache,
                onSaveScrollPosition = viewModel::saveScrollPosition,
                onNavigateUp = viewModel::navigateUp,
                onRefresh = viewModel::refreshCurrentLocation,
                onFolderClick = viewModel::openFolder,
                onImageClick = viewModel::openImage,
                onSortGridTimeDesc = viewModel::sortGridByTimeDescending,
                onSortGridTimeAsc = viewModel::sortGridByTimeAscending,
                onRestoreGridNameSort = viewModel::restoreGridNameSort,
                onShuffleImages = viewModel::shuffleSingleColumnImages,
                onRestoreNameSort = viewModel::restoreNameSort,
                onUpdateFastScrollThreshold = viewModel::updateFastScrollThreshold,
                onResetFastScrollThreshold = viewModel::resetFastScrollThreshold,
                onRecordScrollPeakVelocity = viewModel::recordScrollPeakVelocity,
                onSetFolderTag = viewModel::setFolderTag,
                onOpenTaggedFolders = viewModel::openTaggedFolders
            )
        }

        if (uiState.isShowingTaggedFolders) {
            TaggedFoldersScreen(
                folderTags = uiState.folderTags,
                isCleaningStaleTags = uiState.isCleaningStaleTags,
                tagCleanupMessage = uiState.tagCleanupMessage,
                onRemoveTag = { path -> viewModel.setFolderTag(path, null) },
                onCleanupStaleTags = viewModel::cleanupStaleFolderTags,
                onConsumeCleanupMessage = viewModel::consumeTagCleanupMessage,
                onClose = viewModel::closeTaggedFolders
            )
        }

        uiState.viewingImage?.let { imageItem ->
            ImageViewerScreen(
                imageItem = imageItem,
                onClose = viewModel::closeImageViewer
            )
        }
    }
}
