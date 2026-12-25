package com.luopan.sky

import com.luopan.sky.export.StoredZipWriter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

class StoredZipWriterTest {
    @Test
    fun storedZipRoundTrip() {
        val tmp = Files.createTempDirectory("stored-zip").toFile()
        val a = File(tmp, "a.txt")
        val b = File(tmp, "b.bin")
        a.writeText("hello-stored-zip")
        b.writeBytes(byteArrayOf(1, 2, 3, 4, 5))

        val zipFile = File(tmp, "out.zip")
        StoredZipWriter.writeStoredZip(
            listOf(
                "folder/a.txt" to a,
                "b.bin" to b,
            ),
            zipFile,
        )

        ZipFile(zipFile).use { zf ->
            assertEquals(2, zf.size())
            val entryA = zf.getEntry("folder/a.txt")
            val entryB = zf.getEntry("b.bin")
            requireNotNull(entryA)
            requireNotNull(entryB)
            assertEquals(ZipEntry.STORED, entryA.method)
            assertEquals(ZipEntry.STORED, entryB.method)
            assertArrayEquals(a.readBytes(), zf.getInputStream(entryA).readBytes())
            assertArrayEquals(b.readBytes(), zf.getInputStream(entryB).readBytes())
        }
    }
}