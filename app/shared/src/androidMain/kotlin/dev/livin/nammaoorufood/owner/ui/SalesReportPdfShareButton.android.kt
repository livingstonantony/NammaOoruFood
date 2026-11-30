package dev.livin.nammaoorufood.owner.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import dev.livin.nammaoorufood.network.OwnerSalesReportDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

@Composable
internal actual fun SalesReportPdfShareButton(report: OwnerSalesReportDto) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isSharing = remember { mutableStateOf(false) }

    OutlinedButton(
        onClick = {
            scope.launch {
                isSharing.value = true
                try {
                    val file = withContext(Dispatchers.IO) { createSalesReportPdf(context, report) }
                    val uri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        file,
                    )
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/pdf"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        clipData = ClipData.newUri(context.contentResolver, "Sales report", uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Share sales report"))
                } catch (exception: IOException) {
                    Toast.makeText(context, "Could not create the sales report PDF.", Toast.LENGTH_LONG).show()
                } catch (exception: ActivityNotFoundException) {
                    Toast.makeText(context, "No app is available to share the PDF.", Toast.LENGTH_LONG).show()
                } finally {
                    isSharing.value = false
                }
            }
        },
        enabled = !isSharing.value,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(if (isSharing.value) "Preparing PDF..." else "Share sales report as PDF")
    }
}

private fun createSalesReportPdf(context: Context, report: OwnerSalesReportDto): File {
    val directory = File(context.cacheDir, "sales-reports")
    if (!directory.exists() && !directory.mkdirs()) {
        throw IOException("Unable to create the sales report cache directory.")
    }
    val file = File.createTempFile("sales-report-", ".pdf", directory)
    val document = PdfDocument()
    var completed = false
    try {
        SalesReportPdfWriter(document).write(report)
        FileOutputStream(file).use { output -> document.writeTo(output) }
        completed = true
        return file
    } finally {
        document.close()
        if (!completed) file.delete()
    }
}

private class SalesReportPdfWriter(private val document: PdfDocument) {
    private val pageWidth = 595
    private val pageHeight = 842
    private val margin = 40f
    private var pageNumber = 0
    private var page: PdfDocument.Page? = null
    private lateinit var canvas: Canvas
    private var y = 0f

    fun write(report: OwnerSalesReportDto) {
        startPage()
        addText("Namma Ooru Food", 21f, bold = true, color = Color.rgb(35, 75, 110))
        addText("Sales analytics report", 15f, bold = true)
        addText("Period: ${report.from} to ${report.to}")
        addText("Generated: ${report.today}", color = Color.DKGRAY)

        addSection("Summary")
        addText("Total sales: ₹${report.totalSales}")
        addText("Completed orders: ${report.completedOrderCount}")
        addText("Average order value: ₹${report.averageOrderValue}")

        addSection("Daily sales")
        if (report.dailySales.isEmpty()) {
            addText("No sales for this period.")
        } else {
            report.dailySales.forEach { day -> addText("${day.date}  —  ₹${day.sales}") }
        }

        addSection("Best-selling items")
        if (report.bestSellingItems.isEmpty()) {
            addText("No completed item sales for this period.")
        } else {
            report.bestSellingItems.forEach { item ->
                addText(item.name, bold = true)
                addText("Quantity sold: ${item.quantitySold}  |  Sales: ₹${item.sales}", indent = 12f)
            }
        }
        finishPage()
    }

    private fun addSection(title: String) {
        ensureSpace(32f)
        y += 8f
        val paint = paint(14f, bold = true, color = Color.rgb(35, 75, 110))
        canvas.drawText(title, margin, y, paint)
        y += 8f
        canvas.drawLine(margin, y, pageWidth - margin, y, paint(1f, color = Color.LTGRAY))
        y += 18f
    }

    private fun addText(
        text: String,
        size: Float = 11f,
        bold: Boolean = false,
        color: Int = Color.DKGRAY,
        indent: Float = 0f,
    ) {
        val textPaint = paint(size, bold, color)
        val maxWidth = pageWidth - margin * 2 - indent
        wrap(text, textPaint, maxWidth).forEach { line ->
            ensureSpace(size * 1.6f)
            canvas.drawText(line, margin + indent, y, textPaint)
            y += size * 1.5f
        }
        y += 3f
    }

    private fun ensureSpace(height: Float) {
        if (y + height <= pageHeight - margin - 24f) return
        finishPage()
        startPage()
        addText("Sales analytics report (continued)", 12f, bold = true, color = Color.GRAY)
    }

    private fun startPage() {
        pageNumber++
        page = document.startPage(
            PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create(),
        )
        canvas = page!!.canvas
        y = margin + 18f
    }

    private fun finishPage() {
        val currentPage = page ?: return
        val footerPaint = paint(9f, color = Color.GRAY)
        canvas.drawText("Page $pageNumber", pageWidth - margin - 40f, pageHeight - 20f, footerPaint)
        document.finishPage(currentPage)
        page = null
    }

    private fun paint(size: Float, bold: Boolean = false, color: Int = Color.DKGRAY) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

    private fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
        val lines = mutableListOf<String>()
        val line = StringBuilder()
        text.split(Regex("\\s+")).filter(String::isNotEmpty).forEach { word ->
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(candidate) <= maxWidth) {
                line.clear()
                line.append(candidate)
            } else {
                if (line.isNotEmpty()) {
                    lines += line.toString()
                    line.clear()
                }
                word.forEach { character ->
                    val next = "$line$character"
                    if (line.isNotEmpty() && paint.measureText(next) > maxWidth) {
                        lines += line.toString()
                        line.clear()
                    }
                    line.append(character)
                }
            }
        }
        if (line.isNotEmpty()) lines += line.toString()
        return lines.ifEmpty { listOf("") }
    }
}
