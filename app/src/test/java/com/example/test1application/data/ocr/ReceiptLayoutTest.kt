package com.example.test1application.data.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ReceiptLayoutTest {

    private fun line(text: String, vararg xy: Int) =
        OcrLine(text, xy.toList().chunked(2).map { (x, y) -> x.toFloat() to y.toFloat() })

    /**
     * Kết quả OCR thật của ML Kit trên ảnh hóa đơn chụp nghiêng khoảng 4°, giữ nguyên thứ tự khối
     * mà ML Kit trả về: cột nhãn và cột số nằm ở hai khối riêng.
     */
    private val tiltedReceipt = listOf(
        line("Nước suối", 58, 290, 193, 277, 195, 306, 60, 319),
        line("Ngày: 06/12/2026 21:10", 52, 201, 371, 177, 373, 205, 54, 229),
        line("MI ly", 62, 337, 123, 337, 123, 364, 62, 364),
        line("Khăn giây", 65, 380, 196, 372, 197, 405, 66, 413),
        line("Tạm tính", 70, 475, 184, 466, 186, 495, 72, 504),
        line("Tổng cộng", 73, 515, 222, 510, 222, 543, 73, 548),
        line("Khách trà", 78, 564, 203, 558, 204, 585, 79, 591),
        line("CỬA HÀNG TIỆN LỢI 24H", 232, 88, 593, 68, 594, 100, 233, 120),
        line("Trả lại", 81, 610, 163, 610, 163, 638, 81, 638),
        line("DT: 028 3822 1234", 288, 137, 542, 120, 543, 145, 289, 162),
        line("2", 488, 264, 503, 264, 503, 286, 488, 286),
        line("3", 492, 309, 505, 309, 505, 329, 492, 329),
        line("1", 496, 355, 505, 355, 505, 376, 496, 376),
        line("12.000", 705, 247, 792, 242, 793, 265, 706, 270),
        line("45.000", 706, 292, 797, 287, 798, 311, 707, 316),
        line("18.000", 712, 339, 798, 333, 799, 356, 713, 362),
        line("75.000", 716, 430, 805, 424, 806, 448, 717, 454),
        line("75.000", 720, 476, 809, 471, 810, 495, 721, 500),
        line("100.000", 707, 523, 811, 514, 813, 539, 709, 548),
        line("25.000", 726, 568, 815, 560, 817, 584, 728, 592),
    )

    @Test
    fun tiltedPhoto_labelsAreJoinedWithTheirValues() {
        val rows = ReceiptLayout.toRows(tiltedReceipt)

        assertEquals("CỬA HÀNG TIỆN LỢI 24H", rows.first())
        assertTrue(rows.contains("Nước suối  2  12.000"))
        assertTrue(rows.contains("Tạm tính  75.000"))
        assertTrue(rows.contains("Tổng cộng  75.000"))
        assertTrue(rows.contains("Khách trà  100.000"))
        assertTrue(rows.contains("Trả lại  25.000"))
    }

    @Test
    fun tiltedPhoto_endToEnd() {
        val rows = ReceiptLayout.toRows(tiltedReceipt)
        val parsed = ReceiptParser.parse(rows.joinToString("\n"), today = LocalDate.of(2026, 12, 8))

        assertEquals(75000L, parsed.amount)                       // không phải 100.000 khách trả
        assertEquals(LocalDate.of(2026, 12, 6), parsed.date)
        assertEquals("CỬA HÀNG TIỆN LỢI 24H", parsed.merchant)
    }

    @Test
    fun linesWithoutCorners_keepOriginalOrder() {
        val rows = ReceiptLayout.toRows(listOf(OcrLine("A", emptyList()), OcrLine("B", emptyList())))
        assertEquals(listOf("A", "B"), rows)
    }
}
