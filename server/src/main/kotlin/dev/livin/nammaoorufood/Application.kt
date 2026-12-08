package dev.livin.nammaoorufood

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration
import org.springframework.boot.runApplication

@SpringBootApplication(exclude = [FlywayAutoConfiguration::class, UserDetailsServiceAutoConfiguration::class])
class NammaOoruFoodApplication

fun main(args: Array<String>) {
    runApplication<NammaOoruFoodApplication>(*args)
}
