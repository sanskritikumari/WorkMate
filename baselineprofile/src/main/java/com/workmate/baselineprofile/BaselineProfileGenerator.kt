package com.workmate.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** ./gradlew :app:generateMockReleaseBaselineProfile  (writes app/src/main/generated/baselineProfiles) */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule val rule = BaselineProfileRule()

    @Test
    fun generate() = rule.collect(packageName = PACKAGE, includeInStartupProfile = true, maxIterations = 8) {
        pressHome()
        startActivityAndWait()
        dailyJourney()
    }
}
