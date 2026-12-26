package com.example.myimageapp.domain

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.random.Random

/**
 * [DirectoryScanner]、版面模式切換、分組排序與第二層四宮格封面解析規則的純 JVM 單元測試。
 */
class DirectoryScannerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `排序規則應為資料夾優先且各自依檔名升冪忽略大小寫`() {
        val root = tempFolder.root
        val dirZ = File(root, "zFolder").apply { mkdir() }
        val dirA = File(root, "aFolder").apply { mkdir() }
        val dirB = File(root, "BFolder").apply { mkdir() }
        val fileC = File(root, "c_image.png").apply { createNewFile() }
        val fileA = File(root, "alpha.txt").apply { createNewFile() }
        val fileB = File(root, "Beta.jpg").apply { createNewFile() }

        val scanner = DirectoryScanner()
        val sorted = scanner.sortFiles(listOf(fileC, dirZ, fileA, dirB, fileB, dirA))

        assertEquals(
            listOf("aFolder", "BFolder", "zFolder", "alpha.txt", "Beta.jpg", "c_image.png"),
            sorted.map { it.name }
        )
    }

    @Test
    fun `findFolderCoverImage 應忽略非圖片檔並回傳檔名升冪的第一張圖片`() {
        val folder = tempFolder.newFolder("MultiPhotos")
        File(folder, "00_note.txt").createNewFile()
        File(folder, "c_third.gif").createNewFile()
        File(folder, "B_second.png").createNewFile()
        val expectedCover = File(folder, "a_first.jpg").apply { createNewFile() }

        val scanner = DirectoryScanner()
        val cover = scanner.findFolderCoverImage(folder)

        assertNotNull(cover)
        assertEquals(expectedCover.absolutePath, cover?.absolutePath)
    }

    @Test
    fun `findFolderCoverImage 應忽略大小寫正確選出第一張圖片`() {
        val folder = tempFolder.newFolder("CaseInsensitive")
        File(folder, "a_lower.png").createNewFile()
        File(folder, "Z_upper.jpg").createNewFile()

        val scanner = DirectoryScanner()
        val cover = scanner.findFolderCoverImage(folder)

        assertEquals("a_lower.png", cover?.name)
    }

    @Test
    fun `findFolderCoverImage 僅檢查第一層不應遞迴子資料夾圖片`() {
        val folder = tempFolder.newFolder("NestedOnly")
        val subFolder = File(folder, "DeepSub").apply { mkdir() }
        File(subFolder, "deep_photo.jpg").createNewFile()

        val scanner = DirectoryScanner()
        assertNull(scanner.findFolderCoverImage(folder))
    }

    @Test
    fun `空資料夾與僅含非圖片檔資料夾的封面皆應為 null`() {
        val emptyFolder = tempFolder.newFolder("Empty")
        val nonImageFolder = tempFolder.newFolder("DocsOnly")
        File(nonImageFolder, "manual.pdf").createNewFile()
        File(nonImageFolder, "readme.txt").createNewFile()

        val scanner = DirectoryScanner()
        assertNull(scanner.findFolderCoverImage(emptyFolder))
        assertNull(scanner.findFolderCoverImage(nonImageFolder))
    }

    @Test
    fun `resolveFolderCover_第一層直接有圖應回傳 Single`() {
        val folder = tempFolder.newFolder("DirectCover")
        File(folder, "00_readme.txt").createNewFile()
        File(folder, "b_second.png").createNewFile()
        val expectedFirst = File(folder, "A_first.JFIF").apply { createNewFile() }
        // 即使也有含圖的第二層子資料夾，仍應優先回傳第一層單張封面
        val sub = File(folder, "Sub01").apply { mkdir() }
        File(sub, "sub_img.jpg").createNewFile()

        val scanner = DirectoryScanner()
        val cover = scanner.resolveFolderCover(folder)

        assertEquals(FolderCover.Single(expectedFirst.absolutePath), cover)
    }

    @Test
    fun `resolveFolderCover_第一層無圖且第二層有5個子資料夾應依名稱取前4個回傳 QuadGrid`() {
        val folder = tempFolder.newFolder("QuadFiveSubs")
        // 刻意打亂建立順序與大小寫，驗證依名稱升冪（忽略大小寫）取前 4 個
        val sub5 = File(folder, "e_sub5").apply { mkdir() }
        val sub2 = File(folder, "B_sub2_empty").apply { mkdir() }
        val sub4 = File(folder, "D_sub4").apply { mkdir() }
        val sub1 = File(folder, "a_sub1").apply { mkdir() }
        val sub3 = File(folder, "c_sub3").apply { mkdir() }

        // sub1 有多張圖 -> 取第一張
        File(sub1, "z_other.png").createNewFile()
        val img1 = File(sub1, "a_cover1.jpg").apply { createNewFile() }
        // sub2 僅有非圖片檔 -> 槽位應為 null
        File(sub2, "notes.txt").createNewFile()
        // sub3 有 JFIF 圖
        val img3 = File(sub3, "photo3.jfif").apply { createNewFile() }
        // sub4 有 WebP 圖
        val img4 = File(sub4, "photo4.webp").apply { createNewFile() }
        // sub5 排第 5 -> 不應納入四宮格
        File(sub5, "photo5.jpg").createNewFile()

        val scanner = DirectoryScanner()
        val cover = scanner.resolveFolderCover(folder)

        assertEquals(
            FolderCover.QuadGrid(
                listOf(
                    img1.absolutePath,
                    null,
                    img3.absolutePath,
                    img4.absolutePath
                )
            ),
            cover
        )
    }

    @Test
    fun `resolveFolderCover_第二層僅有2個子資料夾且其中1個有圖應補齊長度4的 QuadGrid`() {
        val folder = tempFolder.newFolder("QuadTwoSubs")
        val subA = File(folder, "Sub_A_Empty").apply { mkdir() }
        val subB = File(folder, "Sub_B_HasImg").apply { mkdir() }
        File(subA, "doc.pdf").createNewFile()
        val imgB = File(subB, "cover_b.gif").apply { createNewFile() }

        val scanner = DirectoryScanner()
        val cover = scanner.resolveFolderCover(folder)

        assertTrue(cover is FolderCover.QuadGrid)
        val quad = cover as FolderCover.QuadGrid
        assertEquals(4, quad.slots.size)
        assertEquals(listOf(null, imgB.absolutePath, null, null), quad.slots)
    }

    @Test
    fun `resolveFolderCover_空資料夾與僅第三層有圖皆應回傳 None`() {
        val emptyFolder = tempFolder.newFolder("TrulyEmpty")
        val deepOnlyFolder = tempFolder.newFolder("DeepThirdLevelOnly")
        val secondLevel = File(deepOnlyFolder, "Level2").apply { mkdir() }
        val thirdLevel = File(secondLevel, "Level3").apply { mkdir() }
        File(thirdLevel, "deep_image.jpg").createNewFile()

        val scanner = DirectoryScanner()
        assertEquals(FolderCover.None, scanner.resolveFolderCover(emptyFolder))
        assertEquals(FolderCover.None, scanner.resolveFolderCover(deepOnlyFolder))
    }

    @Test
    fun `情況A_第一層無圖片時應採用 GRID 模式並正確排序`() = runTest {
        val root = tempFolder.root
        val withCover = File(root, "01_WithCover").apply { mkdir() }
        val coverImg = File(withCover, "01_cover.jpg").apply { createNewFile() }
        File(withCover, "02_other.png").createNewFile()

        File(root, "02_Empty").apply { mkdir() }
        File(root, "notes.txt").createNewFile()
        File(root, "README").createNewFile()

        val scanner = DirectoryScanner(ioDispatcher = StandardTestDispatcher(testScheduler))
        val result = scanner.scanDirectory(root)

        assertTrue(result is DirectoryScanResult.Success)
        val success = result as DirectoryScanResult.Success
        assertEquals(DirectoryLayoutMode.GRID, success.layoutMode)

        val items = success.items
        assertEquals(
            listOf("01_WithCover", "02_Empty", "notes.txt", "README"),
            items.map { it.name }
        )

        assertEquals(MediaEntryType.FOLDER, items[0].type)
        assertEquals(FolderCover.Single(coverImg.absolutePath), scanner.resolveFolderCover(withCover))

        assertEquals(MediaEntryType.FOLDER, items[1].type)
        assertEquals(FolderCover.None, scanner.resolveFolderCover(File(root, "02_Empty")))

        assertEquals(MediaEntryType.OTHER_FILE, items[2].type)
        assertEquals("TXT", items[2].displayExtension)

        assertEquals(MediaEntryType.OTHER_FILE, items[3].type)
        assertEquals("FILE", items[3].displayExtension)
    }

    @Test
    fun `情況B_第一層含至少一張圖片時應切換為 SINGLE_COLUMN_STREAM 並依資料夾_非圖片_圖片分組排序`() = runTest {
        val root = tempFolder.root
        // 刻意交錯檔名首字母，驗證圖片不會因開頭為 a 而排在非圖片檔前面
        File(root, "z_folder").apply { mkdir() }
        File(root, "A_folder").apply { mkdir() }
        File(root, "z_doc.txt").createNewFile()
        File(root, "B_report.pdf").createNewFile()
        File(root, "README").createNewFile()
        File(root, "a_first_photo.jpg").createNewFile()
        File(root, "C_third_photo.WEBP").createNewFile()
        File(root, "b_second_photo.png").createNewFile()

        val scanner = DirectoryScanner(ioDispatcher = StandardTestDispatcher(testScheduler))
        val result = scanner.scanDirectory(root)

        assertTrue(result is DirectoryScanResult.Success)
        val success = result as DirectoryScanResult.Success
        assertEquals(DirectoryLayoutMode.SINGLE_COLUMN_STREAM, success.layoutMode)

        assertEquals(
            listOf(
                "A_folder",
                "z_folder",
                "B_report.pdf",
                "README",
                "z_doc.txt",
                "a_first_photo.jpg",
                "b_second_photo.png",
                "C_third_photo.WEBP"
            ),
            success.items.map { it.name }
        )
        assertEquals(
            listOf(
                MediaEntryType.FOLDER,
                MediaEntryType.FOLDER,
                MediaEntryType.OTHER_FILE,
                MediaEntryType.OTHER_FILE,
                MediaEntryType.OTHER_FILE,
                MediaEntryType.IMAGE,
                MediaEntryType.IMAGE,
                MediaEntryType.IMAGE
            ),
            success.items.map { it.type }
        )
    }

    @Test
    fun `僅子資料夾含圖片而目前第一層無圖片時仍應維持 GRID 模式`() = runTest {
        val root = tempFolder.root
        val nested = File(root, "AlbumSub").apply { mkdir() }
        val photo = File(nested, "photo.jpg").apply { createNewFile() }

        val scanner = DirectoryScanner(ioDispatcher = StandardTestDispatcher(testScheduler))
        val result = scanner.scanDirectory(root) as DirectoryScanResult.Success

        assertEquals(DirectoryLayoutMode.GRID, result.layoutMode)
        assertEquals(1, result.items.size)
        assertEquals(FolderCover.Single(photo.absolutePath), scanner.resolveFolderCover(nested))
    }

    @Test
    fun `determineLayoutModeFromItems 與 sortItemsForLayout 應正確區分雙模式`() {
        val scanner = DirectoryScanner()

        val noImageItems = listOf(
            BrowserItem("b.txt", "/b.txt", MediaEntryType.OTHER_FILE, displayExtension = "TXT"),
            BrowserItem("DirB", "/DirB", MediaEntryType.FOLDER),
            BrowserItem("a.pdf", "/a.pdf", MediaEntryType.OTHER_FILE, displayExtension = "PDF"),
            BrowserItem("dirA", "/dirA", MediaEntryType.FOLDER)
        )
        assertEquals(DirectoryLayoutMode.GRID, scanner.determineLayoutModeFromItems(noImageItems))
        assertEquals(
            listOf("dirA", "DirB", "a.pdf", "b.txt"),
            scanner.sortItemsForLayout(noImageItems, DirectoryLayoutMode.GRID).map { it.name }
        )

        val withImageItems = noImageItems + listOf(
            BrowserItem("01_img.gif", "/01_img.gif", MediaEntryType.IMAGE),
            BrowserItem("00_img.JPG", "/00_img.JPG", MediaEntryType.IMAGE)
        )
        assertEquals(
            DirectoryLayoutMode.SINGLE_COLUMN_STREAM,
            scanner.determineLayoutModeFromItems(withImageItems)
        )
        assertEquals(
            listOf("dirA", "DirB", "a.pdf", "b.txt", "00_img.JPG", "01_img.gif"),
            scanner.sortItemsForLayout(withImageItems, DirectoryLayoutMode.SINGLE_COLUMN_STREAM)
                .map { it.name }
        )
    }

    @Test
    fun `JFIF 檔應可被選為資料夾封面並觸發單欄瀏覽模式`() = runTest {
        val root = tempFolder.root
        val jfifFolder = File(root, "01_JfifAlbum").apply { mkdir() }
        val expectedCover = File(jfifFolder, "a_cover.JFIF").apply { createNewFile() }
        File(jfifFolder, "b_second.jpg").createNewFile()

        val scanner = DirectoryScanner(ioDispatcher = StandardTestDispatcher(testScheduler))

        // 上層無圖片 -> 應維持 GRID 模式，且子資料夾封面應正確選取 a_cover.JFIF
        val parentResult = scanner.scanDirectory(root) as DirectoryScanResult.Success
        assertEquals(DirectoryLayoutMode.GRID, parentResult.layoutMode)
        assertEquals(FolderCover.Single(expectedCover.absolutePath), scanner.resolveFolderCover(jfifFolder))

        // 進入 01_JfifAlbum（僅含 JFIF 與 JPG）-> 應切換為 SINGLE_COLUMN_STREAM 模式且排序正確
        val childResult = scanner.scanDirectory(jfifFolder) as DirectoryScanResult.Success
        assertEquals(DirectoryLayoutMode.SINGLE_COLUMN_STREAM, childResult.layoutMode)
        assertEquals(listOf("a_cover.JFIF", "b_second.jpg"), childResult.items.map { it.name })
        assertTrue(childResult.items.all { it.type == MediaEntryType.IMAGE })
    }

    @Test
    fun `僅含單一 JFIF 圖片與非圖片檔時應切換為 SINGLE_COLUMN_STREAM 並正確分組`() = runTest {
        val folder = tempFolder.newFolder("SingleJfif")
        File(folder, "z_notes.txt").createNewFile()
        File(folder, "a_only.jfif").createNewFile()

        val scanner = DirectoryScanner(ioDispatcher = StandardTestDispatcher(testScheduler))
        val result = scanner.scanDirectory(folder) as DirectoryScanResult.Success

        assertEquals(DirectoryLayoutMode.SINGLE_COLUMN_STREAM, result.layoutMode)
        assertEquals(listOf("z_notes.txt", "a_only.jfif"), result.items.map { it.name })
        assertEquals(
            listOf(MediaEntryType.OTHER_FILE, MediaEntryType.IMAGE),
            result.items.map { it.type }
        )
    }

    @Test
    fun `空目錄應回傳 GRID 模式與空清單`() = runTest {
        val emptyDir = tempFolder.newFolder("CompletelyEmpty")
        val scanner = DirectoryScanner(ioDispatcher = StandardTestDispatcher(testScheduler))

        val result = scanner.scanDirectory(emptyDir) as DirectoryScanResult.Success
        assertEquals(DirectoryLayoutMode.GRID, result.layoutMode)
        assertTrue(result.items.isEmpty())
    }

    @Test
    fun `掃描不存在的目錄應回傳 Error`() = runTest {
        val missingDir = File(tempFolder.root, "does_not_exist")
        val scanner = DirectoryScanner(ioDispatcher = StandardTestDispatcher(testScheduler))

        val result = scanner.scanDirectory(missingDir)
        assertTrue(result is DirectoryScanResult.Error)
    }

    @Test
    fun `shuffleImagesPreservingGroups 僅應打亂圖片群組並維持資料夾與非圖片檔置頂升冪排序`() {
        val original = listOf(
            BrowserItem("z_file.txt", "/z_file.txt", MediaEntryType.OTHER_FILE, displayExtension = "TXT"),
            BrowserItem("img_03.jpg", "/img_03.jpg", MediaEntryType.IMAGE),
            BrowserItem("DirB", "/DirB", MediaEntryType.FOLDER),
            BrowserItem("img_01.jpg", "/img_01.jpg", MediaEntryType.IMAGE),
            BrowserItem("a_file.pdf", "/a_file.pdf", MediaEntryType.OTHER_FILE, displayExtension = "PDF"),
            BrowserItem("dirA", "/dirA", MediaEntryType.FOLDER),
            BrowserItem("img_02.jpg", "/img_02.jpg", MediaEntryType.IMAGE),
            BrowserItem("img_04.jpg", "/img_04.jpg", MediaEntryType.IMAGE),
            BrowserItem("img_05.jpg", "/img_05.jpg", MediaEntryType.IMAGE),
            BrowserItem("img_06.jpg", "/img_06.jpg", MediaEntryType.IMAGE)
        )

        val shuffled = shuffleImagesPreservingGroups(original, Random(42))

        // 前 4 項必須固定為「資料夾（升冪） -> 非圖片檔（升冪）」，絕不穿插圖片
        assertEquals(
            listOf("dirA", "DirB", "a_file.pdf", "z_file.txt"),
            shuffled.take(4).map { it.name }
        )
        assertEquals(
            listOf(
                MediaEntryType.FOLDER,
                MediaEntryType.FOLDER,
                MediaEntryType.OTHER_FILE,
                MediaEntryType.OTHER_FILE
            ),
            shuffled.take(4).map { it.type }
        )

        // 後 6 項必須皆為圖片、集合完整不遺漏，且順序確實已被打亂
        val originalImages = listOf(
            "img_01.jpg", "img_02.jpg", "img_03.jpg",
            "img_04.jpg", "img_05.jpg", "img_06.jpg"
        )
        val shuffledImages = shuffled.drop(4)
        assertTrue(shuffledImages.all { it.type == MediaEntryType.IMAGE })
        assertEquals(originalImages.toSet(), shuffledImages.map { it.name }.toSet())
        assertTrue(
            "使用固定種子洗牌後圖片順序應不同於升冪排序",
            shuffledImages.map { it.name } != originalImages
        )

        // 透過 SingleColumnBrowserItemComparator 應可完整恢復名稱升冪排序
        val restored = shuffled.sortedWith(SingleColumnBrowserItemComparator)
        assertEquals(
            listOf("dirA", "DirB", "a_file.pdf", "z_file.txt") + originalImages,
            restored.map { it.name }
        )
    }

    @Test
    fun `shuffleImagesPreservingGroups 面對空清單、無圖片或單張圖片應安全回傳`() {
        assertEquals(emptyList<BrowserItem>(), shuffleImagesPreservingGroups(emptyList(), Random(1)))

        val noImageItems = listOf(
            BrowserItem("b.txt", "/b.txt", MediaEntryType.OTHER_FILE, displayExtension = "TXT"),
            BrowserItem("Folder", "/Folder", MediaEntryType.FOLDER),
            BrowserItem("a.txt", "/a.txt", MediaEntryType.OTHER_FILE, displayExtension = "TXT")
        )
        assertEquals(
            listOf("Folder", "a.txt", "b.txt"),
            shuffleImagesPreservingGroups(noImageItems, Random(1)).map { it.name }
        )

        val singleImageItems = noImageItems + BrowserItem("only.png", "/only.png", MediaEntryType.IMAGE)
        assertEquals(
            listOf("Folder", "a.txt", "b.txt", "only.png"),
            shuffleImagesPreservingGroups(singleImageItems, Random(1)).map { it.name }
        )
    }

    @Test
    fun `sortGridItems 應依異動時間順逆排與名稱升冪排序且資料夾永遠優先於非圖片檔`() {
        val items = listOf(
            // 非圖片檔即使擁有最新時間戳，仍必須排在所有資料夾後面
            BrowserItem(
                name = "newest_doc.pdf",
                path = "/newest_doc.pdf",
                type = MediaEntryType.OTHER_FILE,
                displayExtension = "PDF",
                lastModifiedMillis = 9_000_000_000_000L
            ),
            BrowserItem(
                name = "old_note.txt",
                path = "/old_note.txt",
                type = MediaEntryType.OTHER_FILE,
                displayExtension = "TXT",
                lastModifiedMillis = 1_000L
            ),
            BrowserItem(
                name = "same_time_b.txt",
                path = "/same_time_b.txt",
                type = MediaEntryType.OTHER_FILE,
                displayExtension = "TXT",
                lastModifiedMillis = 5_000L
            ),
            BrowserItem(
                name = "Same_time_a.txt",
                path = "/Same_time_a.txt",
                type = MediaEntryType.OTHER_FILE,
                displayExtension = "TXT",
                lastModifiedMillis = 5_000L
            ),
            // 資料夾包含大跨度 Long 時間戳與相同時間戳，驗證 compareTo 無溢位與次排序穩定性
            BrowserItem(
                name = "dir_oldest",
                path = "/dir_oldest",
                type = MediaEntryType.FOLDER,
                lastModifiedMillis = 100L
            ),
            BrowserItem(
                name = "dir_tie_z",
                path = "/dir_tie_z",
                type = MediaEntryType.FOLDER,
                lastModifiedMillis = 2_000_000_000_000L
            ),
            BrowserItem(
                name = "Dir_tie_a",
                path = "/Dir_tie_a",
                type = MediaEntryType.FOLDER,
                lastModifiedMillis = 2_000_000_000_000L
            ),
            BrowserItem(
                name = "dir_newest",
                path = "/dir_newest",
                type = MediaEntryType.FOLDER,
                lastModifiedMillis = 5_000_000_000_000L
            )
        )

        // TIME_DESC：資料夾最新優先（同時間依名稱升冪） -> 非圖片檔最新優先（同時間依名稱升冪）
        assertEquals(
            listOf(
                "dir_newest",
                "Dir_tie_a",
                "dir_tie_z",
                "dir_oldest",
                "newest_doc.pdf",
                "Same_time_a.txt",
                "same_time_b.txt",
                "old_note.txt"
            ),
            sortGridItems(items, GridSortMode.TIME_DESC).map { it.name }
        )

        // TIME_ASC：資料夾最舊優先（同時間依名稱升冪） -> 非圖片檔最舊優先（同時間依名稱升冪）
        assertEquals(
            listOf(
                "dir_oldest",
                "Dir_tie_a",
                "dir_tie_z",
                "dir_newest",
                "old_note.txt",
                "Same_time_a.txt",
                "same_time_b.txt",
                "newest_doc.pdf"
            ),
            sortGridItems(items, GridSortMode.TIME_ASC).map { it.name }
        )

        // NAME：資料夾依名稱升冪 -> 非圖片檔依名稱升冪
        assertEquals(
            listOf(
                "dir_newest",
                "dir_oldest",
                "Dir_tie_a",
                "dir_tie_z",
                "newest_doc.pdf",
                "old_note.txt",
                "Same_time_a.txt",
                "same_time_b.txt"
            ),
            sortGridItems(items, GridSortMode.NAME).map { it.name }
        )
    }

    @Test
    fun `scanDirectorySync 應將 File lastModified 正確帶入 BrowserItem`() {
        val root = tempFolder.root
        val dirOld = File(root, "01_OldDir").apply {
            mkdir()
            setLastModified(1_700_000_000_000L)
        }
        val dirNew = File(root, "02_NewDir").apply {
            mkdir()
            setLastModified(1_710_000_000_000L)
        }

        val scanner = DirectoryScanner()
        val result = scanner.scanDirectorySync(root) as DirectoryScanResult.Success
        assertEquals(DirectoryLayoutMode.GRID, result.layoutMode)

        val timeByName = result.items.associate { it.name to it.lastModifiedMillis }
        assertEquals(dirOld.lastModified(), timeByName["01_OldDir"])
        assertEquals(dirNew.lastModified(), timeByName["02_NewDir"])
        assertTrue(timeByName["02_NewDir"]!! > timeByName["01_OldDir"]!!)

        assertEquals(
            listOf("02_NewDir", "01_OldDir"),
            sortGridItems(result.items, GridSortMode.TIME_DESC).map { it.name }
        )
    }

    @Test
    fun `parseGridSortModeOrDefault 應正確解析大小寫與空白並對無效值回退至 NAME`() {
        assertEquals(GridSortMode.NAME, parseGridSortModeOrDefault("NAME"))
        assertEquals(GridSortMode.TIME_DESC, parseGridSortModeOrDefault("  time_desc "))
        assertEquals(GridSortMode.TIME_ASC, parseGridSortModeOrDefault("Time_Asc"))
        assertEquals(GridSortMode.NAME, parseGridSortModeOrDefault(null))
        assertEquals(GridSortMode.NAME, parseGridSortModeOrDefault(""))
        assertEquals(GridSortMode.NAME, parseGridSortModeOrDefault("   "))
        assertEquals(GridSortMode.NAME, parseGridSortModeOrDefault("INVALID_MODE"))
    }
}
