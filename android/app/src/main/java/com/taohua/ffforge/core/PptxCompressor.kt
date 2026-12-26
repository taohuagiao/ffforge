package com.taohua.ffforge.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

object PptxCompressor {
    private val MEDIA_EXTS = setOf(
        "jpg", "jpeg", "png", "mp4", "mov", "m4v", "mp3", "m4a",
    )

    private fun isCompressible(name: String): Boolean {
        return name.startsWith("ppt/media/") && extOf(name) in MEDIA_EXTS
    }

    private fun baselineSize(entry: ZipEntry): Long {
        val compressed = entry.compressedSize
        val original = entry.size
        return when {
            compressed >= 0 && original >= 0 -> minOf(compressed, original)
            compressed >= 0 -> compressed
            original >= 0 -> original
            else -> Long.MAX_VALUE
        }
    }

    suspend fun compress(
        input: File,
        output: File,
        level: Level,
        workDir: File,
        onProgress: (Float?) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        try {
            val archive = try {
                ZipFile(input)
            } catch (e: IOException) {
                throw ProcessFailure(
                    Lang.t(
                        "无法读取 PPTX（不是有效的压缩包）：${e.message ?: "格式错误"}",
                        "Cannot read PPTX (not a valid archive): ${e.message ?: "format error"}",
                    ),
                )
            }
            archive.use { zip ->
                val entries = ArrayList<ZipEntry>()
                val enumeration = zip.entries()
                while (enumeration.hasMoreElements()) {
                    entries.add(enumeration.nextElement())
                }
                val total = entries.count { !it.isDirectory && isCompressible(it.name) }
                onProgress(if (total > 0) 0f else null)
                var mediaIndex = 0
                var changed = 0

                val stream = ZipOutputStream(
                    BufferedOutputStream(FileOutputStream(output)),
                )
                stream.use { zos ->
                    for ((index, entry) in entries.withIndex()) {
                        val name = entry.name
                        if (entry.isDirectory) {
                            zos.putNextEntry(ZipEntry(name))
                            zos.closeEntry()
                            continue
                        }
                        if (!isCompressible(name)) {
                            zos.putNextEntry(ZipEntry(name))
                            zip.getInputStream(entry).use { it.copyTo(zos) }
                            zos.closeEntry()
                            continue
                        }

                        val ext = extOf(name)
                        val mediaPosition = mediaIndex
                        mediaIndex += 1
                        if (total > 0) {
                            onProgress(mediaPosition / total.toFloat())
                        }
                        val baseline = baselineSize(entry)
                        val inTmp = File(workDir, "in_$index.$ext")
                        val outTmp = File(workDir, "out_$index.$ext")
                        zip.getInputStream(entry).use { source ->
                            BufferedOutputStream(FileOutputStream(inTmp)).use { target ->
                                source.copyTo(target)
                            }
                        }

                        val ok = try {
                            runMedia(
                                ext = ext,
                                input = inTmp,
                                output = outTmp,
                                level = level,
                            ) { fraction ->
                                if (total > 0) {
                                    onProgress(
                                        (mediaPosition + fraction) /
                                            total.toFloat(),
                                    )
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            false
                        }

                        val useNew = ok &&
                            outTmp.isFile &&
                            outTmp.length() < baseline
                        val chosen = if (useNew) outTmp else inTmp
                        if (useNew) changed += 1

                        zos.putNextEntry(ZipEntry(name))
                        chosen.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                        inTmp.delete()
                        outTmp.delete()
                        if (total > 0) {
                            onProgress(mediaIndex / total.toFloat())
                        }
                    }
                    zos.finish()
                }
                Lang.t(
                    "PPT 内嵌媒体已压缩（$changed/$total 项变小）",
                    "PPT embedded media compressed ($changed/$total items smaller)",
                )
            }
        } catch (e: ProcessFailure) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw ProcessFailure(
                Lang.t(
                    "PPT 压缩失败：${e.message ?: "写入错误"}",
                    "PPT compression failed: ${e.message ?: "write error"}",
                ),
            )
        }
    }

    private suspend fun runMedia(
        ext: String,
        input: File,
        output: File,
        level: Level,
        onProgress: (Float) -> Unit,
    ): Boolean {
        when (ext) {
            "jpg", "jpeg" -> Ffmpeg.run(
                Ffmpeg.imageJpegArgs(input, output, level, level.imgMax),
            )
            "png" -> Ffmpeg.run(
                Ffmpeg.imagePngArgs(input, output, level.imgMax),
            )
            "mp4", "mov", "m4v" -> {
                val duration = Ffmpeg.durationMs(input)
                Ffmpeg.run(
                    Ffmpeg.videoArgs(input, output, level, ext),
                    duration,
                ) { onProgress(it) }
            }
            "mp3" -> {
                val duration = Ffmpeg.durationMs(input)
                Ffmpeg.run(
                    Ffmpeg.audioArgs(input, output, level, "mp3"),
                    duration,
                ) { onProgress(it) }
            }
            "m4a" -> {
                val duration = Ffmpeg.durationMs(input)
                Ffmpeg.run(
                    Ffmpeg.audioArgs(input, output, level, "m4a"),
                    duration,
                ) { onProgress(it) }
            }
            else -> return false
        }
        return output.isFile && output.length() > 0
    }
}
