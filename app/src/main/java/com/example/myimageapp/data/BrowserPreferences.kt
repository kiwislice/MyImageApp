package com.example.myimageapp.data

import android.content.Context
import androidx.core.content.edit
import com.example.myimageapp.domain.GridSortMode
import com.example.myimageapp.domain.parseGridSortModeOrDefault

/**
 * 使用既有 SharedPreferences（`my_image_app_prefs`）持久化 3 欄格狀排序狀態。
 */
class BrowserPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * 讀取已儲存的格狀排序方式；未設定或解析失敗時安全回退為 [GridSortMode.NAME]。
     */
    fun getGridSortMode(): GridSortMode {
        val raw = prefs.getString(KEY_GRID_SORT_MODE, null)
        return parseGridSortModeOrDefault(raw)
    }

    /**
     * 立即儲存新的格狀排序方式。
     */
    fun setGridSortMode(mode: GridSortMode) {
        prefs.edit { putString(KEY_GRID_SORT_MODE, mode.name) }
    }

    private companion object {
        const val PREFS_NAME = "my_image_app_prefs"
        const val KEY_GRID_SORT_MODE = "grid_sort_mode"
    }
}
