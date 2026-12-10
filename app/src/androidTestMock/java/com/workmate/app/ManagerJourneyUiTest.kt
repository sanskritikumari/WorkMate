package com.workmate.app

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ManagerJourneyUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Before fun setUp() = Demo.reset()

    @Test fun managerApprovesAndRejectsFromTheTeamTab() {
        Demo.launch().use {
            compose.signIn("M2001")
            compose.waitForTag("approvals_card")
            screenshot("08_home_manager")
            compose.tag("approvals_card").performClick()

            compose.waitForTag("approve_seed-l2")
            screenshot("09_approvals")
            compose.tag("approve_seed-l2").performScrollTo().performClick()
            compose.waitGoneTag("approve_seed-l2")

            compose.waitForTag("reject_seed-l3")
            compose.tag("reject_seed-l3").performScrollTo().performClick()
            compose.waitForTag("reject_comment")
            compose.tag("reject_comment").performTextReplacement("Please share a medical certificate")
            compose.tag("reject_confirm").performClick()
            compose.waitGoneTag("reject_seed-l3")

            // Attendance correction and expense claim sit in the same inbox
            screenshot("10a_after_leave_decisions")
            compose.waitForTag("approve_seed-r1")
            compose.tag("approve_seed-r1").performScrollTo().performClick()
            compose.waitGoneTag("approve_seed-r1")
            compose.waitForTag("receipt_seed-x2")
            compose.tag("receipt_seed-x2").performScrollTo().performClick()
            compose.waitForTag("receipt_dialog")
            screenshot("11_receipt")
            compose.onNodeWithText("OK").performClick()
            compose.waitGoneTag("receipt_dialog")
            compose.tag("approve_seed-x2").performScrollTo().performClick()
            compose.waitForText("All caught up")

            compose.tag("tab_today").performClick()
            compose.waitForTag("member_E1002")
            compose.onNodeWithTag("count_IN_OFFICE").assertTextContains("1", substring = true)
            screenshot("10_team_today")
        }
    }

    @Test fun employeeDoesNotSeeTheTeamTab() {
        Demo.launch().use {
            compose.signIn("E1001")
            compose.waitForTag("nav_profile")
            compose.waitGoneTag("nav_team", 2_000)
        }
    }
}
