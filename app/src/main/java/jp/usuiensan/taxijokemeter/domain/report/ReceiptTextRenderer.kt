package jp.usuiensan.taxijokemeter.domain.report

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One receipt line. [value] lines are right-aligned by measured ink width when drawn. */
data class ReceiptLine(val label: String, val value: String? = null)

object ReceiptTextRenderer {
    private val date = DateTimeFormatter.ofPattern("yyyy年M月d日").withZone(ZoneId.of("Asia/Tokyo"))
    private val time = DateTimeFormatter.ofPattern("H時mm分").withZone(ZoneId.of("Asia/Tokyo"))
    private const val WIDTH = 40

    fun render(receipt: ReceiptData): String = renderLines(receipt).joinToString("\n") { line ->
        if (line.value == null) line.label
        else line.label + " ".repeat((WIDTH - line.label.displayWidth() - line.value.displayWidth()).coerceAtLeast(1)) + line.value
    }

    fun renderLines(receipt: ReceiptData): List<ReceiptLine> = buildList {
        add(ReceiptLine(if (receipt.status.name == "VOIDED") "取消記録" else "走行・料金明細"))
        add(ReceiptLine("${date.format(receipt.pickupAt)}  No.${receipt.tripNumber ?: "-"}"))
        add(ReceiptLine("-".repeat(WIDTH)))
        if (receipt.status.name == "VOIDED") {
            add(ReceiptLine("実車開始 ${time.format(receipt.pickupAt)}"))
            add(ReceiptLine("取消     ${receipt.dropoffAt?.let(time::format) ?: "-"}"))
        } else {
            appendPlace("乗車", receipt.pickupAt, receipt.pickupPlace)
            receipt.waypoints.forEachIndexed { index, place -> appendPlace("経由${index + 1}", place.recordedAt, place) }
            appendPlace("降車", receipt.dropoffAt, receipt.dropoffPlace)
        }
        add(ReceiptLine("人員 ${receipt.passengerCount}人"))
        add(ReceiptLine("-".repeat(WIDTH)))
        addRight("実走行距離", "%.3f km".format(Locale.US, receipt.actualDistanceMeters / 1000.0))
        addRight("課金距離", "%.3f km".format(Locale.US, receipt.chargeableDistanceMeters / 1000.0))
        addRight("低速時間", duration(receipt.lowSpeedSeconds))
        add(ReceiptLine("-".repeat(WIDTH)))
        addRight("距離時間制運賃", "${receipt.meteredFareYen}円")
        if (receipt.fareAdjustmentType != jp.usuiensan.taxijokemeter.domain.model.FareAdjustmentType.NONE) addRight(if (receipt.fareAdjustmentType.name == "SURCHARGE") "割増${receipt.fareAdjustmentPercent}%" else "割引${receipt.fareAdjustmentPercent}%", "${receipt.adjustedMeteredFareYen}円")
        receipt.fareCharges.forEach { addRight(it.label ?: it.type, "${it.amountYen}円") }
        addRight("運賃料金計", "${receipt.fareTotalYen}円")
        receipt.tollCharges.forEach { addRight(it.label ?: it.type, "${it.amountYen}円") }
        addRight("通行料・立替", "${receipt.tollTotalYen}円")
        add(ReceiptLine("-".repeat(WIDTH)))
        addRight("請求額", "${receipt.totalFareYen}円")
        receipt.fareRuleSnapshot?.let {
            add(ReceiptLine("=".repeat(WIDTH)))
            add(ReceiptLine("適用運賃"))
            addRight("初乗", "${it.initialDistanceMeters}mまで ${it.initialFareYen}円")
            addRight("距離加算", "${it.distanceIncrementMeters}mごと +${it.distanceIncrementFareYen}円")
            addRight("時間加算", "${it.lowSpeedTimeIncrementSeconds}秒ごと +${it.distanceIncrementFareYen}円")
            addRight("低速判定", "${it.lowSpeedLimitKmh}km/h以下")
        }
    }

    private fun MutableList<ReceiptLine>.appendPlace(label: String, at: Instant?, place: ReceiptPlaceData?) {
        val address = place?.displayText
        val roadName = place?.roadName?.takeIf { it.isNotBlank() && it != address }
        // 通り名と住所の間に空行一行（どちらかだけのときは入れない）。
        add(ReceiptLine("$label ${at?.let(time::format) ?: "時刻不明"}  ${roadName ?: address ?: "-"}"))
        if (roadName != null && address != null) {
            add(ReceiptLine(""))
            add(ReceiptLine("         $address"))
        }
        place?.landmarkName?.takeIf { it.isNotBlank() && it != address && it != roadName }?.let { add(ReceiptLine("         $it")) }
    }

    private fun MutableList<ReceiptLine>.addRight(label: String, value: String) {
        add(ReceiptLine(label, value))
    }

    private fun String.displayWidth() = sumOf { if (it.code in 0x1100..0x11ff || it.code in 0x2e80..0xa4cf || it.code in 0xac00..0xd7a3 || it.code in 0xf900..0xfaff || it.code in 0xff01..0xff60 || it.code in 0xffe0..0xffe6) 2 else 1 }

    private fun duration(seconds: Long): String = buildString {
        if (seconds >= 3600) append(seconds / 3600).append("時間")
        if (seconds >= 60) append((seconds / 60) % 60).append("分")
        append(seconds % 60).append("秒")
    }
}
