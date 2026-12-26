package com.taohua.ffforge.core

import java.io.File

object Compressor {
    suspend fun compress(
        input: File,
        item: QueueItem,
        level: Level,
        workDir: File,
        onProgress: (Float?) -> Unit,
    ): CompressOutcome {
        return when (item.kind) {
            FileKind.VIDEO -> compressVideo(input, item, level, workDir, onProgress)
            FileKind.AUDIO -> compressAudio(input, item, level, workDir, onProgress)
            FileKind.IMAGE -> compressImage(input, item, level, workDir, onProgress)
            FileKind.PPTX -> compressPptx(input, item, level, workDir, onProgress)
            FileKind.UNSUPPORTED -> throw ProcessFailure(
                item.invalidMessage.ifEmpty { unsupportedMessage(item.name) },
            )
        }
    }

    private suspend fun compressVideo(
        input: File,
        item: QueueItem,
        level: Level,
        workDir: File,
        onProgress: (Float?) -> Unit,
    ): CompressOutcome {
        val output = File(workDir, "out.mp4")
        val duration = Ffmpeg.durationMs(input)
        if (duration != null) onProgress(0f)
        Ffmpeg.run(
            Ffmpeg.videoArgs(input, output, level, "mp4"),
            duration,
        ) { onProgress(it) }
        return CompressOutcome(
            outputFile = output,
            resultName = compressedName(item.name, "mp4"),
            message = Lang.t("视频已压缩为 MP4", "Video compressed to MP4"),
        )
    }

    private suspend fun compressAudio(
        input: File,
        item: QueueItem,
        level: Level,
        workDir: File,
        onProgress: (Float?) -> Unit,
    ): CompressOutcome {
        val keepMp3 = item.extension == "mp3"
        val outExt = if (keepMp3) "mp3" else "m4a"
        val output = File(workDir, "out.$outExt")
        val duration = Ffmpeg.durationMs(input)
        if (duration != null) onProgress(0f)
        Ffmpeg.run(
            Ffmpeg.audioArgs(input, output, level, outExt),
            duration,
        ) { onProgress(it) }
        return CompressOutcome(
            outputFile = output,
            resultName = compressedName(item.name, outExt),
            message = if (keepMp3) {
                Lang.t("音频已压缩", "Audio compressed")
            } else {
                Lang.t("音频已转为 M4A", "Audio converted to M4A")
            },
        )
    }

    private suspend fun compressImage(
        input: File,
        item: QueueItem,
        level: Level,
        workDir: File,
        onProgress: (Float?) -> Unit,
    ): CompressOutcome {
        onProgress(null)
        val (outExt, message) = when (item.extension) {
            "jpg", "jpeg", "jfif" -> "jpg" to Lang.t("图片已压缩", "Image compressed")
            "png" -> if (Ffmpeg.hasAlpha(input)) {
                "png" to Lang.t("PNG 已压缩", "PNG compressed")
            } else {
                "jpg" to Lang.t("PNG 已转为 JPG", "PNG converted to JPG")
            }
            "webp" -> "webp" to Lang.t("图片已压缩", "Image compressed")
            "gif" -> "gif" to Lang.t("GIF 已压缩", "GIF compressed")
            "bmp", "tif", "tiff", "avif", "ico", "apng", "psd" ->
                "jpg" to Lang.t("图片已转为 JPG", "Image converted to JPG")
            else -> throw ProcessFailure(unsupportedMessage(item.name))
        }
        val output = File(workDir, "out.$outExt")
        val args = when (outExt) {
            "jpg" -> Ffmpeg.imageJpegArgs(input, output, level, level.imgMax)
            "png" -> Ffmpeg.imagePngArgs(input, output, level.imgMax)
            "webp" -> Ffmpeg.imageWebpArgs(input, output, level, level.imgMax)
            "gif" -> Ffmpeg.imageGifArgs(input, output, level.imgMax)
            else -> error("unreachable image output")
        }
        Ffmpeg.run(args)
        return CompressOutcome(
            outputFile = output,
            resultName = compressedName(item.name, outExt),
            message = message,
        )
    }

    private suspend fun compressPptx(
        input: File,
        item: QueueItem,
        level: Level,
        workDir: File,
        onProgress: (Float?) -> Unit,
    ): CompressOutcome {
        val outExt = item.extension.ifEmpty { "pptx" }
        val output = File(workDir, "out.$outExt")
        val message = PptxCompressor.compress(
            input = input,
            output = output,
            level = level,
            workDir = workDir,
            onProgress = onProgress,
        )
        return CompressOutcome(
            outputFile = output,
            resultName = compressedName(item.name, outExt),
            message = message,
        )
    }
}
