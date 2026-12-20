package com.example.myimageapp.domain

import org.junit.Assert.assertEquals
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
}
