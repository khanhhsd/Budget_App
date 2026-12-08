package com.example.test1application.data.ocr

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Một dòng chữ OCR cùng 4 góc (trên-trái, trên-phải, dưới-phải, dưới-trái) theo pixel. */
data class OcrLine(val text: String, val corners: List<Pair<Float, Float>>)

/**
 * Dựng lại các hàng của hóa đơn từ vị trí từng dòng chữ.
 *
 * ML Kit trả văn bản theo khối: với hóa đơn 2 cột, cột nhãn ("Tổng cộng") và cột số ("70.000")
 * thường nằm ở hai khối khác nhau nên bị tách xa nhau trong `Text.text`. Ở đây ta xoay ngược
 * theo độ nghiêng của ảnh, gom các dòng có cùng tung độ thành một hàng, rồi nối trái → phải.
 */
object ReceiptLayout {

    fun toRows(lines: List<OcrLine>): List<String> {
        val items = lines.filter { it.text.isNotBlank() && it.corners.size == 4 }
        if (items.isEmpty()) return lines.map { it.text }.filter { it.isNotBlank() }

        val angle = estimateSkew(items)
        val c = cos(-angle)
        val s = sin(-angle)

        data class Placed(val text: String, val x: Double, val y: Double, val h: Double)

        val placed = items.map { line ->
            val (tl, tr, br, bl) = line.corners
            val cx = (tl.first + tr.first + br.first + bl.first) / 4.0
            val cy = (tl.second + tr.second + br.second + bl.second) / 4.0
            val left = (tl.first + bl.first) / 2.0
            val leftY = (tl.second + bl.second) / 2.0
            val h = hypot((bl.first - tl.first).toDouble(), (bl.second - tl.second).toDouble())
            Placed(
                text = line.text.trim(),
                x = left * c - leftY * s,
                y = cx * s + cy * c,
                h = h
            )
        }

        val medianH = placed.map { it.h }.sorted()[placed.size / 2].coerceAtLeast(1.0)
        val rows = mutableListOf<MutableList<Placed>>()
        for (p in placed.sortedBy { it.y }) {
            val row = rows.lastOrNull()
            if (row != null && kotlin.math.abs(p.y - row.map { it.y }.average()) < medianH * 0.5) {
                row.add(p)
            } else {
                rows.add(mutableListOf(p))
            }
        }
        return rows.map { row -> row.sortedBy { it.x }.joinToString("  ") { it.text } }
    }

    /** Góc nghiêng (radian) = trung vị góc cạnh trên của các dòng đủ dài. */
    private fun estimateSkew(lines: List<OcrLine>): Double {
        val angles = lines.mapNotNull { line ->
            val (tl, tr, _, bl) = line.corners
            val w = hypot((tr.first - tl.first).toDouble(), (tr.second - tl.second).toDouble())
            val h = hypot((bl.first - tl.first).toDouble(), (bl.second - tl.second).toDouble())
            if (w < h * 2) null
            else atan2((tr.second - tl.second).toDouble(), (tr.first - tl.first).toDouble())
        }.sorted()
        return if (angles.isEmpty()) 0.0 else angles[angles.size / 2]
    }
}
