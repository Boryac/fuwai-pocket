package com.japt.pocket.v2.data.backup

import com.japt.pocket.v2.core.designsystem.DarkMode
import com.japt.pocket.v2.core.designsystem.SchemeVariant
import com.japt.pocket.v2.core.designsystem.ThemePreset
import com.japt.pocket.v2.core.designsystem.VisualStyle
import com.japt.pocket.v2.core.json.AppJson
import com.japt.pocket.v2.core.time.CampusTime
import com.japt.pocket.v2.data.countdown.CountdownRepository
import com.japt.pocket.v2.data.countdown.CountdownSnapshot
import com.japt.pocket.v2.data.prefs.NavBarStyle
import com.japt.pocket.v2.data.prefs.NotificationPrefs
import com.japt.pocket.v2.data.prefs.NotificationPrefsStore
import com.japt.pocket.v2.data.prefs.StartTabPref
import com.japt.pocket.v2.data.prefs.SyncRefreshStrategy
import com.japt.pocket.v2.data.prefs.UiPrefs
import com.japt.pocket.v2.data.prefs.UiPrefsStore
import com.japt.pocket.v2.data.schedule.ScheduleRepository
import com.japt.pocket.v2.domain.schedule.Course
import com.japt.pocket.v2.domain.schedule.Semester
import com.japt.pocket.v2.domain.schedule.TimeTable
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class BackupUiSettings(
    val themePreset: String = ThemePreset.BLUE.name,
    val schemeVariant: String = SchemeVariant.TONAL_SPOT.name,
    val darkMode: String = DarkMode.LIGHT.name,
    val startTab: String = StartTabPref.HOME.name,
    val navBarStyle: String = NavBarStyle.CLASSIC.name,
    val visualStyle: String = VisualStyle.MIUIX.name,
    val accentEnabled: Boolean = false,
    val showWeekend: Boolean = true,
    val screenPrivacyEnabled: Boolean = false,
    val parcelModuleEnabled: Boolean = true,
    val campusCardModuleEnabled: Boolean = true,
    val syncRefreshStrategy: String = SyncRefreshStrategy.AUTO_SMART.name,
    val backgroundSyncEnabled: Boolean = true,
    val homeLayoutOrder: String? = null,
    val homeLayoutHidden: String? = null,
    val homeQuickActionIds: String? = null,
)

@Serializable
data class BackupNotificationSettings(
    val classEnabled: Boolean = true,
    val examEnabled: Boolean = true,
    val parcelEnabled: Boolean = true,
    val approvalEnabled: Boolean = true,
    val chatEnabled: Boolean = true,
    val campusAlertEnabled: Boolean = true,
    val promoEnabled: Boolean = false,
    val quietHoursEnabled: Boolean = false,
    val quietStartMinutes: Int = 23 * 60,
    val quietEndMinutes: Int = 7 * 60,
    val lowElectricityThresholdKwh: Int = 20,
    val backgroundPollIntervalMinutes: Int = NotificationPrefs.DEFAULT_BG_POLL_INTERVAL_MINUTES,
    val backgroundPollWifiOnly: Boolean = true,
    val pinnedItemIds: List<String> = emptyList(),
)

/**
 * 关键数据离线备份快照（v1）。
 * 严格不含密码、TGT、Cookie、聊天 Token 等任何认证凭据，仅导出课表、考试倒计时与偏好设置。
 */
