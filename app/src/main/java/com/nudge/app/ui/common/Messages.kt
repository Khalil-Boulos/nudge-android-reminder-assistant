package com.nudge.app.ui.common

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/** A short confirmation at the bottom of the screen, usually with a way back. */
class Message(val text: String, val actionLabel: String? = null, val onAction: (suspend () -> Unit)? = null)

class Messages {
    private val channel = Channel<Message>(Channel.BUFFERED)
    val flow: Flow<Message> = channel.receiveAsFlow()

    fun show(text: String, actionLabel: String? = null, onAction: (suspend () -> Unit)? = null) {
        channel.trySend(Message(text, actionLabel, onAction))
    }
}
