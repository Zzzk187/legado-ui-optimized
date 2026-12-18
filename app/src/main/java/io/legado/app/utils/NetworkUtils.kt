package io.legado.app.utils

import android.annotation.SuppressLint
import androidx.collection.LruCache
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import cn.hutool.core.lang.Validator
import io.legado.app.constant.AppLog
import io.legado.app.help.config.AppConfig
import okhttp3.internal.publicsuffix.PublicSuffixDatabase
import splitties.systemservices.connectivityManager
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketException
import java.net.URL
import java.util.BitSet
import java.util.Enumeration

@Suppress("unused", "MemberVisibilityCanBePrivate")
object NetworkUtils {

    // 一次请求里 getSubDomain 会被 AnalyzeUrl/CookieManager/CookieStore/HttpHelper
    // 用相同 url 调 6~8 次，每次都要两次 new URL + isIPAddress + PublicSuffixDatabase
    // 查询。域名由 url 唯一决定、运行期不变，按原始 url 缓存即可，语义与现算一致。
    private val subDomainCache = LruCache<String, String>(256)

    // getBaseUrl 是纯函数（URL 解析 + 拼接），被 getSubDomain / coverSourceOrigin /
    // GroupCoverView 等用相同 url 反复调用。相同输入必得相同输出，按原始 url 缓存
    // 语义完全一致；LruCache 有界且线程安全（内部方法 synchronized）。
    private val baseUrlCache = LruCache<String, String>(256)

    // getSubDomainOrNull / getDomain 与 getSubDomain 同构，却未走缓存：
    // AnalyzeUrl.isLoginHeaderSite 每次请求准备 header 时对 source/target 各调一次，
    // CookieManagerExtensions.getDomain 每次 cookie 处理也调用。域名由 url 唯一决定、
    // 运行期不变，按原始 url 缓存语义与现算一致。LruCache 不接受 null value，
    // 故只缓存非 null 结果，null 情况不缓存（本就少见），语义不变。
    private val subDomainOrNullCache = LruCache<String, String>(256)
    private val domainCache = LruCache<String, String>(256)

    /**
     * 判断是否联网
     */
    @SuppressLint("ObsoleteSdkInt")
    @Suppress("DEPRECATION")
    fun isAvailable(): Boolean {
        if (Build.VERSION.SDK_INT < 23) {
            val mWiFiNetworkInfo = connectivityManager.activeNetworkInfo
            if (mWiFiNetworkInfo != null) {
                // WIFI
                return mWiFiNetworkInfo.type == ConnectivityManager.TYPE_WIFI ||
                        // 移动数据
                        mWiFiNetworkInfo.type == ConnectivityManager.TYPE_MOBILE ||
                        // 以太网
                        mWiFiNetworkInfo.type == ConnectivityManager.TYPE_ETHERNET ||
                        // VPN
                        mWiFiNetworkInfo.type == ConnectivityManager.TYPE_VPN
            }
        } else {
            val network = connectivityManager.activeNetwork
            if (network != null) {
                val nc = connectivityManager.getNetworkCapabilities(network)
                if (nc != null) {
                    // WIFI
                    return nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                            // 移动数据
                            nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                            // 以太网
                            nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                            // VPN
                            nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                }
            }
        }
        return false
    }

    private val notNeedEncodingQuery: BitSet by lazy {
        val bitSet = BitSet(256)
        for (i in 'a'.code..'z'.code) {
            bitSet.set(i)
        }
        for (i in 'A'.code..'Z'.code) {
            bitSet.set(i)
        }
        for (i in '0'.code..'9'.code) {
            bitSet.set(i)
        }
        for (char in "!$&()*+,-./:;=?@[\\]^_`{|}~") {
            bitSet.set(char.code)
        }
        return@lazy bitSet
    }

    private val notNeedEncodingForm: BitSet by lazy {
        val bitSet = BitSet(256)
        for (i in 'a'.code..'z'.code) {
            bitSet.set(i)
        }
        for (i in 'A'.code..'Z'.code) {
            bitSet.set(i)
        }
        for (i in '0'.code..'9'.code) {
            bitSet.set(i)
        }
        for (char in "*-._") {
            bitSet.set(char.code)
        }
        return@lazy bitSet
    }

    /**
     * 支持JAVA的URLEncoder.encode出来的string做判断。 即: 将' '转成'+'
     * 0-9a-zA-Z保留 <br></br>
     * ! * ' ( ) ; : @ & = + $ , / ? # [ ] 保留
     * 其他字符转成%XX的格式，X是16进制的大写字符，范围是[0-9A-F]
     */
    fun encodedQuery(str: String): Boolean {
        var needEncode = false
        var i = 0
        while (i < str.length) {
            val c = str[i]
            if (notNeedEncodingQuery.get(c.code)) {
                i++
                continue
            }
            if (c == '%' && i + 2 < str.length) {
                // 判断是否符合urlEncode规范
                val c1 = str[++i]
                val c2 = str[++i]
                if (isDigit16Char(c1) && isDigit16Char(c2)) {
                    i++
                    continue
                }
            }
            // 其他字符，肯定需要urlEncode
            needEncode = true
            break
        }

        return !needEncode
    }

    fun encodedForm(str: String): Boolean {
        var needEncode = false
        var i = 0
        while (i < str.length) {
            val c = str[i]
            if (notNeedEncodingForm.get(c.code)) {
                i++
                continue
            }
            if (c == '%' && i + 2 < str.length) {
                // 判断是否符合urlEncode规范
                val c1 = str[++i]
                val c2 = str[++i]
                if (isDigit16Char(c1) && isDigit16Char(c2)) {
                    i++
                    continue
                }
            }
            // 其他字符，肯定需要urlEncode
            needEncode = true
            break
        }

        return !needEncode
    }

