package com.workmate.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until

/** The demo build: works on any emulator without a server. */
const val PACKAGE = "com.workmate.app.demo"

/** Compose test tags are exposed as resource ids (see MainActivity), so UiAutomator can find them. */
fun MacrobenchmarkScope.signInIfNeeded() {
    if (device.wait(Until.hasObject(By.res("login_id")), 3_000)) {
        device.findObject(By.res("login_id")).text = "E1001"
        device.findObject(By.res("login_password")).text = "demo123"
        device.findObject(By.res("login_button")).click()
    }
    device.wait(Until.hasObject(By.res("greeting")), 15_000)
}

/** What people do every day: open the app, look at today, attendance and leave. */
fun MacrobenchmarkScope.dailyJourney() {
    signInIfNeeded()
    device.wait(Until.hasObject(By.res("today_card")), 10_000)
    device.findObject(By.res("home_list"))?.fling(Direction.DOWN)
    device.findObject(By.res("nav_attendance"))?.click()
    device.wait(Until.hasObject(By.res("month_summary")), 10_000)
    device.findObject(By.res("attendance_list"))?.fling(Direction.DOWN)
    device.findObject(By.res("nav_leave"))?.click()
    device.wait(Until.hasObject(By.res("leave_list")), 10_000)
    device.findObject(By.res("nav_home"))?.click()
    device.wait(Until.hasObject(By.res("today_card")), 10_000)
}
