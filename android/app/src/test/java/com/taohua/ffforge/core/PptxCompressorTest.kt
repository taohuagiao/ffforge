package com.taohua.ffforge.core

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class PptxCompressorTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun writeZip(file: File, entries: Map<String, String>) {
        ZipOutputStream(file.outputStream()).use { zos ->
            entries.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray())
                zos.closeEntry()
            }
        }
    }

    private fun silenceProgress(): (Float?) -> Unit = { }

    @Test
    fun keepsNonMediaEntriesAndRewritesArchive() = runTest {
        val input = temp.newFile("deck.pptx")
        val output = temp.newFile("out.pptx")
        val work = temp.newFolder("work")
        writeZip(
            input,
            mapOf(
                "[Content_Types].xml" to "<Types/>",
                "ppt/slides/slide1.xml" to "<p:sld/>",
                "ppt/media/image.gif" to "GIF89a",
            ),
        )
        val message = PptxCompressor.compress(
            input = input,
            output = output,
            level = Level.STANDARD,
            workDir = work,
            onProgress = silenceProgress(),
        )
        assertEquals("PPT 内嵌媒体已压缩（0/0 项变小）", message)
        assertTrue(output.length() > 0)
        ZipFile(output).use { zip ->
            assertEquals("<Types/>", zip.getInputStream(zip.getEntry("[Content_Types].xml")).readBytes().decodeToString())
            assertEquals("<p:sld/>", zip.getInputStream(zip.getEntry("ppt/slides/slide1.xml")).readBytes().decodeToString())
            assertEquals("GIF89a", zip.getInputStream(zip.getEntry("ppt/media/image.gif")).readBytes().decodeToString())
        }
    }

    @Test
    fun rejectsNonZipInput() {
        val input = temp.newFile("broken.pptx")
        input.writeText("not a zip")
        val output = temp.newFile("out.pptx")
        val work = temp.newFolder("work2")
        val error = assertThrows(ProcessFailure::class.java) {
            kotlinx.coroutines.runBlocking {
                PptxCompressor.compress(
                    input = input,
                    output = output,
                    level = Level.STANDARD,
                    workDir = work,
                    onProgress = silenceProgress(),
                )
            }
        }
        assertTrue(error.message!!.startsWith("无法读取 PPTX"))
    }
}
