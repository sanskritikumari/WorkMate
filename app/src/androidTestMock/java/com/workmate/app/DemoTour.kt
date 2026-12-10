package com.workmate.app

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Not a test of anything new: a guided tour at human speed, recorded with `adb shell screenrecord`
 * by CI to produce the demo video (docs/demo.mp4). Excluded from the normal UI test run.
 */
@RunWith(AndroidJUnit4::class)
class DemoTour {
    @get:Rule val compose = createEmptyComposeRule()

    @Before fun setUp() = Demo.reset()

    private fun pause(ms: Long = 1_800) { compose.waitForIdle(); Thread.sleep(ms) }
    private fun tap(tag: String, ms: Long = 1_500) { compose.waitForTag(tag); compose.tag(tag).performClick(); pause(ms) }
    private fun tapInList(tag: String, ms: Long = 1_500) { compose.waitForTag(tag); compose.tag(tag).performScrollTo().performClick(); pause(ms) }
    private fun type(tag: String, text: String) { compose.waitForTag(tag); compose.tag(tag).performTextReplacement(text); pause(900) }

    @Test fun tour() {
        Demo.hooks.dev().atOffice.value = false          // show the remote check-in note
        Demo.launch().use {
            compose.waitForTag("login_id"); pause(2_500)
            tap("demo_E1001"); tap("login_button", 3_000)

            // Employee: check in from home, see attendance, apply for leave
            tap("checkin_button")
            type("remote_note_field", "Working from home today"); tap("remote_confirm", 2_500)
            tap("nav_attendance", 2_500)
            tap("nav_leave", 1_500); tap("apply_leave_fab", 1_500)
            type("reason_field", "Family function")
            compose.tag("submit_leave").performScrollTo().performClick(); pause(2_500)

            // Expense claim, calendar, directory
            tap("nav_home"); tap("qa_expenses"); tap("new_claim_fab")
            tap("cat_FOOD", 800); type("amount_field", "420"); type("description_field", "Team lunch with the client")
            compose.tag("submit_claim").performScrollTo().performClick(); pause(2_500)
            androidx.test.espresso.Espresso.pressBack(); pause()
            tap("qa_calendar", 3_000); androidx.test.espresso.Espresso.pressBack(); pause(800)
            tap("qa_directory", 2_000); type("directory_search", "pune"); tap("person_E2001", 2_500)
            androidx.test.espresso.Espresso.pressBack(); pause(600); androidx.test.espresso.Espresso.pressBack(); pause(800)

            // Hindi, then back to English
            tap("nav_profile")
            compose.tag("lang_hi").performScrollTo().performClick(); compose.waitForText("होम", 15_000); pause(3_000)
            tap("nav_home", 3_000); tap("nav_profile")
            compose.tag("lang_en").performScrollTo().performClick(); compose.waitForText("Home", 15_000); pause()
            compose.tag("logout").performScrollTo().performClick(); pause()

            // Manager: one inbox for leave, corrections and expenses
            tap("demo_M2001"); tap("login_button", 3_000)
            tap("approvals_card", 2_000)
            tapInList("receipt_seed-x2", 2_500)
            androidx.test.espresso.Espresso.pressBack(); pause(800)
            tapInList("approve_seed-x2")
            tapInList("approve_seed-r1")
            tapInList("approve_seed-l2")
            tap("tab_today", 3_000)
        }
    }
}
