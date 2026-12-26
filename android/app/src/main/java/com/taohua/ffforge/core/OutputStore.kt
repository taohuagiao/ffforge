package com.taohua.ffforge.core

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.coroutines.coroutineContext

data class SavedFile(
    val uri: Uri,
    val displayName: String,
    val locationLabel: String,
)

object OutputStore {
    private const val FOLDER = "FFForge"
    private const val BUFFER_SIZE = 256 * 1024

    private suspend fun copyWithCancel(
        source: File,
        openTarget: () -> java.io.OutputStream,
        isCancelled: () -> Boolean,
    ) = withContext(Dispatchers.IO) {
        val input = source.inputStream()
        try {
            val output = openTarget()
            try {
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    coroutineContext.ensureActive()
                    if (isCancelled()) throw CancelledException()
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                }
                output.flush()
            } finally {
                output.close()
            }
        } finally {
            input.close()
        }
    }

    private fun uniqueFile(dir: File, desiredName: String): File {
        val dot = desiredName.lastIndexOf('.')
        val stem = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""
        var index = 1
        while (true) {
            val candidate = if (index == 1) "$stem$ext" else "$stem$index$ext"
            val file = File(dir, candidate)
            if (!file.exists()) return file
            index += 1
        }
    }

    @Suppress("DEPRECATION")
    suspend fun save(
        context: Context,
        source: File,
        desiredName: String,
        mimeType: String,
        isCancelled: () -> Boolean = { false },
    ): SavedFile {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return saveToMediaStore(
                context, source, desiredName, mimeType, isCancelled,
            )
        }
        return saveLegacy(
            context, source, desiredName, mimeType, isCancelled,
        )
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun saveToMediaStore(
        context: Context,
        source: File,
        desiredName: String,
        mimeType: String,
        isCancelled: () -> Boolean,
    ): SavedFile = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER/"
        val dot = desiredName.lastIndexOf('.')
        val stem = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""

        var index = 1
        var candidate = desiredName
        while (existsInDownloads(resolver, candidate, relativePath)) {
            index += 1
            candidate = "$stem$index$ext"
        }

        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, candidate)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val uri = resolver.insert(collection, values)
            ?: throw IOException(
                Lang.t(
                    "无法在下载目录创建输出文件",
                    "Cannot create output file in Downloads",
                ),
            )
        try {
            copyWithCancel(
                source = source,
                openTarget = {
                    resolver.openOutputStream(uri)
                        ?: throw IOException(
                            Lang.t("无法写入输出文件", "Cannot write output file"),
                        )
                },
                isCancelled = isCancelled,
            )
            val done = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(uri, done, null, null)
            SavedFile(
                uri,
                candidate,
                Lang.t("下载/$FOLDER", "Downloads/$FOLDER"),
            )
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun existsInDownloads(
        resolver: android.content.ContentResolver,
        displayName: String,
        relativePath: String,
    ): Boolean {
        return try {
            val projection = arrayOf(MediaStore.Downloads._ID)
            val selection = "${MediaStore.Downloads.DISPLAY_NAME} = ? AND " +
                "${MediaStore.Downloads.RELATIVE_PATH} LIKE ?"
            val prefix = relativePath.removeSuffix("/")
            val args = arrayOf(displayName, "$prefix%")
            resolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                null,
            )?.use { cursor -> cursor.moveToFirst() } ?: false
        } catch (_: Exception) {
            false
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun saveLegacy(
        context: Context,
        source: File,
        desiredName: String,
        mimeType: String,
        isCancelled: () -> Boolean,
    ): SavedFile = withContext(Dispatchers.IO) {
        if (Environment.getExternalStorageState() != Environment.MEDIA_MOUNTED) {
            throw IOException(
                Lang.t(
                    "外部存储不可用，无法保存到下载目录",
                    "External storage is unavailable; cannot save to Downloads",
                ),
            )
        }
        val base = Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOWNLOADS,
        )
        val dir = File(base, FOLDER)
        if (!dir.isDirectory && !dir.mkdirs()) {
            throw IOException(
                Lang.t("无法创建下载目录", "Cannot create the Downloads folder"),
            )
        }
        val target = uniqueFile(dir, desiredName)
        try {
            copyWithCancel(
                source = source,
                openTarget = { FileOutputStream(target) },
                isCancelled = isCancelled,
            )
        } catch (e: Exception) {
            target.delete()
            throw e
        }
        MediaScannerConnection.scanFile(
            context,
            arrayOf(target.absolutePath),
            arrayOf(mimeType),
            null,
        )
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            target,
        )
        SavedFile(
            uri,
            target.name,
            Lang.t("下载/$FOLDER", "Downloads/$FOLDER"),
        )
    }

    fun open(context: Context, uri: Uri, mimeType: String): String? {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            null
        } catch (_: ActivityNotFoundException) {
            Lang.t(
                "没有可打开此文件的应用",
                "No app can open this file",
            )
        } catch (_: SecurityException) {
            Lang.t(
                "无法打开文件：没有访问权限",
                "Cannot open file: permission denied",
            )
        }
    }

    fun delete(context: Context, uri: Uri) {
        runCatching { context.contentResolver.delete(uri, null, null) }
    }
}
