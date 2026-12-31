package com.japt.pocket.v2.data.countdown

import com.japt.pocket.v2.data.zf.ZfCalendarInfo
import com.japt.pocket.v2.data.zf.ZfExamItem
import com.japt.pocket.v2.data.zf.ZfSyncCoordinator
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ZfExamSyncRepository @Inject constructor(
    private val coordinator: ZfSyncCoordinator,
    private val countdownRepository: CountdownRepository,
) {
    suspend fun sync(resetUserOverrides: Boolean = false): CountdownSnapshot =
        coordinator.withCurrentExamSchedule { owner, year, semester, exams, validateSession ->
            val prefix = "fuist-zf:$owner:$year:$semester:"
            val dated = exams.mapNotNull { it.toCountdown(prefix) }.distinctBy { it.sourceKey }
            countdownRepository.applyZfExams(
                incoming = dated,
                meta = ServerExamSyncMeta(
                    term = ZfCalendarInfo(xnm = year, xqm = semester).termLabel,
                    syncedAtMillis = System.currentTimeMillis(),
                    serverRowCount = exams.size,
                    zfOwner = owner,
                    zfScopePrefix = prefix,
                    undatedExams = exams.filter { it.dateIso.isBlank() },
                ),
                resetUserOverrides = resetUserOverrides,
                validateSession = validateSession,
            )
        }

    internal companion object {
        private val CLOCK_RANGE = Regex("(?<!\\d)([01]?\\d|2[0-3]):[0-5]\\d")

        fun ZfExamItem.toCountdown(scopePrefix: String): CampusCountdown? {
            if (dateIso.isBlank()) return null
            val times = CLOCK_RANGE.findAll(timeText.replace('：', ':'))
                .take(2).map { it.value.padStart(5, '0') }.toList()
            val rowId = listOf(courseName, examName, dateIso, timeText, room, seatNo, campus).joinToString("\u0000")
            val stableKey = MessageDigest.getInstance("SHA-256").digest(rowId.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
            return CampusCountdown(
                title = courseName,
                category = CountdownCategory.EXAM,
                date = dateIso,
                time = times.joinToString("-"),
                location = listOf(campus, room, seatNo.takeIf { it.isNotBlank() }?.let { "座位 $it" }.orEmpty())
                    .filter { it.isNotBlank() }.distinct().joinToString(" · "),
                note = listOf(examName, timeText).filter { it.isNotBlank() }.joinToString(" · "),
                sourceKey = scopePrefix + stableKey,
            )
        }
    }
}
