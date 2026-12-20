plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
}

kotlin {
    jvmToolchain(21)
}

application {
    mainClass.set("com.shiguangdao.server.MainKt")
}

dependencies {
    implementation(project(":shared"))
    implementation(project(":solver"))
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.server.status.pages)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.logback.classic)
    // 数据库（T2.1.1/T2.1.2/T3.2.3）：Exposed DSL + HikariCP + PostgreSQL 驱动
    implementation(libs.exposed.core)
    implementation(libs.exposed.jdbc)
    implementation(libs.exposed.java.time)
    implementation(libs.hikari.cp)
    implementation(libs.postgresql.jdbc)
    // HTTP 客户端（T2.4.1 读笔记页面；Ktor 官方配套）
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.cio)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.junit.jupiter)
    // Ktor 官方测试宿主（T2.1.3 鉴权用例）
    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.ktor.client.mock)
    // 测试用内嵌真实 PostgreSQL（验收用例全自动跑；生产连接走环境变量）
    testImplementation(libs.zonky.embedded.postgres)
    testRuntimeOnly(libs.zonky.postgres.binaries.windows)
}

tasks.withType<Test> {
    useJUnitPlatform()
    // 手动实测门控透传：./gradlew :server:test -Dlive=xhs（NotePageReaderLiveTest）
    systemProperty("live", System.getProperty("live") ?: "")
}