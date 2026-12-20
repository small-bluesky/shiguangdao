package com.shiguangdao.app.recognize

import com.shiguangdao.app.api.ApiError
import com.shiguangdao.app.api.IslandApi
import com.shiguangdao.shared.RecognitionAccepted
import com.shiguangdao.shared.RecognitionResult
import com.shiguangdao.shared.RecognitionSubmit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable

/**
 * 存链接的识别流程状态：输入 → 小岛在读 → 结果（或读不全）→ 存好了。
 */
sealed interface RecognizeUiState {
    data object Input : RecognizeUiState
    /** 小岛在读：round 是第几轮查询，用来推进三步文案 */
    data class Reading(val recognitionId: Long?, val round: Int) : RecognizeUiState
    data class Done(val recognitionId: Long, val result: RecognitionResult) : RecognizeUiState
    /** 读不全（服务端 failed 或 partial 且没有地点）：给截图补一下的入口 */
    data class Partial(val recognitionId: Long) : RecognizeUiState
    /** 网络或服务端出错 */
    data class Error(val message: String) : RecognizeUiState
    data class Saved(val count: Int) : RecognizeUiState
}

/** 等待页三步文案，随查询轮次推进 */
val POLL_STEPS = listOf(
    "读正文和图片",
    "找出提到的地方",
    "在地图上落点",
)

/** 每 1.5 秒查一次识别结果 */
private const val POLL_INTERVAL_MS = 1_500L

/** 连续几次网络失败才算真失败（模拟器网络偶尔抖一下） */
private const val MAX_POLL_ERRORS = 4

/**
 * 提交体：shared 的 RecognitionSubmit 加上 shareText（复制的整段分享文字）。
 * 小红书风控时服务端读不到正文，靠分享文字里的标题抽地点；shared 契约补上这个字段后换回 RecognitionSubmit。
 */
@Serializable
internal data class RecognitionSubmitBody(
    val kind: String,
    val shortUrl: String? = null,
    val imageCount: Int = 0,
    val partialOf: Long? = null,
    val images: List<String> = emptyList(),
    val wish: String? = null,
    val shareText: String? = null,
)

private suspend fun submit(req: RecognitionSubmit, shareText: String?): RecognitionAccepted =
    IslandApi.post(
        "/v1/recognitions",
        RecognitionSubmitBody(req.kind, req.shortUrl, req.imageCount, req.partialOf, req.images, req.wish, shareText),
    )

object RecognizeFlow {

    /**
     * 提交识别并轮询到 done / failed。
     * 轮询自己服务端的识别结果，不直接碰小红书（服务端负责读笔记）。
     */
    suspend fun run(req: RecognitionSubmit, shareText: String?, onState: (RecognizeUiState) -> Unit) {
        try {
            onState(RecognizeUiState.Reading(null, 0))
            val accepted = submit(req, shareText)
            val id = accepted.recognitionId
            var round = 0
            var errors = 0
            while (true) {
                onState(RecognizeUiState.Reading(id, round))
                delay(POLL_INTERVAL_MS)
                val result = try {
                    IslandApi.recognition(id).also { errors = 0 }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (++errors >= MAX_POLL_ERRORS) throw e
                    null
                }
                round++
                when (result?.status) {
                    "done" -> {
                        onState(
                            if (result.partial && result.places.isEmpty()) RecognizeUiState.Partial(id)
                            else RecognizeUiState.Done(id, result),
                        )
                        return
                    }
                    "failed" -> {
                        onState(RecognizeUiState.Partial(id))
                        return
                    }
                    else -> Unit
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            onState(RecognizeUiState.Error(if (e.status == 429) "今天读得有点多了，明天再来" else "小岛这会儿没反应，过会儿再试吧"))
        } catch (e: Exception) {
            onState(RecognizeUiState.Error("网络不太好，过会儿再试吧"))
        }
    }
}
