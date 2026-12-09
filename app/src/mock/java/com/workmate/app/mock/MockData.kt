package com.workmate.app.mock

import com.workmate.app.core.model.GeoPoint

object MockData {
    const val PASSWORD = "demo123"
    val OFFICE = GeoPoint(12.9716, 77.5946)          // WorkMate HQ, Bengaluru (fictional campus)
    val HOME = GeoPoint(12.9352, 77.6245)            // ~5 km away: outside the geofence
    const val RADIUS_M = 200.0
}
