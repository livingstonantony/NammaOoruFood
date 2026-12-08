package dev.livin.nammaoorufood.websocket

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import org.springframework.web.socket.TextMessage
import org.springframework.web.socket.WebSocketSession
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class LiveEvent(
    val type: String,
    val id: Long? = null,
    val payload: String? = null,
)

object ServerEventBus {
    private val log = LoggerFactory.getLogger(ServerEventBus::class.java)
    private val sessions = ConcurrentHashMap.newKeySet<WebSocketSession>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    fun register(session: WebSocketSession) {
        sessions.add(session)
        log.info("WebSocket client connected. Total active: {}", sessions.size)
    }

    fun unregister(session: WebSocketSession) {
        sessions.remove(session)
        log.info("WebSocket client disconnected. Total active: {}", sessions.size)
    }

    fun broadcast(type: String, id: Long? = null, payload: String? = null) {
        val text = json.encodeToString(LiveEvent(type, id, payload))
        sessions.forEach { session ->
            scope.launch {
                try {
                    if (session.isOpen) synchronized(session) {
                        if (session.isOpen) session.sendMessage(TextMessage(text))
                    } else {
                        sessions.remove(session)
                    }
                } catch (_: Exception) {
                    sessions.remove(session)
                }
            }
        }
    }
}
