package com.beeregg2001.komorebi.data.recshelf

import com.google.gson.Gson
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class PositionReportTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun report(id: Int, position: Double) =
        PositionReport("konomitv", id, position, 1800.0, "2026-01-20T21:00:00+09:00")

    private fun queue() = ReportQueue(File(folder.root, "q.json"))

    @Test
    fun json_has_the_fields_of_the_api() {
        val json = JsonParser.parseString(Gson().toJson(report(7, 10.5))).asJsonObject
        assertEquals(setOf("backend", "video_id", "position", "duration", "watched_at"), json.keySet())
    }

    @Test
    fun endpoint_adds_the_path_only_when_missing() {
        assertEquals("http://100.64.0.1:8765/api/playback/report", reportEndpoint(" 100.64.0.1:8765/ "))
        assertEquals("https://example.com/hook", reportEndpoint("https://example.com/hook"))
        assertNull(reportEndpoint(""))
        assertNull(reportEndpoint("http://"))
    }

    @Test
    fun queue_keeps_the_furthest_position_and_survives_restart() {
        val q = queue()
        q.add(report(1, 1700.0))
        q.add(report(1, 30.0))
        q.add(report(2, 100.0))
        assertEquals(listOf(1700.0, 100.0), queue().snapshot().map { it.position })
    }

    @Test
    fun send_stops_when_unreachable_and_keeps_the_rest() {
        val q = queue()
        q.add(report(1, 10.0))
        q.add(report(2, 20.0))
        sendReports(q) { if (it.videoId == 1) 200 else throw IOException() }
        assertEquals(listOf(2), q.snapshot().map { it.videoId })
        sendReports(q) { 503 }
        assertEquals(1, q.snapshot().size)
        sendReports(q) { 422 }
        assertEquals(0, q.snapshot().size)
    }

    @Test
    fun a_report_replaced_while_sending_stays() {
        val q = queue()
        q.add(report(1, 10.0))
        q.remove(report(1, 5.0))
        assertEquals(1, q.snapshot().size)
    }
}
