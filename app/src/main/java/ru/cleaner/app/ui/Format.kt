package ru.cleaner.app.ui

private const val KILOBYTE = 1024.0
private const val MEGABYTE = KILOBYTE * 1024
private const val GIGABYTE = MEGABYTE * 1024

fun Long.toReadableSize(): String = when {
    this < KILOBYTE -> "$this Б"
    this < MEGABYTE -> "%.1f КБ".format(this / KILOBYTE)
    this < GIGABYTE -> "%.1f МБ".format(this / MEGABYTE)
    else -> "%.2f ГБ".format(this / GIGABYTE)
}
