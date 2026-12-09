package com.workmate.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmployeeJourneyUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Before fun setUp() = Demo.reset()

    @Test fun officeCheckInAndCheckOut() {
        Demo.launch().use {
            compose.signIn("E1001")
            compose.waitForTag("checkin_button")
            compose.tag("checkin_button").performClick()
            compose.waitForText("Checked in at")
            compose.tag("today_status").assertTextContains("Checked in at", substring = true)
            screenshot("03_checked_in")
            compose.tag("checkout_button").performClick()
            compose.waitForTag("day_complete")
            compose.waitGoneTag("sync_pending")
        }
    }

    @Test fun remoteCheckInAsksForANote() {
        Demo.hooks.dev().atOffice.value = false
        Demo.launch().use {
            compose.signIn("E1001")
            compose.waitForTag("checkin_button")
            compose.tag("checkin_button").performClick()
            compose.waitForTag("remote_note_field")
            screenshot("04_remote_note")
            compose.tag("remote_note_field").performTextReplacement("Working from home")
            compose.tag("remote_confirm").performClick()
            compose.waitForText("Remote · Working from home")
        }
    }

    @Test fun leaveAppliedOfflineSyncsWhenBackOnline() {
        Demo.launch().use {
            compose.signIn("E1001")
            compose.waitForTag("balance_CASUAL")
            Demo.hooks.dev().offline.value = true

            compose.tag("nav_leave").performClick()
            compose.waitForTag("apply_leave_fab")
            compose.tag("apply_leave_fab").performClick()
            compose.waitForTag("reason_field")
            compose.tag("type_CASUAL").performClick()
            compose.tag("reason_field").performTextReplacement("x")
            compose.waitForText("at least 5 characters")
            compose.tag("reason_field").performTextReplacement("Family function")
            compose.waitGoneTag("form_errors")
            screenshot("05_apply_leave")
            compose.tag("submit_leave").performScrollTo().performClick()

            compose.waitForTag("leave_list")
            compose.waitForTag("sync_pending")
            screenshot("06_leave_pending_sync")

            compose.tag("nav_home").performClick()
            compose.waitForTag("pending_banner")

            Demo.hooks.dev().offline.value = false
            compose.tag("refresh").performClick()
            compose.waitGoneTag("pending_banner", 15_000)
            compose.tag("nav_leave").performClick()
            compose.waitForTag("status_PENDING")
            compose.waitGoneTag("sync_pending")
        }
    }

    @Test fun attendanceHistoryShowsMonthSummary() {
        Demo.launch().use {
            compose.signIn("E1002")
            compose.tag("nav_attendance").performClick()
            compose.waitForTag("month_summary")
            compose.tag("stat_present").assertIsDisplayed()
            screenshot("07_attendance")
            compose.tag("month_prev").performClick()
            compose.waitForTag("month_summary")
        }
    }
}
