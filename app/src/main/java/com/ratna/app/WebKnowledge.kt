package com.ratna.app

import android.text.Html
import android.util.Log
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.regex.Pattern

/** Free public web grounding: DuckDuckGo HTML results + Wikipedia fallback. */
object WebKnowledge {
    private const val TAG = "RatnaWebKnowledge"

    fun search(question: String): String {
        val q = question.trim().take(180)
        if (q.length < 3 || !needsSearch(q)) return ""

        val web = searchDuckDuckGo(q)
        val wikiBn = queryWiki("bn", q)
        val wikiEn = if (wikiBn.isBlank()) queryWiki("en", q) else ""
        return listOf(web, wikiBn, wikiEn).filter { it.isNotBlank() }
            .joinToString("\n\n---\n\n").take(6500)
    }

    private fun needsSearch(q: String): Boolean {
        val t = q.lowercase()
        val conversational = listOf(
            "হ্যালো", "হাই", "কেমন আছ", "ধন্যবাদ", "শুভ রাত্রি", "সুপ্রভাত",
            "ভালোবাসি", "তোমার নাম", "কে তুমি", "তোমাকে তৈরি করেছে", "কয়টা বাজে", "সময় কত",
            "ব্যাটারি কত", "খুলে দাও", "ওপেন কর", "চালু কর", "বন্ধ কর",
            "পিছনে যাও", "হোমে যাও", "স্ক্রিন পড়", "তুমি কী পারো"
        )
        if (conversational.any { t.contains(it) }) return false
        if (t.startsWith("[[action:") || t.startsWith("[স্ক্রিনে যা দেখা যাচ্ছে]")) return false
        return true
    }

    private fun searchDuckDuckGo(query: String): String {
        var conn: HttpURLConnection? = null
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val endpoint = "https://html.duckduckgo.com/html/?q=$encoded"
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 6500
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
                setRequestProperty("Accept", "text/html")
            }
            if (conn.responseCode !in 200..299) return ""
            val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }.take(500_000)
            val titlePattern = Pattern.compile(
                "<a[^>]*class=\"[^\"]*result__a[^\"]*\"[^>]*href=\"([^\"]+)\"[^>]*>(.*?)</a>",
                Pattern.CASE_INSENSITIVE or Pattern.DOTALL
            )
            val snippetPattern = Pattern.compile(
                "<(?:a|td)[^>]*class=\"[^\"]*result__snippet[^\"]*\"[^>]*>(.*?)</(?:a|td)>",
                Pattern.CASE_INSENSITIVE or Pattern.DOTALL
            )
            val titles = titlePattern.matcher(html)
            val snippets = snippetPattern.matcher(html)
            val snippetList = mutableListOf<String>()
            while (snippets.find() && snippetList.size < 8) snippetList.add(cleanHtml(snippets.group(1) ?: ""))
            val out = mutableListOf<String>()
            var index = 0
            while (titles.find() && out.size < 5) {
                val link = decodeRedirect(titles.group(1) ?: "")
                val title = cleanHtml(titles.group(2) ?: "")
                val snippet = snippetList.getOrNull(index).orEmpty()
                index++
                if (title.isNotBlank() && link.startsWith("http") && !link.contains("duckduckgo.com")) {
                    out.add("শিরোনাম: $title\nসারাংশ: ${snippet.take(550)}\nউৎস: $link")
                }
            }
            if (out.isEmpty()) "" else "ওয়েব অনুসন্ধানের ফলাফল (DuckDuckGo):\n" + out.joinToString("\n\n")
        } catch (e: Exception) {
            Log.w(TAG, "Web search failed", e)
            ""
        } finally { conn?.disconnect() }
    }

    private fun decodeRedirect(raw: String): String {
        val clean = raw.replace("&amp;", "&")
        val marker = "uddg="
        val i = clean.indexOf(marker)
        if (i >= 0) return try {
            java.net.URLDecoder.decode(clean.substring(i + marker.length).substringBefore('&'), "UTF-8")
        } catch (_: Exception) { clean }
        val decoded = try { java.net.URLDecoder.decode(clean, "UTF-8") } catch (_: Exception) { clean }
        return if (decoded.startsWith("//")) "https:$decoded" else decoded
    }

    @Suppress("DEPRECATION")
    private fun cleanHtml(value: String): String = Html.fromHtml(value, Html.FROM_HTML_MODE_LEGACY)
        .toString().replace(Regex("\\s+"), " ").trim()

    private fun queryWiki(language: String, query: String): String {
        var conn: HttpURLConnection? = null
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val endpoint = "https://${language}.wikipedia.org/w/api.php" +
                "?action=query&generator=search&gsrsearch=$encoded&gsrlimit=3" +
                "&prop=extracts%7Cinfo&exintro=1&explaintext=1&exchars=800" +
                "&inprop=url&format=json&utf8=1"
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4500
                readTimeout = 6000
                setRequestProperty("User-Agent", "RatnaAI-Android/1.3 (personal assistant)")
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) return ""
            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val pages = JSONObject(raw).optJSONObject("query")?.optJSONObject("pages") ?: return ""
            val results = mutableListOf<String>()
            val iterator = pages.keys()
            while (iterator.hasNext() && results.size < 3) {
                val page = pages.optJSONObject(iterator.next()) ?: continue
                val title = page.optString("title").trim()
                val extract = page.optString("extract").trim()
                val url = page.optString("fullurl").trim()
                if (title.isNotBlank() && extract.isNotBlank()) results.add("শিরোনাম: $title\nতথ্য: ${extract.take(800)}\nউৎস: $url")
            }
            if (results.isEmpty()) "" else "উইকিপিডিয়া অনুসন্ধানের ফলাফল ($language):\n" + results.joinToString("\n\n")
        } catch (e: Exception) {
            Log.w(TAG, "Wikipedia search failed", e)
            ""
        } finally { conn?.disconnect() }
    }
}
