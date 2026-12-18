package io.legado.app.utils

import kotlin.math.abs

fun Long.toTimeAgo(): String {
    // 只取一次当前时间：原来取了两次，既多一次系统调用，又可能让“前/后”判断
    // 与秒数差值取自不同瞬间（临界点上会出现“1秒后”配“前”这类自相矛盾的结果）。
    val curTime = System.currentTimeMillis()
    // 用 Long 整除代替 Float：原先把毫秒差转成 Float 再除再 toInt()，
    // 浮点装箱 + 除法并无必要，整数除法的结果与原 toInt() 完全一致。
    val seconds = abs(curTime - this) / 1000L
    val end = if (this < curTime) "前" else "后"

    val start = when {
        seconds < 60 -> "${seconds}秒"
        seconds < 3600 -> "${seconds / 60}分钟"
        seconds < 86400 -> "${seconds / 3600}小时"
        seconds < 604800 -> "${seconds / 86400}天"
        seconds < 2_628_000 -> "${seconds / 604800}周"
        seconds < 31_536_000 -> "${seconds / 2_628_000}月"
        else -> "${seconds / 31_536_000}年"
    }
    return start + end
}

fun Int.toDurationTime(): String {
    val totalSeconds = this / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60

    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}
