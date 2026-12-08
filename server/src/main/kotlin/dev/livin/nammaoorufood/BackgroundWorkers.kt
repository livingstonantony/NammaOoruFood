package dev.livin.nammaoorufood

import dev.livin.nammaoorufood.maintenance.RetentionService
import dev.livin.nammaoorufood.telegram.TelegramApiException
import dev.livin.nammaoorufood.telegram.TelegramBot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.slf4j.Logger
import java.time.Duration
import java.util.concurrent.atomic.AtomicBoolean

class BackgroundWorkers(
    private val retention: RetentionService,
    private val telegramBotProvider: TelegramBotProvider,
    private val telegramPollingEnabled: Boolean,
    private val log: Logger,
) : AutoCloseable {
    private val started = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun start() {
        if (!started.compareAndSet(false, true)) return

        scope.launch {
            while (isActive) {
                try {
                    retention.runOnce()
                } catch (failure: Exception) {
                    log.warn("Retention cleanup failed: {}", failure.javaClass.simpleName)
                }
                delay(Duration.ofHours(6).toMillis())
            }
        }

        val bot = telegramBotProvider.bot
        if (bot != null && telegramPollingEnabled) {
            scope.launch {
                while (isActive) {
                    try {
                        withContext(Dispatchers.IO) { bot.pollOnce() }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: TelegramApiException) {
                        log.warn(
                            "Telegram update polling failed with API status {} (409 can indicate a webhook or another poller)",
                            failure.code,
                        )
                        delay(Duration.ofSeconds((failure.retryAfter ?: 5).coerceIn(1, 86_400).toLong()).toMillis())
                    } catch (failure: Exception) {
                        log.warn("Telegram update polling failed: {}", failure.javaClass.simpleName)
                        delay(5_000)
                    }
                }
            }
            scope.launch {
                while (isActive) {
                    try {
                        if (!withContext(Dispatchers.IO) { bot.deliverOnce() }) delay(1_000)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        log.warn("Telegram outbox worker failed: {}", failure.javaClass.simpleName)
                        delay(5_000)
                    }
                }
            }
        }
    }

    override fun close() {
        scope.cancel()
    }
}
