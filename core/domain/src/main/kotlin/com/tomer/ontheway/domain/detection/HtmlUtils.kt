package com.tomer.ontheway.domain.detection

/**
 * Minimal, dependency-free HTML handling for email bodies (SPEC.md section 5.1). Deliberately
 * not a real HTML parser (e.g. Jsoup) - that would be a JVM-only dependency and :core:domain must
 * stay pure Kotlin stdlib to remain KMP-portable.
 */
object HtmlUtils {
    private val scriptStyleRegex = Regex("(?is)<(script|style)[^>]*>.*?</\\1>")
    private val tagRegex = Regex("<[^>]+>")
    private val hrefRegex = Regex("""href\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val whitespaceRegex = Regex("\\s+")

    fun stripTags(html: String): String {
        if (html.isBlank()) return ""
        val withoutScripts = scriptStyleRegex.replace(html, " ")
        val withoutTags = tagRegex.replace(withoutScripts, " ")
        return decodeEntities(withoutTags).replace(whitespaceRegex, " ").trim()
    }

    fun extractHrefs(html: String): List<String> =
        hrefRegex.findAll(html).map { it.groupValues[1] }.toList()

    private fun decodeEntities(text: String): String = text
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
}
