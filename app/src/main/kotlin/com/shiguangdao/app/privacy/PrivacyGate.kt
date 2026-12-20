package com.shiguangdao.app.privacy

/**
 * 隐私同意状态存储（T1.1.2）。
 * 纯 Kotlin 接口，Android 端用 SharedPreferences 实现，测试用内存实现。
 */
interface PrivacyStore {
    fun isAgreed(): Boolean
    fun setAgreed()
}

/** 内存实现（单测用） */
class InMemoryPrivacyStore(private var agreed: Boolean = false) : PrivacyStore {
    override fun isAgreed(): Boolean = agreed
    override fun setAgreed() { agreed = true }
}

/**
 * SDK 初始化器（T1.1.2）。
 * 用户同意隐私政策前，任何初始化器都不得执行（§4.3-1）；
 * 高德隐私接口必须最先调用（顺序错了地图白屏，技术文档 §3.2）。
 */
interface SdkInitializer {
    val name: String
    fun initialize()
}

/**
 * 隐私门闩（T1.1.2 核心逻辑）。
 *
 * 验收出口：
 * 1. 首次启动（未同意）→ initAll() 被调用时不执行任何初始化器（返回 false）
 * 2. 同意后（新进程/重启）→ initAll() 按注册顺序执行全部初始化器
 */
class PrivacyGate(
    private val store: PrivacyStore,
    private val initializers: List<SdkInitializer>,
) {
    private val executed = mutableListOf<String>()

    /** 是否已同意隐私政策 */
    fun isAgreed(): Boolean = store.isAgreed()

    /** 用户点了「同意」：落库并立即按序初始化 SDK */
    fun agree() {
        store.setAgreed()
        initAll()
    }

    /**
     * 冷启动时调用：已同意才执行全部初始化器。
     * @return 是否执行了初始化（false = 未同意，App 应停在隐私协议页）
     */
    fun initAll(): Boolean {
        if (!store.isAgreed()) return false
        for (init in initializers) {
            if (init.name !in executed) {
                init.initialize()
                executed += init.name
            }
        }
        return true
    }

    /** 已执行的初始化器名单（日志断言与测试用） */
    fun executedInitializers(): List<String> = executed.toList()
}