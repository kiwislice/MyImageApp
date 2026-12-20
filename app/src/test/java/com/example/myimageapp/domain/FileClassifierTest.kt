package com.example.myimageapp.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * [FileClassifier] 純 JVM 單元測試，驗證圖片格式（含 JFIF、WebP、GIF）判定與副檔名擷取規則。
 */
class FileClassifierTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `支援的圖片副檔名忽略大小寫皆應判定為圖片`() {
        val imageNames = listOf(
            "photo.jpg",
            "PHOTO.JPG",
            "vacation.jpeg",
            "Memory.JpEg",
            "download.jfif",
            "DOWNLOAD.JFIF",
            "MixedCase.JfIf",
            "graphic.png",
            "ICON.PNG",
            "banner.webp",
            "Banner.WebP",
            "anim.gif",
            "FUNNY.GIF",
            "file.with.dots.jfif"
        )

        for (name in imageNames) {
            assertTrue("預期應判定為圖片：$name", FileClassifier.isImageFileName(name))
        }
    }

    @Test
    fun `非圖片或無副檔名檔案皆不應判定為圖片`() {
        val nonImageNames = listOf(
            "readme.txt",
            "document.pdf",
            "movie.mp4",
            "README",
            ".nomedia",
            ".jpg",
            ".jfif",
            "trailing."
        )

        for (name in nonImageNames) {
            assertFalse("預期不應判定為圖片：$name", FileClassifier.isImageFileName(name))
        }
    }

    @Test
    fun `extractDisplayExtension 應正確回傳大寫副檔名或 FILE`() {
        assertEquals("TXT", FileClassifier.extractDisplayExtension("notes.txt"))
        assertEquals("PDF", FileClassifier.extractDisplayExtension("Report.Pdf"))
        assertEquals("GZ", FileClassifier.extractDisplayExtension("backup.tar.gz"))
        assertEquals("FILE", FileClassifier.extractDisplayExtension("README"))
        assertEquals("FILE", FileClassifier.extractDisplayExtension(".nomedia"))
        assertEquals("FILE", FileClassifier.extractDisplayExtension("invalid."))
    }

    @Test
    fun `classify 應正確區分資料夾、圖片與其他檔案`() {
        val folder = tempFolder.newFolder("Albums")
        val pngImage = tempFolder.newFile("sample.png")
        val jfifImage = tempFolder.newFile("sample.JFIF")
        val webpImage = tempFolder.newFile("sample.webp")
        val gifImage = tempFolder.newFile("sample.GIF")
        val document = tempFolder.newFile("memo.txt")

        assertEquals(MediaEntryType.FOLDER, FileClassifier.classify(folder))
        assertEquals(MediaEntryType.IMAGE, FileClassifier.classify(pngImage))
        assertEquals(MediaEntryType.IMAGE, FileClassifier.classify(jfifImage))
        assertEquals(MediaEntryType.IMAGE, FileClassifier.classify(webpImage))
        assertEquals(MediaEntryType.IMAGE, FileClassifier.classify(gifImage))
        assertEquals(MediaEntryType.OTHER_FILE, FileClassifier.classify(document))
    }
}
