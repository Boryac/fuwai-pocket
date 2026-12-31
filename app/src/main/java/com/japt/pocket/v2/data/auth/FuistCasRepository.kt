package com.japt.pocket.v2.data.auth

import javax.inject.Inject

/** Authentication entry point; the feature layer never owns a network client. */
class FuistCasRepository @Inject constructor(private val client: FuistCasClient) {
    fun isCaptchaRequired(): Boolean = client.isCaptchaRequired()
    fun fetchCaptchaImage(): ByteArray = client.fetchCaptchaImage()
    fun sendSmsCode(mobile: String, randCode: String): FuistSmsResult = client.sendSmsCode(mobile, randCode)
    fun loginWithPassword(username: String, passwordPlain: String, authCode: String): FuistCasLoginResult =
        client.loginWithPassword(username, passwordPlain, authCode)
    fun loginWithSms(mobile: String, smsCode: String): FuistCasLoginResult =
        client.loginWithSms(mobile, smsCode)
}
