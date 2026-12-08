package com.example.test1application.data.ocr

import java.text.Normalizer
import java.time.DateTimeException
import java.time.LocalDate
import java.util.Locale

/**
 * Tách tổng tiền, ngày và tên cửa hàng từ văn bản OCR của hóa đơn.
 *
 * Mọi so khớp từ khóa làm trên chuỗi đã bỏ dấu tiếng Việt và viết thường ("Tổng cộng" → "tong cong"),
 * vì OCR hay đọc sai hoặc mất dấu.
 */
object ReceiptParser {

    // Tổng cuối cùng phải trả: ưu tiên cao nhất.
    private val finalTotalKeywords = listOf(
        "tong thanh toan", "tong cong", "can thanh toan", "phai thanh toan", "khach phai tra",
        "phai tra", "tong so tien", "thanh toan", "grand total", "total", "tong tt"
    )
    // Tổng của một phần hóa đơn.
    private val totalKeywords = listOf("thanh tien", "tong tien", "tong", "amount", "sum")
    // Tổng trước giảm giá / thuế: chỉ dùng khi không có tổng nào khác.
    private val subtotalKeywords = listOf(
        "tam tinh", "tong tien hang", "cong tien hang", "tien hang", "subtotal", "sub total"
    )
    // Dòng có số nhưng không phải tổng tiền.
    private val excludedAmountKeywords = listOf(
        "khach dua", "tien khach", "khach tra", "tien mat", "cash", "tien thua", "tien thoi", "tra lai",
        "change", "giam gia", "giam", "chiet khau", "discount", "khuyen mai", "vat", "thue", "gtgt", "tax",
        "so luong", "sl", "qty", "quantity", "diem", "point", "tel", "dt", "sdt", "hotline", "mst",
        "ma so thue", "so hd", "ma gd", "ma hd", "order", "bang chu", "wifi", "ban"
    )
    // Dòng đầu hóa đơn không phải tên cửa hàng.
    private val nonMerchantKeywords = listOf(
        "hoa don", "phieu", "receipt", "invoice", "bill", "dia chi", "dc", "d/c", "tel", "dt", "sdt",
        "hotline", "mst", "ma so thue", "website", "www", "http", "wifi", "pass", "ngay", "date", "gio",
        "so hd", "ky hieu", "so", "thu ngan", "cashier", "nhan vien", "ban", "ma gd", "order",
        "khuyen mai", "cam on", "welcome", "xin chao", "lien he", "in luc"
    )
    // Ngày nằm trên dòng này nhiều khả năng là ngày giao dịch.
    private val dateHintKeywords = listOf("ngay", "date", "in luc", "thoi gian", "time", "gio vao", "gio ra")
    // Ngày nằm trên dòng này là hạn, không phải ngày giao dịch.
    private val dateDeadlineKeywords = listOf(
        "han", "hsd", "exp", "den", "khuyen mai", "doi tra", "bao hanh", "het han", "valid", "until"
    )

    private val dmyRegex = Regex("""(?<!\d)(\d{1,2})\s?[./-]\s?(\d{1,2})\s?[./-]\s?(\d{4}|\d{2})(?!\d)""")
    private val ymdRegex = Regex("""(?<!\d)(\d{4})[./-](\d{1,2})[./-](\d{1,2})(?!\d)""")
    private val wordDateRegex = Regex("""ngay\s*(\d{1,2})\s*thang\s*(\d{1,2})\s*nam\s*(\d{4})""")
    private val timeRegex = Regex("""(?<!\d)\d{1,2}:\d{2}(:\d{2})?(?!\d)""")
    private val percentRegex = Regex("""\d+([.,]\d+)?\s?%""")
    // 1.250.000 | 1,250,000 | 1.250.000,00 | 250000
    private val numberRegex = Regex("""(?<![\d.,])(\d{1,3}(?:[.,]\d{3})+|\d+)(?:[.,]\d{1,2})?(?![\d.,]*\d)""")
    // Số đứng một mình trên dòng, có thể kèm ký hiệu tiền: "125.000 đ", "VND 125,000".
    private val amountOnlyLineRegex = Regex("""^\s*(vnd|d)?\s*[\d.,\s]+\s*(d|vnd|dong)?\s*$""")

