package com.aicattalk.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aicattalk.app.MainActivity
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end navigation smoke test. Verifies the real Activity, real Hilt graph
 * and real Compose tree.
 *
 * Human → Cat and Cat → Human are launched from the Home cards (not from the
 * bottom bar), so those tests start from Home and click the card.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class NavigationTest {

    @get:Rule(order = 0) val hilt = HiltAndroidRule(this)
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    @Before fun init() = hilt.inject()

    @Test
    fun homeScreenShowsABrandAndPrimaryActions() {
        compose.onNodeWithText("CAT TALK AI").assertIsDisplayed()
        compose.onNodeWithText("Start talking").assertIsDisplayed()
    }

    @Test
    fun humanToCatIsReachableFromHome() {
        compose.onNodeWithText("Human → Cat").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Say something to your cat").assertIsDisplayed()
    }

    @Test
    fun catToHumanScreenExplainsItsModelHonestly() {
        compose.onNodeWithText("Cat → Human").performClick()
        compose.waitForIdle()
        // Never implies a trained model is present when it isn't.
        compose.onNodeWithText("Signal analysis (no trained model)").assertIsDisplayed()
    }

    @Test
    fun settingsExposesPrivacyControls() {
        // "Settings" also appears as a section title inside Settings, so target the
        // bottom-bar tab precisely via its content description.
        compose.onNode(hasContentDescription("Settings") and hasClickAction()).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Privacy").assertIsDisplayed()
        compose.onNodeWithText("Save recordings").assertIsDisplayed()
    }
}
