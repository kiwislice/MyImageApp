package com.example.myimageapp.data

import android.content.Context
import androidx.core.content.edit
import com.example.myimageapp.domain.FastScrollCalculator

/**
 * 使用 Android 內建 SharedPreferences 持久化儲存快速捲軸觸發門檻設定，避免引入額外依賴。
 */
class FastScrollPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * 讀取已儲存的甩動速度門檻（dp/sec），若尚未設定則回傳預設值 `2000f`。
     */
    fun getFlingThresholdDpPerSec(): Float {
        val raw = prefs.getFloat(
            KEY_FLING_THRESHOLD_DP,
            FastScrollCalculator.DEFAULT_FLING_THRESHOLD_DP_PER_SEC
        )
        return FastScrollCalculator.clampThresholdDpPerSec(raw)
    }

    /**
     * 儲存並立即套用新的甩動速度門檻（dp/sec），回傳夾限後的實際儲存值。
     */
    fun setFlingThresholdDpPerSec(value: Float): Float {
        val clamped = FastScrollCalculator.clampThresholdDpPerSec(value)
        prefs.edit { putFloat(KEY_FLING_THRESHOLD_DP, clamped) }
        return clamped
    }

    /**
     * 將甩動速度門檻重設為預設值 `2000f`。
     */
    fun resetFlingThresholdDpPerSec(): Float {
        return setFlingThresholdDpPerSec(FastScrollCalculator.DEFAULT_FLING_THRESHOLD_DP_PER_SEC)
    }

    private companion object {
        const val PREFS_NAME = "my_image_app_prefs"
        const val KEY_FLING_THRESHOLD_DP = "fast_scroll_fling_threshold_dp"
    }
}
