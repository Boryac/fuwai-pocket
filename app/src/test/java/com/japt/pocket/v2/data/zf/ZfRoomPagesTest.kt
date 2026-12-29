package com.japt.pocket.v2.data.zf

import com.japt.pocket.v2.core.error.AppError
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class ZfRoomPagesTest {
    private fun page(i: Int) = """{"totalPage":2,"totalResult":2,"currentPage":$i,"items":[{"cdmc":"A$i"}]}"""

    @Test fun merge() = runBlocking {
        val raw = collectRoomPages { page(it) }
        assertEquals(2, ZfRoomParser.parse(raw).size)
    }

    @Test(expected = AppError.Parse::class) fun repeatedPage() {
        runBlocking { collectRoomPages { page(1) } }
    }
}
