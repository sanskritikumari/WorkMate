package com.workmate.app.ui.components

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/** The scaffold's snackbar host, so any screen can show a message. */
val LocalSnackbar = staticCompositionLocalOf { SnackbarHostState() }

/** One-off messages from a ViewModel ("Checked in at 9:41 AM"); each is shown once. */
class MessageQueue {
    private val channel = Channel<String>(Channel.BUFFERED)
    val flow: Flow<String> = channel.receiveAsFlow()
    fun send(message: String) { channel.trySend(message) }
}

@Composable
fun ShowMessages(messages: Flow<String>) {
    val host = LocalSnackbar.current
    LaunchedEffect(messages) { messages.collect { host.showSnackbar(it) } }
}
