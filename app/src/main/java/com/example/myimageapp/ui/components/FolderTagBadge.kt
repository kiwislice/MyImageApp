package com.example.myimageapp.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myimageapp.domain.FolderTag

/**
 * 樣式 A 高對比資料夾角標，供格狀縮圖右上角、長按標記選單與全螢幕已標記資料夾清單頁共用。
 */
@Composable
fun FolderTagBadge(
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
