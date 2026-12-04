package com.aicattalk.core.common

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.util.Locale

/** Dispatcher abstraction so unit tests can inject a test dispatcher. */
interface AppDispatchers {
    val io: CoroutineDispatcher
    val default: CoroutineDispatcher
    val main: CoroutineDispatcher
}

class DefaultAppDispatchers : AppDispatchers {
    override val io: CoroutineDispatcher = Dispatchers.IO
    override val default: CoroutineDispatcher = Dispatchers.Default
    override val main: CoroutineDispatcher = Dispatchers.Main
}

fun Long.toRelativeTime(now: Long = System.currentTimeMillis()): String {
    val diff = (now - this).coerceAtLeast(0)
    val minutes = diff / 60_000
    val hours = diff / 3_600_000
    val days = diff / 86_400_000
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "${minutes}m ago"
        hours < 24 -> "${hours}h ago"
        days < 7 -> "${days}d ago"
        else -> java.text.SimpleDateFormat("d MMM", Locale.getDefault()).format(java.util.Date(this))
    }
}

fun Long.formatFileSize(): String = when {
    this < 1024 -> "$this B"
    this < 1024 * 1024 -> String.format(Locale.US, "%.0f KB", this / 1024.0)
    else -> String.format(Locale.US, "%.1f MB", this / (1024.0 * 1024.0))
}

fun Float.toPercent(): String = "${(this * 100).toInt()}%"