    fun parse(rawText: String, today: LocalDate = LocalDate.now()): ParsedReceipt {
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotBlank() }
        return ParsedReceipt(
            amount = parseAmount(lines),
            date = parseDate(lines, today),
            merchant = parseMerchant(lines),
            rawText = rawText
        )
    }

    // ---------------------------------------------------------------- tổng tiền

    private fun parseAmount(lines: List<String>): Long? {
        val norm = lines.map { normalize(it) }

        data class Candidate(val value: Long, val priority: Int)
        val candidates = mutableListOf<Candidate>()

        for (i in lines.indices) {
            val n = norm[i]
            if (containsAny(n, excludedAmountKeywords)) continue
            val priority = when {
                containsAny(n, subtotalKeywords) -> 1
                containsAny(n, finalTotalKeywords) -> 3
                containsAny(n, totalKeywords) -> 2
                else -> continue
            }
            var values = amountsIn(lines[i])
            // Số tiền nằm ở dòng kế tiếp (hóa đơn khổ hẹp, hoặc OCR tách cột).
            if (values.isEmpty()) {
                val next = (i + 1..minOf(i + 2, lines.lastIndex)).firstOrNull { j ->
                    amountOnlyLineRegex.matches(norm[j]) && amountsIn(lines[j]).isNotEmpty()
                }
                if (next != null) values = amountsIn(lines[next])
            }
            values.maxOrNull()?.let { candidates.add(Candidate(it, priority)) }
        }

        if (candidates.isNotEmpty()) {
            val best = candidates.maxOf { it.priority }
            return candidates.filter { it.priority == best }.maxOf { it.value }
        }

        // Không có từ khóa: lấy số lớn nhất trông giống tiền (có dấu phân cách nghìn hoặc kèm đ/VND).
        val fallback = mutableListOf<Long>()
        val formatted = mutableListOf<Long>()
        for (i in lines.indices) {
            if (containsAny(norm[i], excludedAmountKeywords)) continue
            for ((value, token) in numbersIn(lines[i])) {
                if (!isValidAmount(value, token)) continue
                fallback.add(value)
                if (token.contains('.') || token.contains(',') ||
                    Regex("""\b(d|vnd|dong)\b""").containsMatchIn(norm[i])
                ) formatted.add(value)
            }
        }
        return formatted.maxOrNull() ?: fallback.maxOrNull()
    }

    private fun amountsIn(line: String): List<Long> =
        numbersIn(line).filter { (value, token) -> isValidAmount(value, token) }.map { it.first }

    /** Các số trong dòng, sau khi bỏ ngày, giờ, phần trăm và sửa lỗi OCR chữ O → số 0. */
    private fun numbersIn(line: String): List<Pair<Long, String>> {
        var cleaned = fixOcrDigits(line)
        cleaned = dmyRegex.replace(cleaned, " ")
        cleaned = ymdRegex.replace(cleaned, " ")
        cleaned = timeRegex.replace(cleaned, " ")
        cleaned = percentRegex.replace(cleaned, " ")
        return numberRegex.findAll(cleaned).mapNotNull { m ->
            val token = m.groupValues[1]
            token.replace(".", "").replace(",", "").toLongOrNull()?.let { it to token }
        }.toList()
    }

    /** "7O.OOO" → "70.000": chỉ sửa trong cụm trông như số có dấu phân cách. */
    private fun fixOcrDigits(line: String): String =
        Regex("""(?<![A-Za-z])[\dOo]{1,3}(?:[.,][\dOo]{3})+(?![A-Za-z])""").replace(line) { m ->
            if (m.value.any { it.isDigit() }) m.value.replace('O', '0').replace('o', '0') else m.value
        }

    private fun isValidAmount(value: Long, token: String): Boolean {
        if (value <= 0 || value >= 1_000_000_000L) return false
        val plain = !token.contains('.') && !token.contains(',')
        if (plain && value in 1900L..2100L) return false              // năm
        if (plain && token.length >= 8) return false                 // mã đơn, mã vạch
        if (token.startsWith("0") && token.length >= 2) return false // số điện thoại, mã HĐ, "05"
        return true
    }

    // ---------------------------------------------------------------- ngày

    private fun parseDate(lines: List<String>, today: LocalDate): LocalDate? {
        data class Candidate(val date: LocalDate, val score: Int, val order: Int)
        val candidates = mutableListOf<Candidate>()

        lines.forEachIndexed { index, line ->
            val n = normalize(line)
            var score = 0
            if (containsAny(n, dateHintKeywords)) score += 2
            if (containsAny(n, dateDeadlineKeywords)) score -= 3

            val found = mutableListOf<LocalDate>()
            wordDateRegex.findAll(n).forEach { m ->
                toDate(m.groupValues[3], m.groupValues[2], m.groupValues[1])?.let(found::add)
            }
            ymdRegex.findAll(line).forEach { m ->
                toDate(m.groupValues[1], m.groupValues[2], m.groupValues[3])?.let(found::add)
            }
            dmyRegex.findAll(line).forEach { m ->
                toDate(m.groupValues[3], m.groupValues[2], m.groupValues[1])?.let(found::add)
            }
            found.forEach { candidates.add(Candidate(it, score, index)) }
        }

        // Ngày trong tương lai chắc chắn không phải ngày giao dịch (hạn đổi trả, khuyến mãi, OCR đọc sai).
        return candidates
            .filter { !it.date.isAfter(today) }
            .sortedWith(compareByDescending<Candidate> { it.score }.thenBy { it.order })
            .firstOrNull()?.date
    }

    private fun toDate(year: String, month: String, day: String): LocalDate? {
        val y = year.toIntOrNull() ?: return null
        val fullYear = if (year.length == 2) 2000 + y else y
        if (fullYear !in 2000..2100) return null
        return try {
            LocalDate.of(fullYear, month.toInt(), day.toInt())
        } catch (e: DateTimeException) {
            null
        }
    }

    // ---------------------------------------------------------------- tên cửa hàng

    private fun parseMerchant(lines: List<String>): String? {
        for (line in lines.take(6)) {
            val n = normalize(line)
            val letters = line.count { it.isLetter() }
            val digits = line.count { it.isDigit() }
            if (letters < 3 || digits > letters) continue
            if (containsAny(n, nonMerchantKeywords)) continue
            if (dmyRegex.containsMatchIn(line) || ymdRegex.containsMatchIn(line)) continue
            if (line.first().isDigit() && line.contains(',')) continue // địa chỉ "12 Trần Phú, ..."
            return clean(line)
        }
        return lines.firstOrNull { line -> line.count { it.isLetter() } >= 3 }?.let(::clean)
    }

    private fun clean(line: String): String =
        line.replace(Regex("""\s+"""), " ").trim(' ', '-', '*', '=', ':', '.', ',').take(50)

    // ---------------------------------------------------------------- tiện ích

    /** Bỏ dấu, viết thường: "Tổng Cộng" → "tong cong", "Đ" → "d" (cả "Ð" mà OCR hay nhầm). */
    internal fun normalize(text: String): String {
        val noMarks = Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+"""), "")
        return noMarks.replace('đ', 'd').replace('Đ', 'D').replace('ð', 'd').replace('Ð', 'D').replace('₫', 'd').lowercase(Locale.ROOT)
    }

    /** Có chứa một trong các từ khóa, tính theo ranh giới từ ("total" không khớp trong "subtotal"). */
    private fun containsAny(normalized: String, keywords: List<String>): Boolean =
        keywords.any { keyword ->
            Regex("""(^|[^a-z0-9])${Regex.escape(keyword)}($|[^a-z0-9])""").containsMatchIn(normalized)
        }
}
