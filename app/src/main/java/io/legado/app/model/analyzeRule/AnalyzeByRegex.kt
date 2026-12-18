package io.legado.app.model.analyzeRule

import androidx.annotation.Keep
import androidx.collection.LruCache
import java.util.regex.Pattern

@Keep
object AnalyzeByRegex {

    // 正则模式解析是搜索/目录/正文的必经路径，regs 里每一层、每次递归原来都现场
    // Pattern.compile 同一个模式串。Pattern 不可变且线程安全，按模式串缓存即可，
    // 语义与每次 compile 完全一致。无上限会有内存风险（模式串来自书源、用户可编辑），
    // 512 条足够覆盖当前在用的规则。
    private val patternCache = LruCache<String, Pattern>(512)

    private fun compilePattern(regex: String): Pattern =
        patternCache.get(regex) ?: Pattern.compile(regex).also { patternCache.put(regex, it) }

    fun getElement(res: String, regs: Array<String>, index: Int = 0): List<String>? {
        var vIndex = index
        val resM = compilePattern(regs[vIndex]).matcher(res)
        if (!resM.find()) {
            return null
        }
        // 判断索引的规则是最后一个规则
        return if (vIndex + 1 == regs.size) {
            // 新建容器
            val info = arrayListOf<String>()
            for (groupIndex in 0..resM.groupCount()) {
                info.add(resM.group(groupIndex)!!)
            }
            info
        } else {
            val result = StringBuilder()
            do {
                result.append(resM.group())
            } while (resM.find())
            getElement(result.toString(), regs, ++vIndex)
        }
    }

    fun getElements(res: String, regs: Array<String>, index: Int = 0): List<List<String>> {
        var vIndex = index
        val resM = compilePattern(regs[vIndex]).matcher(res)
        if (!resM.find()) {
            return arrayListOf()
        }
        // 判断索引的规则是最后一个规则
        if (vIndex + 1 == regs.size) {
            // 创建书息缓存数组
            val books = ArrayList<List<String>>()
            // 提取列表
            do {
                // 新建容器
                val info = arrayListOf<String>()
                for (groupIndex in 0..resM.groupCount()) {
                    info.add(resM.group(groupIndex) ?: "")
                }
                books.add(info)
            } while (resM.find())
            return books
        } else {
            val result = StringBuilder()
            do {
                result.append(resM.group())
            } while (resM.find())
            return getElements(result.toString(), regs, ++vIndex)
        }
    }
}