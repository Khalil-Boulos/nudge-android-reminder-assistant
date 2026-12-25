package com.nudge.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nudge.app.testing.ScreenTest
import com.nudge.app.ui.common.containerViewModel
import com.nudge.app.ui.home.HomeNavigation
import com.nudge.app.ui.home.HomeScreen
import com.nudge.app.ui.home.HomeViewModel
import org.junit.Test
import org.robolectric.annotation.Config

class HomeScreenTest : ScreenTest() {
    private val nowhere = HomeNavigation({}, {}, {}, {}, {}, {}, {})

    private fun home(isDark: Boolean) = show(isDark) {
        val viewModel = containerViewModel { HomeViewModel(it) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        HomeScreen(state, null, viewModel, nowhere, PaddingValues())
    }

    @Test @Config(qualifiers = "w411dp-h1500dp-xhdpi") fun light() {
        configure { it.copy(userName = "Alex") }
        fillWithDemoData()
        home(isDark = false)
        waitFor("Overdue")
        save("home-light")
    }

    @Test fun dark() {
        configure { it.copy(userName = "Alex") }
        fillWithDemoData()
        home(isDark = true)
        waitFor("Overdue")
        save("home-dark")
    }

    @Test fun empty() {
        home(isDark = false)
        waitFor("What shouldn", substring = true)
        save("home-empty")
    }
}
