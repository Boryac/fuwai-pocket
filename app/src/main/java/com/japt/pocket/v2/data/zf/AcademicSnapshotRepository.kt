package com.japt.pocket.v2.data.zf

import com.japt.pocket.v2.data.db.CachedSnapshot
import com.japt.pocket.v2.data.db.EncryptedCacheStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import javax.inject.Inject
import javax.inject.Singleton

internal data class AcademicOwnerScope(val owner: String, val casEpoch: Long, val zfEpoch: Long)

/** Business-facing value and its own freshness; no DB/DAO type crosses the repository boundary. */
internal data class AcademicSnapshotValue<T>(val value: T, val updatedAtMillis: Long)

internal data class AcademicScopedBundle(
    val scope: AcademicOwnerScope?,
    val calendar: AcademicSnapshotValue<ZfCalendarInfo>? = null,
    val profile: AcademicSnapshotValue<ZfStudentProfile>? = null,
    val enrolled: AcademicSnapshotValue<ZfEnrolledCoursesSnapshot>? = null,
    val status: AcademicSnapshotValue<ZfAcademicStatusSnapshot>? = null,
) {
    fun forScope(current: AcademicOwnerScope?): AcademicScopedBundle =
        if (current != null && current == scope) this else AcademicScopedBundle(current)
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun academicScopedBundles(
    scopes: Flow<AcademicOwnerScope?>,
    read: (AcademicOwnerScope) -> Flow<AcademicScopedBundle>,
): Flow<AcademicScopedBundle> = scopes.distinctUntilChanged().flatMapLatest { scope ->
    flow {
        // Clear immediately even if a new owner's cache stream is slow.
        emit(AcademicScopedBundle(scope))
        if (scope != null) emitAll(read(scope))
    }
}

/** Pin all four academic cache reads to one owner namespace; feature code never accesses a database. */
@Singleton
class AcademicSnapshotRepository @Inject constructor(
    private val cacheStore: EncryptedCacheStore,
) {
    internal fun observe(scopes: Flow<AcademicOwnerScope?>): Flow<AcademicScopedBundle> =
        academicScopedBundles(scopes) { scope ->
            combine(
                cacheStore.observe(ownerScopedKey(ZfSyncCoordinator.KEY_CALENDAR, scope.owner), ZfCalendarInfo.serializer()),
                cacheStore.observe(ownerScopedKey(ZfSyncCoordinator.KEY_PROFILE, scope.owner), ZfStudentProfile.serializer()),
                cacheStore.observe(ownerScopedKey(ZfSyncCoordinator.KEY_ENROLLED, scope.owner), ZfEnrolledCoursesSnapshot.serializer()),
                cacheStore.observe(ownerScopedKey(ZfSyncCoordinator.KEY_STATUS, scope.owner), ZfAcademicStatusSnapshot.serializer()),
            ) { cal, prof, enrolled, st ->
                AcademicScopedBundle(
                    scope, cal?.toAcademicValue(), prof?.toAcademicValue(), enrolled?.toAcademicValue(), st?.toAcademicValue(),
                )
            }
        }

    private fun <T> CachedSnapshot<T>.toAcademicValue(): AcademicSnapshotValue<T> =
        AcademicSnapshotValue(value, updatedAtMillis)
}
