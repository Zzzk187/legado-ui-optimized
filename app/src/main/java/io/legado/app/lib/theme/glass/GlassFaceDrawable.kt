package io.legado.app.lib.theme.glass

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * 悬浮胶囊的"玻璃面"：底色 + 顶部高光 + 描边，**几何只有一份**。
 *
 * 【为什么需要这个类】
 * 原来高光是独立的 GradientDrawable，叠在胶囊面上，再用
 * `setLayerInset(0, 0, 0, 1.2r)` 把它的下半截裁掉来"只留上半段"。
 * 这里有个隐藏的几何冲突：
 *
 * - 圆角半径是按整个胶囊算的（`h / 2`，h ≈ 2r）；
 * - 裁掉 1.2r 之后，高光那个矩形只剩 0.8r 高；
 * - 半径 r 已经超过它自身高度的一半（0.4r），Android 的
 *   `addRoundRect` 会把半径夹到 `min(w/2, h/2)` —— 四角变成半圆，
 *   于是高光自己画出**一条比胶囊窄、弧度也完全不同的椭圆**。
 *
 * 结果就是胶囊头上顶着"一截很透明的椭圆"，两层轮廓永远拼不成一体。
 * 只要高光和胶囊不是同一块几何，这个问题就绕不开（改 inset 数值只能
 * 让它看起来"没那么明显"）。
 *
 * 所以改成：**一个圆角矩形路径**，内部按纵向渐变铺色。
 * 圆角在顶部只出现一次，高光被这个形状自己裁住，不可能溢出、也不可能错位。
 *
 * 【为什么要 onBoundsChange 里建路径和渐变】
 * 底栏的半径由高度决定，高度又要等测量完成才知道；如果构造时就固定，
 * 换字号 / 无障碍放大 / 分屏切换后就会出现"圆角不跟着变"的老问题。
 *
 * @param radius       圆角半径（底栏传高度的一半 = 正圆端）
 * @param strokeWidth  描边宽度（传 dp 换算后的像素）
 * @param strokeColor  描边颜色
 * @param topColor     顶部高光色（**自带 alpha**，会被渐变衰减到全透明）
 * @param baseColor    玻璃底色（自带 alpha，决定通透度）
 * @param highlightStop 高光衰减到透明的相对位置（0..1，默认 0.62 —— 只覆盖上半段）
 */
class GlassFaceDrawable(
    private val radius: Float,
    private val strokeWidth: Float,
    private val strokeColor: Int,
    private val topColor: Int,
    private val baseColor: Int,
    private val highlightStop: Float = 0.62f
) : Drawable() {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = this@GlassFaceDrawable.strokeWidth
        color = strokeColor
    }

    private val path = Path()
    private val rect = RectF()

    /** 当前按 bounds 算出的实际圆角（会被夹到不超过半高/半宽） */
    private var corner = 0f

    private var gradient: LinearGradient? = null

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        rect.set(
            bounds.left.toFloat() + strokeWidth / 2f,
            bounds.top.toFloat() + strokeWidth / 2f,
            bounds.right.toFloat() - strokeWidth / 2f,
            bounds.bottom.toFloat() - strokeWidth / 2f
        )
        // 半径按实际可用高度夹一次：这样"圆角矩形"在极端扁的尺寸下
        // 依然是一个合法的圆角矩形，而不是被系统悄悄改成椭圆。
        corner = radius.coerceAtMost(minOf(rect.width(), rect.height()) / 2f)

        path.reset()
        path.addRoundRect(rect, corner, corner, Path.Direction.CW)

        // 渐变终点 = 顶部到 highlightStop 处，之后 CLAMP 到全透明
        gradient = LinearGradient(
            0f, rect.top,
            0f, rect.top + rect.height() * highlightStop,
            topColor, Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        if (rect.isEmpty) return

        // 1) 底色：整块（含 alpha）—— 这是"玻璃有多通透"的唯一定义处
        fillPaint.shader = null
        fillPaint.style = Paint.Style.FILL
        fillPaint.color = baseColor
        canvas.drawPath(path, fillPaint)

        // 2) 顶部高光：同一路径内的纵向渐变，被路径自己裁住
        val g = gradient
        if (g != null) {
            fillPaint.shader = g
            canvas.drawPath(path, fillPaint)
            fillPaint.shader = null
        }

        // 3) 描边：最后画，压在高光之上，给胶囊一个明确边界
        canvas.drawPath(path, strokePaint)
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        strokePaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        strokePaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
