package com.example.shiguangphotos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class LogicTest {
    private fun item(name: String, date: LocalDate, video: Boolean = false,
                     bucket: String = "Camera", path: String = "DCIM/Camera/"): MediaItem {
        val ms = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return MediaItem(1L, "content://x/1", name, ms,
            if (video) "video/mp4" else "image/jpeg", video, 65000, 1080, 1920,
            2_500_000, bucket, path)
    }

    @Test fun dayLabels() {
        val today = LocalDate.of(2026, 12, 27)
        assertEquals("今天", Logic.dayLabel(today, today))
        assertEquals("昨天", Logic.dayLabel(today.minusDays(1), today))
        assertEquals("2026年12月20日", Logic.dayLabel(LocalDate.of(2026, 12, 20), today))
    }

    @Test fun groupingNewestFirst() {
        val today = LocalDate.of(2026, 12, 27)
        val items = listOf(
            item("a.jpg", LocalDate.of(2026, 12, 20)),
            item("b.jpg", today),
            item("c.jpg", today)
        )
        val groups = Logic.groupByDay(items, today)
        assertEquals(listOf("今天", "2026年12月20日"), groups.map { it.first })
        assertEquals(2, groups[0].second.size)
    }

    @Test fun searchByDateNameAndCategory() {
        val shot = item("Screenshot_1.png", LocalDate.of(2026, 12, 25),
            bucket = "Screenshots", path = "Pictures/Screenshots/")
        assertTrue(Logic.matchesSearch(shot, "2026年12月"))
        assertTrue(Logic.matchesSearch(shot, "截图"))
        assertTrue(Logic.matchesSearch(shot, "screenshot"))
        assertFalse(Logic.matchesSearch(shot, "2025年"))
        val video = item("VID_1.mp4", LocalDate.of(2026, 12, 25), video = true)
        assertTrue(Logic.matchesSearch(video, "视频"))
        assertFalse(Logic.matchesSearch(video, "截图"))
    }

    @Test fun formatting() {
        assertEquals("1:05", Logic.formatDuration(65000))
        assertEquals("1:01:01", Logic.formatDuration(3661000))
        assertEquals("2.5 MB", Logic.formatSize(2_500_000))
    }
}
