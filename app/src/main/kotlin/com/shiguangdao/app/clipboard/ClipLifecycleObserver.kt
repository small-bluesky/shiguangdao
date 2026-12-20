package com.shiguangdao.app.clipboard

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import java.util.concurrent.atomic.AtomicReference

/**
 * 前台生命周期观察器（T2.5.1 接线，技术文档 §3.3）。
 * ON_START 时读一次剪贴板；命中且首次出现时更新提示条状态，由 UI 层观察渲染。
 */
class ClipLifecycleObserver(
    private val observer: ClipboardObserver,
    private val onHint: (String) -> Unit,
) : DefaultLifecycleObserver {

    override fun onStart(owner: LifecycleOwner) {
        val link = observer.onForeground() ?: return
        onHint(link)
    }

    companion object {
        /** 当前提示条上的短链（null = 无提示）；App 层挂到 ProcessLifecycleOwner */
        val currentHint = AtomicReference<String?>(null)
    }

    /** 注册到进程生命周期（App onCreate 里调用一次） */
    fun attach() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
    }
}