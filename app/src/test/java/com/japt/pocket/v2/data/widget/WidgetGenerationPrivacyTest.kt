package com.japt.pocket.v2.data.widget

import android.content.Context
import com.japt.pocket.v2.data.auth.InMemorySharedPreferences
import com.japt.pocket.v2.data.countdown.CampusCountdown
import com.japt.pocket.v2.data.countdown.CountdownCategory
import com.japt.pocket.v2.data.countdown.CountdownRepository
import com.japt.pocket.v2.data.countdown.CountdownSnapshot
import com.japt.pocket.v2.data.countdown.ServerExamSyncMeta
import com.japt.pocket.v2.widgets.ExamReminderScheduler
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.*
import org.junit.Test

class WidgetGenerationPrivacyTest {
    private val widgetPrefs = InMemorySharedPreferences()
    private val reminderPrefs = InMemorySharedPreferences()
    private val context = mockk<Context>().also { ctx ->
        every { ctx.applicationContext } returns ctx
        every { ctx.getSharedPreferences("japt_widget_snapshots", Context.MODE_PRIVATE) } returns widgetPrefs
        every { ctx.getSharedPreferences("japt_exam_reminders", Context.MODE_PRIVATE) } returns reminderPrefs
    }

    @Test
    fun staleCountdownAndParcelWritesAreRejectedAfterClear() {
        val store = WidgetSnapshotStore(context)
        val old = store.currentGeneration()
        val countdown = CountdownWidgetSnapshot(items = listOf(CountdownWidgetItem("old", "private", date = "2030-01-01")), accountGeneration = old)
        val parcels = ParcelWidgetSnapshot(items = listOf(ParcelWidgetItem("old", "station", "code")), accountGeneration = old)
        assertTrue(store.saveCountdownsIfCurrent(countdown, old))
        assertTrue(store.saveParcelsIfCurrent(parcels, old))
        assertEquals(1, store.readCountdowns().items.size)
        assertEquals(1, store.readParcels().items.size)

        val next = WidgetSessionState.withLock { store.clearForAccountChangeLocked() }
        assertTrue(next > old)
        assertTrue(store.readCountdowns().items.isEmpty())
        assertTrue(store.readParcels().items.isEmpty())
        assertFalse(store.saveCountdownsIfCurrent(countdown, old))
        assertFalse(store.saveParcelsIfCurrent(parcels, old))
        assertFalse(store.saveCountdownsIfCurrent(countdown, next))
        val manual = CountdownWidgetSnapshot(items = listOf(CountdownWidgetItem("manual", "local", date = "2030-01-01")), accountGeneration = next)
        assertTrue(store.saveCountdownsIfCurrent(manual, next))
        assertEquals("manual", store.readCountdowns().items.single().id)
    }

    @Test
    fun ownerFilteringKeepsManualCountdownAndNeverMutatesDurableSource() {
        val manual = CampusCountdown(id = "manual", title = "Local", category = CountdownCategory.EXAM, date = "2030-01-01")
        val imported = CampusCountdown(id = "foreign", title = "Imported", category = CountdownCategory.EXAM,
            date = "2030-01-02", sourceKey = "fuist-zf:ownerA:term:row")
        val raw = CountdownSnapshot(
            items = listOf(manual, imported),
            syncMeta = ServerExamSyncMeta(zfOwner = "ownerA", zfScopePrefix = "fuist-zf:ownerA:term:"),
        )
        assertEquals(listOf("manual"), CountdownRepository.visibleSnapshot(raw, null).items.map { it.id })
        assertEquals(listOf("manual"), CountdownRepository.visibleSnapshot(raw, "ownerB").items.map { it.id })
        assertEquals(setOf("manual", "foreign"), CountdownRepository.visibleSnapshot(raw, "ownerA").items.map { it.id }.toSet())
        assertEquals(listOf(manual, imported), raw.items)
    }

    @Test
    fun examTicketIsSingleUseAndOldGenerationCannotNotify() {
        val store = WidgetSnapshotStore(context)
        val scheduler = ExamReminderScheduler(context)
        val old = store.currentGeneration()
        fun seed(generation: Long, nonce: String) {
            reminderPrefs.edit()
                .putLong("exam_generation_v2", generation)
                .putStringSet("exam_active_tickets_v2", mutableSetOf(scheduler.examReminderTicket(90001, generation, nonce)))
                .putStringSet("active_request_codes_v1", mutableSetOf("90001"))
                .commit()
        }
        seed(old, "original")
        assertFalse(scheduler.consumeIfActive(90001, old, "wrong"))
        assertTrue(scheduler.consumeIfActive(90001, old, "original"))
        assertFalse(scheduler.consumeIfActive(90001, old, "original"))

        seed(old, "queued")
        val next = WidgetSessionState.withLock { store.clearForAccountChangeLocked() }
        assertFalse(scheduler.consumeIfActive(90001, old, "queued"))
        seed(next, "fresh")
        assertFalse(scheduler.consumeIfActive(90001, next, "queued"))
        assertTrue(scheduler.consumeIfActive(90001, next, "fresh"))
    }

    @Test
    fun parcelAlertsUsePerItemExpiryAndNeverRenewOldCodes() {
        val now = 2 * PARCEL_WIDGET_PICKUP_TTL_MS + 100L
        val snapshot = ParcelWidgetSnapshot(
            updatedAtMs = now,
            items = listOf(
                ParcelWidgetItem("old", "station", "old-code", updatedAtMs = now - PARCEL_WIDGET_PICKUP_TTL_MS - 1L),
                ParcelWidgetItem("new", "station", "new-code", updatedAtMs = now - 1L),
                ParcelWidgetItem("future", "station", "future-code", updatedAtMs = now + 1L),
            ),
        )
        assertEquals(listOf("new-code"), snapshot.freshItems(now).map { it.pickupCode })
    }
}
