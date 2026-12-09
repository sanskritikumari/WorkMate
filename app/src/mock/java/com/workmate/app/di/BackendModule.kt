package com.workmate.app.di

import android.content.Context
import com.workmate.app.core.location.LocationProvider
import com.workmate.app.core.util.DemoControls
import com.workmate.app.core.util.DevSettings
import com.workmate.app.core.util.TimeProvider
import com.workmate.app.mock.MockBackend
import com.workmate.app.mock.MockInterceptor
import com.workmate.app.mock.SimulatedLocationProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import java.io.File
import javax.inject.Singleton

/** "mock" flavor: the demo backend inside the app, simulated location. */
@Module
@InstallIn(SingletonComponent::class)
object BackendModule {
    @Provides @Singleton
    fun mockBackend(@ApplicationContext context: Context, time: TimeProvider, json: Json): MockBackend =
        MockBackend(File(context.filesDir, "mock_backend.json"), time, json).apply { latencyMs = 350 }

    @Provides @IntoSet @BackendInterceptors
    fun mockInterceptor(backend: MockBackend, dev: DevSettings): Interceptor = MockInterceptor(backend, dev)

    @Provides @Singleton
    fun location(dev: DevSettings): LocationProvider = SimulatedLocationProvider(dev)

    @Provides
    fun demoControls(backend: MockBackend): DemoControls = backend
}
