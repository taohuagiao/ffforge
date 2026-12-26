package com.taohua.ffforge.core

import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.FFmpegSessionCompleteCallback
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import com.arthenica.ffmpegkit.StatisticsCallback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ProcessFailure(message: String) : Exception(message)

class CancelledException : Exception()

object Ffmpeg {
    fun version(): String {
        return runCatching { FFmpegKitConfig.getFFmpegVersion() }
            .getOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: Lang.t("内置 FFmpeg", "Built-in FFmpeg")
    }

    private fun scaleFilter(maxDim: Int, ensureEven: Boolean): String {
        val base = "scale='min($maxDim,iw)':'min($maxDim,ih)':" +
            "force_original_aspect_ratio=decrease"
        return if (ensureEven) "$base:force_divisible_by=2" else base
    }

    private fun baseArgs(input: File): MutableList<String> = mutableListOf(
        "-y", "-hide_banner", "-loglevel", "error",
        "-i", input.absolutePath,
    )

    fun videoArgs(
        input: File,
        output: File,
        level: Level,
        container: String,
    ): List<String> {
        val args = baseArgs(input)
        args += listOf("-map", "0:v:0", "-map", "0:a?", "-sn", "-dn")
        if (level.videoMax < 3840) {
            args += listOf("-vf", scaleFilter(level.videoMax, true))
        }
        args += listOf(
            "-c:v", "libx264",
            "-preset", level.videoPreset,
            "-crf", level.videoCrf.toString(),
            "-pix_fmt", "yuv420p",
            "-c:a", "aac",
            "-b:a", level.audioBitrate,
            "-movflags", "+faststart",
            "-f", container,
            output.absolutePath,
        )
        return args
    }

    fun audioArgs(
        input: File,
        output: File,
        level: Level,
        mode: String,
    ): List<String> {
        val args = baseArgs(input)
        args += "-vn"
        if (mode == "mp3") {
            args += listOf(
                "-c:a", "libmp3lame",
                "-b:a", level.audioBitrate,
                "-f", "mp3",
            )
        } else {
            args += listOf(
                "-c:a", "aac",
                "-b:a", level.audioBitrate,
                "-movflags", "+faststart",
                "-f", "ipod",
            )
        }
        args += output.absolutePath
        return args
    }

    fun imageJpegArgs(
        input: File,
        output: File,
        level: Level,
        maxDim: Int,
    ): List<String> {
        val args = baseArgs(input)
        args += listOf(
            "-frames:v", "1",
            "-vf", scaleFilter(maxDim, false),
            "-q:v", level.jpegQ,
            "-f", "mjpeg",
            output.absolutePath,
        )
        return args
    }

    fun imagePngArgs(input: File, output: File, maxDim: Int): List<String> {
        val args = baseArgs(input)
        args += listOf(
            "-frames:v", "1",
            "-vf", scaleFilter(maxDim, false),
            "-update", "1",
            output.absolutePath,
        )
        return args
    }

    fun imageWebpArgs(
        input: File,
        output: File,
        level: Level,
        maxDim: Int,
    ): List<String> {
        val args = baseArgs(input)
        args += listOf(
            "-frames:v", "1",
            "-vf", scaleFilter(maxDim, false),
            "-c:v", "libwebp",
            "-quality", level.webpQ,
            "-f", "webp",
            output.absolutePath,
        )
        return args
    }

    fun imageGifArgs(
        input: File,
        output: File,
        maxDim: Int,
    ): List<String> {
        val args = baseArgs(input)
        args += listOf(
            "-vf",
            "${scaleFilter(maxDim, false)},split[s0][s1];" +
                "[s0]palettegen=max_colors=256[p];" +
                "[s1][p]paletteuse=dither=bayer:bayer_scale=3",
            "-loop", "0",
            "-f", "gif",
            output.absolutePath,
        )
        return args
    }

    suspend fun run(
        args: List<String>,
        durationMs: Double? = null,
        onProgress: (Float) -> Unit = {},
    ): String = suspendCancellableCoroutine { cont ->
        val complete = FFmpegSessionCompleteCallback { session ->
            if (!cont.isActive) return@FFmpegSessionCompleteCallback
            val code = session.returnCode
            when {
                ReturnCode.isSuccess(code) -> cont.resume(session.output ?: "")
                ReturnCode.isCancel(code) -> cont.cancel()
                else -> {
                    val detail = errorTail(
                        session.output,
                        session.failStackTrace,
                    )
                    cont.resumeWithException(
                        ProcessFailure(
                            Lang.t(
                                "FFmpeg 处理失败：$detail",
                                "FFmpeg processing failed: $detail",
                            ),
                        ),
                    )
                }
            }
        }
        val statistics = StatisticsCallback { stats ->
            if (cont.isActive && durationMs != null && durationMs > 0.0) {
                val fraction = (stats.time / durationMs)
                    .toFloat()
                    .coerceIn(0f, 0.99f)
                onProgress(fraction)
            }
        }
        val session = FFmpegKit.executeWithArgumentsAsync(
            args.toTypedArray(),
            complete,
            null,
            statistics,
        )
        if (!cont.isActive) {
            FFmpegKit.cancel(session.sessionId)
        }
        cont.invokeOnCancellation {
            FFmpegKit.cancel(session.sessionId)
        }
    }

    private fun errorTail(output: String?, stackTrace: String?): String {
        val lines = (output ?: "")
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        if (lines.isNotEmpty()) {
            return lines.takeLast(3).joinToString(" | ").take(300)
        }
        val stack = (stackTrace ?: "")
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .firstOrNull()
        return stack?.take(200) ?: Lang.t("未知错误", "Unknown error")
    }

    suspend fun durationMs(input: File): Double? = withContext(Dispatchers.IO) {
        runCatching {
            val session = FFprobeKit.getMediaInformation(input.absolutePath)
            val duration = session.mediaInformation?.duration
            duration?.toDoubleOrNull()?.takeIf { it > 0.0 }?.times(1000.0)
        }.getOrNull()
    }

    suspend fun hasAlpha(input: File): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val session = FFprobeKit.getMediaInformation(input.absolutePath)
            val pixFmt = session.mediaInformation
                ?.streams
                ?.firstOrNull()
                ?.format
                ?.lowercase()
                .orEmpty()
            pixFmt.contains("rgba") ||
                pixFmt.contains("argb") ||
                pixFmt.contains("bgra") ||
                pixFmt.contains("abgr") ||
                pixFmt.contains("ya8") ||
                pixFmt.contains("ya16") ||
                pixFmt.contains("gbrap") ||
                pixFmt.contains("pal8")
        }.getOrDefault(true)
    }
}
