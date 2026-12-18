package io.legado.app.ui.widget.image

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageView
import io.legado.app.R
import io.legado.app.utils.dpToPx
import kotlin.math.max

class FilletImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : AppCompatImageView(context, attrs) {
    internal var width: Float = 0.toFloat()
    internal var height: Float = 0.toFloat()
    private var leftTopRadius: Int = 0
    private var rightTopRadius: Int = 0
    private var rightBottomRadius: Int = 0
    private var leftBottomRadius: Int = 0

    /**
     * 圆角裁剪路径。
     *
     * 【为什么要缓存】`onDraw` 每帧都会走，而书架/发现/订阅的封面上百个实例
     * 在滚动时每帧都在重画。原来每帧都要 `Path()` 新建对象 + 六段 lineTo/quadTo
     * 重建同一条路径（尺寸和圆角不变时这条路径逐帧完全一样）。
     * 现在只在「尺寸或圆角变了」时重建，其余帧直接复用。
     *
     * 失效时机：`onLayout` 后尺寸可能变化 → [clipPathValid] 置 false；
     * 圆角由 `init` 从 attrs 读出后不再改，所以不必额外失效。
     */
    private val clipPath = Path()
    private var clipPathValid = false

    init {
        // 读取配置
        val array = context.obtainStyledAttributes(attrs, R.styleable.FilletImageView)
        val defaultRadius = 5.dpToPx()
        val radius =
            array.getDimensionPixelOffset(R.styleable.FilletImageView_radius, defaultRadius)
        leftTopRadius = array.getDimensionPixelOffset(
            R.styleable.FilletImageView_left_top_radius,
            defaultRadius
        )
        rightTopRadius = array.getDimensionPixelOffset(
            R.styleable.FilletImageView_right_top_radius,
            defaultRadius
        )
        rightBottomRadius =
            array.getDimensionPixelOffset(
                R.styleable.FilletImageView_right_bottom_radius,
                defaultRadius
            )
        leftBottomRadius = array.getDimensionPixelOffset(
            R.styleable.FilletImageView_left_bottom_radius,
            defaultRadius
        )

        //如果四个角的值没有设置，那么就使用通用的radius的值。
        if (defaultRadius == leftTopRadius) {
            leftTopRadius = radius
        }
        if (defaultRadius == rightTopRadius) {
            rightTopRadius = radius
        }
        if (defaultRadius == rightBottomRadius) {
            rightBottomRadius = radius
        }
        if (defaultRadius == leftBottomRadius) {
            leftBottomRadius = radius
        }
        array.recycle()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        val newWidth = getWidth().toFloat()
        val newHeight = getHeight().toFloat()
        if (newWidth != width || newHeight != height) {
            width = newWidth
            height = newHeight
            clipPathValid = false
        }
    }

    override fun onDraw(canvas: Canvas) {
        //这里做下判断，只有图片的宽高大于设置的圆角距离的时候才进行裁剪
        val maxLeft = max(leftTopRadius, leftBottomRadius)
        val maxRight = max(rightTopRadius, rightBottomRadius)
        val minWidth = maxLeft + maxRight
        val maxTop = max(leftTopRadius, rightTopRadius)
        val maxBottom = max(leftBottomRadius, rightBottomRadius)
        val minHeight = maxTop + maxBottom
        // 两处都用 >=：radius 恰好等于边长一半时（正圆形图标）宽高会与 min 相等，
        // 原来 height > minHeight 会让正圆不被裁剪，四角直接露成方形。
        if (width >= minWidth && height >= minHeight) {
            if (!clipPathValid) {
                clipPath.rewind()
                //四个角：右上，右下，左下，左上
                clipPath.moveTo(leftTopRadius.toFloat(), 0f)
                clipPath.lineTo(width - rightTopRadius, 0f)
                clipPath.quadTo(width, 0f, width, rightTopRadius.toFloat())

                clipPath.lineTo(width, height - rightBottomRadius)
                clipPath.quadTo(width, height, width - rightBottomRadius, height)

                clipPath.lineTo(leftBottomRadius.toFloat(), height)
                clipPath.quadTo(0f, height, 0f, height - leftBottomRadius)

                clipPath.lineTo(0f, leftTopRadius.toFloat())
                clipPath.quadTo(0f, 0f, leftTopRadius.toFloat(), 0f)
                clipPath.close()
                clipPathValid = true
            }
            canvas.clipPath(clipPath)
        }
        super.onDraw(canvas)
    }

}
