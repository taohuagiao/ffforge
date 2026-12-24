package com.taohua.ffforge.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import com.arthenica.ffmpegkit.FFmpegKit
import com.taohua.ffforge.service.CompressService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.coroutineContext

class CompressManager(private val app: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(
        AppState(ffmpegVersion = Ffmpeg.version()),
    )
    val state: StateFlow<AppState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events: SharedFlow<String> = _events.asSharedFlow()

    @Volatile
    private var cancelRequested = false

    private data class PickedMeta(val name: String, val size: Long)

    private fun emit(message: String) {
        _events.tryEmit(message)
    }

    private fun queryMeta(uri: Uri): PickedMeta {
        var name: String? = null
        var size = 0L
        try {
            val projection = arrayOf(
                OpenableColumns.DISPLAY_NAME,
                OpenableColumns.SIZE,
            )
            app.contentResolver.query(uri, projection, null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(
                            OpenableColumns.DISPLAY_NAME,
                        )
                        if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                            name = cursor.getString(nameIndex)
                        }
                        val sizeIndex = cursor.getColumnIndex(
                            OpenableColumns.SIZE,
                        )
                        if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                            size = cursor.getLong(sizeIndex).coerceAtLeast(0L)
                        }
                    }
                }
        } catch (_: Exception) {
            // 某些提供方不支持查询，后面读取时再报错。
        }
        val fallback = uri.lastPathSegment
            ?.substringAfterLast('/')
            ?.substringAfterLast(':')
            ?.takeIf { it.isNotBlank() }
            ?: "未知文件"
        return PickedMeta(name?.takeIf { it.isNotBlank() } ?: fallback, size)
    }

    fun addUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (_state.value.isRunning) {
            emit("压缩进行中，暂不能添加文件")
            return
        }
        val existing = _state.value.items.map { it.id }.toSet()
        val fresh = uris
            .map { it.toString() to it }
            .filter { it.first !in existing }
            .distinctBy { it.first }
            .map { it.second }
        if (fresh.isEmpty()) {
            emit("这些文件已在列表中")
            return
        }
        for (uri in fresh) {
            runCatching {
                app.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                fresh.map { uri ->
                    val meta = queryMeta(uri)
                    val kind = kindOf(meta.name)
                    val invalid = if (kind == FileKind.UNSUPPORTED) {
                        unsupportedMessage(meta.name)
                    } else {
                        ""
                    }
                    QueueItem(
                        id = uri.toString(),
                        uri = uri,
                        name = meta.name,
                        size = meta.size,
                        kind = kind,
                        invalidMessage = invalid,
                    )
                }
            }
            var appended = 0
            _state.update { current ->
                val existingIds = current.items.map { it.id }.toSet()
                val newItems = added.filter { it.id !in existingIds }
                appended = newItems.size
                current.copy(items = current.items + newItems)
            }
            if (appended > 0) emit("已添加 $appended 个文件")
        }
    }

    fun setLevel(level: Level) {
        if (_state.value.isRunning) return
        _state.update { it.copy(level = level) }
    }

    fun remove(id: String) {
        if (_state.value.isRunning) return
        _state.update { current ->
            current.copy(items = current.items.filterNot { it.id == id })
        }
    }

    fun clear() {
        if (_state.value.isRunning) return
        _state.update { it.copy(items = emptyList()) }
    }

    fun start(context: Context) {
        val current = _state.value
        if (current.isRunning) return
        if (current.items.none { it.isRunnable }) {
            emit("没有可压缩的文件")
            return
        }
        cancelRequested = false
        _state.update { it.copy(isRunning = true) }
        try {
            val intent = Intent(context, CompressService::class.java)
                .setAction(CompressService.ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        } catch (e: Exception) {
            _state.update { it.copy(isRunning = false) }
            emit("无法启动后台压缩：${e.message ?: "未知错误"}")
        }
    }

    fun requestCancel() {
        if (!_state.value.isRunning) return
        cancelRequested = true
        _state.update { current ->
            current.copy(
                items = current.items.map { item ->
                    if (item.status == ItemStatus.RUNNING) {
                        item.copy(stage = "正在取消…")
                    } else {
                        item
                    }
                },
            )
        }
        FFmpegKit.cancel()
    }

    private fun updateItem(
        id: String,
        transform: (QueueItem) -> QueueItem,
    ) {
        _state.update { current ->
            current.copy(
                items = current.items.map { item ->
                    if (item.id == id) transform(item) else item
                },
            )
        }
    }

    private fun friendlyError(error: Throwable): String {
        return when (error) {
            is ProcessFailure -> error.message ?: "处理失败"
            is CancelledException -> "已取消"
            is IOException -> "读写文件失败：${error.message ?: "未知错误"}"
            is SecurityException -> "无法读取文件：没有访问权限"
            is OutOfMemoryError -> "内存不足，文件可能过大"
            else -> error.message?.takeIf { it.isNotBlank() } ?: "处理失败"
        }
    }

    private suspend fun copyInput(
        uri: Uri,
        target: File,
        expectedSize: Long,
        onProgress: (Float?) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val input = app.contentResolver.openInputStream(uri)
            ?: throw IOException("无法读取文件，可能没有访问权限")
        input.use { source ->
            FileOutputStream(target).use { sink ->
                val buffer = ByteArray(256 * 1024)
                var copied = 0L
                var lastReported = -1f
                while (true) {
                    coroutineContext.ensureActive()
                    if (cancelRequested) throw CancelledException()
                    val read = source.read(buffer)
                    if (read <= 0) break
                    sink.write(buffer, 0, read)
                    copied += read
                    if (expectedSize > 0) {
                        val fraction = (copied.toFloat() / expectedSize)
                            .coerceIn(0f, 0.99f)
                        if (fraction - lastReported >= 0.01f) {
                            lastReported = fraction
                            onProgress(fraction)
                        }
                    }
                }
                sink.flush()
            }
        }
    }

    suspend fun processQueue() {
        var successCount = 0
        var failedCount = 0
        val workRoot = File(app.cacheDir, "work")
        try {
            while (true) {
                val current = _state.value.items.firstOrNull {
                    it.isRunnable && !cancelRequested
                } ?: break
                val workDir = File(workRoot, UUID.randomUUID().toString())
                val item = current
                updateItem(item.id) {
                    it.copy(
                        status = ItemStatus.RUNNING,
                        progress = null,
                        stage = "读取文件",
                        resultUri = null,
                        resultName = "",
                        resultBefore = 0L,
                        resultAfter = 0L,
                        resultMessage = "",
                        resultIsOriginal = false,
                    )
                }
                try {
                    if (!workDir.isDirectory && !workDir.mkdirs()) {
                        throw IOException("无法创建临时目录")
                    }
                    val safeExt = item.extension
                        .filter { it.isLetterOrDigit() }
                        .take(8)
                        .ifEmpty { "bin" }
                    val input = File(workDir, "input.$safeExt")
                    copyInput(item.uri, input, item.size) { fraction ->
                        updateItem(item.id) {
                            if (it.status == ItemStatus.RUNNING) {
                                it.copy(progress = fraction)
                            } else {
                                it
                            }
                        }
                    }
                    if (cancelRequested) throw CancelledException()
                    val before = input.length()
                    updateItem(item.id) {
                        it.copy(
                            size = before,
                            stage = "压缩中",
                            progress = null,
                        )
                    }
                    val level = _state.value.level
                    var lastProgress = -1f
                    val outcome = Compressor.compress(
                        input = input,
                        item = item,
                        level = level,
                        workDir = workDir,
                    ) { fraction ->
                        if (fraction == null) {
                            updateItem(item.id) {
                                if (it.status == ItemStatus.RUNNING) {
                                    it.copy(progress = null)
                                } else {
                                    it
                                }
                            }
                        } else if (fraction - lastProgress >= 0.01f ||
                            fraction >= 0.99f
                        ) {
                            lastProgress = fraction
                            updateItem(item.id) {
                                if (it.status == ItemStatus.RUNNING) {
                                    it.copy(
                                        progress = fraction,
                                        stage = "压缩中",
                                    )
                                } else {
                                    it
                                }
                            }
                        }
                    }
                    if (cancelRequested) throw CancelledException()
                    val output = outcome.outputFile
                    val after = output?.length() ?: 0L
                    if (output == null || after == 0L || after >= before) {
                        output?.delete()
                        updateItem(item.id) {
                            it.copy(
                                status = ItemStatus.KEPT,
                                progress = null,
                                stage = "",
                                resultUri = item.uri,
                                resultName = item.name,
                                resultBefore = before,
                                resultAfter = before,
                                resultMessage = "已接近最优，保留原文件",
                                resultIsOriginal = true,
                            )
                        }
                        successCount += 1
                    } else {
                        updateItem(item.id) {
                            it.copy(
                                stage = "保存中",
                                progress = null,
                            )
                        }
                        val mime = mimeOf(outcome.resultName)
                        val saved = OutputStore.save(
                            context = app,
                            source = output,
                            desiredName = outcome.resultName,
                            mimeType = mime,
                            isCancelled = { cancelRequested },
                        )
                        if (cancelRequested) {
                            OutputStore.delete(app, saved.uri)
                            throw CancelledException()
                        }
                        updateItem(item.id) {
                            it.copy(
                                status = ItemStatus.DONE,
                                progress = null,
                                stage = "",
                                resultUri = saved.uri,
                                resultName = saved.displayName,
                                resultBefore = before,
                                resultAfter = after,
                                resultMessage = outcome.message,
                                resultIsOriginal = false,
                            )
                        }
                        successCount += 1
                    }
                } catch (e: CancelledException) {
                    updateItem(item.id) {
                        it.copy(
                            status = ItemStatus.PENDING,
                            progress = null,
                            stage = "",
                            resultMessage = "",
                        )
                    }
                    break
                } catch (e: CancellationException) {
                    updateItem(item.id) {
                        it.copy(
                            status = ItemStatus.PENDING,
                            progress = null,
                            stage = "",
                            resultMessage = "",
                        )
                    }
                    if (!cancelRequested) throw e
                    break
                } catch (e: Exception) {
                    updateItem(item.id) {
                        it.copy(
                            status = ItemStatus.FAILED,
                            progress = null,
                            stage = "",
                            resultMessage = friendlyError(e),
                        )
                    }
                    failedCount += 1
                } finally {
                    workDir.deleteRecursively()
                }
            }
            if (cancelRequested) {
                emit("已取消压缩")
            } else if (successCount + failedCount > 0) {
                val suffix = if (failedCount > 0) "，$failedCount 个失败" else ""
                emit("压缩完成：$successCount 个已处理$suffix")
            }
        } finally {
            withContext(NonCancellable) {
                _state.update { current ->
                    current.copy(
                        isRunning = false,
                        items = current.items.map { item ->
                            if (item.status == ItemStatus.RUNNING) {
                                item.copy(
                                    status = ItemStatus.PENDING,
                                    progress = null,
                                    stage = "",
                                    resultMessage = "",
                                )
                            } else {
                                item
                            }
                        },
                    )
                }
                workRoot.deleteRecursively()
            }
        }
    }
}
