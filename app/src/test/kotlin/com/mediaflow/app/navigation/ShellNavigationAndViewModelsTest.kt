package com.mediaflow.app.navigation

import com.mediaflow.app.R
import com.mediaflow.app.feature.home.HomeEffect
import com.mediaflow.app.feature.home.HomeEvent
import com.mediaflow.app.feature.home.HomeViewModel
import com.mediaflow.app.feature.videos.VideoFilter
import com.mediaflow.app.feature.videos.VideosEvent
import com.mediaflow.app.feature.videos.VideosViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ShellNavigationAndViewModelsTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun topLevelTabs_hasFiveTabsInSpecOrder() {
        assertEquals(
            listOf("home", "videos", "images", "folders", "network"),
            TopLevelRoute.tabs.map { it.route },
        )
    }

    @Test
    fun homeViewModel_emitsExpectedEffectsForHeaderAndEmptyActions() = runTest(testDispatcher) {
        val vm = HomeViewModel()
        vm.onEvent(HomeEvent.SearchClicked)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(HomeEffect.NavigateToVideosSearch, vm.effects.first())

        vm.onEvent(HomeEvent.SettingsClicked)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(HomeEffect.ShowMessage(R.string.coming_soon_m8), vm.effects.first())
    }

    @Test
    fun videosViewModel_updatesSearchFilterAndLayoutState() {
        val vm = VideosViewModel()
        assertTrue(vm.uiState.value.isGridView)
        assertEquals(VideoFilter.ALL, vm.uiState.value.selectedFilter)

        vm.onEvent(VideosEvent.ToggleLayoutClicked)
        assertFalse(vm.uiState.value.isGridView)

        vm.onEvent(VideosEvent.SearchChanged("drone"))
        assertEquals("drone", vm.uiState.value.searchQuery)

        vm.onEvent(VideosEvent.FilterSelected(VideoFilter.FAVORITES))
        assertEquals(VideoFilter.FAVORITES, vm.uiState.value.selectedFilter)
    }
}
