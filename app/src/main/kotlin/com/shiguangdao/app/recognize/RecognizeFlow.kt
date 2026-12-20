package com.shiguangdao.app.recognize

import com.shiguangdao.shared.RecognitionSubmit
import kotlinx.coroutines.CancellationException

/**
 * 识别流程状态（T2.3.3）。
 * 提交 → 立即拿 recognition_id → 2 秒间隔轮询 → done 渲染结果 / failed 显示错误文案。
 */
sealed class RecognizeUiState {
    data object Idle : RecognizeUiState()
    data class Submitting(val kind: String) : RecognizeUiState()
    data class Polling(val recognitionId: Long, val step: Int) : RecognizeUiState()
    data class Done(
        val recognitionId: Long,
        val result: com.shiguangdao.shared.RecognitionResult,
    ) : RecognizeUiState()
    data class Saved(val count: Int, val wish: String?) : RecognizeUiState()
    data class Failed(val message: String) : RecognizeUiState()
}

/** 轮询中显示的三步文案（对齐原型：读正文和图片 → 提取 → 高德落点） */
val POLL_STEPS = listOf(
    "读这篇笔记的正文和图片",
    "提取地点、拍法和特色菜",
    "在高德匹配位置",
)

/**
 * 识别流程控制器：从 Compose 里以 LaunchedEffect 驱动。
 * @param api mock 先行；N3 联调换真实实现（结构不变）
 */
class RecognizeFlow(private val api: RecognitionApi) {

    suspend fun run(
        kind: String,
        shortUrl: String?,
        imageCount: Int,
        partialOf: Long? = null,
        onState: (RecognizeUiState) -> Unit,
    ) {
        try {
            onState(RecognizeUiState.Submitting(kind))
            val accepted = api.submit(
                RecognitionSubmit(
                    kind = kind,
                    shortUrl = shortUrl,
                    imageCount = imageCount,
                    partialOf = partialOf,
                ),
            )
            // 提交后立即拿 recognition_id（T2.3.3 验收出口）
            var pollRound = 0
            onState(RecognizeUiState.Polling(accepted.recognitionId, step = 0))
            while (true) {
                val result = api.poll(accepted.recognitionId)
                pollRound++
                when (result.status) {
                    "done" -> {
                        onState(RecognizeUiState.Done(accepted.recognitionId, result))
                        return
                    }
                    "failed" -> {
                        onState(RecognizeUiState.Failed(RecognitionError.LlmTimeout.userMessage))
                        return
                    }
                    else -> {
                        // pending：三步文案随轮询轮次推进
                        onState(
                            RecognizeUiState.Polling(
                                recognitionId = accepted.recognitionId,
                                step = pollRound % POLL_STEPS.size,
                            ),
                        )
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onState(RecognizeUiState.Failed(RecognitionError.Network(e.message ?: "").userMessage))
        }
    }
}