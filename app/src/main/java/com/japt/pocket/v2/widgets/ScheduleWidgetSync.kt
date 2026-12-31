package com.japt.pocket.v2.widgets

import android.content.Context
import com.japt.pocket.v2.core.time.CampusTime
import com.japt.pocket.v2.data.auth.AuthSessionController
import com.japt.pocket.v2.data.db.EncryptedCacheStore
import com.japt.pocket.v2.data.zf.zfAccountOwner
import com.japt.pocket.v2.domain.schedule.Course
import kotlinx.coroutines.flow.first
import com.japt.pocket.v2.data.schedule.ScheduleRepository
import com.japt.pocket.v2.data.widget.ScheduleSnapshotBuilder
import com.japt.pocket.v2.data.widget.ScheduleWidgetSnapshot
import com.japt.pocket.v2.data.widget.WidgetSnapshotStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 把课表数据库的真实排课同步到桌面小组件与课前提醒调度。
 * 监听 active 学期、作息时间表和当前课程；DB 变化自动更新，App 重启也会重建 Alarm。
 *
 * 属于 widgets 平台适配层，而不是课表页面：它只消费 data 仓库，不反向依赖任何 feature。
 */
@Singleton
class ScheduleWidgetSync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val scheduleRepository: ScheduleRepository,
    private val snapshotStore: WidgetSnapshotStore,
    private val reminderScheduler: ClassReminderScheduler,
    private val authSession: AuthSessionController,
    private val cacheStore: EncryptedCacheStore,
) {
    fun start(scope: CoroutineScope) {
        scope.launch {
            combine(
                scheduleRepository.activeSemester,
                scheduleRepository.activeCourses,
                scheduleRepository.timeTables,
                authSession.accountInfo,
            ) { _, _, _, _ -> Unit }
                .collect {
                    val generation = snapshotStore.currentGeneration()
                    // Emissions may be queued before a logout; use them only as invalidation signals.
                    val semester = scheduleRepository.activeSemester.first()
                    val courses = semester?.let { scheduleRepository.observeCourses(it.id).first() }.orEmpty()
                    val tables = scheduleRepository.timeTables.first()
                    val currentOwner = authSession.verifiedZfWidgetAccountInfo()?.let(::zfAccountOwner)
                    val trustedOwner = cacheStore.zfScheduleOwner()
                    val allowImported = currentOwner != null && currentOwner == trustedOwner
                    val visibleCourses = courses.filter { it.source != Course.SOURCE_ZF || allowImported }
                    val snapshot = withContext(Dispatchers.Default) {
                        if (semester == null || (!allowImported && visibleCourses.isEmpty())) {
                            ScheduleWidgetSnapshot(updatedAtMs = System.currentTimeMillis())
                        } else {
                            ScheduleSnapshotBuilder.build(
                                semester = semester,
                                courses = visibleCourses,
                                timeTables = tables,
                                now = ZonedDateTime.now(CampusTime.ZONE),
                                horizonDays = HORIZON_DAYS,
                            )
                        }
                    }.copy(accountGeneration = generation)
                    // 构建期间可能已经换号：save 在同锁内再次核对代次，旧协程的结果直接丢弃。
                    if (snapshotStore.saveScheduleIfCurrent(snapshot, generation)) {
                        reminderScheduler.reschedule(snapshot)
                    }
                    ScheduleWidgetProvider.updateAll(context)
                    CampusOverviewWidgetProvider.updateAll(context)
                }
        }
    }

    companion object {
        const val HORIZON_DAYS = 90
    }
}
