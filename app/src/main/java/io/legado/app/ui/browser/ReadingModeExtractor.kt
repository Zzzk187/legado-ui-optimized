package io.legado.app.ui.browser

import io.legado.app.utils.HtmlFormatter
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * 阅读模式：把网页 HTML 提炼成可存成本地书的干净正文。
 *
 * 纯新增能力，不改动现有书源解析/阅读流程。启发式规则：
 * 1. 去掉脚本、样式、导航、页头页脚等噪音节点；
 * 2. 在常见正文容器里取文本最长的一块（article/main/.content 等）；
 * 3. 找不到足够的正文时回退到 body；
 * 4. 用 [HtmlFormatter] 去掉剩余标签、整理段落缩进。
 */
object ReadingModeExtractor {

    private const val MIN_CONTENT_LENGTH = 80

    private val noiseSelector =
        "script,style,noscript,nav,header,footer,aside,form,iframe,button,select,textarea,svg"

    private val contentSelectors = listOf(
        "article",
        "main",
        "[role=main]",
        ".post-content",
        ".article-content",
        ".entry-content",
        ".content-main",
        ".post_body",
        "#content",
        "#article",
        ".detail-content",
        ".article",
        ".content",
        ".text"
    )

    /** 优先 og:title → h1 → <title> → 调用方给的兜底值。 */
    fun extractTitle(html: String, fallback: String? = null): String {
        val doc = safeParse(html) ?: return fallback?.takeIf { it.isNotBlank() } ?: "网页文章"
        val ogTitle = doc.selectFirst("meta[property=og:title]")?.attr("content")
        val h1 = doc.selectFirst("h1")?.text()
        return (ogTitle?.takeIf { it.isNotBlank() }
            ?: h1?.takeIf { it.isNotBlank() }
            ?: doc.title().takeIf { it.isNotBlank() }
            ?: fallback?.takeIf { it.isNotBlank() }
            ?: "网页文章").trim()
    }

    /** 返回整理后的纯文本正文；无有效正文时返回空串。 */
    fun extractContent(html: String): String {
        val doc = safeParse(html) ?: return ""
        doc.select(noiseSelector).remove()

        var best: Element? = null
        var bestLength = 0
        for (selector in contentSelectors) {
            for (element in doc.select(selector)) {
                val length = element.text().length
                if (length > bestLength) {
                    best = element
                    bestLength = length
                }
            }
        }

        val target = if (bestLength >= MIN_CONTENT_LENGTH) best else doc.body()
        val rawHtml = target?.html() ?: return ""
        return HtmlFormatter.format(rawHtml).trim()
    }

    private fun safeParse(html: String): Document? = runCatching { Jsoup.parse(html) }.getOrNull()
}