@Serializable
data class AppBackupPayload(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val semesters: List<Semester> = emptyList(),
    val timeTables: List<TimeTable> = emptyList(),
    val courses: List<Course> = emptyList(),
    val countdowns: CountdownSnapshot = CountdownSnapshot(),
    val uiSettings: BackupUiSettings = BackupUiSettings(),
    val notificationSettings: BackupNotificationSettings = BackupNotificationSettings(),
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

data class AppBackupExport(
    val fileName: String,
    val jsonContent: String,
    val semesterCount: Int,
    val courseCount: Int,
    val countdownCount: Int,
)

data class AppBackupImportResult(
    val semesterCount: Int,
    val courseCount: Int,
    val countdownCount: Int,
)

/** 纯编码/校验逻辑，便于单测验证往返一致性与大小/版本边界。 */
object AppBackupCodec {
    const val MAX_BACKUP_BYTES = 4 * 1024 * 1024
    private val json = AppJson.LenientWithDefaults

    fun encode(payload: AppBackupPayload): String = json.encodeToString(payload)

    fun readBounded(input: InputStream): String {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        while (true) {
            val remaining = MAX_BACKUP_BYTES + 1 - out.size()
            check(remaining > 0) { "备份文件超过 4 MB 限制" }
            val read = input.read(buffer, 0, minOf(buffer.size, remaining))
            if (read < 0) break
            if (read == 0) {
                val byte = input.read()
                if (byte < 0) break
                out.write(byte)
            } else out.write(buffer, 0, read)
            check(out.size() <= MAX_BACKUP_BYTES) { "备份文件超过 4 MB 限制" }
        }
        return runCatching {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(out.toByteArray())).toString()
        }.getOrElse { error("备份文件不是有效的 UTF-8 文本") }
    }

    fun decode(raw: String): AppBackupPayload {
        check(raw.isNotBlank()) { "备份文件为空" }
        check(raw.length <= MAX_BACKUP_BYTES && raw.toByteArray(Charsets.UTF_8).size <= MAX_BACKUP_BYTES) {
            "备份文件超过 4 MB 限制"
        }
        val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            ?: error("备份文件格式无法识别")
        val version = (root["schemaVersion"] as? JsonPrimitive)?.intOrNull ?: error("缺少备份版本")
        check(version in 1..AppBackupPayload.CURRENT_SCHEMA_VERSION) { "不支持的备份版本：v$version" }
        check(root.keys.containsAll(setOf("schemaVersion", "exportedAtMillis", "semesters", "timeTables", "courses", "countdowns", "uiSettings", "notificationSettings"))) {
            "备份文件内容不完整"
        }
        check(listOf("semesters", "timeTables", "courses").all { root[it] is JsonArray } &&
            listOf("countdowns", "uiSettings", "notificationSettings").all { root[it] is JsonObject } &&
            (root["countdowns"] as? JsonObject)?.get("items") is JsonArray &&
            (root["exportedAtMillis"] as? JsonPrimitive)?.content?.toLongOrNull()?.let { it > 0L } == true
        ) { "备份文件数据结构无效" }
        val parsed = runCatching { json.decodeFromString(AppBackupPayload.serializer(), raw) }
            .getOrElse { error("备份文件格式无法识别") }
        validate(parsed)
        return parsed
    }

    /** Do not export or import authenticated remote provenance as an offline local reminder. */
    fun portableCountdowns(snapshot: CountdownSnapshot): CountdownSnapshot = CountdownSnapshot(
        items = snapshot.items.filterNot { it.isFromServer }.map { it.copy(userModified = false) },
    )

    private fun validate(payload: AppBackupPayload) {
        val semesters = payload.semesters
        val tables = payload.timeTables
        val courses = payload.courses
        val manualItems = portableCountdowns(payload.countdowns).items
        fun validDate(text: String, optional: Boolean = false): Boolean =
            (optional && text.isBlank()) || runCatching { LocalDate.parse(text) }.isSuccess
        fun validTime(text: String): Boolean = text.isBlank() || text.split('-').let { parts ->
            parts.size in 1..2 && parts.all { runCatching { LocalTime.parse(it.trim()) }.isSuccess }
        }
        fun short(text: String, max: Int = 512): Boolean = text.length <= max
        check(semesters.size <= 100 && tables.size <= 100 && courses.size <= 20000 && manualItems.size <= 10000) { "备份项目过多" }
        val semesterIds = semesters.map { it.id }.toSet()
        val tableIds = tables.map { it.id }.toSet()
        check(semesterIds.size == semesters.size && semesters.all { it.id > 0 && it.term in 1..3 && it.weekStartDay in setOf(1, 7) && it.totalWeeks in 1..60 && validDate(it.startDate, true) && short(it.name) } && semesters.count { it.isActive } <= 1) { "学期数据无效" }
        check(tableIds.size == tables.size && tables.all { table ->
            table.id > 0 && short(table.name) && validDate(table.effectiveFrom, true) && validDate(table.effectiveTo, true) &&
                (table.effectiveFrom.isBlank() || table.effectiveTo.isBlank() || table.effectiveFrom <= table.effectiveTo) &&
                table.slots.size <= 64 && table.slots.map { it.index }.distinct().size == table.slots.size &&
                table.slots.all { slot -> slot.index in 1..64 && short(slot.label) &&
                    ((slot.start.isBlank() && slot.end.isBlank()) || (slot.startTime != null && slot.endTime != null && slot.startTime!! < slot.endTime!!)) }
        }) { "作息表数据无效" }
        check(courses.map { it.id }.distinct().size == courses.size && courses.all { course ->
            course.id > 0 && course.semesterId in semesterIds && (course.timeTableId == 0L || course.timeTableId in tableIds) &&
                course.day in 0..7 && course.sections.size <= 64 && course.sections.distinct().size == course.sections.size &&
                course.sections.all { it in 1..64 } && course.weeks.all { it in 1..60 } && course.credit.isFinite() &&
                listOf(course.name, course.teacher, course.room, course.campus).all { short(it) } && short(course.note, 4096)
        }) { "课程数据或关联无效" }
        check(manualItems.map { it.id }.distinct().size == manualItems.size && manualItems.all { item ->
            item.id.isNotBlank() && short(item.id) && item.title.isNotBlank() && short(item.title) && validDate(item.date) && validTime(item.time) &&
                short(item.location) && short(item.note, 4096)
        }) { "倒计时数据无效" }
        check(payload.notificationSettings.pinnedItemIds.size <= 80 && payload.notificationSettings.pinnedItemIds.all { short(it) } &&
            listOf(payload.uiSettings.homeLayoutOrder, payload.uiSettings.homeLayoutHidden, payload.uiSettings.homeQuickActionIds).all { it == null || short(it, 8192) }
        ) { "偏好设置数据无效" }
    }

    fun fromUiPrefs(prefs: UiPrefs): BackupUiSettings = BackupUiSettings(
        themePreset = prefs.themePreset.name,
        schemeVariant = prefs.schemeVariant.name,
        darkMode = prefs.darkMode.name,
        startTab = prefs.startTab.name,
        navBarStyle = prefs.navBarStyle.name,
        visualStyle = prefs.visualStyle.name,
        accentEnabled = prefs.accentEnabled,
        showWeekend = prefs.showWeekend,
        screenPrivacyEnabled = prefs.screenPrivacyEnabled,
        parcelModuleEnabled = prefs.parcelModuleEnabled,
        campusCardModuleEnabled = prefs.campusCardModuleEnabled,
        syncRefreshStrategy = prefs.syncRefreshStrategy.name,
        backgroundSyncEnabled = prefs.backgroundSyncEnabled,
        homeLayoutOrder = prefs.homeLayoutOrder,
        homeLayoutHidden = prefs.homeLayoutHidden,
        homeQuickActionIds = prefs.homeQuickActionIds,
    )

    fun fromNotificationPrefs(prefs: NotificationPrefs): BackupNotificationSettings = BackupNotificationSettings(
        classEnabled = prefs.classEnabled,
        examEnabled = prefs.examEnabled,
        parcelEnabled = prefs.parcelEnabled,
        approvalEnabled = prefs.approvalEnabled,
        chatEnabled = prefs.chatEnabled,
        campusAlertEnabled = prefs.campusAlertEnabled,
        promoEnabled = prefs.promoEnabled,
        quietHoursEnabled = prefs.quietHoursEnabled,
        quietStartMinutes = prefs.quietStartMinutes,
        quietEndMinutes = prefs.quietEndMinutes,
        lowElectricityThresholdKwh = prefs.lowElectricityThresholdKwh,
        backgroundPollIntervalMinutes = prefs.backgroundPollIntervalMinutes,
        backgroundPollWifiOnly = prefs.backgroundPollWifiOnly,
        pinnedItemIds = prefs.pinnedItemIds.sorted(),
    )

    fun toNotificationPrefs(src: BackupNotificationSettings): NotificationPrefs = NotificationPrefs(
        classEnabled = src.classEnabled,
        examEnabled = src.examEnabled,
        parcelEnabled = src.parcelEnabled,
        approvalEnabled = src.approvalEnabled,
        chatEnabled = src.chatEnabled,
        campusAlertEnabled = src.campusAlertEnabled,
        promoEnabled = src.promoEnabled,
        quietHoursEnabled = src.quietHoursEnabled,
        quietStartMinutes = src.quietStartMinutes,
        quietEndMinutes = src.quietEndMinutes,
        lowElectricityThresholdKwh = src.lowElectricityThresholdKwh.coerceIn(5, 50),
        backgroundPollIntervalMinutes = NotificationPrefs.normalizePollIntervalMinutes(src.backgroundPollIntervalMinutes),
        backgroundPollWifiOnly = src.backgroundPollWifiOnly,
        pinnedItemIds = src.pinnedItemIds.toSet(),
    )
}

