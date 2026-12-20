package com.shiguangdao.server.demo

import com.shiguangdao.shared.BestTime
import kotlinx.serialization.Serializable

/** seed.json：只放抽出来的地点和来源标题，不放笔记原文 */
@Serializable
data class Seed(
    val generatedAt: String,
    val sources: List<SeedSource>,
    val memories: List<SeedMemory>,
    val trips: List<SeedTrip>,
)

@Serializable
data class SeedPoi(val id: String, val name: String, val lng: Double, val lat: Double, val cityAdcode: Int, val city: String)

@Serializable
data class SeedPlace(
    val name: String, val kind: String, val dish: String? = null, val how: String? = null,
    val bestTime: BestTime? = null, val status: String, val poi: SeedPoi, val candidates: List<SeedPoi> = emptyList(),
)

@Serializable
data class SeedSource(
    val row: Int, val shortUrl: String, val title: String?, val author: String?, val wish: String?,
    val savedBy: String, val savedAt: String, val imageCount: Int, val places: List<SeedPlace>,
)

@Serializable
data class SeedMemory(val who: String, val kind: String, val value: String?, val text: String, val sourceRow: Int, val recordedAt: String)

@Serializable
data class SeedStop(val day: Int, val seq: Int, val poiId: String, val arrive: String, val leave: String, val mode: String, val steps: Int)

@Serializable
data class SeedSkip(val poiId: String, val reason: String)

@Serializable
data class SeedTrip(
    val cityAdcode: Int, val startDate: String, val days: Int, val pace: String, val status: String, val createdBy: String,
    val stops: List<SeedStop>, val skips: List<SeedSkip> = emptyList(),
)
