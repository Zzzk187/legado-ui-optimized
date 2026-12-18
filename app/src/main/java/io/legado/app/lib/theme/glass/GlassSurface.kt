package io.legado.app.lib.theme.glass

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import android.view.ViewOutlineProvider
import androidx.core.content.ContextCompat
import io.legado.app.R
import io.legado.app.lib.theme.backgroundColor
import io.legado.app.utils.ColorUtils
import io.legado.app.utils.dpToPx

/**
 * 把任意 View 变成一块液态玻璃。
 *
 * 为什么单独立一个函数，而不是都用 [GlassView]：
 * 工程里大量浮层是**已有具体类型的控件**（阅读菜单的 `ll_bottom_bg` 是
 * LinearLayout 且带竖向子项、标题栏是 TitleBar、搜索栏是 LinearLayout）。
 * 把它们换成 FrameLayout 派生的 GlassView 会改变子项的排布语义
 * （LinearLayout 的子项是依次排列，FrameLayout 是叠放）——
 * 布局会直接崩掉。
 *
 * 所以这里只做一件事：算出糊面 + 色罩，塞进 `view.background`。
 * 控件类型、子项结构、触摸行为全都不动。这是"只换皮不动骨"。
 *
 * 与 [GlassView] 的分工：
 * - 新写的浮层 → 用 [GlassView]（自带尺寸监听、自动刷新、生命周期回收）
 * - 已存在的控件 → 调这里的 [apply]，由调用方在自己的时机调 [refresh]
 */
object GlassSurface {

    /**
     * 记录哪些 View 贴了玻璃，刷新时用。
     * 用 WeakHashMap 是为了不让被销毁的界面（阅读页退出后仍可能被静态持有）
     * 一直挂着位图 —— 那会是很实在的泄漏。
     */
    private val registry = java.util.WeakHashMap<View, Entry>()

    private class Entry(
        var target: View?,
        var radius: Int,
        var cornerPx: Float,
        var bottomOnly: Boolean = false,
        var overlayAlpha: Float? = null,
        var bitmap: Bitmap? = null
    )

    /**
     * 给 [view] 上玻璃。
     *
     * @param target 玻璃背后那一层（必须 z 序更低）。传 null 时退回半透明
     * @param radius 模糊半径
     * @param cornerPx 圆角像素；传 [CORNER_PILL] 表示胶囊（按高度一半现算）
     * @param bottomOnly 只圆下面两个角。顶部贴着状态栏的标题栏必须用这个 ——
     *        上面两个角圆了会露出状态栏，视觉上像一块悬空的板子
     * @param overlayAlpha 覆盖色罩的不透明度（0~1）。null = 用令牌里的值。
     *        为什么要这个口子：模糊只能软化边缘，消不掉"大字号"。
     *        阅读页顶栏背后是章节大字标题，糊完之后仍是可辨认的字块，
     *        压在"测试书"下面就成了脏影子。这种场合得靠不透明度压下去 ——
     *        承载文字的密度越高，玻璃就要越"厚"。
     */
    fun apply(
        view: View,
        target: View?,
        radius: Int = 14,
        cornerPx: Float = 0f,
        bottomOnly: Boolean = false,
        overlayAlpha: Float? = null
    ) {
        val entry = registry.getOrPut(view) { Entry(target, radius, cornerPx) }
        // 注意：这里不能写成 `registry.getOrPut(view){...}.apply { this.target = target }`。
        // 在 Entry.apply 的作用域里，右边的 `target`（以及 radius / cornerPx /
        // bottomOnly / overlayAlpha）会优先解析成 **Entry 自己的属性**，
        // 于是 `this.overlayAlpha = overlayAlpha` 变成自赋值，参数被静默丢弃 ——
        // 表现为"传了 overlayAlpha 但界面还是令牌默认值"。
        // 换成显式赋值，右边的名字只在参数作用域里存在。
        entry.target = target
        entry.radius = radius
        entry.cornerPx = cornerPx
        entry.bottomOnly = bottomOnly
        entry.overlayAlpha = overlayAlpha
        view.backgroundTintList = null
        paint(view, entry)
        // 首帧尺寸可能还没算出来，layout 之后再刷一次
        if (view.width <= 0) view.post { refresh(view) } else refresh(view)
    }

    /** 重截背后的内容。滚动停下 / 页面切换 / 主题切换后调 */
    fun refresh(view: View) {
        val entry = registry[view] ?: return
        val target = entry.target
        if (view.width <= 0 || view.height <= 0) return
        if (target == null || !target.isAttachedToWindow ||
            target.width <= 0 || target.height <= 0
        ) {
            entry.bitmap?.recycle()
            entry.bitmap = null
            paint(view, entry)
            return
        }
        view.post {
            val bitmap = GlassBlur.capture(target, view, entry.radius) ?: return@post
            entry.bitmap?.recycle()
            entry.bitmap = bitmap
            paint(view, entry)
        }
    }

    /** 解绑并释放（界面销毁时调，避免位图留着） */
    fun release(view: View) {
        registry.remove(view)?.bitmap?.recycle()
    }

