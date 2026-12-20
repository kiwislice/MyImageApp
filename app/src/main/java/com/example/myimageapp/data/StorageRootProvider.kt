package com.example.myimageapp.data

import android.content.Context
import android.os.Environment
import android.os.storage.StorageManager
import com.example.myimageapp.domain.StorageRoot
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale

/**
 * 可用儲存空間根目錄提供者介面。
 */
interface StorageRootProvider {
    suspend fun getStorageRoots(): List<StorageRoot>
}

/**
 * 透過 Android [StorageManager] 與外部目錄 API 偵測內部共用儲存空間與外接 SD 卡。
 * 所有檔案系統與系統服務查詢皆於 [ioDispatcher] 背景執行緒執行。
 */
class AndroidStorageRootProvider(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : StorageRootProvider {

    private val rootComparator = compareBy<StorageRoot>(
        { !it.isPrimary },
        { it.name.lowercase(Locale.ROOT) },
        { it.path }
    )

    override suspend fun getStorageRoots(): List<StorageRoot> = withContext(ioDispatcher) {
        val rootsByCanonicalPath = LinkedHashMap<String, StorageRoot>()

        // 1. 優先透過 StorageManager 列舉所有已掛載磁碟區（Android 14 原生支援 volume.directory）
        collectFromStorageManager(rootsByCanonicalPath)

        // 2. 補強內部儲存空間根目錄，確保不會因裝置差異漏列
        runCatching { Environment.getExternalStorageDirectory() }
            .getOrNull()
            ?.takeIf { it.exists() && it.isDirectory }
            ?.let { primaryDir ->
                addRootIfAbsent(
                    target = rootsByCanonicalPath,
                    directory = primaryDir,
                    name = "內部儲存空間",
                    isPrimary = true,
                    isRemovable = false
                )
            }

        // 3. 補強外接 SD 卡路徑（從 getExternalFilesDirs 截斷 /Android/data/... 取得掛載根目錄）
        collectFromExternalFilesDirs(rootsByCanonicalPath)

        rootsByCanonicalPath.values.sortedWith(rootComparator)
    }

    private fun collectFromStorageManager(target: MutableMap<String, StorageRoot>) {
        val storageManager = context.getSystemService(StorageManager::class.java) ?: return
        val volumes = try {
            storageManager.storageVolumes
        } catch (_: SecurityException) {
            return
        }

        for (volume in volumes) {
            val state = volume.state
            val isMounted = state == Environment.MEDIA_MOUNTED ||
                state == Environment.MEDIA_MOUNTED_READ_ONLY
            if (!isMounted) continue

            val directory = try {
                volume.directory
            } catch (_: Exception) {
                null
            } ?: continue

            if (!directory.exists() || !directory.isDirectory) continue

            val description = try {
                volume.getDescription(context)?.trim().orEmpty()
            } catch (_: Exception) {
                ""
            }

            val displayName = when {
                volume.isPrimary -> "內部儲存空間"
                volume.isRemovable -> description.ifBlank { "SD 卡" }
                else -> description.ifBlank { directory.name }
            }

            addRootIfAbsent(
                target = target,
                directory = directory,
                name = displayName,
                isPrimary = volume.isPrimary,
                isRemovable = volume.isRemovable
            )
        }
    }

    private fun collectFromExternalFilesDirs(target: MutableMap<String, StorageRoot>) {
        val externalFilesDirs = try {
            context.getExternalFilesDirs(null)
        } catch (_: Exception) {
            return
        }

        for (appDir in externalFilesDirs) {
            if (appDir == null) continue
            val rootDir = extractStorageRootDirectory(appDir) ?: continue
            if (!rootDir.exists() || !rootDir.isDirectory) continue

            val isPrimary = isSameDirectory(
                rootDir,
                runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
            )
            addRootIfAbsent(
                target = target,
                directory = rootDir,
                name = if (isPrimary) "內部儲存空間" else "SD 卡",
                isPrimary = isPrimary,
                isRemovable = !isPrimary
            )
        }
    }

    private fun extractStorageRootDirectory(appExternalDir: File): File? {
        val marker = "${File.separator}Android${File.separator}data${File.separator}"
        val path = appExternalDir.absolutePath
        val markerIndex = path.indexOf(marker)
        if (markerIndex <= 0) return null
        return File(path.substring(0, markerIndex))
    }

    private fun addRootIfAbsent(
        target: MutableMap<String, StorageRoot>,
        directory: File,
        name: String,
        isPrimary: Boolean,
        isRemovable: Boolean
    ) {
        val canonicalKey = canonicalOrAbsolutePath(directory)
        if (canonicalKey in target) return
        target[canonicalKey] = StorageRoot(
            name = name,
            path = directory.absolutePath,
            isPrimary = isPrimary,
            isRemovable = isRemovable
        )
    }

    private fun isSameDirectory(first: File, second: File?): Boolean {
        if (second == null) return false
        return canonicalOrAbsolutePath(first) == canonicalOrAbsolutePath(second)
    }

    private fun canonicalOrAbsolutePath(file: File): String {
        return try {
            file.canonicalPath
        } catch (_: IOException) {
            file.absolutePath
        }
    }
}
