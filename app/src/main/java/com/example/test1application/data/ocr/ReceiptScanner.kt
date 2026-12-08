package com.example.test1application.data.ocr

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

object ReceiptScanner {

    suspend fun scan(context: Context, uri: Uri): Result<ParsedReceipt> = withContext(Dispatchers.IO) {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val image = InputImage.fromFilePath(context, uri)
            val visionText = recognizer.process(image).await()
            if (visionText.text.isBlank()) {
                return@withContext Result.failure(Exception("Không tìm thấy văn bản trong ảnh"))
            }
            // Ghép lại theo hàng để nhãn "Tổng cộng" nằm cùng dòng với số tiền của nó.
            val rows = ReceiptLayout.toRows(toOcrLines(visionText))
            val parsed = ReceiptParser.parse(rows.joinToString("\n"))
            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            try {
                recognizer.close()
            } catch (e: Exception) {
                // ignore
            }
        }
    }

    private fun toOcrLines(text: Text): List<OcrLine> =
        text.textBlocks.flatMap { block ->
            block.lines.map { line ->
                OcrLine(
                    text = line.text,
                    corners = line.cornerPoints?.map { it.x.toFloat() to it.y.toFloat() }.orEmpty()
                )
            }
        }
}
