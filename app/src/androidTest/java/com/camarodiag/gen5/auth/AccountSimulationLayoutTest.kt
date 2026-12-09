package com.camarodiag.gen5.auth

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AccountSimulationLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun bothProfilesRespectTopInsetAndExitRestoresNormalLayout() {
        val profile = mutableStateOf(AccountSimulationProfile.STANDARD)
        val inset = WindowInsets(top = 32.dp)
        compose.setContent {
            MaterialTheme {
                AccountSimulationLayout(profile.value, french = true,
                    onExit = { profile.value = AccountSimulationProfile.REAL },
                    topInsets = inset) {
                    // Simulate the nested app Scaffold also requesting the same inset.
                    Box(Modifier.fillMaxSize().windowInsetsPadding(inset)) {
                        Box(Modifier.fillMaxSize().testTag("diagnostic-content"))
                    }
                }
            }
        }
        fun checkBanner(label: String) {
            compose.onNodeWithText(label).assertIsDisplayed()
            val banner = compose.onNodeWithTag("license-simulation-banner")
                .getUnclippedBoundsInRoot()
            val body = compose.onNodeWithTag("diagnostic-content")
                .getUnclippedBoundsInRoot()
            assertEquals(32f, banner.top.value, 1f)
            assertEquals(banner.bottom.value, body.top.value, 1f)
        }

        checkBanner("Simulation : sans licence")
        compose.runOnIdle { profile.value = AccountSimulationProfile.LICENSED }
        checkBanner("Simulation : avec licence")
        compose.onNodeWithText("Quitter").performClick()
        compose.onNodeWithTag("license-simulation-banner").assertDoesNotExist()
        val body = compose.onNodeWithTag("diagnostic-content").getUnclippedBoundsInRoot()
        assertEquals(32f, body.top.value, 1f)
    }

    @Test fun preConsumedTopInsetDoesNotCreateSecondGap() {
        val inset = WindowInsets(top = 32.dp)
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize().windowInsetsPadding(inset)) {
                    AccountSimulationLayout(AccountSimulationProfile.LICENSED,
                        french = false, onExit = {}, topInsets = inset) {
                        Box(Modifier.fillMaxSize().testTag("diagnostic-content"))
                    }
                }
            }
        }
        compose.onNodeWithText("Simulation: licensed").assertIsDisplayed()
        val banner = compose.onNodeWithTag("license-simulation-banner")
            .getUnclippedBoundsInRoot()
        val body = compose.onNodeWithTag("diagnostic-content")
            .getUnclippedBoundsInRoot()
        assertEquals(32f, banner.top.value, 1f)
        assertEquals(banner.bottom.value, body.top.value, 1f)
    }
}
