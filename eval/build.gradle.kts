plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    // eval 依赖 shared 与 solver；识别/意图评测接入模型客户端时再按需扩展（T1.5.1）
    implementation(project(":shared"))
    implementation(project(":solver"))
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.junit.jupiter)
}

tasks.withType<Test> {
    useJUnitPlatform()
}