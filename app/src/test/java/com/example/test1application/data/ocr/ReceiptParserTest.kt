package com.example.test1application.data.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ReceiptParserTest {

    private val today = LocalDate.of(2026, 12, 8)

    private fun parse(text: String) = ReceiptParser.parse(text.trimIndent(), today)

    @Test
    fun testParseReceiptWithTotalKeywordAndDots() {
        val parsed = parse(
            """
            CÔNG TY TNHH ABC
            Địa chỉ: 123 Nguyễn Huệ, Q1
            MST: 0123456789
            Ngày: 15/05/2026
            ------------------
            Cà phê sữa: 45.000
            Bánh mì: 25.000
            ------------------
            Tổng cộng: 70.000đ
            Cảm ơn quý khách!
            """
        )
        assertEquals(70000L, parsed.amount)
        assertEquals(LocalDate.of(2026, 5, 15), parsed.date)
        assertEquals("CÔNG TY TNHH ABC", parsed.merchant)
    }

    @Test
    fun testParseReceiptPrefersTotalOverSubtotal() {
        val parsed = parse(
            """
            SUPERMARKET XYZ
            05/06/2026
            Tạm tính: 150,000 VND
            Thuế VAT (10%): 15,000 VND
            Thành tiền: 165.000 VND
            """
        )
        assertEquals(165000L, parsed.amount)
        assertEquals(LocalDate.of(2026, 6, 5), parsed.date)
        assertEquals("SUPERMARKET XYZ", parsed.merchant)
    }

    @Test
    fun testParseReceiptFallbackLargestAmount() {
        val parsed = parse(
            """
            QUÁN ĂN NGON
            Hotline: 0901234567
            SĐT: 02838222333
            250000
            """
        )
        assertEquals(250000L, parsed.amount)
        assertEquals("QUÁN ĂN NGON", parsed.merchant)
    }

    @Test
    fun amount_ignoresCashGivenChangeAndDiscount() {
        val parsed = parse(
            """
            SIÊU THỊ MINI AN PHÁT
            Tổng tiền hàng  215.000
            Giảm giá  15.000
            Tổng thanh toán  200.000
            Tiền khách đưa  500.000
            Tiền thừa  300.000
            """
        )
        assertEquals(200000L, parsed.amount)
    }

    @Test
    fun amount_onNextLine() {
        val parsed = parse(
            """
            TIỆM BÁNH HẠNH NHÂN
            Mã GD: 98765432101
            TỔNG CỘNG
            125.000 đ
            """
        )
        assertEquals(125000L, parsed.amount)
    }

    @Test
    fun amount_ignoresQuantityLine_andWorksWithoutDiacritics() {
        val parsed = parse(
            """
            NHA HANG BIEN XANH
            Order #: 20261130045
            Tong SL  3
            Subtotal  450,000
            VAT 8%  36,000
            TOTAL  486,000
            Cash  500,000
            Change  14,000
            """
        )
        assertEquals(486000L, parsed.amount)
        assertEquals("NHA HANG BIEN XANH", parsed.merchant)
    }

    @Test
    fun amount_ocrLetterOInsteadOfZero_andDecimals() {
        assertEquals(70000L, parse("Tổng cộng: 7O.OOO đ").amount)
        assertEquals(1250000L, parse("Tổng cộng: 1.250.000,00").amount)
    }

    @Test
    fun amount_noNumber_returnsNull() {
        assertNull(parse("HÓA ĐƠN\nCảm ơn quý khách").amount)
    }

    @Test
    fun date_singleDigitAndTwoDigitYear() {
        assertEquals(LocalDate.of(2026, 12, 2), parse("Ngày 2/12/2026 Giờ vào 08:15").date)
        assertEquals(LocalDate.of(2026, 12, 3), parse("Ngày 3/12/26").date)
    }

    @Test
    fun date_vatInvoiceWords() {
        assertEquals(LocalDate.of(2026, 11, 28), parse("Ngày 28 tháng 11 năm 2026").date)
    }

    @Test
    fun date_skipsPromotionAndReturnDeadline() {
        val parsed = parse(
            """
            Khuyến mãi đến 31/12/2026
            Hạn đổi trả: 10/12/2026
            In lúc: 07/12/2026 09:15
            """
        )
        assertEquals(LocalDate.of(2026, 12, 7), parsed.date)
    }

    @Test
    fun date_futureOnly_returnsNull() {
        assertNull(parse("Ngày: 30/12/2026").date)
    }

    @Test
    fun merchant_skipsInvoiceHeaderAndCashier() {
        val parsed = parse(
            """
            HÓA ĐƠN THANH TOÁN
            Thu ngân: Lan
            QUÁN CÀ PHÊ GÓC PHỐ
            Hotline:0912 345 678
            """
        )
        assertEquals("QUÁN CÀ PHÊ GÓC PHỐ", parsed.merchant)
    }

    @Test
    fun normalize_handlesOcrLookalikeLetters() {
        assertEquals("so hd", ReceiptParser.normalize("Số HÐ"))
        assertEquals("tong thanh toan", ReceiptParser.normalize("Tồng thanh toán"))
    }
}
