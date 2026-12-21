package com.shiguangdao.server.config

import java.io.File
import java.util.Properties

/**
 * 第三方密钥读取：先读环境变量，没有再读系统属性 sgd.keysFile 指向的 properties 文件
 * （默认 <仓库根>/local.properties）。每次调用都重新读文件，用户中途填 key 不用重启。
 * 密钥只在内存里用，不打印、不写日志。
 */
object Keys {
    const val DASHSCOPE = "DASHSCOPE_API_KEY"
    const val AMAP_WEB = "AMAP_WEB_KEY"

    fun get(name: String): String? {
        System.getenv(name)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        val path = System.getProperty("sgd.keysFile") ?: File(Paths.repoRoot(), "local.properties").path
        val f = File(path)
        if (!f.isFile) return null
        val p = Properties()
        f.reader(Charsets.UTF_8).use { p.load(it) }
        return p.getProperty(name)?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun require(name: String): String =
        get(name) ?: error("缺少密钥 $name（环境变量或 sgd.keysFile 指向的文件）")
}

/** 演示相关路径：仓库根取系统属性 sgd.repoRoot，缺省为当前工作目录 */
object Paths {
    fun repoRoot(): File = File(System.getProperty("sgd.repoRoot") ?: System.getProperty("user.dir"))

    /** 本地工具与缓存目录（不入库）：系统属性 sgd.tools，缺省为仓库根下的 tools */
    fun tools(): File = File(System.getProperty("sgd.tools") ?: File(repoRoot(), "tools").path)

    /** 笔记正文缓存（浏览器读到后写入；tools 不入库） */
    fun xhsCache(): File = File(System.getProperty("sgd.xhsCache") ?: File(tools(), "xhs_cache").path)

    fun seedFile(): File = File(System.getProperty("sgd.seedFile")
        ?: File(repoRoot(), "server/src/main/resources/demo/seed.json").path)

    /** 小红书请求日志（今晚全员共用的 26 次额度） */
    fun xhsLog(): File = File(System.getProperty("sgd.xhsLog")
        ?: File(tools(), "_dl/xhs_requests.log").path)
}
