package com.shiguangdao.shared

import kotlinx.serialization.Serializable

/**
 * 识别接口契约（design §2.2.2 (2)，两端共用同一份定义）。
 * mock 与真实实现只换传输层，结构不变（cooperation §1-4）。
 */

/** POST /v1/recognitions 请求 */
@Serializable
data class RecognitionSubmit(
    val kind: String, // "link" | "screenshot"
    val shortUrl: String? = null,
    val imageCount: Int = 0,
    val partialOf: Long? = null, // 降级补截图关联原任务
    val images: List<String> = emptyList(), // 截图识别：base64 JPEG，最多 4 张，长边压到 1280 以内
    val wish: String? = null, // 存链接时的一句留言（F1-R16）
    val shareText: String? = null, // 复制的整段分享文字（标题 + 正文开头），读不到正文时靠它抽地点
)

/** POST /v1/recognitions 响应（202） */
@Serializable
data class RecognitionAccepted(
    val recognitionId: Long,
    val status: String = "pending",
)

/** GET /v1/recognitions/{id} 的单个地点 */
@Serializable
data class RecognitionPlace(
    val name: String,
    val city: String? = null,
    val kind: String, // 机位|街区|景区|美食|玩
    val dish: String? = null,
    val how: String? = null,
    val bestTime: BestTime? = null,
    val status: String = "confirmed", // confirmed | pending
    val candidates: List<String> = emptyList(),
    val tag: String = "new", // new | mine | partner | both
)

/** GET /v1/recognitions/{id} 响应 */
@Serializable
data class RecognitionResult(
    val status: String, // pending | done | failed
    val partial: Boolean = false,
    val title: String? = null,
    val author: String? = null,
    val publishedOn: String? = null,
    val places: List<RecognitionPlace> = emptyList(),
    val cities: List<String> = emptyList(),
)

/** POST /v1/recognitions/{id}/save 请求 */
@Serializable
data class RecognitionSave(
    val selected: List<SelectedPlace>,
    val wish: String? = null,
)

@Serializable
data class SelectedPlace(
    val placeIndex: Int,
    val candidateIndex: Int? = null,
)

/** POST /v1/recognitions/{id}/save 响应 */
@Serializable
data class RecognitionSaved(
    val spotIds: List<Long> = emptyList(),
    val memoryId: Long? = null,
)