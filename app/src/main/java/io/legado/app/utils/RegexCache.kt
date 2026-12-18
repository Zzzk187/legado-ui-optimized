package io.legado.app.utils

import androidx.collection.LruCache

/**
 * 全局正则缓存。
 *
 * 【为什么需要】
 * 项目里有大量「循环里现场编译正则」的调用点，典型的是这几类：
 *
 * - `bookUrl.matches(bs.bookUrlPattern!!.toRegex())` —— 遍历所有启用书源时，
 *   每个书源编译一次。一次「添加书籍」遇到几百个书源，就是几百次编译。
 * - `url.matches(it.toRegex())` —— RSS 黑白名单、TTS content-type 校验，
 *   按条目 / 按请求反复编译同一模式。
 * - `Regex(query).find(resultText)` —— 搜索结果高亮，同一个 query 每次都编译。
 *
 * `String.toRegex()` 每次都会走一遍 `Pattern.compile()`，而编译是整个正则
 * 处理里最贵的一步（要解析字符类、构建 NFA）。书源的 `bookUrlPattern`
 * 是**固定字符串**，编译结果与输入无关，重复编译纯属浪费。
 *
 * 【为什么用 LRU 而不是无上限 map】
 * 模式串来自书源，数量可达几千条且用户可编辑。无上限会有内存风险；
 * 512 条足够覆盖「当前正在用的那批书源」，且每条 Regex 只占几百字节。
 *
 * 【线程安全】
 * [androidx.collection.LruCache] 内部对 get/put 已加锁，[Regex] 自身不可变、
 * 匹配过程无共享可变状态，因此可以跨线程复用同一个实例。
 */
private const val MAX_CACHED_REGEX = 512

private val regexCache = LruCache<String, Regex>(MAX_CACHED_REGEX)

/**
 * 与 [String.toRegex] 语义完全一致，但对相同模式串复用已编译结果。
 *
 * 语法错误时的行为也与 [String.toRegex] 相同：直接抛
 * [java.util.regex.PatternSyntaxException]（异常不缓存，下次仍会重试）。
 */
fun String.toRegexCached(): Regex {
    regexCache.get(this)?.let { return it }
    val regex = Regex(this)
    regexCache.put(this, regex)
    return regex
}

/**
 * 用法同 `this.matches(regex)`，但正则由 [toRegexCached] 取得。
 *
 * 注意参数顺序：这里是「模式串在前、被匹配的串在后」，
 * 所以 `pattern.matchesCached(text)` 等价于 `text.matches(pattern.toRegex())`。
 */
fun String.matchesCached(text: CharSequence): Boolean = toRegexCached().matches(text)
