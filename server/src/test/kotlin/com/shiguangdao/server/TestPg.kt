package com.shiguangdao.server

import com.shiguangdao.server.db.Db
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import org.jetbrains.exposed.sql.Database
import java.sql.ResultSet
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.sql.DataSource

/**
 * 测试数据库基础设施：JVM 单例内嵌真实 PostgreSQL（zonky），
 * 每个用例独立 database（互不串扰），建库后执行 db/schema.sql。
 */
object TestPg {
    private val seq = AtomicInteger()
    private val dsByDb = ConcurrentHashMap<Database, DataSource>()

    val pg: EmbeddedPostgres by lazy {
        EmbeddedPostgres.builder()
            .setServerConfig("fsync", "off")
            .setServerConfig("full_page_writes", "off")
            .start()
    }

    fun newDatabase(): Database {
        val name = "t${seq.incrementAndGet()}"
        pg.postgresDatabase.connection.use { conn ->
            conn.createStatement().use { it.execute("""CREATE DATABASE "$name"""") }
        }
        // zonky API：getDatabase(username, databaseName)
        val ds = pg.getDatabase("postgres", name)
        val db = Database.connect(ds)
        dsByDb[db] = ds
        Db.runSchema(db)
        return db
    }

    /** 原生 SQL 查询（information_schema / pg_indexes 等系统表用） */
    fun <T> rawQuery(db: Database, sql: String, extract: (ResultSet) -> T): T {
        val ds = dsByDb[db] ?: error("数据库未由 TestPg 创建")
        return ds.connection.use { conn ->
            conn.createStatement().use { stmt ->
                stmt.executeQuery(sql).use { rs -> extract(rs) }
            }
        }
    }
}