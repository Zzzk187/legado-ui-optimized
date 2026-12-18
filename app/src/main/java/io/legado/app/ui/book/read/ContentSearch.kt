package io.legado.app.ui.book.read

import androidx.collection.LruCache
import java.util.regex.Pattern

// 全文搜索时同一 query + flags 会对每一章正文各编译一次 Pattern（见
// SearchContentViewModel），整本搜下来重复几十上百次。Pattern 不可变且线程安全，
// 按 query + flags 缓存即可，key 用 Pair 避免字符串拼接的歧义；64 条足够覆盖
// 连续搜索。不能复用 RegexCache.toRegexCached —— 那会丢掉 LITERAL / CASE_INSENSITIVE
// 等 flags，改变搜索行为。
private val patternCache = LruCache<Pair<String, Int>, Pattern>(64)

private fun compilePattern(query: String, flags: Int): Pattern {
    val key = Pair(query, flags)
    patternCache.get(key)?.let { return it }
    return Pattern.compile(query, flags).also { patternCache.put(key, it) }
}

internal fun findContentMatches(
    text: String,
    query: String,
    regex: Boolean,
    matchCase: Boolean,
    checkActive: () -> Unit = {},
): List<IntRange> {
    if (query.isEmpty()) return emptyList()
    val flags = (if (regex) 0 else Pattern.LITERAL) or
        (if (matchCase) 0 else Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE)
    val matcher = compilePattern(query, flags).matcher(text)
    return buildList {
        checkActive()
        while (matcher.find()) {
            checkActive()
            add(matcher.start() until matcher.end())
        }
    }
}

internal fun cycleContentMatchIndex(index: Int, direction: Int, count: Int): Int {
    if (count == 0) return -1
    return ((index + direction) % count + count) % count
}
