package com.japt.pocket.v2.data.auth

import com.japt.pocket.v2.core.config.SchoolConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class FuistCasCancellationTest {
    @Test
    fun elapsedRenewalDeadlineDoesNotStartAnotherHttpCall() {
        val requests = AtomicInteger(0)
        val http = OkHttpClient.Builder().addInterceptor {
            requests.incrementAndGet()
            throw IOException("synthetic")
        }.build()
        val client = FuistCasClient(http, SchoolConfig.CAS_BASE, System.nanoTime() - 1)
        assertTrue(runCatching { client.isCaptchaRequired() }.exceptionOrNull() is IOException)
        assertEquals(0, requests.get())
    }

    @Test
    fun cancellingSilentRenewalCancelsActiveCallWithoutCredentialsLeavingTestInterceptor() = runBlocking {
        val entered = CompletableDeferred<Call>()
        val exited = CompletableDeferred<Unit>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            entered.complete(chain.call())
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
            while (!chain.call().isCanceled() && System.nanoTime() < deadline) Thread.sleep(10)
            exited.complete(Unit)
            throw IOException("synthetic")
        }.build()
        val client = CasClient(http, Json)
        val job = launch { client.renewFuist("synthetic-account", "synthetic-placeholder") }
        val call = withTimeout(5_000) { entered.await() }
        job.cancelAndJoin()
        assertTrue(call.isCanceled())
        withTimeout(5_000) { exited.await() }
    }
}
