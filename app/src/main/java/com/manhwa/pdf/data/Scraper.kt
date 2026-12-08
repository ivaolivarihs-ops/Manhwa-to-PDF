package com.manhwa.pdf.data

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.io.IOException
import java.net.URL

/** MangaRead / WP-Manga scraping. Blocking calls: run them on Dispatchers.IO. */
class Scraper(private val client: OkHttpClient) {

    data class Chapter(val url: String, val label: String, val num: Double)

    companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

        private val CHAPTER_NUM = Regex("chapter[-_\\s]*(\\d+(?:[.-]\\d+)?)", RegexOption.IGNORE_CASE)
        private val ANY_NUM = Regex("(\\d+(?:\\.\\d+)?)")
        val CHAPTER_HREF = Regex("/chapter[-_]?\\d+", RegexOption.IGNORE_CASE)

        /** Sort key so Chapter 1 is first, then 2, 3, ..., 24.1 */
        fun extractChapterNumber(text: String): Double {
            val m = CHAPTER_NUM.find(text) ?: ANY_NUM.find(text) ?: return 999999.0
            return m.groupValues[1].replace("-", ".").toDoubleOrNull() ?: 999999.0
        }

        fun joinUrl(base: String, rel: String): String {
            return try {
                URL(URL(base), rel.trim()).toString()
            } catch (e: Exception) {
                rel.trim()
            }
        }
    }

    private fun newRequest(url: String, referer: String?): Request.Builder {
        val b = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept-Language", "en-US,en;q=0.9")
        if (referer != null) b.header("Referer", referer)
        return b
    }

    private fun execString(req: Request): String {
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} for ${req.url}")
            resp.body?.string() ?: ""
        }
    }

    fun fetchBytes(url: String, referer: String): ByteArray {
        val req = newRequest(url, referer).build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            resp.body?.bytes() ?: ByteArray(0)
        }
    }

    private fun parseChapterLinks(doc: Document, baseUrl: String): List<Chapter> {
        var anchors: List<Element> = doc.select("li.wp-manga-chapter a")
        if (anchors.isEmpty()) {
            anchors = doc.select("a[href]").filter { CHAPTER_HREF.containsMatchIn(it.attr("href")) }
        }
        val seen = HashSet<String>()
        val out = ArrayList<Chapter>()
        for (a in anchors) {
            val raw = a.attr("href").trim()
            if (raw.isEmpty()) continue
            val href = joinUrl(baseUrl, raw)
            if (href in seen || href.contains("wp-login.php")) continue
            seen.add(href)
            var label = a.text().trim()
            if (label.isEmpty()) label = href.trimEnd('/').substringAfterLast('/')
            out.add(Chapter(href, label, extractChapterNumber("$href $label")))
        }
        return out
    }

    fun fetchChapters(mangaUrl: String): Pair<String, List<Chapter>> {
        val html = execString(newRequest(mangaUrl, null).build())
        val doc = Jsoup.parse(html, mangaUrl)
        val title = doc.selectFirst("div.post-title h1, h1")?.text()?.trim().orEmpty().ifBlank { "Manhwa" }

        var chapters = parseChapterLinks(doc, mangaUrl)

        // Some WP-Manga sites load the chapter list through an AJAX endpoint
        if (chapters.isEmpty()) {
            try {
                val ajaxUrl = mangaUrl.trimEnd('/') + "/ajax/chapters/"
                val req = newRequest(ajaxUrl, mangaUrl).post("".toRequestBody()).build()
                val body = execString(req)
                chapters = parseChapterLinks(Jsoup.parse(body, mangaUrl), mangaUrl)
            } catch (e: Exception) {
                JobController.log("AJAX chapter list failed: ${e.message}")
            }
        }

        // Ascending: Chapter 1 at the top, then 2, 3, ...
        val sorted = chapters.sortedWith(compareBy<Chapter>({ it.num }, { it.url }))
        return Pair(title, sorted)
    }

    fun fetchChapterImages(chapterUrl: String): List<String> {
        val html = execString(newRequest(chapterUrl, chapterUrl).build())
        val doc = Jsoup.parse(html, chapterUrl)

        var imgs: List<Element> = doc.select(".reading-content img.wp-manga-chapter-img, .reading-content img")
        if (imgs.isEmpty()) imgs = doc.select("img.wp-manga-chapter-img")

        val urls = ArrayList<String>()
        for (img in imgs) {
            var src = img.attr("data-src").trim()
            if (src.isEmpty()) src = img.attr("data-lazy-src").trim()
            if (src.isEmpty()) src = img.attr("src").trim()
            if (src.isEmpty() || src.startsWith("data:")) continue
            urls.add(joinUrl(chapterUrl, src))
        }
        return urls
    }
}
