package com.japt.pocket.v2.data.announcement

import android.content.Context
import android.content.SharedPreferences
import com.japt.pocket.v2.data.chat.ChatClient
import dagger.Lazy
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test

class AppAnnouncementDisabledTest {
    @Test fun fuistDoesNotReadLegacyCacheOrResolveUnconfiguredChatClient() = runTest {
        val prefs = mockk<SharedPreferences>()
        val context = mockk<Context>()
        val client = mockk<Lazy<ChatClient>>()
        every { context.getSharedPreferences(any(), any()) } returns prefs
        val repo = AppAnnouncementRepository(context, client)
        repo.refresh(force = true)
        repo.markPopupAcknowledged(AppAnnouncement(1, "Old", "Old"))
        assertTrue(repo.announcements.value.isEmpty())
        assertTrue(repo.acknowledgedKeys.value.isEmpty())
        verify(exactly = 0) { client.get() }
        verify(exactly = 0) { prefs.getString(any(), any()) }
        verify(exactly = 0) { prefs.getStringSet(any(), any()) }
        verify(exactly = 0) { prefs.edit() }
    }
}
