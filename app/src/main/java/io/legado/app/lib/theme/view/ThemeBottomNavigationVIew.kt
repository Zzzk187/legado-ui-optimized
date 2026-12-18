package io.legado.app.lib.theme.view

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.ViewCompat
import com.google.android.material.bottomnavigation.BottomNavigationView
import io.legado.app.R
import io.legado.app.databinding.ViewNavigationBadgeBinding
import io.legado.app.help.config.AppConfig
import io.legado.app.lib.theme.Selector
import io.legado.app.lib.theme.ThemeStore
import io.legado.app.lib.theme.backgroundColor
import io.legado.app.lib.theme.getSecondaryTextColor
import io.legado.app.lib.theme.glass.GlassBlur
import io.legado.app.lib.theme.glass.GlassFaceDrawable
import io.legado.app.lib.theme.isDarkTheme
import io.legado.app.ui.widget.text.BadgeView
import io.legado.app.utils.ColorUtils
import io.legado.app.utils.dpToPx

/**
 * 悬浮胶囊底栏（iOS / 液态玻璃风格）
 *
 * 设计要点（minSdk 23 没有 RenderEffect，所以走「真截屏 + 降采样模糊」而非拟态）：
 * 1. 胶囊圆角 = 控件高度的一半，在 onSizeChanged 里现算 —— 换字号/无障碍放大后仍是正圆端。
 * 2. 玻璃面 = **真模糊位图**（[GlassBlur.capture] 把背后的 pager 截下来糊掉）
 *    + 半透明底色（压低糊痕对比度、保证文字可读）+ 顶部内高光 + 1px 极淡描边。
 *    三层叠在 LayerDrawable 里：糊面在下、色罩居中（定通透度）、高光在上。
 * 3. 暗色不铺白底（会整屏发灰），改用低 alpha 白色提亮。
 * 4. 选中态不用色块胶囊，靠图标/文字换强调色 + 极淡同色晕印表达。
 * 5. 悬浮体必须有柔和投影，否则会像贴纸；用 elevation 让系统画真实阴影。
 * 6. **模糊只在下层内容静止后刷新**（见 [refreshBlur]），滚动时保留上一帧。
 *    滚动中内容在动，糊图人眼分辨不出新旧，却要为每帧付一次截图 + 模糊。
 */
