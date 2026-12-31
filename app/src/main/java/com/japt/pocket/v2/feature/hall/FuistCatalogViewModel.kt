package com.japt.pocket.v2.feature.hall

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.japt.pocket.v2.data.auth.AuthSessionController
import com.japt.pocket.v2.data.hall.FuistCatalogReport
import com.japt.pocket.v2.data.hall.FuistCatalogRepository
import com.japt.pocket.v2.data.hall.FuistCatalogScope
import com.japt.pocket.v2.data.hall.currentFuistCatalogScope
import com.japt.pocket.v2.domain.auth.AuthKind
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import javax.inject.Inject

data class FuistCatalogUiState(val connected: Boolean = false, val loading: Boolean = false, val report: FuistCatalogReport? = null)

internal class FuistCatalogAttempt(
    val scope: FuistCatalogScope,
    val loading: Boolean,
    val report: FuistCatalogReport? = null,
)

internal fun projectFuistCatalogState(connected: Boolean, scope: FuistCatalogScope?, attempt: FuistCatalogAttempt?): FuistCatalogUiState {
    val owned = attempt?.takeIf { connected && scope != null && it.scope == scope }
    return FuistCatalogUiState(connected, owned?.loading == true, owned?.report)
}

@HiltViewModel
class FuistCatalogViewModel @Inject constructor(
    private val auth: AuthSessionController,
    private val repo: FuistCatalogRepository,
) : ViewModel() {
    private val attempt = MutableStateFlow<FuistCatalogAttempt?>(null)
    // Recompute from the coherent auth scope on every published account/session event.
    val state = combine(auth.connectedKinds, auth.casAccountEpoch, auth.casSessionVersion, auth.accountInfo, attempt) { kinds, epoch, version, _, current ->
        val scope = currentFuistCatalogScope(auth)?.takeIf { it.epoch == epoch && it.sessionVersion == version }
        projectFuistCatalogState(AuthKind.CAS in kinds, scope, current)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, FuistCatalogUiState())
    private var work: Job? = null
    init {
        viewModelScope.launch {
            combine(auth.connectedKinds, auth.casAccountEpoch, auth.casSessionVersion, auth.accountInfo) { _, _, _, _ ->
                currentFuistCatalogScope(auth)
            }.distinctUntilChanged().collect { scope ->
                val current = attempt.value
                if (scope == currentFuistCatalogScope(auth) && current != null && current.scope != scope) {
                    work?.cancel()
                    attempt.compareAndSet(current, null)
                }
            }
        }
    }
    fun syncCatalog() {
        val scope = currentFuistCatalogScope(auth) ?: return
        if (work?.isActive == true && attempt.value?.scope == scope) return
        work?.cancel()
        val request = FuistCatalogAttempt(scope, loading = true)
        attempt.value = request
        work = viewModelScope.launch {
            val report = try { repo.checkCatalog(scope) } catch (ce: CancellationException) { throw ce } catch (_: Exception) { FuistCatalogReport() }
            if (scope == currentFuistCatalogScope(auth)) {
                attempt.compareAndSet(request, FuistCatalogAttempt(scope, loading = false, report = report))
            }
        }
    }
}
