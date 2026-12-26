package com.wanderpop.app.ui.buddy

import android.util.Log
import com.wanderpop.app.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * Lightweight Supabase Realtime (Phoenix Channels v1) WebSocket client built on OkHttp.
 * Delivers millisecond postgres_changes events for chat_messages, chat_conversations, and post_comments
 * under the caller's authenticated Supabase JWT (enforcing auth.uid() RLS).
 */
class SupabaseRealtimeClient(
    private val scope: CoroutineScope,
    private val onConnectionChanged: (Boolean) -> Unit,
    private val onMessageInserted: (SupaMessage) -> Unit,
    private val onConversationChanged: () -> Unit,
    private val onCommentInserted: (SupaComment) -> Unit,
) {
    private val tag = "SupaRealtime"
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    @Volatile private var socket: WebSocket? = null
    @Volatile private var shouldRun = false
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null
    private var refCounter = 1
    private var backoffMs = 2000L

    fun start() {
        if (!SupabaseStore.isConfigured || !SupabaseStore.isAuthenticated) return
        shouldRun = true
        backoffMs = 2000L
        connectInternal()
    }

    fun stop() {
        shouldRun = false
        heartbeatJob?.cancel()
        reconnectJob?.cancel()
        socket?.close(1000, "client_stop")
        socket = null
        onConnectionChanged(false)
    }

    private fun connectInternal() {
        if (!shouldRun || !SupabaseStore.isAuthenticated) return
        socket?.close(1000, "reconnect")
        heartbeatJob?.cancel()

        val wsBase =
            BuildConfig.SUPABASE_URL
                .replaceFirst("https://", "wss://")
                .replaceFirst("http://", "ws://")
        val wsUrl =
            "$wsBase/realtime/v1/websocket?apikey=${BuildConfig.SUPABASE_PUBLISHABLE_KEY}&vsn=1.0.0"

        val req = Request.Builder().url(wsUrl).build()
        socket =
            SupabaseStore.httpClient.newWebSocket(
                req,
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        backoffMs = 2000L
                        val token = SupabaseStore.session.accessToken
                        val joinRef = (refCounter++).toString()
                        val joinPayload =
                            """{"topic":"realtime:public","event":"phx_join","payload":{"config":{"broadcast":{"self":false},"presence":{"key":""},"postgres_changes":[{"event":"INSERT","schema":"public","table":"chat_messages"},{"event":"*","schema":"public","table":"chat_conversations"},{"event":"INSERT","schema":"public","table":"post_comments"}]},"access_token":"$token"},"ref":"$joinRef"}"""
                        webSocket.send(joinPayload)
                        startHeartbeat(webSocket)
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        handleFrame(text)
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        if (socket !== webSocket) return
                        Log.w(tag, "Realtime socket failed: ${t.message}")
                        onConnectionChanged(false)
                        scheduleReconnect()
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        if (socket !== webSocket) return
                        onConnectionChanged(false)
                        if (shouldRun) scheduleReconnect()
                    }
                },
            )
    }

    private fun startHeartbeat(webSocket: WebSocket) {
        heartbeatJob?.cancel()
        heartbeatJob =
            scope.launch {
                while (shouldRun) {
                    delay(25_000L)
                    val hbRef = (refCounter++).toString()
                    val ok =
                        webSocket.send(
                            """{"topic":"phoenix","event":"heartbeat","payload":{},"ref":"$hbRef"}"""
                        )
                    if (!ok) break
                }
            }
    }

    private fun scheduleReconnect() {
        if (!shouldRun) return
        reconnectJob?.cancel()
        reconnectJob =
            scope.launch {
                val wait = backoffMs
                backoffMs = (backoffMs * 2).coerceAtMost(20_000L)
                delay(wait)
                if (shouldRun && SupabaseStore.isAuthenticated) {
                    SupabaseStore.refreshSession()
                    connectInternal()
                }
            }
    }

    private fun handleFrame(text: String) {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
        val event = root["event"]?.jsonPrimitive?.content ?: return
        val payload = root["payload"] as? JsonObject ?: return

        when (event) {
            "phx_reply" -> {
                val status = payload["status"]?.jsonPrimitive?.content
                val topic = root["topic"]?.jsonPrimitive?.content
                if (topic == "realtime:public" && status == "ok") {
                    onConnectionChanged(true)
                }
            }
            "postgres_changes" -> {
                val data = payload["data"] as? JsonObject ?: return
                val table = data["table"]?.jsonPrimitive?.content ?: return
                val record = data["record"] as? JsonObject
                when (table) {
                    "chat_messages" -> {
                        if (record != null) {
                            runCatching { json.decodeFromJsonElement<SupaMessage>(record) }
                                .onSuccess(onMessageInserted)
                        }
                    }
                    "chat_conversations" -> {
                        onConversationChanged()
                    }
                    "post_comments" -> {
                        if (record != null) {
                            runCatching { json.decodeFromJsonElement<SupaComment>(record) }
                                .onSuccess(onCommentInserted)
                        }
                    }
                }
            }
        }
    }
}
