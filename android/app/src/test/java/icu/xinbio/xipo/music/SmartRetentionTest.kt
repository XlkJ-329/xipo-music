package icu.xinbio.xipo.music

import icu.xinbio.xipo.music.data.LyricsParser
import icu.xinbio.xipo.music.data.TrackAnalyticsEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartRetentionTest {
    @Test
    fun evergreenClassicOutranksRecentCasualAndSkipped() {
        val now = 1_800_000_000_000L
        val sixMonthsAgo = now - 180L * 86_400_000L
        val yesterday = now - 86_400_000L
        val oneHourAgo = now - 3_600_000L

        val classic200 = TrackAnalyticsEngine.computeLfuDaScore(
            playCount = 205,
            completeCount = 190,
            skipCount = 2,
            lastPlayedAt = sixMonthsAgo,
            isFavorite = false,
            inPlaylist = false,
            nowMs = now
        )
        val recentCasual = TrackAnalyticsEngine.computeLfuDaScore(
            playCount = 1,
            completeCount = 1,
            skipCount = 0,
            lastPlayedAt = yesterday,
            isFavorite = false,
            inPlaylist = false,
            nowMs = now
        )
        val skipped = TrackAnalyticsEngine.computeLfuDaScore(
            playCount = 0,
            completeCount = 0,
            skipCount = 3,
            lastPlayedAt = oneHourAgo,
            isFavorite = false,
            inPlaylist = false,
            nowMs = now
        )
        assertTrue("200-play classic ($classic200) must strongly outrank yesterday 1-play ($recentCasual)", classic200 > recentCasual * 3.0)
        assertTrue("Recent play ($recentCasual) must outrank skipped ($skipped)", recentCasual > skipped)
    }

    @Test
    fun parsesEnhancedLrcAndYrcWordTimestamps() {
        val enh = LyricsParser.parseLrc("[00:10.00]<00:10.00>你<00:10.40>存<00:10.90>在<00:11.50>")
        assertTrue(enh.synced)
        assertEquals(1, enh.lines.size)
        assertEquals("你存在", enh.lines[0].text)
        assertEquals(3, enh.lines[0].words.size)
        assertEquals(10.40, enh.lines[0].words[1].startSec, 0.001)
        assertEquals(11.50, enh.lines[0].words[2].endSec, 0.001)

        val yrc = LyricsParser.parseLrc("[12340,1200](12340,400,0)深(12740,800,0)海")
        assertTrue(yrc.synced)
        assertEquals("深海", yrc.lines[0].text)
        assertEquals(2, yrc.lines[0].words.size)
        assertEquals(12.34, yrc.lines[0].words[0].startSec, 0.001)
        assertEquals(13.54, yrc.lines[0].words[1].endSec, 0.001)
    }
}
