package com.japt.pocket.v2.core.network

import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import java.io.IOException

internal const val MAX_PUBLIC_TRAFFIC_BYTES = 4L * 1024 * 1024

internal fun isPublicTrafficOrigin(url: HttpUrl, expectedHost: String): Boolean =
    url.isHttps && url.host == expectedHost && url.port == 443 &&
        url.username.isEmpty() && url.password.isEmpty()

/**
 * Isolated anonymous GET client for one provider. Explicitly follow only in-origin redirects,
 * closing intermediate bodies and validating every destination before sending the next request.
 */
internal fun OkHttpClient.publicTrafficClient(expectedHost: String): OkHttpClient =
    newBuilder().followRedirects(false).followSslRedirects(false)
        .addInterceptor { chain ->
            var request = chain.request()
            for (redirectCount in 0..3) {
                if (request.method != "GET" || !isPublicTrafficOrigin(request.url, expectedHost)) {
                    throw IOException("Untrusted public traffic destination")
                }
                val response = chain.proceed(request)
                if (!response.isRedirect) return@addInterceptor response
                val next = response.use { old ->
                    old.header("Location")?.let { request.url.resolve(it) }
                } ?: throw IOException("Invalid public traffic redirect")
                if (redirectCount == 3 || !isPublicTrafficOrigin(next, expectedHost)) {
                    throw IOException("Blocked public traffic redirect")
                }
                request = request.newBuilder().url(next).build()
            }
            throw IOException("Too many public traffic redirects")
        }.build()

/** Read at most limit + 1 decompressed bytes before decoding; provider may wrap JSON in text/html. */
internal fun readBoundedPublicTrafficText(body: ResponseBody?, limit: Long = MAX_PUBLIC_TRAFFIC_BYTES): String {
    if (body == null) return ""
    require(limit > 0 && limit < Long.MAX_VALUE)
    if (body.contentLength() > limit || body.source().request(limit + 1)) {
        throw IOException("Public traffic response too large")
    }
    return body.string()
}
