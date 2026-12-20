package com.shiguangdao.server.db

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.transactions.transaction
import java.sql.Connection

/**
 * 数据库连接与建表（T2.1.1）。
 * 生产/联调通过环境变量注入：DB_URL、DB_USER、DB_PASSWORD（阿里云 RDS 华北 2）。
 * 建表走 db/schema.sql（幂等），结构唯一事实源是 schema.sql。
 */
object Db {

    fun envUrl(): String = System.getenv("DB_URL")
        ?: "jdbc:postgresql://localhost:5432/shiguangdao"

    fun envUser(): String = System.getenv("DB_USER") ?: "postgres"

    fun envPassword(): String = System.getenv("DB_PASSWORD") ?: "postgres"

    fun hikari(
        url: String = envUrl(),
        dbUser: String = envUser(),
        dbPassword: String = envPassword(),
    ): HikariDataSource =
        HikariDataSource(
            HikariConfig().apply {
                jdbcUrl = url
                username = dbUser
                password = dbPassword
                maximumPoolSize = 10
                isAutoCommit = false
                // READ_COMMITTED：扣币串行（space 行锁）后重放检查能看到并发已提交的幂等行
                transactionIsolation = "TRANSACTION_READ_COMMITTED"
            }
        )

    /** 连接 Exposed（每个数据源只 connect 一次） */
    fun connect(dataSource: HikariDataSource): Database =
        Database.connect(dataSource)

    /**
     * 执行 db/schema.sql（幂等，可重复调用）。
     * 简单解析：去掉 `--` 行注释，按分号切分逐句执行。
     */
    fun runSchema(database: Database) {
        val sql = database::class.java.classLoader.getResourceAsStream("db/schema.sql")
            ?.bufferedReader(Charsets.UTF_8)?.readText()
            ?: error("db/schema.sql 未找到")
        val statements = sql.lineSequence()
            .map { line -> line.substringBefore("--").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
            .split(";")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        transaction(Connection.TRANSACTION_READ_COMMITTED, db = database) {
            exec("SET TIME ZONE 'UTC'")
            statements.forEach { stmt -> exec(stmt) }
        }
    }
}