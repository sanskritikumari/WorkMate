package com.workmate.app.screenshots

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.graphics.Bitmap
import android.graphics.Canvas
import java.io.File
import com.workmate.app.MainActivity
import com.workmate.app.integration.IntegrationTestBase
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the real app (real ViewModels and data from the demo backend, fixed clock) on the JVM with
 * Robolectric's native graphics and saves screenshots: phone light, phone dark, Hindi and tablet.
 * Every screen is also audited for accessibility: anything tappable must have a label and a touch
 * target of at least 48 dp. Images go to app/build/outputs/screenshots (published by CI).
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTest : IntegrationTestBase() {
    @get:Rule val compose = createEmptyComposeRule()
    private val originalZone = java.util.TimeZone.getDefault()

    /** The demo office is in India: show times as people there would see them. */
    @org.junit.Before fun officeTimeZone() = java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Kolkata"))
    @org.junit.After fun restoreTimeZone() = java.util.TimeZone.setDefault(originalZone)

    private var scenario: ActivityScenario<MainActivity>? = null

    private fun open(user: String?, block: () -> Unit) {
        if (user != null) runBlocking { auth.login(user, "demo123").getOrThrow(); sync.syncAll() }
        ActivityScenario.launch(MainActivity::class.java).use {
            scenario = it
            compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(if (user == null) "login_id" else "today_card"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            block()
        }
    }

    private fun waitFor(tag: String) =
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    private fun shoot(name: String) {
        compose.waitForIdle()
        auditAccessibility(name)
        scenario!!.onActivity { activity ->
            val view = activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File("build/outputs/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun go(tag: String, waitTag: String) {
        compose.onNodeWithTag(tag, useUnmergedTree = true).performClick()
        waitFor(waitTag)
    }

    /**
     * A small accessibility audit, like Accessibility Scanner: every visible, enabled, tappable element
     * needs something to announce (its own or its children's text or description) and a 48 dp target.
     */
    private fun auditAccessibility(screen: String) {
        val root = compose.onRoot(useUnmergedTree = true).fetchSemanticsNode()
        val density = root.layoutInfo.density.density
        val problems = mutableListOf<String>()
        fun ownLabel(n: SemanticsNode): String =
            (n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                n.config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()).joinToString(" ").trim()
        fun label(n: SemanticsNode): String = (listOf(ownLabel(n)) + n.children.map { label(it) }).joinToString(" ").trim()
        fun visit(n: SemanticsNode) {
            val clickable = n.config.getOrNull(SemanticsActions.OnClick) != null
            val disabled = n.config.contains(SemanticsProperties.Disabled)
            val visible = n.boundsInRoot.width > 0f && n.boundsInRoot.height > 0f
            if (clickable && !disabled && visible) {
                val tag = n.config.getOrNull(SemanticsProperties.TestTag) ?: "?"
                val hasLabel = label(n).isNotEmpty()
                if (!hasLabel) problems += "[$screen] tappable element without a label (tag=$tag, bounds=${n.boundsInRoot})"
                // Full layout size (a row cut off at the screen edge is still a full-size target) or the
                // enlarged touch area that Material components add, whichever is bigger
                val touch = n.touchBoundsInRoot
                val w = maxOf(touch.width, n.size.width.toFloat()) / density
                val h = maxOf(touch.height, n.size.height.toFloat()) / density
                if (w < 47.5f || h < 47.5f) problems += "[$screen] touch target ${w.toInt()}x${h.toInt()} dp is below 48 dp (tag=$tag)"
            }
            n.children.forEach(::visit)
        }
        visit(root)
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun login() = open(null) { shoot("01_login") }

    @Test fun employeeScreens() = open("E1001") {
        shoot("02_home")
        go("nav_attendance", "month_summary"); shoot("03_attendance")
        go("nav_leave", "leave_list"); shoot("04_leave")
        go("nav_home", "quick_actions")
        go("qa_expenses", "new_claim_fab"); go("new_claim_fab", "expense_form"); shoot("05_new_expense")
    }

    @Test fun managerScreens() = open("M2001") {
        shoot("06_home_manager")
        go("nav_team", "approvals_list"); waitFor("approve_seed-l2"); shoot("07_approvals")
        go("tab_today", "member_E1002"); shoot("08_team_today")
    }

    @Test fun calendarAndDirectory() = open("E1001") {
        go("qa_calendar", "cal_details"); shoot("09_calendar")
        compose.onNodeWithTag("cal_prev", useUnmergedTree = true).performClick()
        compose.waitForIdle()
    }

    @Test @Config(qualifiers = "+night") fun darkTheme() = open("E1001") { shoot("10_home_dark") }

    @Test @Config(qualifiers = "+hi") fun hindi() = open("E1001") {
        shoot("11_home_hindi")
        go("nav_leave", "leave_list"); shoot("12_leave_hindi")
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-xhdpi") fun tablet() = open("M2001") {
        waitFor("nav_rail")
        shoot("13_tablet_home")
        go("nav_team", "approvals_list"); shoot("14_tablet_approvals")
    }
}
