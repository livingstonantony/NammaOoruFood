package dev.livin.nammaoorufood.notification

import dev.livin.nammaoorufood.database.Database
import dev.livin.nammaoorufood.plugins.NotFoundException
import dev.livin.nammaoorufood.auth.UserPrincipal
import jakarta.persistence.EntityManager
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

class NotificationService(private val db: Database, private val repo: NotificationRepository) {
    fun list(userId: Long, unreadOnly: Boolean, limit: Int): NotificationPage = db.transaction { conn ->
        NotificationPage(repo.list(conn, userId, unreadOnly, limit.coerceIn(1, 100)), repo.unreadCount(conn, userId))
    }

    fun markRead(userId: Long, id: Long) = db.transaction { conn ->
        if (!repo.markRead(conn, userId, id)) throw NotFoundException("Notification not found")
    }

    fun markAllRead(userId: Long) = db.transaction { repo.markAllRead(it, userId) }
}

@RestController
@RequestMapping("/notifications")
class NotificationController(private val service: NotificationService) {
    @GetMapping
    fun list(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestParam(required = false, defaultValue = "false") unread: String,
        @RequestParam(required = false, defaultValue = "50") limit: String,
    ): NotificationPage =
        service.list(principal.userId, unread.toBoolean(), limit.toIntOrNull() ?: 50)

    @PostMapping("/read-all")
    fun markAllRead(@AuthenticationPrincipal principal: UserPrincipal): ResponseEntity<Unit> {
        service.markAllRead(principal.userId)
        return ResponseEntity.noContent().build()
    }

    @PostMapping("/{id}/read")
    fun markRead(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable id: String,
    ): ResponseEntity<Unit> {
        service.markRead(principal.userId, id.toLongOrNull() ?: throw dev.livin.nammaoorufood.plugins.ValidationException("Invalid id"))
        return ResponseEntity.noContent().build()
    }
}
