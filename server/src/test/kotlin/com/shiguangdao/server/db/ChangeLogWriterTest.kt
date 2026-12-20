package com.shiguangdao.server.db

import com.shiguangdao.server.TestPg
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * T2.1.2 验收出口（tasks.md）：
 * 1) 任一存点事务提交后 change_log 有一行且 cursor 递增；
 * 2) 事务回滚时日志不残留（用例验证）。
 * 另覆盖：并发写 cursor 单调连续不重复；事务外调用被拒绝。
 */
class ChangeLogWriterTest {

    private fun newFixture(): Pair<org.jetbrains.exposed.sql.Database, Long> {
        val db = TestPg.newDatabase()
        val spaceId = transaction(db) { Spaces.insert {} get Spaces.id }
        return db to spaceId
    }

    private fun insertSpot(db: org.jetbrains.exposed.sql.Database, spaceId: Long): Long =
        transaction(db) {
            Spots.insert {
                it[Spots.spaceId] = spaceId
                it[cityAdcode] = 370200
                it[name] = "太平角"
                it[kind] = "机位"
                it[status] = "confirmed"
            } get Spots.id
        }

    @Test
    fun `存点事务提交后 change_log 一行且 cursor 递增`() {
        val (db, spaceId) = newFixture()
        // 第一次存点：业务写 + 同事务写变更日志
        transaction(db) {
            val spotId = Spots.insert {
                it[Spots.spaceId] = spaceId
                it[cityAdcode] = 370200
                it[name] = "太平角"
                it[kind] = "机位"
                it[status] = "confirmed"
            } get Spots.id
            ChangeLogWriter.record(spaceId, ChangeLogWriter.Entity.SPOT, spotId, payloadJson = """{"name":"太平角"}""")
        }
        // 第二次存点
        transaction(db) {
            val spotId = Spots.insert {
                it[Spots.spaceId] = spaceId
                it[cityAdcode] = 370200
                it[name] = "八大关"
                it[kind] = "街区"
                it[status] = "confirmed"
            } get Spots.id
            ChangeLogWriter.record(spaceId, ChangeLogWriter.Entity.SPOT, spotId, payloadJson = """{"name":"八大关"}""")
        }

        val rows = transaction(db) {
            ChangeLogs.selectAll().orderBy(ChangeLogs.cursor).toList()
        }
        assertEquals(2, rows.size)
        assertEquals(1L, rows[0][ChangeLogs.cursor])
        assertEquals(2L, rows[1][ChangeLogs.cursor])
        assertEquals("spot", rows[0][ChangeLogs.entity])
        assertEquals("upsert", rows[0][ChangeLogs.op])
    }

    @Test
    fun `事务回滚时日志不残留`() {
        val (db, spaceId) = newFixture()
        // 业务写 + 变更日志后强制回滚（模拟事务失败）
        runCatching {
            transaction(db) {
                val spotId = Spots.insert {
                    it[Spots.spaceId] = spaceId
                    it[cityAdcode] = 370200
                    it[name] = "回滚点"
                    it[kind] = "机位"
                    it[status] = "confirmed"
                } get Spots.id
                ChangeLogWriter.record(spaceId, ChangeLogWriter.Entity.SPOT, spotId)
                error("强制回滚")
            }
        }
        val logCount = transaction(db) { ChangeLogs.selectAll().count() }
        val spotCount = transaction(db) { Spots.selectAll().count() }
        assertEquals(0L, logCount, "回滚后变更日志不残留")
        assertEquals(0L, spotCount, "回滚后业务写不残留")
    }

    @Test
    fun `并发写 cursor 单调连续不重复`() {
        val (db, spaceId) = newFixture()
        val threads = 8
        val ready = CountDownLatch(1)
        val done = CountDownLatch(threads)
        repeat(threads) { i ->
            Thread {
                ready.await()
                runCatching {
                    transaction(db) {
                        val spotId = Spots.insert {
                            it[Spots.spaceId] = spaceId
                            it[cityAdcode] = 370200
                            it[name] = "并发点$i"
                            it[kind] = "机位"
                            it[status] = "confirmed"
                        } get Spots.id
                        ChangeLogWriter.record(spaceId, ChangeLogWriter.Entity.SPOT, spotId)
                    }
                }
                done.countDown()
            }.start()
        }
        ready.countDown()
        assertTrue(done.await(60, TimeUnit.SECONDS), "并发写入未在时限内完成")

        val cursors = transaction(db) {
            ChangeLogs.selectAll().orderBy(ChangeLogs.cursor).map { it[ChangeLogs.cursor] }
        }
        assertEquals(threads, cursors.size, "并发写全部落库")
        assertEquals((1L..threads).toList(), cursors, "cursor 单调连续无重复")
    }

    @Test
    fun `事务外调用被拒绝（防止日志与业务写脱钩）`() {
        val (db, spaceId) = newFixture()
        // 不开事务直接调用 → 拒绝
        assertFailsWith<IllegalStateException> {
            ChangeLogWriter.record(spaceId, ChangeLogWriter.Entity.SPOT, 1L)
        }
    }

    private fun assertTrue(cond: Boolean, msg: String = "") {
        kotlin.test.assertTrue(cond, msg)
    }
}