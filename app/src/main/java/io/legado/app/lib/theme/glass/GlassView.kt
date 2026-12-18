package io.legado.app.lib.theme.glass

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.util.AttributeSet
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import io.legado.app.R
import io.legado.app.lib.theme.backgroundColor
import io.legado.app.utils.ColorUtils
import io.legado.app.utils.dpToPx

/**
 * 通用液态玻璃容器。
 *
 * 解决的问题：底栏那套逻辑（截背后 → 降采样 → 模糊 → 圆角贴回）
 * 不该只服务底栏。弹窗、阅读菜单、搜索栏的本质需求一模一样，
 * 差别只有三处：圆角、透明度和「背后是谁」。
 *
 * 背后是谁 —— 三种给法，按优先级：
 * 1. [blurTargetId]：XML 里指定某个 View 的 id，在 attach 后从同一棵视图树里找。
 *    适合阅读页（`@id/read_view` 就在布局里）。
 * 2. [setBlurTarget]：代码注入。适合底栏（pager 由 Activity 持有）。
 * 3. 都没给：**自动往上找**根视图，取玻璃自己之前的那个兄弟节点。
 *    弹窗场景最常用 —— 弹窗在 Dialog 自己的窗口里，背后没有兄弟可截，
 *    此时退回半透明（见 [fallbackAlpha]），不硬截一片空白。
 *
 * 性能上沿用底栏的三条纪律（降采样、低频刷新、裁剪绘制区域），细节见 [GlassBlur]。
 */
class GlassView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    /** 模糊背后的半径（降采样后的像素尺度） */
    private var blurRadius = 14

    /** 圆角。默认 0 = 直角；胶囊式传 [CORNER_PILL] 由高度现算 */
    private var cornerRadiusDp = 0f

    /** 找不到可截的底层时用的不透明度（0~1）。0.94 足够挡住内容又不失透感 */
    var fallbackAlpha = 0.94f

    private var blurTarget: View? = null
    private var blurTargetId = View.NO_ID
    private var blurBitmap: Bitmap? = null

    private val glassIsLight: Boolean
        get() = ColorUtils.isColorLight(context.backgroundColor)

    init {
        attrs?.let { readAttrs(it) }
        // 玻璃自己不吃触摸，内容由子 View 处理
        isClickable = false
    }

    private fun readAttrs(attrs: AttributeSet) {
        val a = context.obtainStyledAttributes(attrs, R.styleable.GlassView)
        try {
            blurRadius = a.getInt(R.styleable.GlassView_glassBlurRadius, blurRadius)
            cornerRadiusDp = a.getFloat(R.styleable.GlassView_glassCornerRadius, 0f)
            fallbackAlpha = a.getFloat(R.styleable.GlassView_glassFallbackAlpha, fallbackAlpha)
            blurTargetId = a.getResourceId(R.styleable.GlassView_glassTarget, View.NO_ID)
        } finally {
            a.recycle()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            applySurface()
            refreshBlur()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attachOutline()
        post { refreshBlur() }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        blurBitmap?.recycle()
        blurBitmap = null
    }

    /** 代码注入背后那一层（由 Activity/Fragment 持有 View 时用） */
    fun setBlurTarget(target: View?) {
        blurTarget = target
        refreshBlur()
    }

    /** 重截一次背后的内容。滚动停下、页面切换、主题切换后调用 */
    fun refreshBlur() {
        if (width <= 0 || height <= 0) return
        val target = resolveTarget() ?: run {
            // 没有可截的底层（比如弹窗）：退回半透明玻璃，别让背景空着
            blurBitmap?.recycle()
            blurBitmap = null
            applySurface()
            return
        }
        if (!target.isAttachedToWindow || target.width <= 0 || target.height <= 0) return
        post {
            val bitmap = GlassBlur.capture(target, this, blurRadius) ?: return@post
            blurBitmap?.recycle()
            blurBitmap = bitmap
            applySurface()
        }
    }

    /**
     * 找"玻璃背后真正的内容"。
     *
     * 顺序：显式注入 → XML 指定 id → 同层前一个兄弟 → 父层继续往前找。
     * 最后那步是为了兼容阅读菜单这类"玻璃是最后一个子 View"的布局：
     * 它的兄弟就是正文 ReadView，正好该糊。
     */
    private fun resolveTarget(): View? {
        blurTarget?.let { return it }
        if (blurTargetId != View.NO_ID) {
            (rootView as? View)?.findViewById<View>(blurTargetId)?.let { return it }
        }
        return findSiblingBehind(this)
    }

    private fun findSiblingBehind(view: View): View? {
        var current = view
        while (true) {
            val parent = current.parent as? android.view.ViewGroup ?: return null
            val index = parent.indexOfChild(current)
            // 从自己前面一个兄弟开始往回数，第一个可见且有面积的当作底层
            for (i in index - 1 downTo 0) {
                val sibling = parent.getChildAt(i)
                if (sibling.visibility == View.VISIBLE && sibling.width > 0) {
                    return sibling
                }
            }
            // 同层没有可用的，往上一层继续找（玻璃常包在某个容器里）
            current = parent
            if (current.parent == null) return null
        }
    }

    private fun applySurface() {
        val radius = if (cornerRadiusDp == CORNER_PILL) height / 2f else cornerRadiusDp.dpToPx()
        val night = !glassIsLight

        val surfaceColor = ContextCompat.getColor(
            context,
            if (night) R.color.glass_surface_panel_night else R.color.glass_surface_panel
        )
        val strokeColor = ContextCompat.getColor(
            context,
            if (night) R.color.glass_stroke_panel_night else R.color.glass_stroke_panel
        )

        // 有糊面：色罩用 XML 里的 alpha（通透）
        // 没糊面：色罩要几乎不透明，否则透出来的就是"脏"而不是"玻璃"
        val face = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            if (blurBitmap != null) {
                setColor(surfaceColor)
            } else {
                setColor(ColorUtils.adjustAlpha(surfaceColor, fallbackAlpha))
            }
            setStroke(1.dpToPx().coerceAtLeast(1), strokeColor)
        }

        val blur = blurBitmap?.let { GlassBlur.toRoundedDrawable(it, radius) }
        background = if (blur != null) {
            LayerDrawable(arrayOf(blur, face))
        } else {
            face
        }
        backgroundTintList = null

        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }
        invalidateOutline()
    }

    private fun attachOutline() {
        if (elevation > 0f) return
        // 玻璃浮层默认给一点投影，否则和背景糊在一起分不出层次
        elevation = 6.dpToPx().toFloat()
        clipToOutline = false
        invalidateOutline()
    }

    companion object {
        /** 圆角传这个值 = 胶囊（高度的一半） */
        const val CORNER_PILL = -1f
    }
}
