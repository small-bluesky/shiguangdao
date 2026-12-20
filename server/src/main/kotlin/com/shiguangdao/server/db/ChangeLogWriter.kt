package com.shiguangdao.server.db

import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.greater
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.TransactionManager

/**
 * 变更日志统一写入（T2.1.2，design §2.1.3.5）。
 *
 * 服务端所有写操作（存点、行程版本、记忆、去过状态、余额）必须在**同一个数据库事务内**
 * 调用 [record]，实现「双人空间增量同步」：客户端带 cursor 调 GET /v1/spaces/current/sync
 * 拉取之后的全部变更（T2.2.5 消费）。
 *
 * cursor 语义：空间内单调递增；并发由 uk_change_log_space_cursor 唯一索引兜底 + 有限重试。
 * 若调用时不在事务内，直接抛出 IllegalStateException（防止日志与业务写脱钩）。
 */
object ChangeLogWriter {

    /** 变更实体（design §2.2.2 同步接口的 entity 枚举） */
    enum class Entity { SPOT, TRIP, MEMORY, COIN, REMINDER }

    /** 变更操作 */
    enum class Op { UPSERT, DELETE }

    private const val MAX_RETRY = 8

    /**
     * 在当前事务内写一条变更日志。
     * @param spaceId 空间
     * @param entity 实体类型
     * @param entityId 实体 ID
     * @param op upsert / delete
     * @param payloadJson 实体快照 JSON（kotlinx.serialization 序列化后传入）
     */
    fun record(spaceId: Long, entity: Entity, entityId: Long, op: Op = Op.UPSERT, payloadJson: String? = null) {
        check(TransactionManager.currentOrNull() != null) {
            "ChangeLogWriter.record 必须在业务写操作的同一事务内调用（design §2.1.3.5）"
        }
        var attempt = 0
        while (true) {
            attempt++
            val next = nextCursor(spaceId)
            try {
                ChangeLogs.insert {
                    it[ChangeLogs.spaceId] = spaceId
                    it[cursor] = next
                    it[ChangeLogs.entity] = entity.name.lowercase()
                    it[ChangeLogs.entityId] = entityId
                    it[ChangeLogs.op] = op.name.lowercase()
                    it[payload] = payloadJson
                }
                return
            } catch (e: org.postgresql.util.PSQLException) {
                // 23505 = unique_violation：并发取到同一 cursor，唯一索引兜底后重试
                if (e.sqlState == "23505" && attempt < MAX_RETRY) continue
                throw e
            }
        }
    }

    /** 空间内下一个 cursor：锁住最后一行（行存在时），取 max+1；首行无锁，靠唯一索引兜底 */
    private fun nextCursor(spaceId: Long): Long {
        val last = ChangeLogs.selectAll()
            .where { ChangeLogs.spaceId eq spaceId }
            .orderBy(ChangeLogs.cursor to org.jetbrains.exposed.sql.SortOrder.DESC)
            .limit(1)
            .forUpdate()
            .firstOrNull()
        return (last?.get(ChangeLogs.cursor) ?: 0L) + 1L
    }

    /** 供同步服务（T2.2.5）预留：拉取 cursor 之后的全部变更 */
    fun changesAfter(spaceId: Long, cursor: Long): List<Pair<Long, String>> =
        ChangeLogs.selectAll()
            .where { (ChangeLogs.spaceId eq spaceId) and (ChangeLogs.cursor greater cursor) }
            .orderBy(ChangeLogs.cursor to org.jetbrains.exposed.sql.SortOrder.ASC)
            .map { it[ChangeLogs.cursor] to it[ChangeLogs.entity] }
}