@file:Suppress("unused")

package io.legado.app.utils

import android.annotation.SuppressLint
import android.icu.text.Collator
import android.icu.util.ULocale
import android.net.Uri
import android.text.Editable
import cn.hutool.core.net.URLEncodeUtil
import io.legado.app.constant.AppPattern
import io.legado.app.constant.AppPattern.dataUriRegex
import java.io.File
import java.lang.Character.codePointCount
import java.lang.Character.offsetByCodePoints
import java.net.InetAddress
import java.util.Locale
import java.util.regex.Pattern
import androidx.core.net.toUri

fun String?.safeTrim() = if (this.isNullOrBlank()) null else this.trim()

fun String?.isContentScheme(): Boolean = this?.startsWith("content://") == true

fun String.toEditable(): Editable = Editable.Factory.getInstance().newEditable(this)

fun String.parseToUri(): Uri {
    return if (isUri()) this.toUri() else {
        Uri.fromFile(File(this))
    }
}

fun String?.isUri(): Boolean {
    this ?: return false
    return this.startsWith("file://", true) || isContentScheme()
}

fun String?.isAbsUrl() =
    this?.let {
        it.startsWith("http://", true) || it.startsWith("https://", true)
    } ?: false

fun String?.isDataUrl() =
    this?.let {
        dataUriRegex.matches(it)
    } ?: false

fun String?.isJson(): Boolean =
    this?.run {
        val str = this.trim()
        when {
            str.startsWith("{") && str.endsWith("}") -> true
            str.startsWith("[") && str.endsWith("]") -> true
            else -> false
        }
    } ?: false

fun String?.isJsonObject(): Boolean =
    this?.run {
        val str = this.trim()
        str.startsWith("{") && str.endsWith("}")
    } ?: false

fun String?.isJsonArray(): Boolean =
    this?.run {
        val str = this.trim()
        str.startsWith("[") && str.endsWith("]")
    } ?: false

fun String?.isXml(): Boolean =
    this?.run {
        val str = this.trim()
        str.startsWith("<") && str.endsWith(">")
    } ?: false

/**
 * `isTrue` 的"假值"匹配：false / no / not / 0 / 0.0（大小写不敏感）。
 *
 * 【为什么提到这里】`isTrue()` 是书源规则里判断开关的通用入口
 * （`AnalyzeRule` 每次取布尔字段都走它），一次搜索/详情解析会调用几十上百次，
 * 而原来每次都在方法体里 `"...".toRegex()` —— 等于每次重新编译同一个模式。
 * 固定字面量，编译结果与输入无关，提到 object 级只编译一次。
 */
private val FALSE_VALUE_REGEX = "(?i)^(?:false|no|not|0|0\\.0)$".toRegex()

fun String?.isTrue(nullIsTrue: Boolean = false): Boolean {
    if (this.isNullOrBlank() || this == "null") {
        return nullIsTrue
    }
    return !this.trim().matches(FALSE_VALUE_REGEX)
}

fun String.isHex(): Boolean {
    return all {c ->
        c in '0'..'9' || c in 'A'..'F' || c in 'a'..'f'
    }
}

fun String.splitNotBlank(vararg delimiter: String, limit: Int = 0): Array<String> = run {
    this.split(*delimiter, limit = limit).map { it.trim() }.filterNot { it.isBlank() }
        .toTypedArray()
}

fun String.splitNotBlank(regex: Regex, limit: Int = 0): Array<String> = run {
    this.split(regex, limit).map { it.trim() }.filterNot { it.isBlank() }.toTypedArray()
}

/**
 * Returns the normalized group list after an exact rename, or null when [oldGroup]
 * is not a complete group member.
 */
fun String?.renameGroupExact(oldGroup: String, newGroup: String?): String? {
    val groups = this
        ?.splitNotBlank(AppPattern.splitGroupRegex)
        ?.toCollection(linkedSetOf())
        ?: return null
    if (!groups.remove(oldGroup)) return null
    if (!newGroup.isNullOrEmpty()) {
        groups.addAll(newGroup.splitNotBlank(AppPattern.splitGroupRegex))
    }
    return groups.joinToString(",")
}

/**
 * 中文排序比较器缓存。cnCompare 被 24+ 处调用，且几乎全在 sortedWith 比较器里，
 * 一次 N 元素排序会调用 O(N log N) 次。Collator.getInstance 每次都要加载排序规则
 * 数据（ICU 分支尤其昂贵），是实打实的热点。
 *
 * Collator（ICU 与 java.text）官方均标注非线程安全，故两条分支都用 ThreadLocal
 * 隔离，每个线程持有一个实例。ThreadLocal.get() 只是 Map 查找，远比反复构造
 * Collator 便宜；同一 locale、默认设置的比较器，缓存后比较行为与每次新建完全一致。
 */
private val chineseCollator = ThreadLocal.withInitial {
    Collator.getInstance(ULocale.SIMPLIFIED_CHINESE)!!
}

private val javaChineseCollator = ThreadLocal.withInitial {
    java.text.Collator.getInstance(Locale.CHINA)!!
}

@SuppressLint("ObsoleteSdkInt")
fun String.cnCompare(other: String): Int {
    return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
        chineseCollator.get()!!.compare(this, other)
    } else {
        javaChineseCollator.get()!!.compare(this, other)
    }
}

/**
 * 字符串所占内存大小
 */
fun String?.memorySize(): Int {
    this ?: return 0
    return 40 + 2 * length
}

/**
 * 是否中文
 */
fun String.isChinese(): Boolean {
    val p = Pattern.compile("[\u4e00-\u9fa5]")
    val m = p.matcher(this)
    return m.find()
}

/**
 * 将字符串拆分为单个字符,包含emoji
 */
fun CharSequence.toStringArray(): Array<String> {
    var codePointIndex = 0
    return try {
        Array(codePointCount(this, 0, length)) {
            val start = codePointIndex
            codePointIndex = offsetByCodePoints(this, start, 1)
            substring(start, codePointIndex)
        }
    } catch (e: Exception) {
        split("").toTypedArray()
    }
}

fun String.escapeRegex(): String {
    return replace(AppPattern.regexCharRegex, "\\\\$0")
}

fun String.encodeURI(): String = URLEncodeUtil.encodeQuery(this)

fun String.normalizeFileName(): String {
    return replace(AppPattern.fileNameRegex2, "_")
}

/**
 * 将ip字符串转为InetAddress
 */
fun String.parseIpsFromString(): List<InetAddress>? =
    split(",")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .mapNotNull { it.runCatching { InetAddress.getByName(this) }.getOrNull() }
        .takeIf { it.isNotEmpty() }


fun String.quoteReplacementJs(): String {
    if (!this.contains('\\')) {
        return this
    }
    val sb = StringBuilder()
    for (c in this) {
        if (c == '\\') {
            sb.append("\\\\")
        } else {
            sb.append(c)
        }
    }
    return sb.toString()
}
