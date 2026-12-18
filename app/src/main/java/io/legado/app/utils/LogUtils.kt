@file:Suppress("unused")

package io.legado.app.utils

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.webkit.WebSettings
import io.legado.app.BuildConfig
import io.legado.app.constant.AppConst
import io.legado.app.constant.AppLog
import io.legado.app.help.config.AppConfig
import io.legado.app.help.globalExecutor
import splitties.init.appCtx
import java.text.SimpleDateFormat
import java.util.Date
import java.util.logging.FileHandler
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger
import kotlin.time.Duration.Companion.days

@SuppressLint("SimpleDateFormat")
@Suppress("unused")
object LogUtils {
    const val TIME_PATTERN = "yy-MM-dd HH:mm:ss.SSS"
    val logTimeFormat by lazy { SimpleDateFormat(TIME_PATTERN) }

    fun init(context: Context) {
        fileHandler = createFileHandler(context)?.also {
            logger.addHandler(it)
        }
    }

    @JvmStatic
    fun d(tag: String, msg: String) {
        logger.log(Level.INFO, "$tag $msg")
    }

    inline fun d(tag: String, lazyMsg: () -> String) {
        if (logger.isLoggable(Level.INFO)) {
            logger.log(Level.INFO, "$tag ${lazyMsg()}")
        }
    }

    @JvmStatic
    fun e(tag: String, msg: String) {
        logger.log(Level.WARNING, "$tag $msg")
    }

    /**
     * 【为什么要给 logger 本身设 level】
     * 原来只给 [fileHandler] 设了 OFF，logger 自己的 level 是 null（继承 root 的 INFO）。
     * 于是 `Logger.log(Level, String)` 里的 `isLoggable(INFO)` 依然返回 true，
     * 它照样 `new LogRecord(...)` 再走 `doLog()` 遍历所有 handler —— 分发完了
     * 才发现 fileHandler 是 OFF。关闭 recordLog 时（默认状态）每条日志都是
     * 「白构造一个 LogRecord + 白走一遍 handler 链」。
     *
     * 把 logger 的 level 一起设成 OFF，`isLoggable` 在最前面就返回 false，
     * LogRecord 根本不会被构造。全工程 `LogUtils.d/e` 有几百个调用点，
     * 下载、书源检查这些路径上省下来的是可观的分配与分发开销。
     */
    val logger: Logger by lazy {
        Logger.getLogger("Legado").also { it.level = prefLevel }
    }

    private var fileHandler: FileHandler? = null

    private val prefLevel: Level
        get() = if (AppConfig.recordLog) Level.INFO else Level.OFF

    /** 按 recordLog 开关把 logger 与 fileHandler 一起切到对应级别。 */
    private fun applyLevel() {
        logger.level = prefLevel
        fileHandler?.level = prefLevel
    }

    private fun createFileHandler(context: Context): FileHandler? {
        try {
            val root = context.externalCacheDir ?: return null
            val logFolder = FileUtils.createFolderIfNotExist(root, "logs")
            globalExecutor.execute {
                val expiredTime = System.currentTimeMillis() - 7.days.inWholeMilliseconds
                logFolder.listFiles()?.forEach {
                    if (it.lastModified() < expiredTime || it.name.endsWith(".lck")) {
                        it.delete()
                    }
                }
            }
            val date = getCurrentDateStr(TIME_PATTERN).replace(" ", "_").replace(":", "-")
            val logPath = FileUtils.getPath(root = logFolder, "appLog-$date.txt")
            return AsyncFileHandler(logPath).apply {
                formatter = object : java.util.logging.Formatter() {
                    override fun format(record: LogRecord): String {
                        // 设置文件输出格式
                        return getCurrentDateStr(TIME_PATTERN) + ": " + record.message + "\n"
                    }
                }
                level = if (AppConfig.recordLog) {
                    Level.INFO
                } else {
                    Level.OFF
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            AppLog.putNotSave("创建fileHandler出错\n$e", e)
            return null
        }
    }

    fun upLevel() {
        applyLevel()
    }

    /**
     * 获取当前时间
     *
     * 【为什么要缓存】原来每次调用都 `SimpleDateFormat(pattern)`。
     * 而第 75 行那个日志 formatter 对**每条** LogRecord 都会调一次本方法，
     * 打开 recordLog 后跑一轮书源就是几千次构造——每次构造都要解析 pattern、
     * 初始化内部 Calendar 和 DecimalFormat，属于纯浪费。
     *
     * 【为什么用 ThreadLocal】SimpleDateFormat 非线程安全，而 FileHandler 的
     * formatter 会在任意线程被调用（IO 线程写日志、主线程也可能写）。
     * 按线程各持一份实例，复用与线程安全两头都要。
     */
    private val dateFormats: ThreadLocal<MutableMap<String, SimpleDateFormat>> =
        object : ThreadLocal<MutableMap<String, SimpleDateFormat>>() {
            override fun initialValue() = HashMap<String, SimpleDateFormat>(4)
        }

    fun getCurrentDateStr(pattern: String): String {
        val formatters = dateFormats.get()!!
        val sdf = formatters[pattern] ?: SimpleDateFormat(pattern).also {
            formatters[pattern] = it
        }
        return sdf.format(Date(System.currentTimeMillis()))
    }

    fun logDeviceInfo() {
        d("DeviceInfo") {
            buildString {
                kotlin.runCatching {
                    //获取系统信息
                    append("MANUFACTURER=").append(Build.MANUFACTURER).append("\n")
                    append("BRAND=").append(Build.BRAND).append("\n")
                    append("MODEL=").append(Build.MODEL).append("\n")
                    append("SDK_INT=").append(Build.VERSION.SDK_INT).append("\n")
                    append("RELEASE=").append(Build.VERSION.RELEASE).append("\n")
                    val userAgent = try {
                        WebSettings.getDefaultUserAgent(appCtx)
                    } catch (e: Throwable) {
                        e.toString()
                    }
                    append("WebViewUserAgent=").append(userAgent).append("\n")
                    append("packageName=").append(appCtx.packageName).append("\n")
                    append("heapSize=").append(Runtime.getRuntime().maxMemory()).append("\n")
                    //获取app版本信息
                    AppConst.appInfo.let {
                        append("versionName=").append(it.versionName).append("\n")
                        append("versionCode=").append(it.versionCode).append("\n")
                    }
                }
            }
        }
    }

}

fun Throwable.printOnDebug() {
    if (BuildConfig.DEBUG) {
        printStackTrace()
    }
}
