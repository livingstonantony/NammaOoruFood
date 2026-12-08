package dev.livin.nammaoorufood

import dev.livin.nammaoorufood.imagekit.ImageKitConfig

internal fun testDatabaseUrl(): String = System.getenv("SERVER_TEST_DB_URL")
    ?: "jdbc:mysql://localhost:3306/nammaoorufood_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"

internal const val TEST_IMAGEKIT_PRIVATE_KEY = "private_key_test"

internal fun testImageKit() = ImageKitConfig.fromProperties(
    mapOf(
        "IMAGEKIT_PUBLIC_KEY" to "public_test",
        "IMAGEKIT_PRIVATE_KEY" to TEST_IMAGEKIT_PRIVATE_KEY,
        "IMAGEKIT_URL_ENDPOINT" to "https://ik.imagekit.io/example",
    )::get,
)
