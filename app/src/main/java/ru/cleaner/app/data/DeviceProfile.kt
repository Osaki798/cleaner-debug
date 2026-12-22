package ru.cleaner.app.data

import android.app.ActivityManager
import android.content.Context

private const val LOW_END_RAM_BYTES = 3L * 1024 * 1024 * 1024

fun Context.isLowEndDevice(): Boolean {
    val activityManager = getSystemService(ActivityManager::class.java)
    if (activityManager.isLowRamDevice) return true
    val memory = ActivityManager.MemoryInfo()
    activityManager.getMemoryInfo(memory)
    return memory.totalMem < LOW_END_RAM_BYTES
}
