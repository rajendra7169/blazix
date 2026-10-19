package com.blazify.video.core.net

/** On the desktop any error that would end the app is noted, with its trace, before the app ends. */
internal actual fun installCrashHook() {
    val before = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, error ->
        Diagnostics.crashed("on ${thread.name}: ${error.stackTraceToString().take(3000)}")
        before?.uncaughtException(thread, error)
    }
}
