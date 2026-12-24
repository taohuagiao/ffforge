package com.taohua.ffforge.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelsTest {
    @Test
    fun extNameIsLowercaseWithoutDot() {
        assertEquals("mp4", extOf("Movie.MP4"))
        assertEquals("jpeg", extOf("photo.jpeg"))
        assertEquals("", extOf("README"))
    }

    @Test
    fun kindDetectsAllSupportedTypes() {
        assertEquals(FileKind.VIDEO, kindOf("clip.mov"))
        assertEquals(FileKind.IMAGE, kindOf("pic.WEBP"))
        assertEquals(FileKind.AUDIO, kindOf("song.flac"))
        assertEquals(FileKind.PPTX, kindOf("deck.pptm"))
        assertEquals(FileKind.UNSUPPORTED, kindOf("notes.docx"))
    }

    @Test
    fun unsupportedMessagesExplainWhy() {
        assertEquals("旧版 .ppt 不支持，请先另存为 .pptx", unsupportedMessage("old.ppt"))
        assertEquals("GIF 动图暂不支持", unsupportedMessage("anim.gif"))
        assertEquals("无法识别文件类型", unsupportedMessage("noext"))
        assertEquals("暂不支持 .zip 文件", unsupportedMessage("archive.zip"))
    }

    @Test
    fun compressedNameNeverOverwritesOriginal() {
        assertEquals("clip_compressed.mp4", compressedName("clip.mp4", "mp4"))
        assertEquals(
            "my.vacation_compressed.jpg",
            compressedName("my.vacation.png", "jpg"),
        )
        assertEquals("noext_compressed.mp3", compressedName("noext", "mp3"))
    }

    @Test
    fun formatSizeUsesReasonableUnits() {
        assertEquals("0 B", formatSize(0))
        assertEquals("512 B", formatSize(512))
        assertEquals("1.00 KB", formatSize(1024))
        assertEquals("1.50 MB", formatSize(1024L * 1024L * 3 / 2))
        assertEquals("2.00 GB", formatSize(2L * 1024 * 1024 * 1024))
    }

    @Test
    fun savingPercentHandlesZeroAndSavings() {
        assertEquals("0.0", savingPercent(0, 0))
        assertEquals("0.0", savingPercent(-5, 100))
        assertEquals("50.0", savingPercent(50, 100))
        assertEquals("12.5", savingPercent(1, 8))
    }

    @Test
    fun levelLookupFallsBackToStandard() {
        assertEquals(Level.LIGHT, Level.of("light"))
        assertEquals(Level.STRONG, Level.of("strong"))
        assertEquals(Level.STANDARD, Level.of("unknown"))
    }
}
