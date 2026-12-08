package com.manhwa.pdf.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Full job: list chapters -> download panels (parallel, in order, one at a time
 * on disk) -> stream a PDF into Downloads/ManhwaPDFs.
 */
class MangaJob(private val context: Context) {

    companion object {
        private const val PARALLEL = 4
        private const val MAX_PAGE_PX = 14000
    }

    private class Panel(val file: File, val width: Int, val height: Int)

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val scraper = Scraper(client)

    suspend fun run(req: JobRequest) {
        val tmp = File(context.cacheDir, "manhwa_${System.currentTimeMillis()}")
        var outUri: Uri? = null
        try {
            JobController.log("Opening ${req.url}")
            val loaded = withContext(Dispatchers.IO) { loadChapters(req) }
            val title = loaded.first
            val chapters = loaded.second
            JobController.log(
                "Found ${chapters.size} chapter(s): ${chapters.first().label} -> ${chapters.last().label}"
            )

            tmp.mkdirs()
            val panels = ArrayList<Panel>()
            val totalCh = chapters.size
            val semaphore = Semaphore(PARALLEL)

            for ((i, ch) in chapters.withIndex()) {
                val idx = i + 1
                currentCoroutineContext().ensureActive()
                JobController.progress(
                    5 + ((idx - 1) * 85 / totalCh),
                    "Downloading ${ch.label} ($idx/$totalCh)..."
                )
                JobController.log("[$idx/$totalCh] Scraping ${ch.label}")

                val imgUrls = withContext(Dispatchers.IO) { scraper.fetchChapterImages(ch.url) }
                JobController.log("  -> ${imgUrls.size} panel(s) found")

                val done = AtomicInteger(0)
                val results: List<List<Panel>> = coroutineScope {
                    imgUrls.mapIndexed { n, u ->
                        async(Dispatchers.IO) {
                            semaphore.withPermit {
                                val base = File(tmp, "%05d_%04d".format(idx, n))
                                val got = downloadPanel(u, ch.url, base, req.width)
                                val d = done.incrementAndGet()
                                val pct = 5 + (((idx - 1) * 85 + d * 85 / maxOf(1, imgUrls.size)) / totalCh)
                                JobController.progress(
                                    minOf(pct, 92),
                                    "Downloading ${ch.label} ($idx/$totalCh)... panel $d/${imgUrls.size}"
                                )
                                got
                            }
                        }
                    }.awaitAll()
                }
                for (r in results) panels.addAll(r)
            }

            if (panels.isEmpty()) throw IllegalStateException("No panel images could be downloaded.")

            JobController.progress(93, "Building PDF from ${panels.size} panels...")
            JobController.log("Compiling ${panels.size} pages into PDF (Chapter 1 at top)...")

            val firstNum = chapters.first().num.toInt()
            val lastNum = chapters.last().num.toInt()
            val filename = "${sanitize(title)}_Ch$firstNum-Ch$lastNum.pdf"

            val opened = withContext(Dispatchers.IO) { openOutput(filename) }
            val uri = opened.first
            outUri = uri

            withContext(Dispatchers.IO) {
                PdfWriter(BufferedOutputStream(opened.second, 64 * 1024)).use { pdf ->
                    for (p in panels) {
                        ensureActive()
                        pdf.addJpegPage(p.file, p.width, p.height)
                    }
                    pdf.finish()
                }
                val values = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                context.contentResolver.update(uri, values, null, null)
            }

            JobController.log("Saved PDF: Downloads/ManhwaPDFs/$filename")
            JobController.finishOk(filename, uri.toString(), "Done! Built $filename (${panels.size} panels).")
        } catch (e: CancellationException) {
            outUri?.let { deleteQuietly(it) }
            JobController.cancelled()
            throw e
        } catch (e: OutOfMemoryError) {
            outUri?.let { deleteQuietly(it) }
            JobController.log("ERROR: out of memory")
            JobController.fail("Out of memory. Try a smaller panel width (for example 600).")
        } catch (e: Exception) {
            outUri?.let { deleteQuietly(it) }
            JobController.log("ERROR: ${e.message}")
            JobController.fail(e.message ?: e.toString())
        } finally {
            tmp.deleteRecursively()
        }
    }

