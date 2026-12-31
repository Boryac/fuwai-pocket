package com.japt.pocket.v2.widgets

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.japt.pocket.v2.data.widget.WidgetSessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.japt.pocket.v2.R
import com.japt.pocket.v2.core.navigation.NotificationRoute
import com.japt.pocket.v2.core.time.CampusTime
import com.japt.pocket.v2.data.notification.CampusNotificationDispatcher
import com.japt.pocket.v2.data.notification.CapsuleScenario
import com.japt.pocket.v2.data.notification.StatusBarCapsuleSpec
import com.japt.pocket.v2.data.prefs.NotificationCategory
import com.japt.pocket.v2.data.prefs.NotificationPolicyMirror

/** 接收考试精确闹钟广播，按免打扰规则投递通知并支持点击直达「考试与倒计时」页面。 */
class ExamReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_EXAM_REMINDER) return
        val title = intent.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() } ?: return
        val body = intent.getStringExtra(EXTRA_BODY)?.takeIf { it.isNotBlank() } ?: return
        val bypassQuiet = intent.getBooleanExtra(EXTRA_BYPASS_QUIET, false)
        val requestCode = intent.getIntExtra(EXTRA_REQUEST_CODE, Int.MIN_VALUE)
        val generation = intent.getLongExtra(EXTRA_GENERATION, Long.MIN_VALUE)
        val nonce = intent.getStringExtra(EXTRA_NONCE).orEmpty()

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        RECEIVER_SCOPE.launch {
            try {
                WidgetSessionState.withLock {
                    if (!ExamReminderScheduler(appContext).consumeIfActive(requestCode, generation, nonce)) return@withLock

                    if (!NotificationPolicyMirror.shouldDeliverExamReminder(
                            context = appContext,
                            now = CampusTime.now().toLocalTime(),
                            bypassQuietHours = bypassQuiet,
                        )
                    ) {
                        return@withLock
                    }

                    val dispatcher = CampusNotificationDispatcher(appContext)
                    if (NotificationPolicyMirror.isCapsuleEnabledFor(appContext, CapsuleScenario.EXAM.key)) {
                        dispatcher.sendCapsuleNotification(
                            category = NotificationCategory.EXAM,
                            spec = StatusBarCapsuleSpec(
                                scenario = CapsuleScenario.EXAM,
                                capsuleText = if (bypassQuiet) "即将开考" else "考试提醒",
                                badgeText = if (bypassQuiet) "考前1h" else "倒计时",
                                title = title,
                                subtitle = body,
                                targetRoute = NotificationRoute.COUNTDOWN,
                                accentColor = if (bypassQuiet) {
                                    StatusBarCapsuleSpec.APPLE_RED_INT
                                } else {
                                    StatusBarCapsuleSpec.APPLE_BLUE_INT
                                },
                                ongoing = bypassQuiet,
                                timeoutMs = if (bypassQuiet) 90 * 60_000L else 45 * 60_000L,
                            ),
                            smallIconRes = R.drawable.ic_stat_class,
                            notificationId = requestCode,
                        )
                    } else {
                        dispatcher.sendDirectNotification(
                            category = NotificationCategory.EXAM,
                            title = title,
                            body = body,
                            targetRoute = NotificationRoute.COUNTDOWN,
                            smallIconRes = R.drawable.ic_stat_class,
                            notificationId = requestCode,
                        )
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val RECEIVER_SCOPE = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        const val ACTION_EXAM_REMINDER = "com.japt.pocket.v2.action.EXAM_REMINDER"
        const val EXTRA_REQUEST_CODE = "exam_request_code"
        const val EXTRA_TITLE = "exam_title"
        const val EXTRA_BODY = "exam_body"
        const val EXTRA_BYPASS_QUIET = "exam_bypass_quiet"
        const val EXTRA_GENERATION = "exam_generation"
        const val EXTRA_NONCE = "exam_nonce"
    }
}
