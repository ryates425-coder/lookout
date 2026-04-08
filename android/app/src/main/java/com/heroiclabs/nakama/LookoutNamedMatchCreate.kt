package com.heroiclabs.nakama

import com.google.common.util.concurrent.ListenableFuture

/**
 * [SocketClient.createMatch] sends an empty name; with a non-empty name, Nakama uses uuidV5(DNS, name)
 * so joiners can resolve a short room code.
 */
fun SocketClient.createMatchNamed(roomKey: String): ListenableFuture<Match> {
    val ws = this as? WebSocketClient ?: error("nakama socket must be WebSocketClient")
    val msg = MatchCreateMessage()
    msg.name = roomKey
    val env = WebSocketEnvelope()
    env.matchCreate = msg
    val send = WebSocketClient::class.java.getDeclaredMethod("send", WebSocketEnvelope::class.java)
    send.isAccessible = true
    @Suppress("UNCHECKED_CAST")
    return send.invoke(ws, env) as ListenableFuture<Match>
}
