package io.legado.app.ui.browser

import android.app.Application
import android.content.Intent
import android.util.Base64
import android.webkit.URLUtil
import android.webkit.WebView
import io.legado.app.R
import io.legado.app.base.BaseViewModel
import io.legado.app.constant.AppConst
import io.legado.app.constant.AppConst.imagePathKey
import io.legado.app.constant.AppLog
import io.legado.app.constant.BookType
import io.legado.app.constant.SourceType
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.exception.NoStackTraceException
import io.legado.app.help.http.newCallResponseBody
import io.legado.app.help.http.okHttpClient
import io.legado.app.help.source.SourceHelp
import io.legado.app.help.source.SourceVerificationHelp
import io.legado.app.model.analyzeRule.AnalyzeUrl
import io.legado.app.model.localBook.LocalBook
import io.legado.app.utils.ACache
import io.legado.app.utils.FileDoc
import io.legado.app.utils.createFileIfNotExist
import io.legado.app.utils.openOutputStream
import io.legado.app.utils.printOnDebug
import io.legado.app.utils.toastOnUi
import org.apache.commons.text.StringEscapeUtils
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import io.legado.app.data.entities.BaseSource
import io.legado.app.help.webView.WebJsExtensions.Companion.JS_INJECTION2

class WebViewModel(application: Application) : BaseViewModel(application) {
    var source: BaseSource? = null
    var intent: Intent? = null
    var baseUrl: String = ""
    var html: String? = null
    var localHtml: Boolean = false
    val headerMap: HashMap<String, String> = hashMapOf()
    var sourceVerificationEnable: Boolean = false
    var refetchAfterSuccess: Boolean = true
    var verificationResultKey: String? = null
    var sourceName: String = ""
    var sourceOrigin: String = ""
    var sourceType = SourceType.book

    fun initData(
        intent: Intent,
        success: () -> Unit
    ) {
        execute {
            this@WebViewModel.intent = intent
            val url = intent.getStringExtra("url")
                ?: throw NoStackTraceException("url不能为空")
            sourceName = intent.getStringExtra("sourceName") ?: ""
            sourceOrigin = intent.getStringExtra("sourceOrigin") ?: ""
            sourceType = intent.getIntExtra("sourceType", SourceType.book)
            sourceVerificationEnable = intent.getBooleanExtra("sourceVerificationEnable", false)
            refetchAfterSuccess = intent.getBooleanExtra("refetchAfterSuccess", true)
            verificationResultKey = intent.getStringExtra("verificationResultKey")
            html = intent.getStringExtra("html")?.let{
                localHtml = true
                val headIndex = it.indexOf("<head", ignoreCase = true)
                if (headIndex >= 0) {
                    val closingHeadIndex = it.indexOf('>', startIndex = headIndex)
                    if (closingHeadIndex >= 0) {
                        val insertPos = closingHeadIndex + 1
                        StringBuilder(it).insert(insertPos, "<script>$JS_INJECTION2</script>").toString()
                    } else {
                        "<head><script>$JS_INJECTION2</script></head>$it"
                    }
                } else {
                    "<head><script>$JS_INJECTION2</script></head>$it"
                }
            }
            source = SourceHelp.getSource(sourceOrigin, sourceType)
            val analyzeUrl = AnalyzeUrl(url, source = source, coroutineContext = coroutineContext)
            baseUrl = analyzeUrl.url
            headerMap.putAll(analyzeUrl.headerMap)
            if (analyzeUrl.isPost()) {
                html = analyzeUrl.getStrResponseAwait(useWebView = false).body
            }
        }.onSuccess {
            success.invoke()
        }.onError {
            context.toastOnUi("error\n${it.localizedMessage}")
            it.printOnDebug()
        }
    }

    fun saveImage(webPic: String?, path: String) {
        webPic ?: return
        execute {
            val fileName = "${AppConst.fileNameFormat.format(Date(System.currentTimeMillis()))}.jpg"
            webData2bitmap(webPic)?.let { byteArray ->
                val fileDoc = FileDoc.fromDir(path)
                val picFile = fileDoc.createFileIfNotExist(fileName)
                picFile.openOutputStream().getOrThrow().use {
                    it.write(byteArray)
                }
            } ?: throw Throwable("NULL")
        }.onError {
            ACache.get().remove(imagePathKey)
            context.toastOnUi("保存图片失败:${it.localizedMessage}")
        }.onSuccess {
            context.toastOnUi("保存成功")
        }
    }

