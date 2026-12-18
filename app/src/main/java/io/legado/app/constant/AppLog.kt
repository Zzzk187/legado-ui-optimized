package io.legado.app.constant

import android.util.Log
import io.legado.app.BuildConfig
import io.legado.app.help.config.AppConfig
import io.legado.app.utils.LogUtils
import io.legado.app.utils.postEvent
import io.legado.app.utils.toastOnUi
import splitties.init.appCtx
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AppLog {

    /**
     * 【为什么用 ArrayDeque 而不是 ArrayList】
     * 原来用 `mLogs.add(0, ...)` 头插，每次都要把整个数组的元素整体后移一格；
     * 满 100 条时还要再 `removeLastOrNull()` 收缩一次，等于每次写日志搬两趟数据。
     * 写日志在下载/书源检查这些热路径上很频繁，这里换成双端队列：
     * `addFirst` / `removeLast` 都是 O(1)，不用搬元素。
     *
     * 【为什么加 isObserved】
     * 这个类 `put()` 的调用点有 400 处，而 `postEvent` 走的是 LiveEventBus，
     * 反编译确认它的 `post()` 不管有没有观察者，都会构造一个 PostValueTask
     * 并 `Handler.post()` 到主线程 —— 没人听也是在主线程队列里排一次队。
     * 全工程订阅 APP_LOG_UPDATED 的只有 AppLogDialog 一处，面板没打开时
     * 这些投递纯属空转。由对话框在 onStart/onStop 里置位，没人看就不发。
     */
    private val mLogs = ArrayDeque<Triple<Long, String, Throwable?>>()

    /**
     * 是否有界面正在监听日志更新（目前只有 [io.legado.app.ui.about.AppLogDialog]）。
     * 由监听方维护，读在任意线程，因此用 @Volatile。
     */
    @Volatile
    var isObserved: Boolean = false

    val logs
        @Synchronized get() = mLogs.toList()

    /** 只有真有人听的时候才投递，否则省掉一次主线程 Handler 排队。 */
    private fun notifyIfObserved() {
        if (isObserved) {
            runCatching { postEvent(EventBus.APP_LOG_UPDATED, true) }
        }
    }

    @Synchronized
    fun put(message: String?, throwable: Throwable? = null, toast: Boolean = false) {
        message ?: return
        if (toast) {
            appCtx.toastOnUi(message)
        }
        if (mLogs.size >= 100) {
            mLogs.removeLastOrNull()
        }
        if (throwable == null) {
            LogUtils.d("AppLog", message)
        } else {
            LogUtils.d("AppLog", "$message\n${throwable.stackTraceToString()}")
        }
        mLogs.addFirst(Triple(System.currentTimeMillis(), message, throwable))
        notifyIfObserved()
        if (BuildConfig.DEBUG) {
            runCatching {
                val stackTrace = Thread.currentThread().stackTrace
                Log.e(stackTrace[3].className, message, throwable)
            }
        }
    }

    @Synchronized
    fun putNotSave(message: String?, throwable: Throwable? = null, toast: Boolean = false) {
        message ?: return
        if (toast) {
            appCtx.toastOnUi(message)
        }
        if (mLogs.size >= 100) {
            mLogs.removeLastOrNull()
        }
        mLogs.addFirst(Triple(System.currentTimeMillis(), message, throwable))
        notifyIfObserved()
        if (BuildConfig.DEBUG) {
            runCatching {
                val stackTrace = Thread.currentThread().stackTrace
                Log.e(stackTrace[3].className, message, throwable)
            }
        }
    }

    @Synchronized
    fun clear() {
        mLogs.clear()
    }

    fun exportText(entries: List<Triple<Long, String, Throwable?>>): String {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault())
        return buildString {
            entries.asReversed().forEach { (time, message, throwable) ->
                append(dateFormat.format(Date(time)))
                append(' ')
                appendLine(message)
                throwable?.let {
                    appendLine(it.stackTraceToString().trimEnd().prependIndent("    "))
                }
            }
        }
    }

    fun putDebug(message: String?, throwable: Throwable? = null) {
        if (AppConfig.recordLog) {
            put(message, throwable)
        }
    }

}
