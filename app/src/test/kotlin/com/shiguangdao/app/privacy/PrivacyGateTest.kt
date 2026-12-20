package com.shiguangdao.app.privacy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 记录调用顺序的假初始化器 */
private class FakeInitializer(val name_: String) : SdkInitializer {
    override val name: String = name_
    val calls = mutableListOf<Int>()
    override fun initialize() { calls += calls.size }
}

/**
 * T1.1.2 验收出口（PrivacyGate 纯逻辑部分）：
 * 1. 首次启动不同意 → initAll() 不执行任何初始化器
 * 2. 同意后重启（新实例、同一 store）→ initAll() 按序执行全部初始化器
 * 3. 重复 initAll 不重复执行（幂等）
 */
class PrivacyGateTest {

    @Test
    fun `未同意时 initAll 不执行任何初始化器`() {
        val amap = FakeInitializer("amap-privacy")
        val push = FakeInitializer("push")
        val gate = PrivacyGate(InMemoryPrivacyStore(), listOf(amap, push))

        val executed = gate.initAll()

        assertFalse(executed)
        assertTrue(amap.calls.isEmpty(), "高德初始化器不应被调用")
        assertTrue(push.calls.isEmpty(), "推送初始化器不应被调用")
        assertTrue(gate.executedInitializers().isEmpty())
    }

    @Test
    fun `同意后立即按序执行全部初始化器`() {
        val amap = FakeInitializer("amap-privacy")
        val push = FakeInitializer("push")
        val gate = PrivacyGate(InMemoryPrivacyStore(), listOf(amap, push))

        gate.agree()

        assertEquals(listOf("amap-privacy", "push"), gate.executedInitializers())
        assertEquals(1, amap.calls.size)
        assertEquals(1, push.calls.size)
    }

    @Test
    fun `同意后重启 新实例冷启动也执行初始化`() {
        val store = InMemoryPrivacyStore()
        val first = PrivacyGate(store, listOf(FakeInitializer("amap-privacy")))
        first.agree()

        // 模拟重启：同一存储、全新 gate 与初始化器
        val amap = FakeInitializer("amap-privacy")
        val rebooted = PrivacyGate(store, listOf(amap))
        val executed = rebooted.initAll()

        assertTrue(executed)
        assertEquals(1, amap.calls.size)
    }

    @Test
    fun `重复 initAll 不重复执行`() {
        val amap = FakeInitializer("amap-privacy")
        val gate = PrivacyGate(InMemoryPrivacyStore(), listOf(amap))
        gate.agree()

        gate.initAll()
        gate.initAll()

        assertEquals(1, amap.calls.size)
    }

    @Test
    fun `isAgreed 反映存储状态`() {
        val store = InMemoryPrivacyStore()
        val gate = PrivacyGate(store, emptyList())
        assertFalse(gate.isAgreed())
        gate.agree()
        assertTrue(gate.isAgreed())
    }
}