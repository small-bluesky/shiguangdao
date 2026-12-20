package com.shiguangdao.app.savelink

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.shiguangdao.app.api.IslandApi
import com.shiguangdao.app.map.MapFocus
import com.shiguangdao.app.recognize.ErrorScreen
import com.shiguangdao.app.recognize.PartialScreen
import com.shiguangdao.app.recognize.PlaceChoice
import com.shiguangdao.app.recognize.RecognitionResultScreen
import com.shiguangdao.app.recognize.RecognizeFlow
import com.shiguangdao.app.recognize.RecognizeUiState
import com.shiguangdao.app.recognize.RecognizingScreen
import com.shiguangdao.app.recognize.SavedScreen
import com.shiguangdao.app.recognize.defaultChoices
import com.shiguangdao.shared.RecognitionSave
import com.shiguangdao.shared.RecognitionSubmit
import com.shiguangdao.shared.SelectedPlace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 存链接全流程：粘贴链接 / 选截图 → 小岛在读 → 勾选存入 → 存好了。
 * initialText：剪贴板或系统分享带入的文字；onSaved(count)：存入几个地点。
 * 识别走自己的服务端（POST /v1/recognitions，每 1.5 秒查一次），App 不直接请求小红书。
 */
@Composable
fun SaveLinkFlow(
    initialText: String?,
    onClose: () -> Unit,
    onSaved: (count: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 宿主只让出了状态栏，底部手势条这里让
    val screen = modifier.navigationBarsPadding()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session by IslandApi.session.collectAsState()

    var text by remember { mutableStateOf(initialText.orEmpty()) }
    var wish by remember { mutableStateOf("") }
    var state by remember { mutableStateOf<RecognizeUiState>(RecognizeUiState.Input) }
    var choices by remember { mutableStateOf<Map<Int, PlaceChoice>>(emptyMap()) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    // 截图识别时补哪一篇（读不全时 partialOf 关联原任务）
    var partialOf by remember { mutableStateOf<Long?>(null) }
    var screenshotMode by remember { mutableStateOf(false) }
    var lastSubmit by remember { mutableStateOf<RecognitionSubmit?>(null) }
    var savedReported by remember { mutableStateOf(false) }

    val wishOrNull = { wish.trim().takeIf { it.isNotEmpty() } }

    fun start(req: RecognitionSubmit) {
        lastSubmit = req
        screenshotMode = req.kind == "screenshot"
        // 链接识别带上整段分享文字（标题在里面）；截图识别不带
        val shareText = if (req.kind == "link") text.trim().takeIf { it.isNotEmpty() } else null
        job?.cancel()
        job = scope.launch {
            RecognizeFlow.run(req, shareText) { s ->
                if (s is RecognizeUiState.Done) choices = defaultChoices(s.result)
                state = s
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(4)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            state = RecognizeUiState.Reading(null, 0)
            screenshotMode = true
            val images = ScreenshotEncoder.encode(context, uris)
            start(RecognitionSubmit(kind = "screenshot", imageCount = images.size, images = images, partialOf = partialOf, wish = wishOrNull()))
        }
    }
    val pickScreenshots = {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    fun finishSaved(count: Int) {
        if (savedReported) return
        savedReported = true
        onSaved(count)
    }

    val close = {
        job?.cancel()
        onClose()
    }
    BackHandler(onBack = close)

    when (val s = state) {
        RecognizeUiState.Input -> SaveLinkScreen(
            text = text,
            onText = { text = it },
            wish = wish,
            onWish = { wish = it },
            onRead = { link ->
                partialOf = null
                start(RecognitionSubmit(kind = "link", shortUrl = link, wish = wishOrNull()))
            },
            onPickScreenshots = {
                partialOf = null
                pickScreenshots()
            },
            onClose = close,
            modifier = screen,
        )
        is RecognizeUiState.Reading -> RecognizingScreen(s.round, screenshotMode, onClose = close, modifier = modifier)
        is RecognizeUiState.Done -> RecognitionResultScreen(
            result = s.result,
            session = session,
            choices = choices,
            onChoice = { i, c -> choices = choices + (i to c) },
            saving = saving,
            saveError = saveError,
            onSave = {
                val selected = choices.filterValues { it.checked }.toSortedMap()
                    .map { (i, c) -> SelectedPlace(placeIndex = i, candidateIndex = c.candidate) }
                saving = true
                saveError = null
                scope.launch {
                    try {
                        val saved = IslandApi.saveRecognition(s.recognitionId, RecognitionSave(selected, wishOrNull()))
                        MapFocus.justSaved = saved.spotIds
                        state = RecognizeUiState.Saved(saved.spotIds.size.takeIf { it > 0 } ?: selected.size)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        saveError = "没存上，再点一下试试"
                    } finally {
                        saving = false
                    }
                }
            },
            onScreenshot = {
                partialOf = s.recognitionId
                pickScreenshots()
            },
            onClose = close,
            modifier = screen,
        )
        is RecognizeUiState.Partial -> PartialScreen(
            onScreenshot = {
                partialOf = s.recognitionId
                pickScreenshots()
            },
            onClose = close,
            modifier = screen,
        )
        is RecognizeUiState.Error -> ErrorScreen(
            message = s.message,
            onRetry = { lastSubmit?.let { start(it) } ?: run { state = RecognizeUiState.Input } },
            onClose = close,
            modifier = screen,
        )
        is RecognizeUiState.Saved -> {
            // 停一下让人看清“存好了”，再交回去
            LaunchedEffect(s) {
                delay(1_800)
                finishSaved(s.count)
            }
            SavedScreen(s.count, onDone = { finishSaved(s.count) }, onClose = { finishSaved(s.count) }, modifier = modifier)
        }
    }
}
