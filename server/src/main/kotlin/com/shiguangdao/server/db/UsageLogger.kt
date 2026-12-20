package com.shiguangdao.server.db

import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.transactions.TransactionManager
import org.jetbrains.exposed.sql.transactions.transaction

/**
 * 用量记录（usage_log，§4.4-3 / 技术文档 §10.1）：每个花钱请求写一行。
 * 不记用户输入正文与存档回答（技术文档 §11.2）——只记计数与耗时。
 */
object UsageLogger {

    /** 读笔记页面耗时（T2.4.1 验收出口：读页面耗时记入 usage_log） */
    const val ACTION_READ_NOTE_PAGE = "read_note_page"

    /**
     * 记一行用量。计数字段按需传入（识别请求：llm_in/llm_out/ocr_pages/amap_search/ms）。
     * 可在事务内调用（复用当前事务），也可独立调用（自开事务）。
     */
    fun record(
        db: Database,
        spaceId: Long?,
        action: String,
        llmIn: Int? = null,
        llmOut: Int? = null,
        ocrPages: Int? = null,
        amapSearch: Int? = null,
        amapDistance: Int? = null,
        weather: Int? = null,
        ms: Long? = null,
    ) {
        val write: () -> Unit = {
            UsageLogs.insert {
                it[UsageLogs.spaceId] = spaceId
                it[UsageLogs.action] = action
                it[UsageLogs.llmIn] = llmIn
                it[UsageLogs.llmOut] = llmOut
                it[UsageLogs.ocrPages] = ocrPages
                it[UsageLogs.amapSearch] = amapSearch
                it[UsageLogs.amapDistance] = amapDistance
                it[UsageLogs.weather] = weather
                it[UsageLogs.ms] = ms?.toInt()
            }
        }
        if (TransactionManager.currentOrNull() != null) write() else transaction(db) { write() }
    }
}