package com.shiguangdao.server.db

import org.jetbrains.exposed.sql.Column
import org.jetbrains.exposed.sql.ColumnType
import org.jetbrains.exposed.sql.Table
import org.postgresql.util.PGobject

/**
 * PostgreSQL JSONB 列类型（Exposed 自定义列，T2.1.1）。
 * DDL（db/schema.sql）中 best_time/candidates/facts/payload 均为 JSONB，
 * 代码侧统一按 JSON 字符串读写，序列化由调用方用 kotlinx.serialization 完成。
 */
class JsonbColumnType : ColumnType<String>() {
    override fun sqlType(): String = "JSONB"

    override fun valueFromDB(value: Any): String = when (value) {
        is PGobject -> value.value ?: ""
        is String -> value
        else -> value.toString()
    }

    override fun valueToDB(value: String?): Any? = when (value) {
        null -> null
        is String -> PGobject().apply {
            type = "jsonb"
            this.value = value
        }
        else -> value
    }
}

/** 提供注册 JSONB 列的基类（Exposed 的 registerColumn 是 protected，只能这样暴露） */
abstract class IslandTable(name: String) : Table(name) {
    fun jsonb(name: String): Column<String> = registerColumn(name, JsonbColumnType())
}