    /**
     * 判断c是否是16进制的字符
     */
    private fun isDigit16Char(c: Char): Boolean {
        return c in '0'..'9' || c in 'A'..'F' || c in 'a'..'f'
    }

    /**
     * 获取绝对地址
     */
    fun getAbsoluteURL(baseURL: String?, relativePath: String): String {
        if (baseURL.isNullOrEmpty()) return relativePath.trim()
        var absoluteUrl: URL? = null
        try {
            absoluteUrl = URL(baseURL.substringBefore(","))
        } catch (e: Exception) {
            e.printOnDebug()
        }
        return getAbsoluteURL(absoluteUrl, relativePath)
    }

    /**
     * 获取绝对地址
     */
    fun getAbsoluteURL(baseURL: URL?, relativePath: String): String {
        val relativePathTrim = relativePath.trim()
        if (baseURL == null) return relativePathTrim
        if (relativePathTrim.isAbsUrl()) return relativePathTrim
        if (relativePathTrim.isDataUrl()) return relativePathTrim
        if (relativePathTrim.startsWith("javascript")) return ""
        var relativeUrl = relativePathTrim
        try {
            val parseUrl = URL(baseURL, relativePath)
            relativeUrl = parseUrl.toString()
            return relativeUrl
        } catch (e: Exception) {
            AppLog.put("网址拼接出错\n${e.localizedMessage}", e)
        }
        return relativeUrl
    }

    fun getBaseUrl(url: String?): String? {
        url ?: return null
        baseUrlCache.get(url)?.let { return it }
        // A source may wrap a data URL as `https://host@js:'data:...'`.
        // Resolve the transport host before validating the evaluated JS URL.
        val jsIndex = url.indexOf("@js:", ignoreCase = true)
        val urlToParse = if (jsIndex >= 0) url.substring(0, jsIndex) else url
        if (!urlToParse.startsWith("http://", true) &&
            !urlToParse.startsWith("https://", true)
        ) return null
        val parsed = kotlin.runCatching { URL(urlToParse) }.getOrNull() ?: return null
        if (parsed.host.isEmpty()) return null
        val result = "${urlToParse.substringBefore("://")}://${parsed.authority}"
        baseUrlCache.put(url, result)
        return result
    }

    /**
     * 获取域名，供cookie保存和读取，处理失败返回传入的url
     * http://1.2.3.4 => 1.2.3.4
     * https://www.example.com =>  example.com
     * http://www.biquge.com.cn => biquge.com.cn
     * http://www.content.example.com => example.com
     */
    fun getSubDomain(url: String): String {
        subDomainCache.get(url)?.let { return it }
        val baseUrl = getBaseUrl(url) ?: return url
        val domain = kotlin.runCatching {
            val mURL = URL(baseUrl)
            val host: String = mURL.host
            //mURL.scheme https/http；判断是否为ip，是则直接用 host，否则取有效顶级域
            if (isIPAddress(host)) host
            else PublicSuffixDatabase.get().getEffectiveTldPlusOne(host) ?: host
        }.getOrDefault(baseUrl)
        subDomainCache.put(url, domain)
        return domain
    }

    fun getSubDomainOrNull(url: String): String? {
        subDomainOrNullCache.get(url)?.let { return it }
        val baseUrl = getBaseUrl(url) ?: return null
        val result = kotlin.runCatching {
            val mURL = URL(baseUrl)
            val host: String = mURL.host
            //mURL.scheme https/http
            //判断是否为ip
            if (isIPAddress(host)) {
                host
            } else {
                //PublicSuffixDatabase处理域名
                PublicSuffixDatabase.get().getEffectiveTldPlusOne(host) ?: host
            }
        }.getOrNull()
        if (result != null) subDomainOrNullCache.put(url, result)
        return result
    }

    fun getDomain(url: String): String {
        domainCache.get(url)?.let { return it }
        val baseUrl = getBaseUrl(url) ?: return url
        val result = kotlin.runCatching {
            URL(baseUrl).host
        }.getOrDefault(baseUrl)
        domainCache.put(url, result)
        return result
    }

    /**
     * Get local Ip address.
     */
    fun getLocalIPAddress(): List<InetAddress> {
        val enumeration: Enumeration<NetworkInterface>
        try {
            enumeration = NetworkInterface.getNetworkInterfaces()
        } catch (e: SocketException) {
            e.printOnDebug()
            return emptyList()
        }

        val addressList = mutableListOf<InetAddress>()

        while (enumeration.hasMoreElements()) {
            val nif = enumeration.nextElement()
            val addresses = nif.inetAddresses ?: continue
            while (addresses.hasMoreElements()) {
                val address = addresses.nextElement()
                if (!address.isLoopbackAddress && isIPv4Address(address.hostAddress)) {
                    addressList.add(address)
                }
            }
        }
        return addressList
    }

    /**
     * Check if valid IPV4 address.
     *
     * @param input the address string to check for validity.
     * @return True if the input parameter is a valid IPv4 address.
     */
    fun isIPv4Address(input: String?): Boolean {
        return input != null && input.isNotEmpty()
                && input[0] in '1'..'9'
                && input.count { it == '.' } == 3
                && Validator.isIpv4(input)
    }

    /**
     * Check if valid IPV6 address.
     */
    fun isIPv6Address(input: String?): Boolean {
        return input != null && input.contains(":") && Validator.isIpv6(input)
    }

    /**
     * Check if valid IP address.
     */
    fun isIPAddress(input: String?): Boolean {
        return isIPv4Address(input) || isIPv6Address(input)
    }

}
