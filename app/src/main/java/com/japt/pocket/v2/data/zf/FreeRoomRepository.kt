package com.japt.pocket.v2.data.zf

import com.japt.pocket.v2.core.error.AppError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 空闲教室查询与场地预约数据仓库：隔离底层正方 HTTP 客户端与 JSON 解析细节。
 * 表现层（feature.room）只依赖本仓库，不直接访问 ZfClient。
 */
@Singleton
class FreeRoomRepository @Inject constructor(
    private val zfClient: ZfClient,
) {
    companion object {
        // FUIST student classroom booking permission and request contract have not been verified.
        const val BOOKING_VERIFIED_FOR_SCHOOL = false
    }

    val bookingVerified: Boolean get() = BOOKING_VERIFIED_FOR_SCHOOL

    suspend fun fetchFilterOptions(): ZfRoomFilterOptions = zfClient.fetchRoomFilterOptions()

    suspend fun fetchActiveTerm(): Pair<String, String>? = zfClient.fetchActiveTerm()

    suspend fun fetchOfficialCalendar(xnm: String, xqm: String): ZfCalendarInfo? = zfClient.fetchOfficialCalendar(xnm, xqm)

    suspend fun queryFreeRooms(
        xnm: String,
        xqm: String,
        week: Int,
        dayOfWeek: Int,
        sections: List<Int>,
        buildingCode: String,
        campusCode: String,
    ): List<RoomEntry> {
        val raw = zfClient.fetchFreeRooms(
            xnm = xnm,
            xqm = xqm,
            zc = week.toString(),
            xqj = dayOfWeek.toString(),
            jcdm = sections.sorted().joinToString(","),
            jxl = buildingCode,
            xqhId = campusCode,
        )
        return withContext(Dispatchers.Default) {
            when (val result = ZfRoomParser.parseChecked(raw)) {
                is ZfRowsResult.Data -> result.value
                is ZfRowsResult.Failure -> throw AppError.Parse(result.message)
            }
        }
    }

    suspend fun fetchBookingContext(): ZfClassroomBookingContext {
        if (!BOOKING_VERIFIED_FOR_SCHOOL) throw AppError.Business("学校学生教室预约权限尚未确认")
        return zfClient.fetchClassroomBookingContext()
    }

    suspend fun submitBooking(
        context: ZfClassroomBookingContext,
        request: ZfClassroomBookingRequest,
    ): String {
        if (!BOOKING_VERIFIED_FOR_SCHOOL) throw AppError.Business("学校学生教室预约权限尚未确认")
        return zfClient.submitClassroomBooking(context, request)
    }
}
