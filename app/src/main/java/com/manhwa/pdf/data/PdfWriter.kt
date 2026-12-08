package com.manhwa.pdf.data

import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.util.Locale

/**
 * Minimal streaming PDF writer: one JPEG = one page (page size = image size).
 * JPEG bytes are embedded as-is (DCTDecode), so memory use stays tiny and the
 * file is only as big as the JPEGs themselves.
 */
class PdfWriter(private val out: OutputStream) : Closeable {

    private val offsets = HashMap<Int, Long>()
    private val pageIds = ArrayList<Int>()
    private var pos = 0L
    private var nextObj = 3 // 1 = catalog, 2 = page tree

    init {
        writeText("%PDF-1.4\n")
        writeBytes(byteArrayOf(0x25, 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), 0x0A))
    }

    private fun writeText(s: String) {
        writeBytes(s.toByteArray(Charsets.ISO_8859_1))
    }

    private fun writeBytes(b: ByteArray) {
        out.write(b)
        pos += b.size
    }

    fun addJpegPage(jpeg: File, width: Int, height: Int) {
        val imgId = nextObj++
        val contId = nextObj++
        val pageId = nextObj++

        offsets[imgId] = pos
        writeText(
            "$imgId 0 obj\n<< /Type /XObject /Subtype /Image /Width $width /Height $height " +
                "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode " +
                "/Length ${jpeg.length()} >>\nstream\n"
        )
        FileInputStream(jpeg).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                pos += n
            }
        }
        writeText("\nendstream\nendobj\n")

        val content = "q\n$width 0 0 $height 0 0 cm\n/Im0 Do\nQ\n"
        offsets[contId] = pos
        writeText("$contId 0 obj\n<< /Length ${content.length} >>\nstream\n$content\nendstream\nendobj\n")

        offsets[pageId] = pos
        writeText(
            "$pageId 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $width $height] " +
                "/Resources << /XObject << /Im0 $imgId 0 R >> >> /Contents $contId 0 R >>\nendobj\n"
        )
        pageIds.add(pageId)
    }

    fun finish() {
        offsets[2] = pos
        val kids = pageIds.joinToString(" ") { "$it 0 R" }
        writeText("2 0 obj\n<< /Type /Pages /Kids [$kids] /Count ${pageIds.size} >>\nendobj\n")

        offsets[1] = pos
        writeText("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")

        val xrefPos = pos
        val total = nextObj
        writeText("xref\n0 $total\n")
        writeText("0000000000 65535 f \n")
        for (i in 1 until total) {
            writeText(String.format(Locale.US, "%010d 00000 n \n", offsets[i] ?: 0L))
        }
        writeText("trailer\n<< /Size $total /Root 1 0 R >>\nstartxref\n$xrefPos\n%%EOF\n")
        out.flush()
    }

    override fun close() {
        out.close()
    }
}
