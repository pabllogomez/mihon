package eu.kanade.tachiyomi.network

import android.webkit.CookieManager
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

class AndroidCookieJar : CookieJar {

    private val manager by lazy { CookieManager.getInstance() }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val urlString = url.toString()

        cookies.forEach { manager.setCookie(urlString, it.toString()) }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        return get(url)
    }

    fun get(url: HttpUrl): List<Cookie> {
        val cookies = manager.getCookie(url.toString())

        return if (cookies != null && cookies.isNotEmpty()) {
            cookies.split(";").mapNotNull { Cookie.parse(url, it) }
        } else {
            emptyList()
        }
    }

    @IgnorableReturnValue
    fun remove(url: HttpUrl, cookieNames: List<String>? = null, maxAge: Int = -1): Int {
        val urlString = url.toString()
        val cookies = manager.getCookie(urlString) ?: return 0

        fun List<String>.filterNames(): List<String> {
            return if (cookieNames != null) {
                this.filter { it in cookieNames }
            } else {
                this
            }
        }

        return cookies.split(";")
            // Cookies after the first come with a space before their name
            .map { it.substringBefore("=").trim() }
            .filterNames()
            .onEach { name ->
                manager.setCookie(urlString, "$name=;Max-Age=$maxAge")
                // A cookie set for a domain, as Cloudflare's clearance is, only goes when that domain is named
                url.cookieDomains().forEach { domain ->
                    manager.setCookie(urlString, "$name=;Max-Age=$maxAge;Domain=$domain")
                }
            }
            .count()
    }

    fun removeAll() {
        manager.removeAllCookies {}
    }
}

/** The domains a cookie for this url may have been set for, from its host down to the registrable domain. */
private fun HttpUrl.cookieDomains(): List<String> {
    val registrableDomain = topPrivateDomain() ?: return emptyList()
    return generateSequence(host) { domain -> domain.substringAfter('.', "") }
        .takeWhile { domain -> domain.endsWith(registrableDomain) }
        .toList()
}
