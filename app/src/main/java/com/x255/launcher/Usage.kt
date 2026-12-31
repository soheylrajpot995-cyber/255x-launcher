package com.x255.launcher

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process

/** Per-package usage, read on the device only after the user grants usage access. */
data class Usage(val opens: Map<String, Int> = emptyMap(), val lastUsed: Map<String, Long> = emptyMap())

fun hasUsageAccess(context: Context): Boolean = runCatching {
    val ops = context.getSystemService(AppOpsManager::class.java)
    val mode = if (Build.VERSION.SDK_INT >= 29)
        ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
    else {
        @Suppress("DEPRECATION")
        ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
    }
    mode == AppOpsManager.MODE_ALLOWED
}.getOrDefault(false)

/** Opens over the last 7 days (Android keeps detailed events only briefly), last use over 30. */
fun readUsage(context: Context): Usage = runCatching {
    if (!hasUsageAccess(context)) return@runCatching Usage()
    val manager = context.getSystemService(UsageStatsManager::class.java)
    val now = System.currentTimeMillis()
    val day = 24 * 60 * 60 * 1000L
    val foreground = mutableListOf<String>()
    val events = manager.queryEvents(now - 7 * day, now)
    val event = UsageEvents.Event()
    while (events.hasNextEvent()) {
        events.getNextEvent(event)
        @Suppress("DEPRECATION")
        if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) foreground += event.packageName
    }
    val last = manager.queryAndAggregateUsageStats(now - 30 * day, now).mapValues { it.value.lastTimeUsed }
    Usage(countSessions(foreground), last)
}.getOrDefault(Usage())
