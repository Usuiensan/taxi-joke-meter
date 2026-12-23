package jp.usuiensan.taxijokemeter.domain.report

import jp.usuiensan.taxijokemeter.domain.model.FareAdjustmentType
import jp.usuiensan.taxijokemeter.domain.model.TripStatus
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptTextRendererTest {
    private val at = Instant.parse("2026-12-16T03:00:00Z")
    private val receipt = ReceiptData(
        "trip", "2026-12-16", 1, TripStatus.COMPLETED, at, null,
        emptyList(), at.plusSeconds(600), null, 1, 0, 0, 0, 500,
        FareAdjustmentType.NONE, 0, 500, emptyList(), emptyList(), 500, 0, 500, null,
    )

    @Test fun pickupAndDropoffAddressesAppearOnReceipt() {
        val text = ReceiptTextRenderer.render(receipt.copy(
            pickupPlace = ReceiptPlaceData("PICKUP", 0, at, "城陽市寺田正道", null, 34.856590, 135.777700),
            dropoffPlace = ReceiptPlaceData("DROPOFF", 0, at, "横浜市西区南幸", "横浜駅", 35.464849, 139.623076),
        ))
        assertTrue(text.contains("乗車") && text.contains("城陽市寺田正道"))
        assertTrue(text.contains("降車") && text.contains("横浜市西区南幸"))
        assertTrue(text.contains("横浜駅"))
    }

    @Test fun recordedPlaceWithoutAddressFallsBackToCoordinates() {
        // 住所解決（逆ジオコーディング）が失敗しても、記録済みの座標があれば地点は必ず出る。
        val text = ReceiptTextRenderer.render(receipt.copy(
            pickupPlace = ReceiptPlaceData("PICKUP", 0, at, null, null, 34.856590, 135.777700),
            dropoffPlace = ReceiptPlaceData("DROPOFF", 0, at, null, null, 35.464849, 139.623076),
        ))
        assertTrue(text.contains("34.856590, 135.777700"))
        assertTrue(text.contains("35.464849, 139.623076"))
    }

    @Test fun landmarkOnlyPlaceAppearsOnReceipt() {
        val text = ReceiptTextRenderer.render(receipt.copy(
            pickupPlace = ReceiptPlaceData("PICKUP", 0, at, null, "横浜駅東口", 35.464849, 139.623076),
        ))
        assertTrue(text.contains("横浜駅東口"))
    }

    @Test fun roadNameAppearsAboveAddressWithBlankLineBetween() {
        val text = ReceiptTextRenderer.render(receipt.copy(
            pickupPlace = ReceiptPlaceData("PICKUP", 0, at, "横浜市西区南幸", null, 35.464849, 139.623076, "国道1号"),
            dropoffPlace = ReceiptPlaceData("DROPOFF", 0, at, "城陽市寺田正道", null, 34.856590, 135.777700, null),
        ))
        val lines = text.lines()
        val roadIndex = lines.indexOfFirst { it.contains("国道1号") }
        assertTrue(roadIndex >= 0)
        assertEquals("", lines[roadIndex + 1])
        assertTrue(lines[roadIndex + 2].contains("横浜市西区南幸"))
        // 通り名が無い降車側には空行を入れない。
        val dropoffIndex = lines.indexOfFirst { it.contains("城陽市寺田正道") }
        assertTrue(lines[dropoffIndex + 1].isNotBlank())
    }

    @Test fun rightAlignedRowsExposeLabelAndValueSeparately() {
        // PNG/PDF draw the value by measured ink width; character padding in
        // render() alone left full/half-width mixes with ragged right edges.
        val lines = ReceiptTextRenderer.renderLines(receipt)
        val fare = lines.single { it.label == "請求額" }
        assertEquals("500円", fare.value)
        assertTrue(lines.filter { it.value != null }.all { it.label.isNotBlank() })
        assertTrue(ReceiptTextRenderer.render(receipt).lines().any { it.startsWith("請求額") && it.endsWith("500円") })
    }
}
