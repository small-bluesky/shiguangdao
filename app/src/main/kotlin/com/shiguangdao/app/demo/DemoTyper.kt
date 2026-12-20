package com.shiguangdao.app.demo

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/** 录演示用：adb 广播把中文逐字打进当前聚焦的输入框（接收器只在 debug 包注册） */
object DemoTyper {
    private val _text = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val text: SharedFlow<String> = _text
    fun type(s: String) { _text.tryEmit(s) }
}
