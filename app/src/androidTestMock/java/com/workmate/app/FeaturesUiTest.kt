package com.workmate.app

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FeaturesUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Before fun setUp() = Demo.reset()

    @Test fun fixAMissedDayFromAttendanceHistory() {
        Demo.launch().use {
            compose.signIn("E1001")
            compose.tag("nav_attendance").performClick()
            compose.waitForTag("month_summary")
            // DemoData leaves out one past working day for Asha, which shows a Fix button
            // Early in a month the missed day can fall in the previous month
            if (runCatching { compose.waitForTagPrefix("fix_", 4_000) }.isFailure) {
                compose.tag("month_prev").performClick()
                compose.waitForTagPrefix("fix_")
            }
            compose.firstWithTagPrefix("fix_").performScrollTo().performClick()
            compose.waitForTag("reg_reason")
            compose.tag("reg_recorded").assertTextContains("Nothing recorded", substring = true)
            compose.tag("reg_reason").performTextReplacement("Forgot to check in, was at my desk all day")
            compose.waitGoneTag("reg_errors")
            screenshot("12_correction_form")
            compose.tag("reg_submit").performScrollTo().performClick()
            compose.waitForTag("corrections")
            compose.waitForTag("status_PENDING")
        }
    }

    @Test fun claimASmallExpenseWithoutReceipt() {
        Demo.launch().use {
            compose.signIn("E1001")
            compose.tag("qa_expenses").performClick()
            compose.waitForTag("new_claim_fab")
            compose.tag("new_claim_fab").performClick()
            compose.waitForTag("amount_field")
            compose.tag("cat_FOOD").performClick()
            compose.tag("amount_field").performTextReplacement("1800")
            compose.waitForText("limited to")                       // food limit is ₹1,500
            compose.tag("amount_field").performTextReplacement("420")
            compose.tag("description_field").performTextReplacement("Team lunch with the client")
            compose.waitGoneTag("expense_errors")
            screenshot("13_expense_form")
            compose.tag("submit_claim").performScrollTo().performClick()
            compose.waitForTag("expense_totals")
            compose.waitForText("₹420")
            screenshot("14_expenses")
        }
    }

    @Test fun searchTheDirectory() {
        Demo.launch().use {
            compose.signIn("E1001")
            compose.tag("qa_directory").performClick()
            compose.waitForTag("person_E1001")                      // Asha: near the top of the A-Z list
            compose.tag("directory_search").performTextReplacement("pune")
            compose.waitGoneTag("person_E1001")
            compose.waitForTag("person_E2001")
            compose.tag("person_E2001").performClick()
            compose.waitForTag("person_sheet")
            compose.waitForText("Analytics")
            screenshot("15_directory")
        }
    }

    @Test fun calendarShowsTeammatesOnLeave() {
        Demo.launch().use {
            compose.signIn("E1001")
            compose.tag("qa_calendar").performClick()
            compose.waitForTag("cal_details")
            // Kiran's seeded sick leave is today
            compose.waitForTag("team_leave_E1003")
            screenshot("16_calendar")
        }
    }

    @Test fun switchToHindiAndBack() {
        Demo.launch().use {
            compose.signIn("E1001")
            compose.tag("nav_profile").performClick()
            compose.waitForTag("lang_hi")
            compose.tag("lang_hi").performScrollTo().performClick()
            compose.waitForText("होम", 15_000)                     // the activity restarts in Hindi
            compose.tag("nav_home").performClick()
            compose.waitForTag("greeting")
            screenshot("17_home_hindi")
            compose.tag("nav_profile").performClick()
            compose.waitForTag("lang_en")
            compose.tag("lang_en").performScrollTo().performClick()
            compose.waitForText("Home", 15_000)
        }
    }
}
