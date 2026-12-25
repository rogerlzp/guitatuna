package com.luopan.sky.export

import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object StoredZipWriter {
    fun writeStoredZip(files: List<Pair<String, File>>, outputZip: File) {
        outputZip.parentFile?.mkdirs()
        ZipOutputStream(outputZip.outputStream()).use { zos ->
            for ((name, file) in files) {
                val bytes = file.readBytes()
                val crc = CRC32()
                crc.update(bytes)
                val entry = ZipEntry(name).apply {
                    method = ZipEntry.STORED
                    size = bytes.size.toLong()
                    compressedSize = bytes.size.toLong()
                    this.crc = crc.value
                }
                zos.putNextEntry(entry)
                zos.write(bytes)
                zos.closeEntry()
            }
        }
    }
}