@Singleton
class AppBackupRepository @Inject constructor(
    private val scheduleRepository: ScheduleRepository,
    private val countdownRepository: CountdownRepository,
    private val uiPrefsStore: UiPrefsStore,
    private val notificationPrefsStore: NotificationPrefsStore,
) {
    suspend fun exportBackup(): AppBackupExport {
        val schedule = scheduleRepository.exportBackupData()
        val countdowns = AppBackupCodec.portableCountdowns(countdownRepository.currentSnapshot())
        val uiPrefs = uiPrefsStore.flow.first()
        val notifPrefs = notificationPrefsStore.flow.first()
        val now = System.currentTimeMillis()
        val payload = AppBackupPayload(
            schemaVersion = AppBackupPayload.CURRENT_SCHEMA_VERSION,
            exportedAtMillis = now,
            semesters = schedule.semesters,
            timeTables = schedule.timeTables,
            courses = schedule.courses,
            countdowns = countdowns,
            uiSettings = AppBackupCodec.fromUiPrefs(uiPrefs),
            notificationSettings = AppBackupCodec.fromNotificationPrefs(notifPrefs).copy(pinnedItemIds = emptyList()),
        )
        val stamp = CampusTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"))
        return AppBackupExport(
            fileName = "fuist-backup-$stamp.json",
            jsonContent = AppBackupCodec.encode(payload),
            semesterCount = payload.semesters.size,
            courseCount = payload.courses.size,
            countdownCount = payload.countdowns.items.size,
        )
    }

    suspend fun importBackup(rawJson: String): AppBackupImportResult {
        val payload = AppBackupCodec.decode(rawJson)
        val restoredCourses = scheduleRepository.restoreBackupData(
            semesters = payload.semesters,
            timeTables = payload.timeTables,
            courses = payload.courses,
        )
        val portable = AppBackupCodec.portableCountdowns(payload.countdowns)
        countdownRepository.restoreManualBackup(portable.items)
        applyUiSettings(payload.uiSettings)
        val currentPins = notificationPrefsStore.flow.first().pinnedItemIds
        notificationPrefsStore.replaceAll(AppBackupCodec.toNotificationPrefs(payload.notificationSettings).copy(pinnedItemIds = currentPins))
        return AppBackupImportResult(
            semesterCount = payload.semesters.size,
            courseCount = restoredCourses,
            countdownCount = portable.items.size,
        )
    }

    private suspend fun applyUiSettings(s: BackupUiSettings) {
        runCatching { ThemePreset.valueOf(s.themePreset) }.getOrNull()?.let { uiPrefsStore.setThemePreset(it) }
        runCatching { SchemeVariant.valueOf(s.schemeVariant) }.getOrNull()?.let { uiPrefsStore.setSchemeVariant(it) }
        runCatching { DarkMode.valueOf(s.darkMode) }.getOrNull()?.let { uiPrefsStore.setDarkMode(it) }
        runCatching { StartTabPref.valueOf(s.startTab) }.getOrNull()?.let { uiPrefsStore.setStartTab(it) }
        runCatching { VisualStyle.valueOf(s.visualStyle) }.getOrNull()?.let {
            uiPrefsStore.setVisualStyle(it, autoSwitchFloatingNav = false)
        }
        runCatching { NavBarStyle.valueOf(s.navBarStyle) }.getOrNull()?.let { uiPrefsStore.setNavBarStyle(it) }
        uiPrefsStore.setAccentEnabled(s.accentEnabled)
        uiPrefsStore.setShowWeekend(s.showWeekend)
        uiPrefsStore.setScreenPrivacyEnabled(s.screenPrivacyEnabled)
        uiPrefsStore.setParcelModuleEnabled(s.parcelModuleEnabled)
        uiPrefsStore.setCampusCardModuleEnabled(s.campusCardModuleEnabled)
        runCatching { SyncRefreshStrategy.valueOf(s.syncRefreshStrategy) }.getOrNull()?.let {
            uiPrefsStore.setSyncRefreshStrategy(it)
        }
        uiPrefsStore.setBackgroundSyncEnabled(s.backgroundSyncEnabled)
        if (s.homeLayoutOrder != null && s.homeLayoutHidden != null) {
            uiPrefsStore.setHomeLayoutConfig(s.homeLayoutOrder, s.homeLayoutHidden)
        }
        if (s.homeQuickActionIds != null) {
            uiPrefsStore.setHomeQuickActionIds(s.homeQuickActionIds)
        }
    }
}
