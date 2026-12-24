package com.taohua.ffforge.core

import android.net.Uri

enum class FileKind(val label: String) {
    VIDEO("视频"),
    IMAGE("图片"),
    AUDIO("音频"),
    PPTX("PPT"),
    UNSUPPORTED("不支持"),
}

enum class Level(
    val key: String,
    val label: String,
    val desc: String,
    val videoCrf: Int,
    val videoPreset: String,
    val videoMax: Int,
    val audioBitrate: String,
    val jpegQ: String,
    val imgMax: Int,
    val webpQ: String,
) {
    LIGHT(
        key = "light",
        label = "轻度",
        desc = "保留更多细节，体积小幅缩小",
        videoCrf = 20,
        videoPreset = "medium",
        videoMax = 3840,
        audioBitrate = "160k",
        jpegQ = "2",
        imgMax = 2560,
        webpQ = "85",
    ),
    STANDARD(
        key = "standard",
        label = "标准",
        desc = "均衡画质与体积，日常推荐",
        videoCrf = 26,
        videoPreset = "medium",
        videoMax = 1920,
        audioBitrate = "128k",
        jpegQ = "4",
        imgMax = 1920,
        webpQ = "75",
    ),
    STRONG(
        key = "strong",
        label = "强力",
        desc = "缩小分辨率，体积优先",
        videoCrf = 30,
        videoPreset = "medium",
        videoMax = 1280,
        audioBitrate = "96k",
        jpegQ = "7",
        imgMax = 1280,
        webpQ = "60",
    );

    companion object {
        fun of(key: String): Level = entries.firstOrNull { it.key == key } ?: STANDARD
    }
}

enum class ItemStatus { PENDING, RUNNING, DONE, KEPT, FAILED }

data class QueueItem(
    val id: String,
    val uri: Uri,
    val name: String,
    val size: Long,
    val kind: FileKind,
    val invalidMessage: String = "",
    val status: ItemStatus = ItemStatus.PENDING,
    val progress: Float? = null,
    val stage: String = "",
    val resultUri: Uri? = null,
    val resultName: String = "",
    val resultBefore: Long = 0L,
    val resultAfter: Long = 0L,
    val resultMessage: String = "",
    val resultIsOriginal: Boolean = false,
) {
    val isRunnable: Boolean
        get() = kind != FileKind.UNSUPPORTED &&
            invalidMessage.isEmpty() &&
            status == ItemStatus.PENDING

    val extension: String
        get() = extOf(name)
}

data class AppState(
    val items: List<QueueItem> = emptyList(),
    val level: Level = Level.STANDARD,
    val isRunning: Boolean = false,
    val ffmpegVersion: String = "",
)

data class CompressOutcome(
    val outputFile: java.io.File?,
    val resultName: String,
    val message: String,
)

val VIDEO_EXTS = setOf(
    "mp4", "mov", "mkv", "avi", "webm", "flv", "wmv", "m4v", "ts", "mpg",
    "mpeg", "mts", "m2ts", "vob", "3gp", "3g2", "rm", "rmvb", "ogv", "asf",
    "f4v", "divx", "mxf", "dv", "m2v", "mpv", "mpe",
)
val IMAGE_EXTS = setOf(
    "jpg", "jpeg", "png", "webp", "bmp", "tif", "tiff", "jfif", "avif", "ico",
    "apng", "psd", "gif",
)
val AUDIO_EXTS = setOf(
    "mp3", "wav", "flac", "m4a", "aac", "ogg", "opus", "wma", "aiff", "aif",
    "amr", "ape", "wv", "mka", "caf", "alac", "m4b", "m4r", "oga",
)
val PPTX_EXTS = setOf("pptx", "pptm")

fun extOf(name: String): String = name.substringAfterLast('.', "").lowercase()

fun kindOf(name: String): FileKind {
    val ext = extOf(name)
    return when {
        ext in VIDEO_EXTS -> FileKind.VIDEO
        ext in IMAGE_EXTS -> FileKind.IMAGE
        ext in AUDIO_EXTS -> FileKind.AUDIO
        ext in PPTX_EXTS -> FileKind.PPTX
        else -> FileKind.UNSUPPORTED
    }
}

fun unsupportedMessage(name: String): String {
    val ext = extOf(name)
    return when (ext) {
        "ppt" -> "旧版 .ppt 不支持，请先另存为 .pptx"
        "" -> "无法识别文件类型"
        else -> "暂不支持 .$ext 文件"
    }
}

fun formatSize(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var index = 0
    while (value >= 1024 && index < units.lastIndex) {
        value /= 1024
        index += 1
    }
    val digits = when {
        index == 0 || value >= 100 -> 0
        value >= 10 -> 1
        else -> 2
    }
    return "%.${digits}f %s".format(value, units[index])
}

fun stemOf(name: String): String {
    val dot = name.lastIndexOf('.')
    return if (dot > 0) name.substring(0, dot) else name
}

fun compressedName(name: String, ext: String): String {
    return "${stemOf(name)}_compressed.$ext"
}

fun savingPercent(saved: Long, before: Long): String {
    if (before <= 0L) return "0.0"
    val percent = saved.coerceAtLeast(0L) * 100.0 / before
    return String.format(java.util.Locale.US, "%.1f", percent)
}

fun mimeOf(name: String): String {
    return when (extOf(name)) {
        "mp4" -> "video/mp4"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "pptm" -> "application/vnd.ms-powerpoint.presentation.macroEnabled.12"
        else -> "application/octet-stream"
    }
}
