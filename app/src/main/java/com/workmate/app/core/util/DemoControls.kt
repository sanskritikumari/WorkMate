package com.workmate.app.core.util

/** Demo-only actions; the live flavor reports them as unavailable and the UI hides them. */
interface DemoControls {
    val available: Boolean
    fun resetDemoData()
}
