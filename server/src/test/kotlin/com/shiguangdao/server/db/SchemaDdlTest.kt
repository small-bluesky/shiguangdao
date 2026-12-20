package com.shiguangdao.server.db

import com.shiguangdao.server.TestPg
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * T2.1.1 验收出口（tasks.md）：
 * 1) 本地（内嵌）PostgreSQL 执行 schema.sql 成功；
 * 2) 唯一约束与索引逐项核对齐备；
 * 3) member 并发插入同人第二空间被唯一约束拒绝（用例验证）。
 */
class SchemaDdlTest {

    private val expectedTables = setOf(
        "user", "space", "member", "invite", "source", "spot", "spot_want",
        "trip", "trip_stop", "trip_skip", "memory", "archive_answer",
        "coin_order", "coin_ledger", "reminder", "usage_log", "setting", "change_log",
    )

    @Test
    fun `schema 执行成功且 18 张表全部建成`() {
        val db = TestPg.newDatabase()
        val tables = TestPg.rawQuery(db, """
            SELECT table_name FROM information_schema.tables
            WHERE table_schema = 'public' AND table_type = 'BASE TABLE'
        """) { rs ->
            val out = mutableSetOf<String>()
            while (rs.next()) out += rs.getString(1)
            out
        }
        assertEquals(expectedTables, tables)
    }

    @Test
    fun `schema 可重复执行（幂等）`() {
        val db = TestPg.newDatabase()
        Db.runSchema(db) // 第二次执行不抛异常
        Db.runSchema(db) // 第三次执行也不抛
    }

    @Test
    fun `唯一约束与索引逐项核对齐备`() {
        val db = TestPg.newDatabase()
        val indexes = TestPg.rawQuery(db, """
            SELECT indexname FROM pg_indexes WHERE schemaname = 'public'
        """) { rs ->
            val out = mutableSetOf<String>()
            while (rs.next()) out += rs.getString(1)
            out
        }
        // 一人一空间：部分唯一索引（member.left_at IS NULL 时 user_id 唯一）
        assertTrue("uk_member_active_space" in indexes, "缺一人一空间唯一索引")
        // 变更日志空间内 cursor 唯一（增量同步）
        assertTrue("uk_change_log_space_cursor" in indexes, "缺 change_log cursor 唯一索引")
        // 点位城市聚合查询索引
        assertTrue("idx_spot_space_city" in indexes, "缺 spot(space_id, city_adcode) 索引")
        // 旅行币幂等键唯一约束（PG 自动命名的唯一索引）
        assertTrue("coin_ledger_idem_key_key" in indexes, "缺 coin_ledger.idem_key 唯一约束")
        // user.phone_hash 唯一（手机号仅存哈希，一个手机号一个账号）
        assertTrue("user_phone_hash_key" in indexes, "缺 user.phone_hash 唯一约束")
    }

    @Test
    fun `顺序插入同人第二空间被唯一约束拒绝`() {
        val db = TestPg.newDatabase()
        val (uid, space1, space2) = transaction(db) {
            Triple(
                Users.insert { it[phoneHash] = "hash-a" } get Users.id,
                Spaces.insert {} get Spaces.id,
                Spaces.insert {} get Spaces.id,
            )
        }
        transaction(db) {
            Members.insert {
                it[spaceId] = space1
                it[Members.userId] = uid
                it[displayName] = "耿耿"
            }
        }
        // 第二个空间插入同一人 → 部分唯一索引拒绝
        val ex = assertFailsWith<Exception> {
            transaction(db) {
                Members.insert {
                    it[spaceId] = space2
                    it[Members.userId] = uid
                    it[displayName] = "耿耿"
                }
            }
        }
        assertTrue(ex.cause?.message?.contains("uk_member_active_space") == true, "应被唯一索引拒绝: $ex")
    }

    @Test
    fun `并发插入同人第二空间恰好只有一个成功`() {
        val db = TestPg.newDatabase()
        val uid = transaction(db) { Users.insert { it[phoneHash] = "hash-b" } get Users.id }
        val spaces = transaction(db) {
            List(2) { Spaces.insert {} get Spaces.id }
        }
        val ready = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        val results = (0..1).map { i ->
            pool.submit<Pair<Boolean, Long?>> {
                ready.await()
                runCatching {
                    transaction(db) {
                        Members.insert {
                            it[spaceId] = spaces[i]
                            it[Members.userId] = uid
                            it[displayName] = "成员$i"
                        } get Members.userId
                    }
                }.let { it.isSuccess to it.getOrNull() }
            }
        }
        ready.countDown()
        pool.shutdown()
        pool.awaitTermination(30, TimeUnit.SECONDS)

        // 两个并发插入恰好一个成功（验收出口：并发插入同人第二空间被唯一约束拒绝）
        assertEquals(1, results.count { it.get().first })
        val activeCount = transaction(db) {
            Members.selectAll().where { (Members.userId eq uid) and Members.leftAt.isNull() }.count()
        }
        assertEquals(1L, activeCount)
    }

    @Test
    fun `left_at 落定后同人可加入新空间（解绑后重建语义）`() {
        val db = TestPg.newDatabase()
        val (uid, space1, space2) = transaction(db) {
            Triple(
                Users.insert { it[phoneHash] = "hash-c" } get Users.id,
                Spaces.insert {} get Spaces.id,
                Spaces.insert {} get Spaces.id,
            )
        }
        transaction(db) {
            Members.insert {
                it[spaceId] = space1
                it[Members.userId] = uid
                it[displayName] = "余淮"
            }
            // 解绑：离开旧空间（joined_at 是库端默认值，此处直接写 left_at）
            Members.update({ Members.userId eq uid }) { it[leftAt] = java.time.OffsetDateTime.now() }
        }
        // 离开旧空间后可以加入新空间
        transaction(db) {
            Members.insert {
                it[spaceId] = space2
                it[Members.userId] = uid
                it[displayName] = "余淮"
            }
        }
        val active = transaction(db) {
            Members.selectAll().where { (Members.userId eq uid) and Members.leftAt.isNull() }.toList()
        }
        assertEquals(1, active.size)
        assertEquals(space2, active[0][Members.spaceId])
    }
}