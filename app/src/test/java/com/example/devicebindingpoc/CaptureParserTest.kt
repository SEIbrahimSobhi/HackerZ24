package com.example.devicebindingpoc

import com.example.devicebindingpoc.capture.CaptureParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CaptureParserTest {
    private val ua = "Mozilla/5.0 test"
    private val url = "https://student.metmans.edu.eg/home"

    @Test fun `json profile parses`() {
        val json = """{"name":"acc","device_id":"device-123456","device_key":"${"a".repeat(64)}","user_agent":"X","num_id":"12345678901234"}"""
        val p = CaptureParser.parseSmartProfileText(json, ua, 1, url, "test")
        assertNotNull(p); assertEquals("acc", p!!.name); assertEquals("device-123456", p.deviceId); assertEquals(64, p.deviceKey.length)
    }

    @Test fun `regex extracts mdk and device_id`() {
        val raw = "Cookie: mdk=${"f".repeat(64)}; device_id=device-999999; foo=bar"
        val p = CaptureParser.parseSmartProfileText(raw, ua, 1, url, "test")
        assertNotNull(p); assertEquals("f".repeat(64), p!!.deviceKey); assertEquals("device-999999", p.deviceId)
    }

    @Test fun `met_device_key alias`() {
        val p = CaptureParser.parseSmartProfileText("met_device_key=${"1".repeat(32)}", ua, 1, url, "test")
        assertNotNull(p); assertEquals("1".repeat(32), p!!.deviceKey)
    }

    @Test fun `returns null when no binding values`() {
        assertNull(CaptureParser.parseSmartProfileText("hello world", ua, 1, url, "test"))
    }

    @Test fun `num_id regex needs 10-16 digits`() {
        val p = CaptureParser.parseSmartProfileText("mdk=${"a".repeat(32)} num_id=12345678901234", ua, 1, url, "test")
        assertEquals("12345678901234", p!!.numId)
    }
}
