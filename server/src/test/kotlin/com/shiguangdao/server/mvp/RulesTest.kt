package com.shiguangdao.server.mvp

import com.shiguangdao.shared.MemoryKind
import com.shiguangdao.shared.Pace
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

/** 记忆 → 排程参数的规则（存档两问 + 旅途中的节奏记忆） */
class RulesTest {
    private val cap = MemFact(2, MemoryKind.STEP_CAP, "9000")
    private val start = MemFact(3, MemoryKind.START_TIME, "10:00")
    private val easy = MemFact(4, MemoryKind.OTHER, "EASY")

    @Test
    fun 存档两条记忆都用上() {
        val p = Rules.memoryParams(listOf(cap, start), Pace.NORMAL)
        assertEquals(9000, p.stepCap)
        assertEquals(600, p.dayStartMinutes)
        assertEquals(listOf(2L, 3L), p.usedIds)
        assertNull(p.pace)
    }

    @Test
    fun 删掉的记忆不再影响排程() {
        // 删除后读库只拿得到剩下的记忆：步数上限回到默认，usedIds 不再有这条
        val before = Rules.memoryParams(listOf(cap, start), Pace.NORMAL)
        val after = Rules.memoryParams(listOf(start), Pace.NORMAL)
        assertEquals(9000, before.stepCap)
        assertNull(after.stepCap)
        assertEquals(listOf(3L), after.usedIds)
    }

    @Test
    fun 节奏记忆把正常档降到轻松档() {
        val p = Rules.memoryParams(listOf(cap, start, easy), Pace.NORMAL)
        assertEquals(Pace.EASY, p.pace)
        assertEquals(listOf(2L, 3L, 4L), p.usedIds)
        assertNull(Rules.memoryParams(listOf(easy), Pace.EASY).pace)
    }

    @Test
    fun 比默认还松的记忆不算用上() {
        val p = Rules.memoryParams(listOf(MemFact(5, MemoryKind.STEP_CAP, "30000"), MemFact(6, MemoryKind.START_TIME, "08:00")), Pace.NORMAL)
        assertNull(p.stepCap)
        assertNull(p.dayStartMinutes)
        assertEquals(emptyList(), p.usedIds)
    }

    @Test
    fun 步数上限按本趟最多一天的八成取整到千() {
        assertEquals(9000, Rules.stepCapFromTrip(12289))
        assertEquals(1000, Rules.stepCapFromTrip(500))
    }

    @Test
    fun 起床时间从回答里取() {
        assertEquals("10:00", Rules.startTimeFrom("早上起不来，第一站别太早"))
    }
}
