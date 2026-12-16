package jp.usuiensan.taxijokemeter.data.receipt

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.content.ContentValues
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.graphics.Rect
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import jp.usuiensan.taxijokemeter.domain.report.ReceiptData
import jp.usuiensan.taxijokemeter.domain.report.ReceiptTextRenderer
import jp.usuiensan.taxijokemeter.domain.report.SafetyReportData
import java.io.File
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.ceil

class ReceiptArtifactStore(private val context: Context) {
    fun writeText(receipt: ReceiptData): File = file(receipt, "txt").also { it.writeText(ReceiptTextRenderer.render(receipt), StandardCharsets.UTF_8) }
    fun writePng(receipt: ReceiptData): File = file(receipt, "png").also { target ->
        target.outputStream().use { ReceiptPngRenderer.write(receipt, context, it) }
    }
    fun writePdf(receipt: ReceiptData): File = file(receipt, "pdf").also { ReceiptPdfGenerator.write(receipt, it, receiptFont(context)) }
    fun writeSafetyReportPdf(report: SafetyReportData): File = File(File(context.cacheDir, "receipts").apply(File::mkdirs), "safety_report_${report.generatedAt.atZone(java.time.ZoneId.of("Asia/Tokyo")).toLocalDate().toString().replace("-", "")}_${report.trips.firstOrNull()?.tripNumber ?: 0}.pdf").also { SafetyReportPdfGenerator.write(report, it) }
    fun saveReceiptPng(receipt: ReceiptData, displayName: String): Uri =
        savePngToGallery(displayName) { ReceiptPngRenderer.write(receipt, context, it) }

    fun saveSafetyReportPngs(report: SafetyReportData): ArrayList<Uri> {
        val stamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS").withZone(ZoneId.of("Asia/Tokyo"))
            .format(report.generatedAt)
        val pages = arrayListOf<Uri>()
        try {
            SafetyReportPngGenerator.renderPages(report) { page, bitmap ->
                val number = page.toString().padStart(2, '0')
                pages += savePngToGallery("safety_report_${stamp}_p$number.png") { output ->
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
                }
            }
            return pages
        } catch (e: Exception) {
            pages.forEach { uri ->
                runCatching { context.contentResolver.delete(uri, null, null) }.onFailure(e::addSuppressed)
            }
            throw e
        }
    }

    private fun savePngToGallery(displayName: String, write: (OutputStream) -> Unit): Uri {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/TaxiJokeMeter")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = checkNotNull(resolver.insert(collection, values))
            try {
                checkNotNull(resolver.openOutputStream(uri)).use(write)
                val published = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                check(resolver.update(uri, published, null, null) == 1)
                return uri
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }.onFailure(e::addSuppressed)
                throw e
            }
        }
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "TaxiJokeMeter")
        dir.mkdirs()
        val target = File(dir, displayName)
        check(target.createNewFile())
        try {
            target.outputStream().use(write)
        } catch (e: Exception) {
            target.delete()
            throw e
        }
        MediaScannerConnection.scanFile(context, arrayOf(target.path), arrayOf("image/png"), null)
        return uri(target)
    }
    fun shareSafetyReport(report: SafetyReportData): Intent {
        val pages = saveSafetyReportPngs(report)
        if (pages.size == 1) return shareUri(pages.single(), "image/png")
        return Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/png"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, pages)
            clipData = ClipData("安全運転レポート", arrayOf("image/png"), ClipData.Item(pages.first())).apply {
                pages.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
    fun share(file: File, mimeType: String): Intent = shareUri(uri(file), mimeType)

    private fun shareUri(uri: Uri, mimeType: String): Intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    fun view(file: File): Intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri(file), "image/png")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    private fun uri(file: File) = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    private fun file(receipt: ReceiptData, extension: String): File {
        val dir = File(context.cacheDir, "receipts").apply(File::mkdirs)
        return File(dir, "receipt_${receipt.serviceDate?.replace("-", "") ?: "unknown"}_${(receipt.tripNumber ?: 0).toString().padStart(3, '0')}.$extension")
    }
}

object ReceiptPngRenderer {
    fun write(receipt: ReceiptData, context: Context, output: OutputStream) {
        val bitmap = render(receipt, context)
        try {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        } finally {
            bitmap.recycle()
        }
    }

