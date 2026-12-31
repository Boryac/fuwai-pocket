package com.japt.pocket.v2.widgets

import android.content.Context
import com.japt.pocket.v2.core.config.SchoolConfig
import com.japt.pocket.v2.data.countdown.CountdownRepository
import com.japt.pocket.v2.data.countdown.examReminderTargetOrNull
import com.japt.pocket.v2.data.electricity.ElectricityRepository
import com.japt.pocket.v2.data.wanxiao.WanxiaoCardRepository
import com.japt.pocket.v2.data.widget.CampusOverviewWidgetSnapshot
import com.japt.pocket.v2.data.widget.CountdownWidgetItem
import com.japt.pocket.v2.data.widget.CountdownWidgetSnapshot
import com.japt.pocket.v2.data.widget.WidgetSnapshotStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 校园概览与考试倒计时桌面小组件响应式同步器：
 * 订阅校园卡余额、宿舍电费与倒计时仓库，变更时自动落盘脱敏快照并刷新对应桌面小组件。
 */
@Singleton
class CampusWidgetSync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cardRepository: WanxiaoCardRepository,
    private val electricityRepository: ElectricityRepository,
    private val countdownRepository: CountdownRepository,
    private val snapshotStore: WidgetSnapshotStore,
) {
    fun start(scope: CoroutineScope) {
        scope.launch {
            combine(
                cardRepository.observeSnapshot(),
                electricityRepository.observeSnapshot(),
            ) { cardCached, elecSnap ->
                val gen = snapshotStore.currentGeneration()
                val balance = cardCached?.value?.totalBalance?.takeIf { SchoolConfig.WANXIAO_SCHOOL_CODE.isNotBlank() }
                val kwh = elecSnap?.latest?.remainingKwh?.takeIf { SchoolConfig.wanxiaoElecConfigured }
                val room = elecSnap?.latest?.roomFullName?.takeIf { SchoolConfig.wanxiaoElecConfigured }
                    ?.ifBlank { elecSnap.config.roomDisplayName }
                    .orEmpty()
                CampusOverviewWidgetSnapshot(
                    updatedAtMs = System.currentTimeMillis(),
                    cardBalanceYuan = balance,
                    electricityKwh = kwh,
                    electricityRoom = room,
                    accountGeneration = gen,
                ) to gen
            }.collect { (snapshot, generation) ->
                if (snapshotStore.saveCampusOverviewIfCurrent(snapshot, generation)) {
                    CampusOverviewWidgetProvider.updateAll(context)
                }
            }
        }

        scope.launch {
            countdownRepository.observeSnapshot().collect {
                val generation = snapshotStore.currentGeneration()
                // A queued emission could belong to a previous account. Read current owned data again.
                val snap = countdownRepository.currentSnapshotForWidget()
                val mapped = CountdownWidgetSnapshot(
                    updatedAtMs = System.currentTimeMillis(),
                    items = snap.items.map { item ->
                        CountdownWidgetItem(
                            id = item.id,
                            title = item.title,
                            categoryLabel = item.category.labelZh,
                            date = item.date,
                            time = item.time,
                            location = item.location,
                            pinned = item.pinned,
                        )
                    },
                    accountGeneration = generation,
                )
                if (snapshotStore.saveCountdownsIfCurrent(mapped, generation)) {
                    ExamReminderScheduler(context).reschedule(snap.items.mapNotNull { it.examReminderTargetOrNull() }, generation)
                    CountdownWidgetProvider.updateAll(context)
                    CampusOverviewWidgetProvider.updateAll(context)
                }
            }
        }
    }
}
