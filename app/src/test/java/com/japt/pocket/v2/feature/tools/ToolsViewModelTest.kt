package com.japt.pocket.v2.feature.tools

import androidx.lifecycle.viewModelScope
import com.japt.pocket.v2.data.countdown.CountdownRepository
import com.japt.pocket.v2.data.prefs.UiPrefs
import com.japt.pocket.v2.data.prefs.UiPrefsStore
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ToolsViewModelTest {
    @Test
    fun toolsObserveModulePreferencesWithoutAnAccount() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val countdowns = mockk<CountdownRepository>()
                every { countdowns.observeAll() } returns flowOf(emptyList())
                val prefs = mockk<UiPrefsStore>()
                val settings = MutableStateFlow(UiPrefs(parcelModuleEnabled = true, chatEnabled = false))
                every { prefs.flow } returns settings
                val viewModel = ToolsViewModel(countdowns, prefs)
                val collected = backgroundScope.launch { viewModel.state.collect() }
                try {
                    runCurrent()
                    assertTrue(viewModel.state.value.parcelModuleEnabled)
                    assertFalse(viewModel.state.value.chatEnabled)

                    settings.value = settings.value.copy(parcelModuleEnabled = false)
                    runCurrent()
                    assertFalse(viewModel.state.value.parcelModuleEnabled)
                } finally {
                    collected.cancel()
                    viewModel.viewModelScope.cancel()
                    runCurrent()
                }
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
