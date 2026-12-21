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
    systemProperty("sgd.tools", rootProject.file("tools").path)
}
// ---- 演示：单独的 demo source set（内嵌 PG 走 zonky，只在演示启动器里用；生产 main 不变）----
val demo: SourceSet by sourceSets.creating {
    // 复用测试运行时 classpath（已含 zonky 内嵌 PG 与 Windows 二进制）
    compileClasspath += sourceSets.main.get().output + configurations.testRuntimeClasspath.get()
    runtimeClasspath += sourceSets.main.get().output + configurations.testRuntimeClasspath.get()
}

fun JavaExec.demoProps() {
    classpath = demo.runtimeClasspath
    workingDir = rootProject.projectDir
    systemProperty("sgd.repoRoot", rootProject.projectDir.path)
    systemProperty("file.encoding", "UTF-8")
    System.getProperty("sgd.keysFile")?.let { systemProperty("sgd.keysFile", it) }
    System.getProperty("sgd.xhsCache")?.let { systemProperty("sgd.xhsCache", it) }
    System.getProperty("sgd.today")?.let { systemProperty("sgd.today", it) }
    standardOutput = System.out
}

/** 一次性：真实流程（tools/xhs_cache 正文 → 大模型抽取（文字 + 看图） → 高德落点 → solver）生成 demo/seed.json */
tasks.register<JavaExec>("buildDemoSeed") {
    group = "demo"
    mainClass.set("com.shiguangdao.server.demo.BuildDemoSeedKt")
    demoProps()
}

/** 演示服务：内嵌 PG + schema.sql + seed.json，监听 0.0.0.0:8080，每次启动重新种 */
// 演示服务跑在快照目录里：服务开着时再编译（跑测试等）不会把它正在用的类换掉
val demoJar = tasks.register<Jar>("demoJar") {
    archiveFileName.set("sgd-demo.jar")
    destinationDirectory.set(layout.buildDirectory.dir("demo-jar"))
    from(sourceSets.main.get().output)
    from(demo.output)
}
val demoSnapshot = tasks.register<Sync>("demoSnapshot") {
    from(configurations.testRuntimeClasspath)
    from(demoJar)
    into(layout.buildDirectory.dir("demo-snapshot"))
}
tasks.register<JavaExec>("runDemo") {
    group = "demo"
    mainClass.set("com.shiguangdao.server.demo.RunDemoKt")
    demoProps()
    dependsOn(demoSnapshot)
    classpath = fileTree(layout.buildDirectory.dir("demo-snapshot")) { include("*.jar") }
}
