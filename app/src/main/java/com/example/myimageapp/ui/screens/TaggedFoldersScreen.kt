package com.example.myimageapp.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.myimageapp.domain.FolderTag
import com.example.myimageapp.domain.FolderTagLogic
import com.example.myimageapp.domain.TaggedFolderEntry
import com.example.myimageapp.ui.components.FolderTagBadge

/**
 * 全螢幕「已標記資料夾清單」覆蓋頁：
 * - 採完整路徑升冪（忽略大小寫）排序，讓同父目錄底下的資料夾集中並依序排列。
 * - 資料夾名稱與完整路徑皆不做 `maxLines` 截斷與省略號處理，於全螢幕寬度下完整自由換行顯示。
 * - 頂部右上角提供手動「清理不存在的資料夾標籤」獨立按鈕（含未掛載磁區防呆保護）。
 * - 不提供複製按鈕，亦不卸載底層瀏覽列表以保留原捲動位置與快取。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaggedFoldersScreen(
    folderTags: Map<String, FolderTag>,
    isCleaningStaleTags: Boolean,
    tagCleanupMessage: String?,
    onRemoveTag: (String) -> Unit,
    onCleanupStaleTags: () -> Unit,
    onConsumeCleanupMessage: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val snackbarHostState = remember { SnackbarHostState() }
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

    LaunchedEffect(tagCleanupMessage) {
        if (tagCleanupMessage != null) {
            snackbarHostState.showSnackbar(tagCleanupMessage)
            onConsumeCleanupMessage()
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            // 攔截空白處點擊事件，防止穿透誤觸底層目錄瀏覽列表
            .pointerInput(Unit) { detectTapGestures {} },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                },
                title = {
                    Text(text = "已標記資料夾（${folderTags.size}）")
                },
                actions = {
                    IconButton(
                        onClick = onCleanupStaleTags,
                        enabled = !isCleaningStaleTags && folderTags.isNotEmpty()
                    ) {
                        if (isCleaningStaleTags) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.CleaningServices,
                                contentDescription = "清理不存在的資料夾標籤"
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                            .height(34.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .semantics { selected = isSelected }
                            .clickable { selectedFilter = filterTag }
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp),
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
            HorizontalDivider()

            if (filteredEntries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (folderTags.isEmpty()) {
                            "目前沒有已標記的資料夾"
                        } else {
                            "此分類目前沒有已標記的資料夾"
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = filteredEntries,
                        key = { it.path }
                    ) { entry ->
                        TaggedFolderFullRow(
                            entry = entry,
                            onRemoveClick = { onRemoveTag(entry.path) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TaggedFolderFullRow(
    entry: TaggedFolderEntry,
    onRemoveClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.Top
        ) {
            FolderTagBadge(
                tag = entry.tag,
                modifier = Modifier.padding(top = 2.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // 不設 maxLines 與 TextOverflow.Ellipsis，確保長資料夾名稱與深層路徑完整自由換行顯示
                Text(
                    text = entry.folderName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = entry.path,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onRemoveClick,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "移除 ${entry.folderName} 的標籤",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
