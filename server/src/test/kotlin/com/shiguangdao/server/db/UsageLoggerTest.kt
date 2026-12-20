package com.shiguangdao.server.db

import com.shiguangdao.server.TestPg
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

/**
 * T2.4.1 验收出口：读页面耗时记入 usage_log（§4.4-3）。
 */
class UsageLoggerTest {

    @Test
    fun `读页面耗时记入 usage_log 一行`() {
        val db: Database = TestPg.newDatabase()
        val spaceId = transaction(db) { Spaces.insert {} get Spaces.id }
        UsageLogger.record(db, spaceId = spaceId, action = UsageLogger.ACTION_READ_NOTE_PAGE, ms = 850L)
        val rows = transaction(db) { UsageLogs.selectAll().toList() }
        assertEquals(1, rows.size)
        assertEquals("read_note_page", rows[0][UsageLogs.action])
        assertEquals(spaceId, rows[0][UsageLogs.spaceId])
        assertEquals(850, rows[0][UsageLogs.ms])
    }

    @Test
    fun `事务内调用复用当前事务`() {
        val db: Database = TestPg.newDatabase()
        transaction(db) {
            UsageLogger.record(db, spaceId = null, action = "recognition", llmIn = 100, llmOut = 200, ms = 1200L)
        }
        val rows = transaction(db) { UsageLogs.selectAll().toList() }
        assertEquals(1, rows.size)
        assertEquals(100, rows[0][UsageLogs.llmIn])
        assertEquals(200, rows[0][UsageLogs.llmOut])
        assertTrue(rows[0][UsageLogs.spaceId] == null)
    }
}