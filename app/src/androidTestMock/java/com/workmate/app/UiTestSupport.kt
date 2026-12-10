package com.workmate.app

import android.graphics.Bitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.services.storage.TestStorage
import com.workmate.app.di.DemoEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking

object Demo {
    val hooks: DemoEntryPoint get() = EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(), DemoEntryPoint::class.java)

    /** Same starting point for every test: seeded server, signed out, online, at the office, no latency. */
    fun reset() {
        val h = hooks
        h.backend().latencyMs = 0
        h.backend().resetDemoData()
        h.dev().offline.value = false
        h.dev().atOffice.value = true
        runBlocking { h.auth().logout() }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(androidx.core.os.LocaleListCompat.getEmptyLocaleList())
        }
    }

    fun launch(): ActivityScenario<MainActivity> = ActivityScenario.launch(MainActivity::class.java)
}

fun ComposeTestRule.waitForTag(tag: String, timeoutMs: Long = 10_000) =
    waitUntil(timeoutMs) { onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

fun ComposeTestRule.waitForText(text: String, timeoutMs: Long = 10_000) =
    waitUntil(timeoutMs) { onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

fun ComposeTestRule.waitGoneTag(tag: String, timeoutMs: Long = 10_000) =
    waitUntil(timeoutMs) { onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }

private fun tagPrefix(prefix: String) = androidx.compose.ui.test.SemanticsMatcher("testTag starts with $prefix") {
    it.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.TestTag) { null }?.startsWith(prefix) == true
}

fun ComposeTestRule.waitForTagPrefix(prefix: String, timeoutMs: Long = 10_000) =
    waitUntil(timeoutMs) { onAllNodes(tagPrefix(prefix), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

fun ComposeTestRule.firstWithTagPrefix(prefix: String): SemanticsNodeInteraction = onAllNodes(tagPrefix(prefix), useUnmergedTree = true)[0]

fun ComposeTestRule.tag(tag: String): SemanticsNodeInteraction = onNodeWithTag(tag, useUnmergedTree = true)

fun ComposeTestRule.signIn(id: String) {
    waitForTag("login_id")
    tag("login_id").performTextReplacement(id)
    tag("login_password").performTextReplacement("demo123")
    tag("login_button").performClick()
    waitForTag("nav_home")
    waitForTag("quick_actions")          // Home has loaded the signed-in user
}

/** Saves a screenshot to the test-storage output (collected by CI as an artifact). */
fun screenshot(name: String) {
    InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    Thread.sleep(400)
    val bmp: Bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
    TestStorage().openOutputFile("screenshots/$name.png").use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
}
