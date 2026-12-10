package com.workmate.app.mock

import com.workmate.app.core.model.GeoPoint
import com.workmate.app.server.DemoData

object MockData {
    const val PASSWORD = DemoData.PASSWORD
    val OFFICE = GeoPoint(DemoData.OFFICE_LAT, DemoData.OFFICE_LNG)
    val HOME = GeoPoint(DemoData.HOME_LAT, DemoData.HOME_LNG)
}
