package com.workmate.app.ui.components

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/** The scaffold's snackbar host, so any screen can show a message. */
val LocalSnackbar = staticCompositionLocalOf { SnackbarHostState() }

/** Text a ViewModel produces without knowing the language: a string resource or server text. */
sealed interface UiText {
    data class Plain(val text: String) : UiText
    class Res(@StringRes val id: Int, vararg val args: Any) : UiText

    @Suppress("SpreadOperator")      // forwarding format arguments to getString
    fun resolve(context: Context): String = when (this) {
        is Plain -> text
        is Res -> context.getString(id, *args.map { if (it is UiText) it.resolve(context) else it }.toTypedArray())
    }
}

/** One-off messages from a ViewModel ("Checked in at 9:41 AM"); each is shown once. */
class MessageQueue {
    private val channel = Channel<UiText>(Channel.BUFFERED)
    val flow: Flow<UiText> = channel.receiveAsFlow()
    fun send(message: String) { channel.trySend(UiText.Plain(message)) }
    fun send(message: UiText) { channel.trySend(message) }
    @Suppress("SpreadOperator")
    fun send(@StringRes id: Int, vararg args: Any) { channel.trySend(UiText.Res(id, *args)) }
}

@Composable
fun ShowMessages(messages: Flow<UiText>) {
    val host = LocalSnackbar.current
    val context = LocalContext.current
    LaunchedEffect(messages) { messages.collect { host.showSnackbar(it.resolve(context)) } }
}
