plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.kotlinSpring)
    alias(libs.plugins.springBoot)
}

group = "dev.livin.nammaoorufood"
version = "1.0.0"

dependencies {
    implementation(platform("org.springframework.boot:spring-boot-dependencies:${libs.versions.springBoot.get()}"))
    implementation(project(":core"))
    implementation(libs.spring.boot.web)
    implementation(libs.spring.boot.security)
    implementation(libs.spring.boot.websocket)
    implementation(libs.spring.jdbc)
    implementation(libs.swagger.ui.webjar)
    implementation(libs.java.jwt)
    implementation(kotlin("reflect"))
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin")
    implementation(libs.logback)
    implementation(libs.bcrypt)
    implementation(libs.firebase.admin)
    implementation(libs.hikari)
    implementation(libs.flyway.core)
    implementation(libs.flyway.mysql)
    implementation(libs.exposed.core)
    implementation(libs.exposed.jdbc)
    implementation(libs.exposed.java.time)
    implementation(libs.kotlinx.coroutinesCore)
    implementation(libs.kotlinx.serializationJson)
    runtimeOnly(libs.mysql.connector)

    testImplementation(libs.spring.boot.test)
    testImplementation(libs.ktor.serverTestHost)
    testImplementation(libs.ktor.clientCioJvm)
    testImplementation(libs.ktor.clientContentNegotiation)
    testImplementation(libs.ktor.serializationJson)
    testImplementation(libs.kotlin.testJunit)
}

springBoot {
    mainClass.set("dev.livin.nammaoorufood.ApplicationKt")
}

tasks.named<org.springframework.boot.gradle.tasks.run.BootRun>("bootRun") {
    workingDir = rootProject.projectDir
}

tasks.bootJar {
    archiveFileName.set("server.jar")
}
