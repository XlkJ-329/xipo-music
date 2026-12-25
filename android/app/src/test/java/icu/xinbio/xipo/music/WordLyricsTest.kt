package icu.xinbio.xipo.music

import icu.xinbio.xipo.music.data.LyricsParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WordLyricsTest {
    @Test
    fun parsesStructuredWordJsonWithTranslationAndZeroDurationTokens() {
        val raw = """
            {
              "schemaVersion": 1,
              "format": "yrc",
              "meta": {"offset": "0"},
              "lines": [
                {
                  "start": 12727,
                  "end": 13716,
                  "text": "We got history",
                  "translation": "我们有过一段美好的过去",
                  "words": [
                    {"start": 12727, "end": 12935, "text": "We "},
                    {"start": 12936, "end": 13117, "text": "got "},
                    {"start": 13116, "end": 13715, "text": "history"}
                  ]
                },
                {
                  "start": 16680,
                  "end": 18480,
                  "text": "Baby, I ain't",
                  "words": [
                    {"start": 16680, "end": 17070, "text": "Baby"},
                    {"start": 17070, "end": 17070, "text": ", "},
                    {"start": 17070, "end": 17190, "text": "I "},
                    {"start": 17190, "end": 17310, "text": "ain't"}
                  ]
                }
              ]
            }
        """.trimIndent()

        val parsed = LyricsParser.parseAuto(raw)
        assertTrue(parsed.synced)
        assertEquals(2, parsed.lines.size)

        val l0 = parsed.lines[0]
        assertEquals(12.727, l0.timeSec, 0.001)
        assertEquals(13.716, l0.endSec!!, 0.001)
        assertEquals("We got history", l0.text)
        assertEquals("我们有过一段美好的过去", l0.subText)
        assertEquals(3, l0.words.size)
        assertEquals("got ", l0.words[1].text)
        assertEquals(12.936, l0.words[1].startSec, 0.001)
        assertEquals(13.117, l0.words[1].endSec, 0.001)

        val l1 = parsed.lines[1]
        assertNull(l1.subText)
        assertEquals(4, l1.words.size)
        // Zero-duration punctuation token must keep exact start == end
        assertEquals(17.070, l1.words[1].startSec, 0.001)
        assertEquals(17.070, l1.words[1].endSec, 0.001)
    }

    @Test
    fun appliesMetaOffsetAndFindsActiveIndexCrisply() {
        val raw = """
            {
              "schemaVersion": 1,
              "meta": {"offset": "-200"},
              "lines": [
                {
                  "start": 14100,
                  "end": 16080,
                  "text": "初闻不知曲中意",
                  "words": [
                    {"start": 14100, "end": 14340, "text": "初"},
                    {"start": 14340, "end": 14550, "text": "闻"}
                  ]
                }
              ]
            }
        """.trimIndent()

        val parsed = LyricsParser.parseWordJson(raw)
        assertEquals(1, parsed.lines.size)
        assertEquals(13.90, parsed.lines[0].timeSec, 0.001)
        assertEquals(13.90, parsed.lines[0].words[0].startSec, 0.001)
        assertEquals(14.14, parsed.lines[0].words[0].endSec, 0.001)

        assertEquals(-1, LyricsParser.findActiveIndex(parsed.lines, 13.80))
        assertEquals(0, LyricsParser.findActiveIndex(parsed.lines, 13.87))
    }
}
