package io.legado.app.lib.prefs.fragment

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.View
import androidx.fragment.app.DialogFragment
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import io.legado.app.R
import io.legado.app.lib.prefs.EditTextPreferenceDialog
import io.legado.app.lib.prefs.ListPreferenceDialog
import io.legado.app.lib.prefs.MultiSelectListPreferenceDialog
import io.legado.app.utils.applyNavigationBarPadding

abstract class PreferenceFragment : PreferenceFragmentCompat() {

    private val dialogFragmentTag = "androidx.preference.PreferenceFragment.DIALOG"

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        listView.clipToPadding = false
        listView.applyNavigationBarPadding()
        applyWideScreenInset()
    }

    /**
     * 宽屏（平板 / 横屏）下给设置列表与标题栏加相同的左右内边距。
     *
     * 为什么所有设置页都从这里改：本工程的设置页全部继承本类，
     * 改一处即覆盖"我的"、各类配置页、书源默认页等所有 Preference 列表 ——
     * 逐个布局去改既容易漏，也会让每个文件各写一遍同样的逻辑。
     *
     * 问题本身：1920px 宽的屏上一条设置项横跨整屏，
     * 左侧图标与右侧开关相隔一米多，视觉上完全不成一组；
     * 标题栏的文字又紧贴屏幕左缘，与内收的列表形成错位。
     * 桌面端（Windows 版）尤其明显。
     *
     * 为什么内边距取自 dimen 而不是按宽度现算：
     * 现算版本每次布局都会在当前 padding 上再累加一次，
     * 配置变更 / 键盘弹出导致二次布局时内边距会越变越大（踩过）。
     * 用 dimen 是**赋值**而非**累加**，天然幂等；
     * 宽屏档由 values-sw600dp 覆盖，窄屏自动退回 8dp，
     * 也就不需要 coerceAtLeast 之类的兜底。
     *
     * 标题栏同步内收：只给列表加内边距会让"我的"标题孤零零贴在左上角，
     * 和右边内收的卡片对不齐。TitleBar 的 Toolbar 支持内容内缩，
     * 把同样的值喂给它，标题与右侧图标就一起落进内容区。
     *
     * 注意这里用 paddingStart/End 而不是 Left/Right：
     * 阿拉伯语等 RTL 语言下内边距会自动镜像，不用另写分支。
     */
    private fun applyWideScreenInset() {
        val inset = resources.getDimensionPixelSize(R.dimen.main_content_horizontal_padding)
        val list = listView
        list.setPaddingRelative(inset, list.paddingTop, inset, list.paddingBottom)
        // 设置页的 TitleBar 通常来自宿主布局（fragment_my_config 等），
        // 沿 View 树往上找，找到就同步内缩；找不到说明本页没有标题栏，跳过即可。
        var parent = view?.parent
        while (parent is View) {
            val titleBar = parent.findViewById<io.legado.app.ui.widget.TitleBar>(R.id.title_bar)
            if (titleBar != null) {
                titleBar.toolbar.setContentInsetsAbsolute(inset, inset)
                break
            }
            parent = parent.parent
        }
    }

    @SuppressLint("RestrictedApi")
    override fun onDisplayPreferenceDialog(preference: Preference) {

        var handled = false
        if (callbackFragment is OnPreferenceDisplayDialogCallback) {
            handled =
                (callbackFragment as OnPreferenceDisplayDialogCallback)
                    .onPreferenceDisplayDialog(this, preference)
        }
        if (!handled && activity is OnPreferenceDisplayDialogCallback) {
            handled = (activity as OnPreferenceDisplayDialogCallback)
                .onPreferenceDisplayDialog(this, preference)
        }

        if (handled) {
            return
        }

        // check if dialog is already showing
        if (parentFragmentManager.findFragmentByTag(dialogFragmentTag) != null) {
            return
        }

        val dialogFragment: DialogFragment = when (preference) {
            is EditTextPreference -> {
                EditTextPreferenceDialog.newInstance(preference.getKey())
            }
            is ListPreference -> {
                ListPreferenceDialog.newInstance(preference.getKey())
            }
            is MultiSelectListPreference -> {
                MultiSelectListPreferenceDialog.newInstance(preference.getKey())
            }
            else -> {
                throw IllegalArgumentException(
                    "Cannot display dialog for an unknown Preference type: "
                            + preference.javaClass.simpleName
                            + ". Make sure to implement onPreferenceDisplayDialog() to handle "
                            + "displaying a custom dialog for this Preference."
                )
            }
        }
        @Suppress("DEPRECATION")
        dialogFragment.setTargetFragment(this, 0)

        dialogFragment.show(parentFragmentManager, dialogFragmentTag)
    }

}