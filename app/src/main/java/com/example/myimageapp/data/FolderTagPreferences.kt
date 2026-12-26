package com.example.myimageapp.data

import android.content.Context
import androidx.core.content.edit
import com.example.myimageapp.domain.FolderTag
import com.example.myimageapp.domain.FolderTagLogic

/**
 * 使用獨立的 App 私有 SharedPreferences（`my_image_app_folder_tags`）持久化資料夾標籤。
 * 嚴禁在任何相簿目錄或外接 SD 卡建立檔案，確保對外部同步工具零影響。
 * 鍵值直接使用 `BrowserItem.path` 原始路徑格式，避免 symlink 轉換差異造成查無標籤。
 */
class FolderTagPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * 讀取所有已儲存且有效的資料夾標籤對應表。
     */
    fun getAllTags(): Map<String, FolderTag> {
        val result = mutableMapOf<String, FolderTag>()
        for ((path, rawValue) in prefs.all) {
            val tag = FolderTagLogic.parseTagOrNull(rawValue as? String)
            if (tag != null) {
                result[path] = tag
            }
        }
        return result.toMap()
    }

    /**
     * 設定或移除指定資料夾的標籤（`tag == null` 時立即移除鍵值）。
     */
    fun setTag(folderPath: String, tag: FolderTag?) {
        prefs.edit {
            if (tag == null) {
                remove(folderPath)
            } else {
                putString(folderPath, tag.name)
            }
        }
    }

    /**
     * 單次交易批次移除多個已失效的資料夾標籤鍵值。
     */
    fun removeTags(folderPaths: Collection<String>) {
        if (folderPaths.isEmpty()) return
        prefs.edit {
            for (path in folderPaths) {
                remove(path)
            }
        }
    }

    private companion object {
        const val PREFS_NAME = "my_image_app_folder_tags"
    }
}
