package dev.livin.nammaoorufood.miniapp

import kotlinx.browser.window

fun closeTelegramMiniApp() {
    window.asDynamic().Telegram?.WebApp?.close()
}
