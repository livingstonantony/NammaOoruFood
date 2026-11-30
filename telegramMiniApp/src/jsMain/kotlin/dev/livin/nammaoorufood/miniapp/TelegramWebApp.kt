package dev.livin.nammaoorufood.miniapp

import kotlinx.browser.window

private var allowNextBrowserBack = false
private var telegramBackHandler: (() -> Unit)? = null

fun closeTelegramMiniApp() {
    window.asDynamic().Telegram?.WebApp?.close()
}

fun installOrderingBackGuard(onBack: () -> Unit): () -> Unit {
    val history = window.asDynamic().history
    history.pushState(null, "", window.location.href)
    val handler: (dynamic) -> Unit = {
        if (allowNextBrowserBack) {
            allowNextBrowserBack = false
        } else {
            history.pushState(null, "", window.location.href)
            onBack()
        }
    }
    window.asDynamic().addEventListener("popstate", handler)
    return { window.asDynamic().removeEventListener("popstate", handler) }
}

fun showTelegramBackButton(onBack: () -> Unit) {
    val button = window.asDynamic().Telegram?.WebApp?.BackButton ?: return
    telegramBackHandler?.let { button.offClick(it) }
    telegramBackHandler = onBack
    button.onClick(onBack)
    button.show()
}

fun hideTelegramBackButton() {
    val button = window.asDynamic().Telegram?.WebApp?.BackButton ?: return
    telegramBackHandler?.let { button.offClick(it) }
    telegramBackHandler = null
    button.hide()
}

fun leaveOrderingHistoryEntry() {
    allowNextBrowserBack = true
    window.asDynamic().history.back()
}
