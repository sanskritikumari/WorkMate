package com.workmate.app.di

import javax.inject.Qualifier

/** Interceptors contributed by the build flavor (the demo backend in "mock", none in "live"). */
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class BackendInterceptors

/** Application-wide coroutine scope: work that must outlive a screen (sync, sign-out). */
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class AppScope

@Qualifier @Retention(AnnotationRetention.BINARY) annotation class IoDispatcher
