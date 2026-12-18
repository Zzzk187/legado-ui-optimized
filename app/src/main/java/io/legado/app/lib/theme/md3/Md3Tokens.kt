package io.legado.app.lib.theme.md3

import android.content.Context
import android.util.TypedValue
import androidx.annotation.AttrRes
import androidx.annotation.ColorInt

/**
 * Material 3 设计令牌的代码侧访问入口。
 *
 * 令牌由 Base.AppTheme 全局注入，布局中可直接用 `?attr/legadoXxx` 引用；
 * 本对象让 Kotlin 代码也能读取同一套令牌，保证 XML 与代码两侧取值一致。
 *
 * 所有读取都走 `context.theme.obtainStyledAttributes`，因此会跟随当前 Activity
 * 主题（含动态换肤与 DayNight），不做任何硬编码缓存。
 */
object Md3Tokens {

    /** 读取一个颜色令牌；未定义时返回 [fallback]。 */
    @JvmStatic
    @ColorInt
    fun colorOf(context: Context, @AttrRes attr: Int, @ColorInt fallback: Int = 0): Int {
        val a = context.theme.obtainStyledAttributes(intArrayOf(attr))
        return try {
            a.getColor(0, fallback)
        } finally {
            a.recycle()
        }
    }

    /** 读取一个 dimension 令牌，返回像素值；未定义时返回 [fallback]。 */
    @JvmStatic
    fun dimenOf(context: Context, @AttrRes attr: Int, fallback: Float = 0f): Float {
        val a = context.theme.obtainStyledAttributes(intArrayOf(attr))
        return try {
            a.getDimension(0, fallback)
        } finally {
            a.recycle()
        }
    }

    /** 解析令牌到 TypedValue，供需要类型信息的调用方自行读取。 */
    @JvmStatic
    fun resolve(context: Context, @AttrRes attr: Int): TypedValue {
        val value = TypedValue()
        context.theme.resolveAttribute(attr, value, true)
        return value
    }
}
