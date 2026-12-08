package dev.livin.nammaoorufood

import dev.livin.nammaoorufood.config.AppConfig
import dev.livin.nammaoorufood.plugins.NotFoundException
import org.springframework.core.io.ClassPathResource
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import java.nio.charset.StandardCharsets

data class HealthResponse(val status: String)

@RestController
class PlatformController(
    private val config: AppConfig,
    private val environment: org.springframework.core.env.Environment,
) {
    @GetMapping("/health")
    fun health() = HealthResponse("UP")

    @GetMapping("/swagger")
    fun swaggerUi(): ResponseEntity<String> {
        requireApiDocs()
        val html = """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8">
              <title>Namma Ooru Food API</title>
              <link rel="stylesheet" href="/webjars/swagger-ui/5.36.0/swagger-ui.css">
            </head>
            <body>
              <div id="swagger-ui"></div>
              <script src="/webjars/swagger-ui/5.36.0/swagger-ui-bundle.js"></script>
              <script>
                window.onload = () => SwaggerUIBundle({
                  url: "/swagger/documentation.yaml",
                  dom_id: "#swagger-ui"
                });
              </script>
            </body>
            </html>
        """.trimIndent()
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(html)
    }

    @GetMapping("/swagger/documentation.yaml")
    fun openApiSpec(): ResponseEntity<ByteArray> {
        requireApiDocs()
        val resource = ClassPathResource("openapi/documentation.yaml")
        if (!resource.exists()) throw IllegalStateException("OpenAPI specification is missing")
        return ResponseEntity.ok()
            .header(HttpHeaders.CACHE_CONTROL, "no-store")
            .contentType(MediaType.parseMediaType("application/yaml"))
            .body(resource.inputStream.use { it.readBytes() })
    }

    private fun requireApiDocs() {
        if (config.isProduction && environment.getProperty("ENABLE_API_DOCS") != "true") {
            throw NotFoundException("Resource not found")
        }
    }
}
