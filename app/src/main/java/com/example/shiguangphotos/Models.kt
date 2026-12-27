package com.example.shiguangphotos

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class MediaItem(
    val id: Long,
    val uri: String,
    val name: String,
    val dateTakenMs: Long,
    val mime: String,
    val isVideo: Boolean,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val bucket: String,
    val relativePath: String,
    val isTrashed: Boolean = false
) {
    val isMotionPhoto: Boolean get() = mime.contains("motion", ignoreCase = true) ||
        name.contains("MVIMG", ignoreCase = true)
    val date: LocalDate
        get() = Instant.ofEpochMilli(if (dateTakenMs > 0) dateTakenMs else 0)
            .atZone(ZoneId.systemDefault()).toLocalDate()
    val isScreenshot: Boolean get() = bucket.contains("Screenshot", true) ||
        relativePath.contains("Screenshot", true) || name.startsWith("Screenshot", true)
    val isSelfie: Boolean get() = (relativePath.contains("DCIM/Camera", true) ||
        bucket.equals("Camera", true)) && height > width && !isVideo
}

object Logic {
    private val dayFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy年M月d日")

    fun dayLabel(date: LocalDate, today: LocalDate): String = when (date) {
        today -> "今天"
        today.minusDays(1) -> "昨天"
        else -> date.format(dayFmt)
    }

    /** Groups items (any order) into day sections, newest first. */
    fun groupByDay(items: List<MediaItem>, today: LocalDate): List<Pair<String, List<MediaItem>>> =
        items.groupBy { it.date }
            .entries.sortedByDescending { it.key }
            .map { (date, list) ->
                dayLabel(date, today) to list.sortedByDescending { it.dateTakenMs }
            }

    /** Distinct year-month labels in order, for jump chips. */
    fun yearMonths(items: List<MediaItem>): List<Pair<String, LocalDate>> =
        items.map { it.date.withDayOfMonth(1) }.distinct().sortedDescending()
            .map { "${it.year}年${it.monthValue}月" to it }

    fun matchesSearch(item: MediaItem, query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        val d = item.date
        val haystacks = listOf(
            item.name.lowercase(),
            item.bucket.lowercase(),
            item.relativePath.lowercase(),
            "${d.year}年${d.monthValue}月${d.dayOfMonth}日",
            "${d.year}-${d.monthValue}-${d.dayOfMonth}",
            "${d.year}年${d.monthValue}月",
            if (item.isVideo) "视频" else "照片",
            if (item.isScreenshot) "截图" else "",
            if (item.isSelfie) "自拍" else ""
        )
        return q.split(Regex("\\s+")).all { token -> haystacks.any { it.contains(token) } }
    }

    fun formatDuration(ms: Long): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    fun formatSize(bytes: Long): String = when {
        bytes >= 1_000_000_000 -> "%.2f GB".format(bytes / 1e9)
        bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1e6)
        bytes >= 1_000 -> "%.0f KB".format(bytes / 1e3)
        else -> "$bytes B"
    }
}
