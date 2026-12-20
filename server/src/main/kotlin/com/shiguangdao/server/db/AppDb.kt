package com.shiguangdao.server.db

import org.jetbrains.exposed.sql.Database

/**
 * 全局数据库句柄：Main 启动时初始化（Db.connect + runSchema），
 * 路由层（auth/MemberGuard、后续业务路由）的事务从这里取。
 * 单数据源（阿里云 RDS），测试用 @BeforeEach 重新赋值。
 */
object AppDb {
    lateinit var instance: Database
}