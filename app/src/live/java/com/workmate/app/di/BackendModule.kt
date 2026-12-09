package com.workmate.app.di

import com.workmate.app.core.location.DeviceLocationProvider
import com.workmate.app.core.location.LocationProvider
import com.workmate.app.core.util.DemoControls
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** "live" flavor: the real REST server (BuildConfig.BASE_URL) and the device's real location. */
@Module
@InstallIn(SingletonComponent::class)
abstract class BackendModule {
    @Binds abstract fun location(impl: DeviceLocationProvider): LocationProvider

    companion object {
        @Provides
        fun demoControls(): DemoControls = object : DemoControls {
            override val available = false
            override fun resetDemoData() = Unit
        }
    }
}
