package io.legado.app.lib.theme.glass

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.View
import com.google.android.renderscript.Toolkit
import kotlin.math.roundToInt

/**
 * 真毛玻璃：把「下层内容」截成位图、降采样、模糊，再贴回玻璃控件当背景。
 *
 * 为什么不用 RenderEffect：
 * `View.setRenderEffect` 是 API 31+ 才有，而且它模糊的是**控件自身**，
 * 不是它下面的东西 —— 用它做不出"透过玻璃看到背后"的效果（那需要
 * `RenderEffect.createBlurEffect` 配 `WindowManager` 的 backdrop，只有
 * 系统级的 blur-behind 才支持，普通 App 拿不到）。
 * 所以走的是老办法：自己截、自己糊。minSdk 23 可跑，效果是真模糊。
 *
 * 性能是这个方案的唯一命门，两条纪律：
 * 1. **降采样**：按 [SAMPLE_SCALE] 缩到 1/4 再截。同一块区域像素数只剩 1/16，
 *    Toolkit.blur 的开销跟着掉一个数量级；而且玻璃本来就要糊，降采样看不出来。
 * 2. **低频更新**：只在滚动停下后更新，不跟滚动逐帧。滚动时内容在动，
 *    糊出来的图人眼看不出差异，却要为每一帧付一次截图 + 模糊的钱。
 */
object GlassBlur {

    /** 降采样比例。1/4 是"糊得住、算得动"的平衡点 */
    private const val SAMPLE_SCALE = 0.25f

    /**
     * Toolkit 的硬上限。
     *
     * `com.google.android.renderscript.Toolkit.blur` 只接受 1..25，超了直接抛
     * `IllegalArgumentException: The radius should be between 1 and 25.`。
     * 这行限制救过一次命：顶栏为了压住背后的大字标题，把 radius 提到 26，
     * 结果 blur 每次抛异常、被 catch 吞掉、`capture` 返回 null，
     * 于是界面永远停在兜底色 —— 看起来像"不透明度参数没生效"，
     * 实际根因是半径越界。
     * 所以入口处夹住，别再指望调用方记住这个数。
     */
    private const val MAX_RADIUS = 25

    /**
     * 抓取 [source] 中与 [target] 重叠的那一块，模糊后返回。
     *
     * 调用前提：**[source] 必须是 [target] 的下层**（同一窗口、z 序更低）。
     * 例如底栏取 ViewPager 作 source —— 底栏是悬浮在 pager 之上的，
     * 所以 pager 的对应区域就是「玻璃背后真正的内容」。
     * 如果反过来把整棵 DecorView 当 source，会把玻璃自己画进去，
     * 每帧糊自己一次，越糊越脏。
     *
     * @param radius 模糊半径（作用在降采样后的像素上，所以看着比同数值的原图更糊）
     * @return 失败（尺寸为 0、OOM 等）返回 null，调用方应保留原背景
     */
    fun capture(source: View, target: View, radius: Int = 16): Bitmap? {
        val w = target.width
        val h = target.height
        if (w <= 0 || h <= 0 || source.width <= 0 || source.height <= 0) return null
        val safeRadius = radius.coerceIn(1, MAX_RADIUS)

        // target 相对 source 的偏移：两者都在同一窗口里，直接相减即可
        val targetLoc = IntArray(2).also { target.getLocationInWindow(it) }
        val sourceLoc = IntArray(2).also { source.getLocationInWindow(it) }
        val dx = (targetLoc[0] - sourceLoc[0]).toFloat()
        val dy = (targetLoc[1] - sourceLoc[1]).toFloat()

        val bw = (w * SAMPLE_SCALE).roundToInt().coerceAtLeast(1)
        val bh = (h * SAMPLE_SCALE).roundToInt().coerceAtLeast(1)

        val bitmap = try {
            Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        } catch (e: Throwable) {
            android.util.Log.w("GlassDbg", "createBitmap failed bw=$bw bh=$bh", e)
            return null
        }

        return try {
            val canvas = Canvas(bitmap)
            // 先缩放到降采样尺寸，再按 target 在 source 里的位置平移
            canvas.scale(bw.toFloat() / w, bh.toFloat() / h)
            canvas.translate(-dx, -dy)
            // 关键：save/clipRect 把绘制区域钉死在 target 的框里。
            // 不裁的话 source 会把整棵树都走一遍 —— 底栏只占屏底 12%，
            // 另外 88% 的绘制全被画到画布外面，白付但一样贵。
            val save = canvas.save()
            canvas.clipRect(dx, dy, dx + w, dy + h)
            source.draw(canvas)
            canvas.restoreToCount(save)
            android.util.Log.d(
                "GlassDbg",
                "capture src=${source.javaClass.simpleName} ${w}x$h dx=$dx dy=$dy bw=$bw bh=$bh radius=$safeRadius"
            )
            Toolkit.blur(bitmap, safeRadius)
        } catch (e: Throwable) {
            android.util.Log.w("GlassDbg", "capture/blur failed w=$w h=$h radius=$safeRadius", e)
            bitmap.recycle()
            null
        }
    }

    /**
     * 把模糊结果裁成圆角再当背景用。
     *
     * 为什么不直接 [android.graphics.drawable.BitmapDrawable]：
     * 位图是方的，贴到胶囊上四个角会露出方形糊痕 —— 一眼假。
     * 用 BitmapShader + 圆角路径做一次性裁剪，绘制成本只有一次 draw，
     * 比每次 onDraw 里 clipPath（不吃硬件加速、还会退化）稳。
     *
     * @param radius 圆角半径，底栏传高度的一半就是正圆端
     */
    fun toRoundedDrawable(bitmap: Bitmap, radius: Float): Drawable {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            // 位图是降采样的，必须靠滤波把它平滑放大回原尺寸，否则满屏马赛克
            isFilterBitmap = true
        }
        val path = Path().apply {
            addRoundRect(
                RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat()),
                radius, radius, Path.Direction.CW
            )
        }
        return object : Drawable() {
            override fun draw(canvas: Canvas) {
                // 把降采样位图放大铺满控件
                val sx = bounds.width().toFloat() / bitmap.width
                val sy = bounds.height().toFloat() / bitmap.height
                val save = canvas.save()
                canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
                canvas.scale(sx, sy)
                canvas.drawPath(path, paint)
                canvas.restoreToCount(save)
            }

            override fun setAlpha(alpha: Int) {
                paint.alpha = alpha
                invalidateSelf()
            }

            override fun setColorFilter(colorFilter: ColorFilter?) {
                paint.colorFilter = colorFilter
                invalidateSelf()
            }

            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        }
    }
}
