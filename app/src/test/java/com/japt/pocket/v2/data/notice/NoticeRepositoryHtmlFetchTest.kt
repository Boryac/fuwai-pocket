package com.japt.pocket.v2.data.notice

import com.japt.pocket.v2.core.error.AppError
import com.japt.pocket.v2.data.db.EncryptedCacheStore
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.MediaType
import okio.BufferedSource
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeRepositoryHtmlFetchTest {
    @Test
    fun migratedNoticeCacheNeverReusesOldSchoolListOrReadIds() {
        val channels = listOf(NOTICE_CHANNEL_ALL) + NOTICE_CHANNELS.map { it.id }
        for (channel in channels) {
            assertNotEquals("notice_list_$channel", NoticeRepository.listKey(channel))
            assertEquals("notice_fuist_v1_list_$channel", NoticeRepository.listKey(channel))
        }
        assertEquals(channels.size, channels.map { NoticeRepository.listKey(it) }.distinct().size)
        assertNotEquals("notice_read_ids", NoticeRepository.KEY_READ_IDS)
    }

    @Test
    fun detailResolvesRelativeLinksAgainstFinalAllowedSchoolPage() = runTest {
        val visits = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            visits += request.url.toString()
            val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
            if (visits.size == 1) {
                response.code(302).message("Found")
                    .header("Location", "https://www.fzfu.com/jwc/info/1082/5576.htm")
                    .body("".toResponseBody(null))
            } else {
                response.code(200).message("OK")
                    .body("<h1>教学通知</h1><div id='vsb_content'><p>本周教学安排如下。</p><img src='../a.png'></div>"
                        .toResponseBody("text/html; charset=utf-8".toMediaType()))
            }.build()
        }.build()
        val repo = NoticeRepository(client, mockk<EncryptedCacheStore>(relaxed = true))
        val detail = repo.fetchDetail("https://www.fzfu.edu.cn/info/1016/7306.htm")
        assertEquals("教学通知", detail.title)
        assertEquals("https://www.fzfu.com/jwc/info/a.png", detail.blocks.filterIsInstance<NoticeBlock.Image>().single().url)
        assertEquals(2, visits.size)
    }

    @Test
    fun detailBlocksOffCampusAndPlainHttpBeforeFollowingRedirect() = runTest {
        val startingUrl = "https://www.fzfu.edu.cn/info/1016/7306.htm"
        for (destination in listOf("https://fzfu.edu.cn.evil.example/notice", "http://www.fzfu.edu.cn/info/1016/7306.htm")) {
            val visits = mutableListOf<String>()
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                visits += request.url.toString()
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                    .code(302).message("Found").header("Location", destination)
                    .body("".toResponseBody(null)).build()
            }.build()
            val repo = NoticeRepository(client, mockk<EncryptedCacheStore>(relaxed = true))
            assertTrue(runCatching { repo.fetchDetail(startingUrl) }.exceptionOrNull() is AppError.Parse)
            assertEquals(listOf(startingUrl), visits)
        }
    }

    @Test
    fun rejectsNonHtmlAndOversizeResponsesIncludingUnknownLength() = runTest {
        val url = "https://www.fzfu.edu.cn/info/1016/7306.htm"
        val htmlType = "text/html; charset=utf-8".toMediaType()
        val oversized = ByteArray(NoticeRepository.MAX_NOTICE_HTML_BYTES.toInt() + 1) { 'a'.code.toByte() }
        val chunked = object : ResponseBody() {
            val content = oversized.toResponseBody(htmlType)
            override fun contentType(): MediaType = htmlType
            override fun contentLength(): Long = -1L
            override fun source(): BufferedSource = content.source()
        }
        val bodies = listOf(
            "<h1>伪正文</h1>".toResponseBody("application/json".toMediaType()),
            oversized.toResponseBody(htmlType),
            chunked,
            "".toResponseBody(htmlType),
        )
        for (body in bodies) {
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK").body(body).build()
            }.build()
            val repository = NoticeRepository(client, mockk<EncryptedCacheStore>(relaxed = true))
            assertTrue(runCatching { repository.fetchDetail(url) }.exceptionOrNull() is AppError.Parse)
        }
    }

    @Test
    fun allowsMissingMediaTypeForCompatiblePublicCms() = runTest {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK")
                .body("<h1>教学通知</h1><div id='vsb_content'><p>本周教学安排如下。</p></div>".toResponseBody(null))
                .build()
        }.build()
        val repo = NoticeRepository(client, mockk<EncryptedCacheStore>(relaxed = true))
        assertEquals("教学通知", repo.fetchDetail("https://www.fzfu.edu.cn/info/1016/7306.htm").title)
    }
}