    fun render(receipt: ReceiptData, context: Context? = null): Bitmap {
        // Render at 3x so the receipt stays crisp when shown full-screen on a phone;
        // at the old 20px size the ~424px-wide PNG was upscaled and looked blurry.
        val layout = receiptLayout(receipt, 60f, receiptFont(context))
        val bitmap = Bitmap.createBitmap(layout.width + 72, layout.height + 72, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { drawColor(Color.WHITE); translate(36f, 36f) }
        layout.draw(canvas)
        return bitmap
    }
}

internal fun receiptFont(context: Context?): Typeface =
    context?.let { ResourcesCompat.getFont(it, jp.usuiensan.taxijokemeter.R.font.receipt_biz_udgothic_regular) }
        ?: Typeface.MONOSPACE

/**
 * Draws receipt lines with right-aligned values placed by measured ink width
 * (Paint.getTextBounds), not by character-count padding. Full/half-width mixes
 * (e.g. "1096mまで 500円" vs "255mごと +100円") have different rendered widths
 * at the same character count, so padding left their right edges ragged.
 */
internal class ReceiptLayout(
    val width: Int,
    val height: Int,
    private val paint: TextPaint,
    private val rows: List<Row>,
    private val rightEdge: Float,
    private val lineHeight: Float,
    private val firstBaseline: Float,
) {
    internal data class Row(val label: String, val value: String?)

    fun draw(canvas: Canvas) {
        val bounds = Rect()
        rows.forEachIndexed { index, row ->
            val baseline = firstBaseline + index * lineHeight
            if (row.label.isNotEmpty()) {
                paint.getTextBounds(row.label, 0, row.label.length, bounds)
                canvas.drawText(row.label, -bounds.left.toFloat(), baseline, paint)
            }
            row.value?.let { value ->
                paint.getTextBounds(value, 0, value.length, bounds)
                canvas.drawText(value, rightEdge - bounds.right, baseline, paint)
            }
        }
    }
}

internal fun receiptLayout(receipt: ReceiptData, size: Float, font: Typeface): ReceiptLayout {
    // Thermal-printer look: the bundled BIZ UDGothic Regular alone reads as a clean
    // textbook UD font, so condense it slightly, fake-bold it for the dark thermal
    // impression, and keep line spacing tight like Font A line feed.
    val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = size
        typeface = font
        textScaleX = 0.94f
        isFakeBoldText = true
    }
    val divider = "-".repeat(40)
    val rightEdge = paint.measureText(divider)
    val width = ceil(rightEdge + size).toInt()
    val bounds = Rect()
    fun inkWidth(text: String): Float {
        if (text.isEmpty()) return 0f
        paint.getTextBounds(text, 0, text.length, bounds)
        return (bounds.right - bounds.left).toFloat()
    }
    fun wrap(text: String): List<String> {
        if (inkWidth(text) <= rightEdge) return listOf(text)
        val lines = mutableListOf<String>()
        var rest = text
        while (rest.isNotEmpty()) {
            var count = rest.length
            // Step by code point so wrapping never splits a surrogate pair
            // (e.g. 𠮷 in an address) into replacement glyphs.
            while (count > 1 && inkWidth(rest.take(count)) > rightEdge) {
                count -= Character.charCount(rest.codePointBefore(count))
            }
            lines += rest.take(count)
            rest = rest.drop(count)
        }
        return lines
    }
    val rows = mutableListOf<ReceiptLayout.Row>()
    ReceiptTextRenderer.renderLines(receipt).forEach { line ->
        val value = line.value
        when {
            value == null -> wrap(line.label).forEach { rows += ReceiptLayout.Row(it, null) }
            inkWidth(line.label) + size / 2 + inkWidth(value) <= rightEdge ->
                rows += ReceiptLayout.Row(line.label, value)
            else -> {
                wrap(line.label).forEach { rows += ReceiptLayout.Row(it, null) }
                rows += ReceiptLayout.Row("", value)
            }
        }
    }
    val metrics = paint.fontMetrics
    val lineHeight = (metrics.descent - metrics.ascent) + size / 20
    val height = ceil(lineHeight * rows.size).toInt()
    return ReceiptLayout(width, height, paint, rows, rightEdge, lineHeight, -metrics.ascent)
}
