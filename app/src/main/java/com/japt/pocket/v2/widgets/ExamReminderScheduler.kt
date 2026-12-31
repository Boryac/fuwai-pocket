package com.japt.pocket.v2.widgets

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.japt.pocket.v2.core.json.AppJson
import com.japt.pocket.v2.data.notification.ExamReminderPlanner
import com.japt.pocket.v2.data.notification.ExamReminderSyncPort
import com.japt.pocket.v2.data.notification.ExamReminderTarget
import com.japt.pocket.v2.data.notification.PlannedExamReminder
import com.japt.pocket.v2.data.widget.WidgetSessionState
import com.japt.pocket.v2.data.widget.WidgetSnapshotStore
import java.util.UUID
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.builtins.ListSerializer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 考试精确提醒调度器（考前一天 20:00 + 开考前 60 分钟）。
 * 每次重排都会先撤销上一次分配的请求码，避免修改/删除考试后留下过期闹钟。
 */
class ExamReminderScheduler(private val context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = AppJson.LenientWithDefaults

    fun reschedule(
        targets: List<ExamReminderTarget>,
        expectedGeneration: Long,
        nowMs: Long = System.currentTimeMillis(),
    ) = WidgetSessionState.withLock {
        if (WidgetSnapshotStore.from(context).currentGeneration() != expectedGeneration) return@withLock
        saveTargetsLocked(targets, expectedGeneration)
        rescheduleLocked(targets, expectedGeneration, nowMs)
    }

    fun reschedulePersisted(nowMs: Long = System.currentTimeMillis()) = WidgetSessionState.withLock {
        val generation = WidgetSnapshotStore.from(context).currentGeneration()
        if (prefs.getLong(KEY_GENERATION, Long.MIN_VALUE) != generation) {
            cancelAll()
            return@withLock
        }
        rescheduleLocked(readTargetsLocked(), generation, nowMs)
    }

    /** Caller consumes and dispatches in the same account lock. Old/duplicate broadcasts fail closed. */
    internal fun consumeIfActive(requestCode: Int, generation: Long, nonce: String): Boolean =
        WidgetSessionState.withLock {
            if (generation != WidgetSnapshotStore.from(context).currentGeneration() ||
                prefs.getLong(KEY_GENERATION, Long.MIN_VALUE) != generation ||
                nonce.isBlank()
            ) return@withLock false
            val ticket = examReminderTicket(requestCode, generation, nonce)
            val tickets = prefs.getStringSet(KEY_ACTIVE_TICKETS, emptySet()).orEmpty().toMutableSet()
            if (!tickets.remove(ticket)) return@withLock false
            val codes = prefs.getStringSet(KEY_REQUEST_CODES, emptySet()).orEmpty().toMutableSet()
            codes.remove(requestCode.toString())
            prefs.edit().putStringSet(KEY_ACTIVE_TICKETS, tickets).putStringSet(KEY_REQUEST_CODES, codes).commit()
        }

    internal fun examReminderTicket(requestCode: Int, generation: Long, nonce: String) =
        "$requestCode|$generation|$nonce"

    fun cancelAll() {
        WidgetSessionState.withLock {
            val alarmManager = context.getSystemService(AlarmManager::class.java)
            cancelExistingLocked(alarmManager)
            prefs.edit()
                .remove(KEY_REQUEST_CODES)
                .remove(KEY_TARGETS)
                .remove(KEY_GENERATION)
                .remove(KEY_ACTIVE_TICKETS)
                .commit()
        }
    }

    private fun rescheduleLocked(targets: List<ExamReminderTarget>, generation: Long, nowMs: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        if (alarmManager != null) cancelExistingLocked(alarmManager)
        // Retire queued broadcasts before rearming, including when AlarmManager is unavailable.
        prefs.edit().remove(KEY_REQUEST_CODES).remove(KEY_ACTIVE_TICKETS).commit()
        if (alarmManager == null) return
        val planned = ExamReminderPlanner.plan(targets = targets, nowMs = nowMs)
        if (planned.isEmpty()) {
            prefs.edit().remove(KEY_REQUEST_CODES).remove(KEY_ACTIVE_TICKETS).commit()
            return
        }
        val canExact = canUseExactAlarm(alarmManager)
        val scheduledCodes = HashSet<String>(planned.size)
        val tickets = HashSet<String>(planned.size)
        for (item in planned) {
            val nonce = UUID.randomUUID().toString()
            val pi = pendingIntentFor(item, generation, nonce)
            val scheduled = runCatching {
                if (canExact) {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.triggerAtMs, pi)
                } else {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.triggerAtMs, pi)
                }
                true
            }.getOrElse {
                runCatching {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.triggerAtMs, pi)
                    true
                }.getOrDefault(false)
            }
            if (scheduled) {
                scheduledCodes += item.requestCode.toString()
                tickets += examReminderTicket(item.requestCode, generation, nonce)
            }
        }
        prefs.edit().putStringSet(KEY_REQUEST_CODES, scheduledCodes)
            .putStringSet(KEY_ACTIVE_TICKETS, tickets).commit()
    }

    private fun cancelExistingLocked(alarmManager: AlarmManager?) {
        val oldCodes = prefs.getStringSet(KEY_REQUEST_CODES, emptySet()).orEmpty()
        for (raw in oldCodes) {
            val code = raw.toIntOrNull() ?: continue
            val intent = Intent(context, ExamReminderReceiver::class.java).apply {
                action = ExamReminderReceiver.ACTION_EXAM_REMINDER
            }
            val pi = PendingIntent.getBroadcast(
                context,
                code,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            if (pi != null) {
                alarmManager?.cancel(pi)
                pi.cancel()
            }
        }
    }

    private fun pendingIntentFor(item: PlannedExamReminder, generation: Long, nonce: String): PendingIntent {
        val intent = Intent(context, ExamReminderReceiver::class.java).apply {
            action = ExamReminderReceiver.ACTION_EXAM_REMINDER
            putExtra(ExamReminderReceiver.EXTRA_REQUEST_CODE, item.requestCode)
            putExtra(ExamReminderReceiver.EXTRA_GENERATION, generation)
            putExtra(ExamReminderReceiver.EXTRA_NONCE, nonce)
            putExtra(ExamReminderReceiver.EXTRA_TITLE, item.title)
            putExtra(ExamReminderReceiver.EXTRA_BODY, item.body)
            putExtra(ExamReminderReceiver.EXTRA_BYPASS_QUIET, item.bypassQuietHours)
        }
        return PendingIntent.getBroadcast(
            context,
            item.requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun saveTargetsLocked(targets: List<ExamReminderTarget>, generation: Long) {
        val encoded = runCatching {
            json.encodeToString(ListSerializer(ExamReminderTarget.serializer()), targets)
        }.getOrNull() ?: return
        prefs.edit().putString(KEY_TARGETS, encoded).putLong(KEY_GENERATION, generation).commit()
    }

    private fun readTargetsLocked(): List<ExamReminderTarget> {
        val raw = prefs.getString(KEY_TARGETS, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(ExamReminderTarget.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    private fun canUseExactAlarm(alarmManager: AlarmManager): Boolean =
        Build.VERSION.SDK_INT < 31 || runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)

    companion object {
        private const val KEY_ACTIVE_TICKETS = "exam_active_tickets_v2"
        private const val KEY_GENERATION = "exam_generation_v2"
        private const val PREFS_NAME = "japt_exam_reminders"
        private const val KEY_REQUEST_CODES = "active_request_codes_v1"
        private const val KEY_TARGETS = "exam_targets_v1"
    }
}

@Singleton
class AndroidExamReminderSync @Inject constructor(
    @ApplicationContext private val context: Context,
) : ExamReminderSyncPort {
    override fun currentGeneration(): Long = WidgetSnapshotStore.from(context).currentGeneration()

    override fun reschedule(targets: List<ExamReminderTarget>, expectedGeneration: Long) {
        ExamReminderScheduler(context).reschedule(targets, expectedGeneration)
    }
}
