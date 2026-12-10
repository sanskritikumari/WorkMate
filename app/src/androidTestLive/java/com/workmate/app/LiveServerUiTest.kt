package com.workmate.app

import android.graphics.Bitmap
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.services.storage.TestStorage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End to end: the live build (Retrofit, OkHttp, token refresh, Room, sync) on an emulator, talking
 * over HTTP to the Spring Boot server with PostgreSQL... in CI, the server runs on the host
 * (10.0.2.2 from the emulator) with the demo company loaded.
 */
@RunWith(AndroidJUnit4::class)
class LiveServerUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun waitTag(tag: String, ms: Long = 20_000) =
        compose.waitUntil(ms) { compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    private fun shot(name: String) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        TestStorage().openOutputFile("screenshots/live_$name.png").use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun signInApplyLeaveAndSeeItOnTheServer() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitTag("login_id")
            compose.onNodeWithTag("login_id", useUnmergedTree = true).performTextReplacement("E1002")
            compose.onNodeWithTag("login_password", useUnmergedTree = true).performTextReplacement("demo123")
            compose.onNodeWithTag("login_button", useUnmergedTree = true).performClick()
            waitTag("greeting")
            compose.onNodeWithTag("greeting", useUnmergedTree = true).assertTextContains("Rahul", substring = true)
            waitTag("balance_CASUAL")
            shot("home")

            compose.onNodeWithTag("nav_leave", useUnmergedTree = true).performClick()
            waitTag("apply_leave_fab")
            compose.onNodeWithTag("apply_leave_fab", useUnmergedTree = true).performClick()
            waitTag("reason_field")
            compose.onNodeWithTag("half_day", useUnmergedTree = true).performClick()
            compose.onNodeWithTag("reason_field", useUnmergedTree = true).performTextReplacement("Live server end-to-end test")
            compose.onNodeWithTag("submit_leave", useUnmergedTree = true).performScrollTo().performClick()
            // Sent to the server straight away: the "waiting to sync" marker disappears
            waitTag("status_PENDING")
            compose.waitUntil(20_000) { compose.onAllNodes(hasTestTag("sync_pending"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }
            shot("leave")
        }
    }
}
