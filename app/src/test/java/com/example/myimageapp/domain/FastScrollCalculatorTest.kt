package com.example.myimageapp.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [FastScrollCalculator] 純 JVM 單元測試，涵蓋捲軸比例、目標索引對應與進度文字格式化邊界情境。
 */
class FastScrollCalculatorTest {

    @Test
    fun `calculateThumbFraction 項目數為 0 或 1 時應回傳 0f`() {
        assertEquals(
            0f,
            FastScrollCalculator.calculateThumbFraction(
                firstVisibleIndex = 0,
                totalItems = 0,
                canScrollForward = false,
                canScrollBackward = false
            ),
            0.0001f
        )
        assertEquals(
            0f,
            FastScrollCalculator.calculateThumbFraction(
                firstVisibleIndex = 0,
                totalItems = 1,
                canScrollForward = false,
                canScrollBackward = false
            ),
            0.0001f
        )
    }

    @Test
    fun `calculateThumbFraction 位於頂部與中間位置應正確線性映射`() {
        assertEquals(
            0f,
            FastScrollCalculator.calculateThumbFraction(
                firstVisibleIndex = 0,
                totalItems = 80,
                canScrollForward = true,
                canScrollBackward = false
            ),
            0.0001f
        )

        assertEquals(
            0.5f,
            FastScrollCalculator.calculateThumbFraction(
                firstVisibleIndex = 50,
                totalItems = 101,
                canScrollForward = true,
                canScrollBackward = true
            ),
            0.0001f
        )
    }

    @Test
    fun `calculateThumbFraction 已滑至最底時應回傳 1f 確保把手貼合底部`() {
        // 即使最後一屏的 firstVisibleIndex 尚未到達 totalItems - 1，只要已到底部即應回傳 1f
        assertEquals(
            1f,
            FastScrollCalculator.calculateThumbFraction(
                firstVisibleIndex = 65,
                totalItems = 80,
                canScrollForward = false,
                canScrollBackward = true
            ),
            0.0001f
        )
    }

    @Test
    fun `calculateThumbFraction 索引超界時應夾限於 0f 至 1f`() {
        assertEquals(
            0f,
            FastScrollCalculator.calculateThumbFraction(
                firstVisibleIndex = -5,
                totalItems = 50,
                canScrollForward = true,
                canScrollBackward = false
            ),
            0.0001f
        )
        assertEquals(
            1f,
            FastScrollCalculator.calculateThumbFraction(
                firstVisibleIndex = 120,
                totalItems = 50,
                canScrollForward = true,
                canScrollBackward = true
            ),
            0.0001f
        )
    }

    @Test
    fun `calculateTargetIndex 應正確處理邊界值與四捨五入`() {
        assertEquals(0, FastScrollCalculator.calculateTargetIndex(0.5f, 0))
        assertEquals(0, FastScrollCalculator.calculateTargetIndex(0.5f, 1))
        assertEquals(0, FastScrollCalculator.calculateTargetIndex(0f, 80))
        assertEquals(79, FastScrollCalculator.calculateTargetIndex(1f, 80))
        assertEquals(40, FastScrollCalculator.calculateTargetIndex(0.5f, 81))
        // 0.5 * 79 = 39.5 -> 四捨五入應為 40
        assertEquals(40, FastScrollCalculator.calculateTargetIndex(0.5f, 80))
        // 超出 [0f, 1f] 範圍應正確夾限
        assertEquals(0, FastScrollCalculator.calculateTargetIndex(-0.3f, 80))
        assertEquals(79, FastScrollCalculator.calculateTargetIndex(1.8f, 80))
    }

    @Test
    fun `formatPositionText 應正確輸出 1-based 進度文字並處理邊界值`() {
        assertEquals("", FastScrollCalculator.formatPositionText(0, 0))
        assertEquals("", FastScrollCalculator.formatPositionText(3, -1))
        assertEquals("1 / 1", FastScrollCalculator.formatPositionText(0, 1))
        assertEquals("1 / 80", FastScrollCalculator.formatPositionText(0, 80))
        assertEquals("25 / 80", FastScrollCalculator.formatPositionText(24, 80))
        assertEquals("80 / 80", FastScrollCalculator.formatPositionText(79, 80))
        // 超界索引應夾限至 1..totalItems
        assertEquals("1 / 29", FastScrollCalculator.formatPositionText(-2, 29))
        assertEquals("29 / 29", FastScrollCalculator.formatPositionText(99, 29))
    }