    private suspend fun webData2bitmap(data: String): ByteArray? {
        return if (URLUtil.isValidUrl(data)) {
            okHttpClient.newCallResponseBody {
                url(data)
            }.bytes()
        } else {
            Base64.decode(data.split(",").toTypedArray()[1], Base64.DEFAULT)
        }
    }

    fun saveVerificationResult(webView: WebView, success: () -> Unit) {
        if (!sourceVerificationEnable) {
            return success.invoke()
        }
        if (refetchAfterSuccess) {
            execute {
                val url = intent!!.getStringExtra("url")!!
                val source = appDb.bookSourceDao.getBookSource(sourceOrigin)
                if (html == null) {
                    html = AnalyzeUrl(
                        url,
                        headerMapF = headerMap,
                        source = source,
                        coroutineContext = coroutineContext
                    ).getStrResponseAwait(useWebView = false).body
                }
                SourceVerificationHelp.setResult(verificationResultKey, html ?: "", baseUrl)
            }.onSuccess {
                success.invoke()
            }
        } else {
            webView.evaluateJavascript("document.documentElement.outerHTML") {
                execute {
                    html = StringEscapeUtils.unescapeJson(it).trim('"')
                }.onSuccess {
                    SourceVerificationHelp.setResult(
                        verificationResultKey,
                        html ?: "",
                        webView.url ?: "",
                    )
                    success.invoke()
                }
            }
        }
    }

    fun disableSource(block: () -> Unit) {
        execute {
            SourceHelp.enableSource(sourceOrigin, sourceType, false)
        }.onSuccess {
            block.invoke()
        }
    }

    fun deleteSource(block: () -> Unit) {
        execute {
            SourceHelp.deleteSource(sourceOrigin, sourceType)
        }.onSuccess {
            block.invoke()
        }
    }

    /**
     * 阅读模式：把 WebView 当前页面的 HTML 提炼成正文，存成本地书加入书架。
     * 纯新增能力；人机验证由用户在 WebView 中自行通过后调用本方法。
     */
    fun savePageAsBook(webView: WebView) {
        // WebView 的方法必须在主线程访问，先在回调线程（主线程）取出标题与 URL，
        // 下面 execute{} 切到后台协程后只使用这两个局部变量，不再触碰 WebView。
        val pageTitle = webView.title
        val pageUrl = webView.url ?: baseUrl
        webView.evaluateJavascript("document.documentElement.outerHTML") { result ->
            val rawHtml = if (result.isNullOrBlank() || result == "null") {
                ""
            } else {
                runCatching {
                    StringEscapeUtils.unescapeJson(result).trim('"')
                }.getOrDefault("")
            }
            if (rawHtml.isBlank()) {
                context.toastOnUi(R.string.reading_mode_empty)
                return@evaluateJavascript
            }
            execute {
                val content = ReadingModeExtractor.extractContent(rawHtml)
                if (content.length < 80) {
                    throw NoStackTraceException(context.getString(R.string.reading_mode_empty))
                }
                val title = ReadingModeExtractor.extractTitle(rawHtml, pageTitle)
                    .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                    .take(60)
                    .ifBlank { "网页文章" }
                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                val fileName = "阅读模式_${title}_$timestamp.txt"
                val bytes = content.toByteArray(StandardCharsets.UTF_8)
                val uri = LocalBook.saveBookFile(ByteArrayInputStream(bytes), fileName)
                val preview = Book(
                    type = BookType.text or BookType.local,
                    name = title,
                    author = "阅读模式",
                    intro = "由内置浏览器阅读模式保存：$pageUrl",
                )
                LocalBook.importFile(uri, preview)
            }.onSuccess {
                context.toastOnUi(R.string.reading_mode_success)
            }.onError {
                AppLog.put("阅读模式保存失败\n${it.localizedMessage}", it)
                context.toastOnUi("${context.getString(R.string.reading_mode_fail)}\n${it.localizedMessage}")
            }
        }
    }

}
