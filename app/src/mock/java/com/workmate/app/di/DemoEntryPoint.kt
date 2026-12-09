package com.workmate.app.di

import com.workmate.app.core.util.DevSettings
import com.workmate.app.data.AuthRepository
import com.workmate.app.mock.MockBackend
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Lets instrumented UI tests reset the demo server and toggle demo settings on the real app graph. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface DemoEntryPoint {
    fun backend(): MockBackend
    fun dev(): DevSettings
    fun auth(): AuthRepository
}
