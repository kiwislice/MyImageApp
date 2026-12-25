package com.example.myimageapp.domain

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 純 Kotlin 快速捲軸比例、目標索引、速度門檻與進度文字計算工具（不依賴 Android API，方便執行 JVM 單元測試）。
 */
object FastScrollCalculator {
    /** 快速捲軸甩動速度門檻下限（dp/sec）。 */
    const val MIN_FLING_THRESHOLD_DP_PER_SEC = 500f

    /** 快速捲軸甩動速度門檻上限（dp/sec）。 */
    const val MAX_FLING_THRESHOLD_DP_PER_SEC = 10000f

    /** 快速捲軸預設甩動速度門檻（dp/sec）。 */
    const val DEFAULT_FLING_THRESHOLD_DP_PER_SEC = 2000f

    /** 靈敏度設定滑桿步進單位（dp/sec）。 */
    const val FLING_THRESHOLD_STEP_DP_PER_SEC = 100f

    /** 連續拖曳速度門檻相對於甩動門檻的比例。 */
    const val DRAG_THRESHOLD_RATIO = 0.75f

    /**
     * 將甩動門檻夾限於合法範圍 [500f..10000f]，若為 NaN 則回傳預設值 `2000f`。
     */
    fun clampThresholdDpPerSec(value: Float): Float {
        if (value.isNaN()) return DEFAULT_FLING_THRESHOLD_DP_PER_SEC
        return value.coerceIn(MIN_FLING_THRESHOLD_DP_PER_SEC, MAX_FLING_THRESHOLD_DP_PER_SEC)
    }

    /**
     * 計算與甩動門檻連動的連續拖曳顯示門檻（`flingThresholdDpPerSec * 0.75f`）。
     */
    fun calculateDragThresholdDpPerSec(flingThresholdDpPerSec: Float): Float {
        return clampThresholdDpPerSec(flingThresholdDpPerSec) * DRAG_THRESHOLD_RATIO
    }

    /**
     * 判斷離手甩動速度（dp/sec）是否足以喚出懸浮快速捲軸。
     */
    fun shouldShowForFling(
        velocityDpPerSec: Float,
        flingThresholdDpPerSec: Float
    ): Boolean {
        if (velocityDpPerSec.isNaN()) return false
        return abs(velocityDpPerSec) >= clampThresholdDpPerSec(flingThresholdDpPerSec)
    }

    /**
     * 判斷連續拖曳速度（dp/sec）是否足以喚出懸浮快速捲軸。
     */
    fun shouldShowForDrag(
        dragVelocityDpPerSec: Float,
        flingThresholdDpPerSec: Float
    ): Boolean {
        if (dragVelocityDpPerSec.isNaN()) return false
        return abs(dragVelocityDpPerSec) >= calculateDragThresholdDpPerSec(flingThresholdDpPerSec)
    }

    /**
     * 依據目前列表狀態計算捲軸把手的相對位置比例（0f..1f）。
     * - 項目總數 <= 1 時固定回傳 `0f`。
     * - 已捲動至最底（無法再向下捲動但可向上捲動）時固定回傳 `1f`，確保把手貼合底部。
     * - 其餘情況以 `firstVisibleIndex / (totalItems - 1)` 線性映射並夾限於 `0f..1f`。
     */
    fun calculateThumbFraction(
        firstVisibleIndex: Int,
        totalItems: Int,
        canScrollForward: Boolean,
        canScrollBackward: Boolean
    ): Float {
        if (totalItems <= 1) return 0f
        if (!canScrollForward && canScrollBackward) return 1f
        return (firstVisibleIndex.toFloat() / (totalItems - 1).toFloat()).coerceIn(0f, 1f)
    }

    /**
     * 依據使用者拖曳比例（0f..1f）線性對應並四捨五入至目標項目索引（0..(totalItems - 1)）。
     */
    fun calculateTargetIndex(
        dragFraction: Float,
        totalItems: Int
    ): Int {
        if (totalItems <= 0) return 0
        val clampedFraction = dragFraction.coerceIn(0f, 1f)
        return (clampedFraction * (totalItems - 1)).roundToInt().coerceIn(0, totalItems - 1)
    }

    /**
     * 將 0-based 索引格式化為 1-based 進度文字（例如 `"25 / 80"`）；無項目時回傳空字串。
     */
    fun formatPositionText(
        currentIndex: Int,
        totalItems: Int
    ): String {
        if (totalItems <= 0) return ""
        val displayPosition = (currentIndex + 1).coerceIn(1, totalItems)
        return "$displayPosition / $totalItems"
    }
}