    @Test
    fun `clampThresholdDpPerSec 應將數值夾限於 500 至 10000 並處理 NaN`() {
        assertEquals(500f, FastScrollCalculator.clampThresholdDpPerSec(100f), 0.0001f)
        assertEquals(500f, FastScrollCalculator.clampThresholdDpPerSec(-200f), 0.0001f)
        assertEquals(1800f, FastScrollCalculator.clampThresholdDpPerSec(1800f), 0.0001f)
        assertEquals(8000f, FastScrollCalculator.clampThresholdDpPerSec(8000f), 0.0001f)
        assertEquals(10000f, FastScrollCalculator.clampThresholdDpPerSec(10000f), 0.0001f)
        assertEquals(10000f, FastScrollCalculator.clampThresholdDpPerSec(12000f), 0.0001f)
        assertEquals(
            FastScrollCalculator.DEFAULT_FLING_THRESHOLD_DP_PER_SEC,
            FastScrollCalculator.clampThresholdDpPerSec(Float.NaN),
            0.0001f
        )
    }

    @Test
    fun `shouldShowForFling 應依甩動門檻與絕對值正確判斷`() {
        // 預設 2000 dp/s：慢速不顯示，達門檻與快甩（含負值上滑）皆顯示
        assertFalse(FastScrollCalculator.shouldShowForFling(0f, 2000f))
        assertFalse(FastScrollCalculator.shouldShowForFling(1999.9f, 2000f))
        assertFalse(FastScrollCalculator.shouldShowForFling(-1200f, 2000f))
        assertTrue(FastScrollCalculator.shouldShowForFling(2000f, 2000f))
        assertTrue(FastScrollCalculator.shouldShowForFling(-2500f, 2000f))
        assertFalse(FastScrollCalculator.shouldShowForFling(Float.NaN, 2000f))

        // 高門檻 8000 dp/s 有效判斷
        assertFalse(FastScrollCalculator.shouldShowForFling(7999f, 8000f))
        assertTrue(FastScrollCalculator.shouldShowForFling(8000f, 8000f))

        // 門檻超界應自動夾限於 500..10000 後再判斷
        assertFalse(FastScrollCalculator.shouldShowForFling(499f, 100f))
        assertTrue(FastScrollCalculator.shouldShowForFling(500f, 100f))
        assertFalse(FastScrollCalculator.shouldShowForFling(9999f, 12000f))
        assertTrue(FastScrollCalculator.shouldShowForFling(10000f, 12000f))
    }

    @Test
    fun `shouldShowForDrag 應連動為甩動門檻的百分之七十五`() {
        // 門檻 2000 -> 拖曳門檻 1500
        assertEquals(1500f, FastScrollCalculator.calculateDragThresholdDpPerSec(2000f), 0.0001f)
        assertFalse(FastScrollCalculator.shouldShowForDrag(1499f, 2000f))
        assertTrue(FastScrollCalculator.shouldShowForDrag(1500f, 2000f))
        assertTrue(FastScrollCalculator.shouldShowForDrag(-1600f, 2000f))
        assertFalse(FastScrollCalculator.shouldShowForDrag(Float.NaN, 2000f))

        // 門檻 1000 -> 拖曳門檻 750
        assertEquals(750f, FastScrollCalculator.calculateDragThresholdDpPerSec(1000f), 0.0001f)
        assertFalse(FastScrollCalculator.shouldShowForDrag(749f, 1000f))
        assertTrue(FastScrollCalculator.shouldShowForDrag(750f, 1000f))

        // 上限 10000（及超界 12000）-> 拖曳門檻 7500
        assertEquals(7500f, FastScrollCalculator.calculateDragThresholdDpPerSec(10000f), 0.0001f)
        assertEquals(7500f, FastScrollCalculator.calculateDragThresholdDpPerSec(12000f), 0.0001f)
        assertFalse(FastScrollCalculator.shouldShowForDrag(7499f, 10000f))
        assertTrue(FastScrollCalculator.shouldShowForDrag(7500f, 10000f))
    }
}
