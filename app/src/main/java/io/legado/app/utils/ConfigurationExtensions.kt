@file:Suppress("unused")

package io.legado.app.utils

import android.content.res.Configuration
import android.content.res.Resources

/**
 * 系统配置（语言 / 字号 / 夜间等）。
 *
 * 这里必须是 **getter**，不能是缓存的 val：
 * 原先写成 `val sysConfiguration = Resources.getSystem().configuration`，
 * 那份 Configuration 只在类加载时取一次，之后系统切到夜间模式也不会更新
 * ——而 AppConfig.isNightTheme 在“跟随系统”分支正是靠它判断，
 * 结果是一直返回 false，进而 initNightMode() 把 setDefaultNightMode 设成
 * MODE_NIGHT_NO，**整套 values-night 资源都不参与解析**：
 * 页面底色（代码写入的主题色）变了、但所有 @color 仍是亮色版
 * （书架卡片白得像灯箱、tab 文字白字贴白底）。
 *
 * Resources.getSystem() 本身会随系统配置更新，只是每次要重新取它的
 * configuration 对象，所以这里改成每次访问实时读取。
 */
val sysConfiguration: Configuration
    get() = Resources.getSystem().configuration

val Configuration.isNightMode: Boolean
    get() {
        val mode = uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mode == Configuration.UI_MODE_NIGHT_YES
    }