class ThemeBottomNavigationVIew(context: Context, attrs: AttributeSet) :
    BottomNavigationView(context, attrs) {

    private val themeIconTint: ColorStateList

    /** 胶囊半径，随控件高度变化 */
    private var glassRadius = 0f

    /** 玻璃背后的那一层（内容区）。由外部注入，底栏自己找不到"下面是谁" */
    private var blurSource: View? = null

    /** 当前糊面；换新的时候要回收旧的，否则滚动几次就是几十兆位图泄漏 */
    private var blurBitmap: Bitmap? = null

    /**
     * 玻璃面该用亮版还是暗版。
     * 不能用 [io.legado.app.lib.theme.isDarkTheme]（它判的是 primary 是否偏亮，
     * 语义是"文字用深色"），这里要判的是**背景**明暗：亮背景配白玻璃、
     * 暗背景配黑玻璃。这样用户自定义主题也能跟着走，而不只是夜/昼两档。
     */
    private val glassIsLight: Boolean
        get() = ColorUtils.isColorLight(context.backgroundColor)

    /** menu id -> 默认矢量图标; applySkin(null) 时据此还原 */
    private val defaultIcons = mapOf(
        R.id.menu_bookshelf to R.drawable.ic_bottom_books,
        R.id.menu_discovery to R.drawable.ic_bottom_explore,
        R.id.menu_rss to R.drawable.ic_bottom_rss_feed,
        R.id.menu_my_config to R.drawable.ic_bottom_person,
    )

    init {
        val textColor = context.getSecondaryTextColor(context.isDarkTheme)
        val colorStateList = Selector.colorBuild()
            .setDefaultColor(textColor)
            .setSelectedColor(ThemeStore.accentColor(context))
            .create()
        themeIconTint = colorStateList
        itemIconTintList = colorStateList
        itemTextColor = colorStateList

        // 悬浮胶囊里不做横向位移（会溢出胶囊边界）
        isItemHorizontalTranslationEnabled = false
        // 去掉 MD3 的选中色块，只留图标/文字变色
        itemBackground = Color.TRANSPARENT.toDrawable()

        if (AppConfig.isEInkMode) {
            setBackgroundResource(R.drawable.bg_eink_border_top)
            elevation = 0f
        } else {
            applyGlassSurface()
        }

        ViewCompat.setOnApplyWindowInsetsListener(this, null)
    }

    /**
     * 告诉底栏"我背后是谁"，之后 [refreshBlur] 会从这个 View 截图。
     * 必须是**下层**（z 序更低）的兄弟节点，否则会把玻璃自己画进糊面。
     */
    fun setBlurSource(source: View?) {
        blurSource = source
        refreshBlur()
    }

    /**
     * 重截一次背后的内容并重新糊。
     *
     * 调用时机（由外部掌握，本类不自己监听滚动）：
     * - 页面切换完成、列表滚动停下、主题切换后。
     * 不要在 onDraw/滚动回调里调 —— 那是每帧一次全屏截图。
     */
    fun refreshBlur() {
        if (AppConfig.isEInkMode) return
        val source = blurSource ?: return
        if (!isAttachedToWindow || width <= 0 || glassRadius <= 0f) return
        // 等一帧再截：刚 setCurrentItem 时 pager 可能还没画出最终内容，
        // 立刻截会拿到过渡中的旧画面。
        post {
            val bitmap = GlassBlur.capture(source, this) ?: return@post
            blurBitmap?.recycle()
            blurBitmap = bitmap
            applyGlassSurface()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val radius = h / 2f
        if (radius > 0 && radius != glassRadius) {
            glassRadius = radius
            if (!AppConfig.isEInkMode) applyGlassSurface()
        }
    }

    /**
     * 宽屏限宽。
     *
     * 为什么必须写在 onMeasure 里而不是布局里的 `android:maxWidth`：
     * `android:maxWidth` 只有 TextView / ImageView 这类自己在 onMeasure 里处理它的控件才认，
     * View 基类完全不看这个属性 —— 写在布局里是**静默无效**的，
     * 而这正是最容易"改了没反应还以为哪里冲突"的坑。
     *
     * 为什么需要它：1920 宽的平板上，match_parent 会把胶囊拉成一条近 1900dp 的长条，
     * 四个图标被均匀摊到两头，看起来不像一组、更像一条工具条。
     * iOS 在 iPad 上同样是收窄居中的，跟它保持一致。
     *
     * 560dp 的来源：约等于 iPhone 两倍宽（iPhone 竖屏 375dp 的 1.5 倍），
     * 四个 tab 各占 140dp —— 既够放下"订阅"这种两字标签，
     * 又不至于让图标之间出现大片空白。手机上（通常 < 560dp）不受影响。
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val mode = MeasureSpec.getMode(widthMeasureSpec)
        if (mode != MeasureSpec.UNSPECIFIED && glassMaxWidthPx > 0) {
            val available = MeasureSpec.getSize(widthMeasureSpec)
            if (available > glassMaxWidthPx) {
                super.onMeasure(
                    MeasureSpec.makeMeasureSpec(glassMaxWidthPx, MeasureSpec.EXACTLY),
                    heightMeasureSpec
                )
                return
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    /** 限宽阈值（像素）。0 表示不限宽；默认 560dp 换算成像素。 */
    private var glassMaxWidthPx: Int =
        (560f * context.resources.displayMetrics.density).toInt()

    /**
     * 重建玻璃面。
     * 依赖 [glassRadius]，所以首帧和每次尺寸变化都要重来一次。
     */
    private fun applyGlassSurface() {
        if (glassRadius <= 0f) return
        val night = !glassIsLight
        val surface = ContextCompat.getColor(
            context,
            if (night) R.color.glass_surface_nav_night else R.color.glass_surface_nav
        )
        val highlight = ContextCompat.getColor(
            context,
            if (night) R.color.glass_highlight_nav_night else R.color.glass_highlight_nav
        )
        val stroke = ContextCompat.getColor(
            context,
            if (night) R.color.glass_stroke_nav_night else R.color.glass_stroke_nav
        )

        // 主体：真糊面（有的话）垫底 → 玻璃面（渐变高光 + 描边，几何只有一份）
        //
        // 【为什么高光不再单独一层】
        // 原来高光是独立的 GradientDrawable，靠 setLayerInset(0,0,0,1.2r) 只留上半段。
        // 但圆角半径是按整个胶囊高度算的（h/2），把底部裁掉 1.2r 之后，
        // 剩下那个短矩形的高度只有 0.8r —— 半径大于自身高度的一半，
        // Android 就把四角夹成半圆，于是高光自己画出一个**比胶囊窄、
        // 弧度也不同的椭圆**，顶在胶囊头上。这就是
        // "导航上面还有一截很透明的椭圆"的来源，两层形状永远拼不成一体。
        // 现在高光是这个圆角矩形内部的纵向渐变，几何只有一份，接缝消失。
        val face = GlassFaceDrawable(
            radius = glassRadius,
            strokeWidth = 1.dpToPx().coerceAtLeast(1).toFloat(),
            strokeColor = stroke,
            topColor = highlight,
            baseColor = surface
        )

        val blur = blurBitmap?.let { GlassBlur.toRoundedDrawable(it, glassRadius) }
        val layers = if (blur != null) {
            // 糊面在下：它提供"背后有东西"的质感；玻璃面在上：定通透度、画高光与描边
            LayerDrawable(arrayOf(blur, face))
        } else {
            // 还没截到图（首帧 / 电纸书 / 后台）：退回拟态玻璃，别露白底
            LayerDrawable(arrayOf(face))
        }

        background = layers
        backgroundTintList = null

        // 悬浮体需要柔和投影，否则视觉上像贴纸。
        // 关键：必须给出**圆角**轮廓，否则系统按矩形裁阴影，
        // 胶囊两端会出现方角影 —— 那一下就露馅了。
        elevation = 10.dpToPx().toFloat()
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, glassRadius)
            }
        }
        invalidateOutline()
    }

    /**
     * 应用/取消底栏图集。
     * @param iconMap menu id -> StateListDrawable; 传 null 表示恢复默认主题图标
     * @param iconSizePx 有皮肤时的图标尺寸(像素)
     */
    fun applySkin(iconMap: Map<Int, StateListDrawable>?, iconSizePx: Int) {
        if (iconMap == null) {
            itemIconTintList = themeIconTint
            itemIconSize = 22.dpToPx()
            defaultIcons.forEach { (id, res) ->
                menu.findItem(id)?.icon = defaultIcon(res, tinted = false)
            }
        } else {
            itemIconTintList = null
            itemIconSize = iconSizePx
            defaultIcons.keys.forEach { id ->
                menu.findItem(id)?.icon =
                    iconMap[id] ?: defaultIcon(defaultIcons.getValue(id), tinted = true)
            }
        }
    }

    private fun defaultIcon(resId: Int, tinted: Boolean) =
        ContextCompat.getDrawable(context, resId)?.mutate()?.apply {
            if (tinted) DrawableCompat.setTintList(this, themeIconTint)
        }


    fun addBadgeView(index: Int): BadgeView {
        //获取底部菜单view
        val menuView = getChildAt(0) as ViewGroup
        //获取第index个itemView
        val itemView = menuView.getChildAt(index) as ViewGroup
        val badgeBinding = ViewNavigationBadgeBinding.inflate(LayoutInflater.from(context))
        itemView.addView(badgeBinding.root)
        return badgeBinding.viewBadge
    }

}
