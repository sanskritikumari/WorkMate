package com.workmate.app.core.network

import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/** Every failure the UI needs to tell apart. */
sealed class AppError(override val message: String) : Exception(message) {
    class Offline : AppError("You're offline. Changes are saved and will sync automatically.")
    class SessionExpired(message: String = "Your session has expired. Please sign in again.") : AppError(message)
    class NotFound(message: String) : AppError(message)
    class Conflict(message: String) : AppError(message)          // 409: someone else changed it first
    class Validation(message: String) : AppError(message)        // 422: rejected by a business rule
    class Server(message: String) : AppError(message)
}

private val errorJson = Json { ignoreUnknownKeys = true }

fun Throwable.toAppError(): AppError = when (this) {
    is AppError -> this
    is IOException -> AppError.Offline()
    is HttpException -> {
        val body = runCatching { response()?.errorBody()?.string() }.getOrNull()
        val msg = body?.let { runCatching { errorJson.decodeFromString<ErrorDto>(it).message }.getOrNull() } ?: message()
        when (code()) {
            401 -> AppError.SessionExpired(msg)
            404 -> AppError.NotFound(msg)
            409 -> AppError.Conflict(msg)
            422 -> AppError.Validation(msg)
            else -> AppError.Server("Server error ${code()}: $msg")
        }
    }
    else -> AppError.Server(message ?: javaClass.simpleName)
}

/** Runs a network call and maps failures, but never swallows coroutine cancellation. */
suspend fun <T> apiCall(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    Result.failure(e.toAppError())
}
