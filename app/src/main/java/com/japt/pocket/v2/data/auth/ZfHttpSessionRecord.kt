package com.japt.pocket.v2.data.auth

import kotlinx.serialization.Serializable

/** Explicit debug cookie consent is bound to this account, origin and login, not a global preference. */
@Serializable
internal data class ZfHttpSessionRecord(
    val loginId: String,
    val account: String,
    val origin: String,
    val loginAt: Long,
    val cookies: String,
) {
    fun isCurrent(expectedAccount: String?, now: Long): Boolean =
        cookies.isNotBlank() && acceptsUpdate(expectedAccount, now)

    fun acceptsUpdate(expectedAccount: String?, now: Long): Boolean =
        loginId.isNotBlank() && account.isNotBlank() && account == expectedAccount &&
            origin == ORIGIN && loginAt > 0L && now >= loginAt && now - loginAt < MAX_AGE_MS

    companion object {
        const val ORIGIN = "http://jw.fzfu.edu.cn"
        const val HOST = "jw.fzfu.edu.cn"
        const val MAX_AGE_MS = 24L * 60 * 60 * 1000
    }
}
