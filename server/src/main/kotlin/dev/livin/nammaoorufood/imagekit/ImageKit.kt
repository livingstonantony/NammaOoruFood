package dev.livin.nammaoorufood.imagekit

import dev.livin.nammaoorufood.auth.UserPrincipal
import dev.livin.nammaoorufood.auth.requireRole
import dev.livin.nammaoorufood.user.Role
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import kotlinx.serialization.Serializable
import java.net.URI
import java.time.Clock
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class ImageKitConfig private constructor(
    val publicKey: String,
    private val privateKey: String,
    val urlEndpoint: String,
) {
    fun credentials(clock: Clock = Clock.systemUTC()): UploadAuth {
        val token = UUID.randomUUID().toString()
        val expire = clock.instant().epochSecond + 1800
        return UploadAuth(token, sign(token, expire), expire, publicKey)
    }

    internal fun sign(token: String, expire: Long): String {
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(privateKey.toByteArray(Charsets.UTF_8), "HmacSHA1"))
        return mac.doFinal("$token$expire".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    companion object {
        fun fromProperties(property: (String) -> String?): ImageKitConfig {
            fun required(name: String, key: String): String =
                property("IMAGEKIT_$key")
                    ?.takeIf { it.isNotBlank() }
                    ?: error("Missing required ImageKit configuration: IMAGEKIT_$key")
            val publicKey = required("publicKey", "PUBLIC_KEY")
            val privateKey = required("privateKey", "PRIVATE_KEY")
            val endpoint = required("urlEndpoint", "URL_ENDPOINT")
            val uri = try {
                URI(endpoint)
            } catch (_: IllegalArgumentException) {
                error("Invalid ImageKit configuration: imagekit.urlEndpoint must be an HTTPS URL")
            }
            require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null &&
                uri.query == null && uri.fragment == null) {
                "Invalid ImageKit configuration: imagekit.urlEndpoint must be an HTTPS URL"
            }
            return ImageKitConfig(publicKey, privateKey, endpoint.trimEnd('/'))
        }
    }
}

@Serializable
data class UploadAuth(val token: String, val signature: String, val expire: Long, val publicKey: String)

@RestController
@RequestMapping("/api/imagekit")
class ImageKitController(private val config: ImageKitConfig) {
    @GetMapping("/upload-auth")
    fun uploadAuth(@AuthenticationPrincipal principal: UserPrincipal): UploadAuth {
        principal.requireRole(Role.HOTEL_OWNER)
        return config.credentials()
    }
}
