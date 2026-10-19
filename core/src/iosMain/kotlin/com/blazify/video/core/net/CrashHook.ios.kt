package com.blazify.video.core.net

import kotlin.experimental.ExperimentalNativeApi

/** On the iPhone an error the engine doesn't catch is noted, with its trace, before the app ends. */
@OptIn(ExperimentalNativeApi::class)
internal actual fun installCrashHook() {
    val before = setUnhandledExceptionHook(null)
    setUnhandledExceptionHook { error ->
        Diagnostics.crashed("${error::class.simpleName}: ${error.message}\n${error.stackTraceToString().take(3000)}")
        before?.invoke(error)
    }
}
