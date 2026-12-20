package com.shiguangdao.server.mvp

import java.sql.Connection
import java.sql.ResultSet
import javax.sql.DataSource

/** 极简 JDBC 帮手（MVP 演示接口用；参数一律走 PreparedStatement） */
class Sql(private val ds: DataSource) {

    fun <T> tx(block: (Connection) -> T): T = ds.connection.use { c ->
        c.autoCommit = false
        try {
            val r = block(c); c.commit(); r
        } catch (e: Throwable) {
            c.rollback(); throw e
        }
    }

    fun <T> query(sql: String, vararg p: Any?, map: (ResultSet) -> T): List<T> = tx { c -> c.query(sql, *p, map = map) }
    fun exec(sql: String, vararg p: Any?): Int = tx { c -> c.exec(sql, *p) }
    fun insertId(sql: String, vararg p: Any?): Long = tx { c -> c.insertId(sql, *p) }
}

fun <T> Connection.query(sql: String, vararg p: Any?, map: (ResultSet) -> T): List<T> =
    prepareStatement(sql).use { st ->
        p.forEachIndexed { i, v -> st.setObject(i + 1, v) }
        st.executeQuery().use { rs -> buildList { while (rs.next()) add(map(rs)) } }
    }

fun Connection.exec(sql: String, vararg p: Any?): Int =
    prepareStatement(sql).use { st ->
        p.forEachIndexed { i, v -> st.setObject(i + 1, v) }
        st.executeUpdate()
    }

/** INSERT ... RETURNING id */
fun Connection.insertId(sql: String, vararg p: Any?): Long =
    prepareStatement("$sql RETURNING id").use { st ->
        p.forEachIndexed { i, v -> st.setObject(i + 1, v) }
        st.executeQuery().use { rs -> rs.next(); rs.getLong(1) }
    }

fun ResultSet.longOrNull(col: String): Long? = getLong(col).let { if (wasNull()) null else it }
fun ResultSet.doubleOrNull(col: String): Double? = getDouble(col).let { if (wasNull()) null else it }
