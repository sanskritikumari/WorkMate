package com.workmate.app.di

import com.workmate.app.BuildConfig
import com.workmate.app.core.network.AuthInterceptor
import com.workmate.app.core.network.TokenRefreshInterceptor
import com.workmate.app.core.network.WorkMateApi
import com.workmate.app.core.notify.AndroidNotifier
import com.workmate.app.core.notify.Notifier
import com.workmate.app.core.util.SystemTimeProvider
import com.workmate.app.core.util.TimeProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AppBindings {
    @Binds abstract fun notifier(impl: AndroidNotifier): Notifier
    @Multibinds @BackendInterceptors abstract fun backendInterceptors(): Set<Interceptor>
}

/** On-device OCR for receipts (separate so tests keep the real binding but never call it). */
@Module
@InstallIn(SingletonComponent::class)
abstract class ReceiptModule {
    @Binds abstract fun scanner(impl: com.workmate.app.core.receipts.MlKitReceiptScanner): com.workmate.app.core.receipts.ReceiptScanner
}

/** Split out so tests can swap the clock. */
@Module
@InstallIn(SingletonComponent::class)
abstract class TimeModule {
    @Binds abstract fun time(impl: SystemTimeProvider): TimeProvider
}

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton
    fun json(): Json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }

    @Provides @Singleton @AppScope
    fun appScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides @IoDispatcher
    fun io(): CoroutineDispatcher = Dispatchers.IO
}

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides @Singleton
    fun okHttp(
        auth: AuthInterceptor,
        refresh: TokenRefreshInterceptor,
        security: com.workmate.app.core.security.NetworkSecurity,
        @BackendInterceptors backend: Set<@JvmSuppressWildcards Interceptor>
    ): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .apply { security.certificatePinner()?.let(::certificatePinner) }
            .addInterceptor(auth)                                     // adds the access token
            .addInterceptor(refresh)                                  // 401 → refresh the token once, retry
            .apply { backend.forEach { addInterceptor(it) } }         // demo flavor: answers from MockBackend
            .apply {
                if (BuildConfig.DEBUG) addInterceptor(HttpLoggingInterceptor().apply {
                    level = HttpLoggingInterceptor.Level.BASIC
                    redactHeader("Authorization")
                })
            }
            .build()

    @Provides @Named("baseUrl")
    fun baseUrl(): String = BuildConfig.BASE_URL

    @Provides @Singleton
    fun retrofit(client: OkHttpClient, json: Json, @Named("baseUrl") baseUrl: String): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    @Provides @Singleton
    fun api(retrofit: Retrofit): WorkMateApi = retrofit.create(WorkMateApi::class.java)
}