    private fun paint(view: View, entry: Entry) {
        android.util.Log.d(
            "GlassDbg",
            "paint ${view.javaClass.simpleName}@${Integer.toHexString(System.identityHashCode(view))} " +
                "overlayAlpha=${entry.overlayAlpha} radius=${entry.radius} " +
                "corner=${entry.cornerPx} bottomOnly=${entry.bottomOnly} " +
                "hasBitmap=${entry.bitmap != null} w=${view.width} h=${view.height}"
        )
        val context = view.context
        val night = !ColorUtils.isColorLight(context.backgroundColor)
        val corner = if (entry.cornerPx < 0f) view.height / 2f else entry.cornerPx

        val surfaceColor = ContextCompat.getColor(
            context,
            if (night) R.color.glass_surface_panel_night else R.color.glass_surface_panel
        )
        val strokeColor = ContextCompat.getColor(
            context,
            if (night) R.color.glass_stroke_panel_night else R.color.glass_stroke_panel
        )

        val face = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            // 只圆下两个角：上沿用 0，下沿用 corner —— 顺序是
            // (左上, 右上, 右下, 左下)
            cornerRadii = if (entry.bottomOnly) {
                floatArrayOf(0f, 0f, corner, corner, corner, corner, 0f, 0f)
            } else {
                floatArrayOf(corner, corner, corner, corner, corner, corner, corner, corner)
            }
            // 有糊面→用令牌/调用方给的通透 alpha；没糊面→几乎不透明
            if (entry.bitmap != null) {
                val alpha = entry.overlayAlpha
                // 注意用 withAlpha 而不是 adjustAlpha：
                // adjustAlpha 是"在原 alpha 上乘一个因子"，令牌本身已经带 0.78，
                // 再乘 0.92 会变成 0.72 —— 越"加厚"反而越透。
                // 这里要的是**绝对**不透明度，所以直接把 alpha 设进去。
                setColor(
                    if (alpha != null) ColorUtils.withAlpha(surfaceColor, alpha)
                    else surfaceColor
                )
            } else {
                setColor(ColorUtils.adjustAlpha(surfaceColor, 0.94f))
            }
            setStroke(1.dpToPx().coerceAtLeast(1), strokeColor)
        }

        val blur = entry.bitmap?.takeIf { !it.isRecycled }
            ?.let { GlassBlur.toRoundedDrawable(it, if (entry.bottomOnly) 0f else corner) }

        view.background = if (blur != null) LayerDrawable(arrayOf(blur, face)) else face
        view.backgroundTintList = null

        if (corner > 0f) {
            view.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, outline: Outline) {
                    if (entry.bottomOnly) {
                        val path = android.graphics.Path().apply {
                            addRoundRect(
                                0f, 0f, v.width.toFloat(), v.height.toFloat(),
                                floatArrayOf(0f, 0f, corner, corner, corner, corner, 0f, 0f),
                                android.graphics.Path.Direction.CW
                            )
                        }
                        outline.setPath(path)
                    } else {
                        outline.setRoundRect(0, 0, v.width, v.height, corner)
                    }
                }
            }
            view.invalidateOutline()
        }
    }

    /** 给一个 View 找它背后最近的兄弟（阅读菜单、搜索栏这类同层浮层用） */
    fun findSiblingBehind(view: View): View? {
        var current: View = view
        while (true) {
            val parent = current.parent as? android.view.ViewGroup ?: return null
            for (i in parent.indexOfChild(current) - 1 downTo 0) {
                val sibling = parent.getChildAt(i)
                if (sibling.visibility == View.VISIBLE && sibling.width > 0) return sibling
            }
            current = parent
            if (current.parent == null) return null
        }
    }

    /** 圆角传这个值 = 胶囊 */
    const val CORNER_PILL = -1f

    /**
     * 让 [view] 透过同窗口里 id 为 [behindId] 的那一层。
     *
     * 这个方法存在的原因是踩过一个很隐蔽的坑：
     * 浮层控件通常在**构造函数 / init{}** 里就把背景设好，那时候它还没有
     * parent，`view.rootView` 返回的是**它自己**（不是 DecorView），
     * 于是 `rootView.findViewById(behindId)` 永远返回 null ——
     * 玻璃静默退回兜底色，看起来像"参数没生效"。
     *
     * 所以这里从 `rootView.rootView` 往上取真正的窗口根；如果仍取不到，
     * 用 `view.post` 兜一次：detached 状态下 post 的 Runnable 会进
     * HandlerActionQueue，等 attach 时 flush —— 正好是层级已就绪的时机。
     * 只重试一次，取不到就老实退回兜底色，不无限打转。
     */
    fun applyBehind(
        view: View,
        behindId: Int,
        radius: Int = 14,
        cornerPx: Float = CORNER_PILL,
        bottomOnly: Boolean = false,
        overlayAlpha: Float? = null,
        retried: Boolean = false
    ) {
        val decor = view.rootView.rootView
        val behind = decor.findViewById<View>(behindId)
        if (behind == null) {
            // 保留一次机会：attach 之后再试
            if (!retried) view.post { applyBehind(view, behindId, radius, cornerPx, bottomOnly, overlayAlpha, true) }
            else apply(view, null, radius, cornerPx, bottomOnly, overlayAlpha)
            return
        }
        apply(view, behind, radius, cornerPx, bottomOnly, overlayAlpha)
    }

    /** 直接用高度一半当圆角的便捷值判断 */
    fun isPill(cornerPx: Float) = cornerPx < 0f
}
