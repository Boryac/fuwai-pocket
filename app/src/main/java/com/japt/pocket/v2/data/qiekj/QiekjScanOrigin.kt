package com.japt.pocket.v2.data.qiekj

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Exact hosts used in the existing device-link fixtures and configured vendor API. */
internal object QiekjScanOrigin {
    private val supportedHosts = setOf("m.qiekj.com", "em.qiekj.com", "userapi.qiekj.com")

    fun isAllowed(raw: String): Boolean = raw.toHttpUrlOrNull()?.let(::isAllowed) == true

    fun isAllowed(url: HttpUrl): Boolean = url.isHttps && url.port == 443 &&
        url.username.isEmpty() && url.password.isEmpty() && url.host in supportedHosts

    fun resolve(current: HttpUrl, location: String): HttpUrl? =
        current.takeIf(::isAllowed)?.resolve(location)?.takeIf(::isAllowed)
}
