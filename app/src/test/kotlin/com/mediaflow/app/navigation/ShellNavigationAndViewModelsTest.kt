package com.mediaflow.app.navigation

import com.mediaflow.app.R
import com.mediaflow.app.feature.folders.FoldersEvent
import com.mediaflow.app.feature.folders.FoldersEffect
import com.mediaflow.app.feature.folders.FoldersViewModel
import com.mediaflow.app.feature.network.NetworkEffect
import com.mediaflow.app.feature.network.NetworkEvent
import com.mediaflow.app.feature.network.NetworkViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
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
    fun deferredTabs_emitTypedMilestoneMessages() = runTest(testDispatcher) {
        val foldersVm = FoldersViewModel()
        foldersVm.onEvent(FoldersEvent.AddFolderClicked)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(FoldersEffect.ShowMessage(R.string.coming_soon_m4), foldersVm.effects.first())

        val networkVm = NetworkViewModel()
        networkVm.onEvent(NetworkEvent.AddShareClicked)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(NetworkEffect.ShowMessage(R.string.coming_soon_m6), networkVm.effects.first())
    }
}
