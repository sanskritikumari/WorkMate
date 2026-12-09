package com.workmate.app.mock

import com.workmate.app.core.location.LocationProvider
import com.workmate.app.core.model.GeoPoint
import com.workmate.app.core.util.DevSettings

/** Demo location: "at the office" or "at home", switched from the Profile screen's demo options. */
class SimulatedLocationProvider(private val dev: DevSettings) : LocationProvider {
    override fun hasPermission() = true
    override suspend fun current(): GeoPoint = if (dev.atOffice.value) MockData.OFFICE else MockData.HOME
}