    private fun loadChapters(req: JobRequest): Pair<String, List<Scraper.Chapter>> {
        val title: String
        var chapters: List<Scraper.Chapter>

        // A pasted chapter URL is treated as a single chapter
        if (Scraper.CHAPTER_HREF.containsMatchIn(req.url)) {
            title = "Manhwa_Chapter"
            chapters = listOf(
                Scraper.Chapter(req.url, "Single Chapter", Scraper.extractChapterNumber(req.url))
            )
        } else {
            val r = scraper.fetchChapters(req.url)
            title = r.first
            chapters = r.second
        }

        if (chapters.isEmpty()) {
            throw IllegalStateException(
                "No chapters found on that page. Make sure it's a valid MangaRead / WP-Manga URL."
            )
        }

        val s = req.startCh
        if (s != null) chapters = chapters.filter { it.num >= s }
        val e = req.endCh
        if (e != null) chapters = chapters.filter { it.num <= e }

        if (chapters.isEmpty()) throw IllegalStateException("No chapters matched your selected chapter range.")
        return Pair(title, chapters)
    }

    private suspend fun downloadPanel(
        imgUrl: String,
        referer: String,
        destBase: File,
        targetWidth: Int,
    ): List<Panel> {
        for (attempt in 0 until 3) {
            currentCoroutineContext().ensureActive()
            try {
                val bytes = scraper.fetchBytes(imgUrl, referer)
                return processImage(bytes, destBase, targetWidth)
            } catch (e: CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                if (attempt == 2) JobController.log("Skipped image ($imgUrl): out of memory")
            } catch (e: Exception) {
                if (attempt == 2) JobController.log("Skipped image ($imgUrl): ${e.message}")
            }
        }
        return emptyList()
    }

    /** Decode, flatten on white, scale to targetWidth, save as JPEG (sliced if extremely tall). */
    private fun processImage(bytes: ByteArray, destBase: File, targetWidth: Int): List<Panel> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Not a readable image")

        var sample = 1
        if (targetWidth > 0) {
            while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            ?: throw IOException("Could not decode image")

        val outW = if (targetWidth > 0) targetWidth else decoded.width
        val outH = maxOf(1, Math.round(decoded.height.toDouble() * outW / decoded.width).toInt())

        val flat = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val panels = ArrayList<Panel>()
        try {
            try {
                val canvas = Canvas(flat)
                canvas.drawColor(Color.WHITE)
                val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(
                    decoded,
                    Rect(0, 0, decoded.width, decoded.height),
                    Rect(0, 0, outW, outH),
                    paint
                )
            } finally {
                decoded.recycle()
            }

            var y = 0
            var k = 0
            while (y < outH) {
                val h = minOf(MAX_PAGE_PX, outH - y)
                val part = if (y == 0 && h == outH) flat else Bitmap.createBitmap(flat, 0, y, outW, h)
                val f = File("${destBase.path}_$k.jpg")
                try {
                    val ok = FileOutputStream(f).use { part.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                    if (!ok) throw IOException("Could not save panel")
                } finally {
                    if (part !== flat) part.recycle()
                }
                panels.add(Panel(f, outW, h))
                y += h
                k += 1
            }
        } finally {
            flat.recycle()
        }
        return panels
    }

    private fun sanitize(name: String): String {
        val cleaned = name.replace(Regex("[\\\\/*?:\"<>|]+"), "").trim()
        return cleaned.ifEmpty { "manhwa_collection" }
    }

    private fun openOutput(filename: String): Pair<Uri, OutputStream> {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ManhwaPDFs")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Could not create the PDF in Downloads.")
        val stream = resolver.openOutputStream(uri)
            ?: throw IOException("Could not open the PDF for writing.")
        return Pair(uri, stream)
    }

    private fun deleteQuietly(uri: Uri) {
        try {
            context.contentResolver.delete(uri, null, null)
        } catch (e: Exception) {
            // ignore
        }
    }
}
