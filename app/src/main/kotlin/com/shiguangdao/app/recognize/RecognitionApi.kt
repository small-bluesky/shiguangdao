package com.shiguangdao.app.recognize

import com.shiguangdao.shared.BestTime
import com.shiguangdao.shared.RecognitionAccepted
import com.shiguangdao.shared.RecognitionPlace
import com.shiguangdao.shared.RecognitionResult
import com.shiguangdao.shared.RecognitionSubmit
import kotlinx.coroutines.delay

/**
 * 识别 API（T2.3.3）：契约对齐 design §2.2.2，mock 与真实实现只换传输层。
 * N3 联调时换 Ktor 客户端实现，结构不变。
 */
interface RecognitionApi {
    /** POST /v1/recognitions → 202 { recognition_id, status } */
    suspend fun submit(request: RecognitionSubmit): RecognitionAccepted

    /** GET /v1/recognitions/{id}，2 秒间隔轮询 */
    suspend fun poll(recognitionId: Long): RecognitionResult
}

/** 识别管线错误（客户端文案映射，design §2.2.1 错误码表） */
sealed class RecognitionError(val userMessage: String) {
    /** LLM_TIMEOUT →「小岛这会儿没反应，稍后再试」，不扣币 */
    data object LlmTimeout : RecognitionError("小岛这会儿没反应，稍后再试")

    /** LIMIT_REACHED →「今日已达上限，明天再来」 */
    data object LimitReached : RecognitionError("今日已达上限，明天再来")

    /** 网络等其他错误 */
    data class Network(val detail: String) : RecognitionError("网络不太好，稍后再试")
}

/**
 * Mock 实现（cooperation §1-4 mock 先行）：
 * submit 立即返回 id；poll 前两次 pending、第三次 done（模拟 6 秒管线）。
 * 结果用原型演示数据（哈尔滨+吉林 10 站，含美食店特色菜与待确认点）。
 *
 * 降级演示（T2.4.8）：粘贴的短链含 "deleted" → 模拟笔记被删/风控，返回 partial=true
 * 且无地点，结果页出「这篇读不全，截图补一下」；补截图（partialOf 关联）正常返回全量。
 */
class MockRecognitionApi : RecognitionApi {

    private var nextId = 1L
    private val pollCounts = mutableMapOf<Long, Int>()
    private val partialIds = mutableSetOf<Long>()

    override suspend fun submit(request: RecognitionSubmit): RecognitionAccepted {
        delay(300) // 模拟网络往返
        val id = nextId++
        val isPartial = request.shortUrl?.contains("deleted", ignoreCase = true) == true
        if (isPartial) partialIds += id
        return RecognitionAccepted(recognitionId = id)
    }

    override suspend fun poll(recognitionId: Long): RecognitionResult {
        delay(2000) // 轮询间隔
        val count = pollCounts.merge(recognitionId, 1, Int::plus) ?: 1
        return if (count < POLLS_TO_DONE) {
            RecognitionResult(status = "pending")
        } else if (recognitionId in partialIds) {
            // 读不到：partial=true，作者/发布时间置空、无地点（design §2.2.2）
            RecognitionResult(status = "done", partial = true)
        } else {
            RecognitionResult(
                status = "done",
                title = "哈尔滨+吉林｜雾凇季吃喝玩乐 10 站",
                author = "冰城小周",
                publishedOn = "2026-12",
                places = MOCK_PLACES,
                cities = listOf("哈尔滨", "吉林"),
            )
        }
    }

    private companion object {
        const val POLLS_TO_DONE = 3
    }
}

private val MOCK_PLACES = listOf(
    RecognitionPlace("冰雪大世界", "哈尔滨", "景区", how = "主塔正面，16:30 亮灯后拍。", bestTime = BestTime(listOf(12, 1, 2), "傍晚", "雪")),
    RecognitionPlace("圣索菲亚大教堂", "哈尔滨", "景区", how = "广场正面拍全景。", tag = "partner"),
    RecognitionPlace("中央大街", "哈尔滨", "街区", how = "面包石路面，傍晚灯亮后拍。", tag = "mine"),
    RecognitionPlace("老道外 中华巴洛克", "哈尔滨", "街区", how = "靖宇街一带，拍灰黄色老楼立面。"),
    RecognitionPlace("防洪纪念塔", "哈尔滨", "景区", how = "江边广场，塔和江面冰雪同框。"),
    RecognitionPlace("松花江 冰面", "哈尔滨", "玩", how = "冰面上的雪圈、冰滑梯。", status = "pending", candidates = listOf("松花江冰雪嘉年华 · 道里区江面", "斯大林公园段江面 · 道里区")),
    RecognitionPlace("马迭尔冷饮厅", "哈尔滨", "美食", dish = "马迭尔冰棍、俄式酸奶", how = "中央大街中段，冰棍现打。"),
    RecognitionPlace("老昌春饼", "哈尔滨", "美食", dish = "春饼、熏肉、酸辣汤", how = "饭点排队，翻台快。"),
    RecognitionPlace("北山公园", "吉林", "景区", how = "市区北山，雪后拍古建。", tag = "partner"),
    RecognitionPlace("雾凇岛", "吉林", "景区", how = "清晨雾气最重时拍雾凇。", bestTime = BestTime(listOf(12, 1, 2), "上午", "雾凇"), tag = "both"),
)