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
class LoginUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Before fun setUp() = Demo.reset()

    @Test fun wrongPasswordShowsError_thenDemoAccountSignsIn_thenSignOut() {
        Demo.launch().use {
            compose.waitForTag("login_id")
            screenshot("01_login")
            compose.tag("login_id").performTextReplacement("E1001")
            compose.tag("login_password").performTextReplacement("wrong")
            compose.tag("login_button").performClick()
            compose.waitForTag("login_error")
            compose.tag("login_error").assertTextContains("Incorrect", substring = true)

            compose.tag("demo_E1001").performClick()
            compose.tag("login_button").performClick()
            compose.waitForTag("greeting")
            compose.tag("greeting").assertTextContains("Asha", substring = true)
            screenshot("02_home_employee")

            compose.tag("nav_profile").performClick()
            compose.waitForTag("profile_name")
            compose.tag("profile_name").assertTextContains("Asha Verma")
            compose.tag("logout").performScrollTo().performClick()
            compose.waitForTag("login_id")
            compose.tag("login_button").assertIsDisplayed()
        }
    }
}
