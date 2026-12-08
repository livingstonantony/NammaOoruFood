package dev.livin.nammaoorufood.websocket

import dev.livin.nammaoorufood.config.AppConfig
import org.springframework.context.annotation.Configuration
import org.springframework.web.socket.CloseStatus
import org.springframework.web.socket.TextMessage
import org.springframework.web.socket.WebSocketSession
import org.springframework.web.socket.handler.TextWebSocketHandler
import org.springframework.web.socket.config.annotation.EnableWebSocket
import org.springframework.web.socket.config.annotation.WebSocketConfigurer
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry

class EventWebSocketHandler : TextWebSocketHandler() {
    override fun afterConnectionEstablished(session: WebSocketSession) {
        ServerEventBus.register(session)
    }

    override fun handleTextMessage(session: WebSocketSession, message: TextMessage) {
        if (message.payload.equals("ping", ignoreCase = true)) {
            session.sendMessage(TextMessage("pong"))
        }
    }

    override fun afterConnectionClosed(session: WebSocketSession, status: CloseStatus) {
        ServerEventBus.unregister(session)
    }

    override fun handleTransportError(session: WebSocketSession, exception: Throwable) {
        ServerEventBus.unregister(session)
        session.close(CloseStatus.SERVER_ERROR)
    }
}

@Configuration
@EnableWebSocket
class WebSocketConfiguration(private val appConfig: AppConfig) : WebSocketConfigurer {
    override fun registerWebSocketHandlers(registry: WebSocketHandlerRegistry) {
        val handler = registry.addHandler(EventWebSocketHandler(), "/ws/events")
        if (appConfig.isProduction) {
            handler.setAllowedOrigins(*appConfig.corsAllowedOrigins.toTypedArray())
        } else {
            handler.setAllowedOriginPatterns("*")
        }
    }
}
